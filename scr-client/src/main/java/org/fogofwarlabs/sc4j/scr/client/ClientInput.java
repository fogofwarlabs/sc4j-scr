package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.InputMethod;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.input.GameAccelerators;
import org.fogofwarlabs.sc4j.scr.client.ui.overlay.StatusOverlay;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Routes the input events of the engine client through the steps of the client in the native order: the recording of the pointer, the buttons and
 * the keys, the client-wide hotkeys and the steps that the active client state ({@link ClientState}) runs before the dialogs, as client-wide
 * input handlers, then the open dialog that the layer stack passes an event to, as the input procedure of the dialogs, or else the client state.
 */
final class ClientInput implements ScrDialog.InputProcedure {
    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull WindowDisplay display;
    private final @NotNull ViewGeometry geometry;
    private final @NotNull WindowPointer pointer;

    private final @NotNull GlueState glueState;
    private final @NotNull GameClientState gameState;
    private final @NotNull GameAcceleratorHandler accelerators;
    private final @NotNull ChatPrompt chatPrompt;
    private final @NotNull LocalInput localInput;
    /**
     * The event that was recorded last, until the dialog or the scene passes it to the active client state ({@link #takePendingInput}).
     */
    private final @NotNull PendingInput pendingInput;
    private final @NotNull InterfaceCapture capture;
    private final @NotNull GameRequests requests;

    /**
     * The client-wide input handlers of the engine client ({@link SceneClient#addInputHandler}) in their order.
     */
    private final @NotNull InputHandler inputRecorder;
    private final @NotNull InputHandler clientKeys;
    private final @NotNull InputHandler leadingInput;

    /**
     * Creates a {@link ClientInput} instance. The input arrives after {@link #open}.
     *
     * @param client       the engine client
     * @param games        the client's loaded game
     * @param contexts     the client resources, whose dialogs move to their anchors
     * @param display      the display of the window, whose mode Alt+Enter toggles
     * @param geometry     the geometry of the window
     * @param pointer      the client's pointer
     * @param glueState    the client state of the menus
     * @param gameState    the client state over the game
     * @param accelerators the accelerators of the game
     * @param chatPrompt   the typed line, which shows the compositions of the input method
     * @param localInput   the input state of the running game, which records the keys
     * @param pendingInput the event that the client routes
     * @param capture      the running drag
     * @param requests     takes the request of a dropped replay or map
     */
    ClientInput(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull ClientContextSource contexts, @NotNull WindowDisplay display,
                @NotNull ViewGeometry geometry, @NotNull WindowPointer pointer, @NotNull GlueState glueState, @NotNull GameClientState gameState,
                @NotNull GameAcceleratorHandler accelerators, @NotNull ChatPrompt chatPrompt, @NotNull LocalInput localInput,
                @NotNull PendingInput pendingInput, @NotNull InterfaceCapture capture, @NotNull GameRequests requests) {
        this.client   = client;
        this.games    = games;
        this.contexts = contexts;
        this.display  = display;
        this.geometry = geometry;
        this.pointer  = pointer;

        this.glueState    = glueState;
        this.gameState    = gameState;
        this.accelerators = accelerators;
        this.chatPrompt   = chatPrompt;
        this.localInput   = localInput;
        this.pendingInput = pendingInput;
        this.capture      = capture;
        this.requests     = requests;

        this.inputRecorder = this::recordInput;
        this.clientKeys    = this::handleClientKey;
        this.leadingInput  = this::routeLeadingInput;
    }

    /**
     * Returns the client state that owns the window's input: the one the current scene picks ({@link ScrClientScene#getInputState}), or the
     * one over a game without a scene ({@link #getGameInputState}).
     *
     * @return the client state that owns the window's input
     */
    private @NotNull ClientState getInputState() {
        ScrClientScene scene = ScrClientScene.find(this.client);

        return scene != null ? scene.getInputState() : this.getGameInputState();
    }

    /**
     * Returns the client state that owns the window's input over a game: the glue while its popup (the options popup, a modal dialog) is open
     * over the game, otherwise the game.
     *
     * @return the client state that owns the window's input over a game
     */
    @NotNull ClientState getGameInputState() {
        return this.glueState.isPopupOverGame() ? this.glueState : this.gameState;
    }

    /**
     * Returns whether the client's own text route takes typed text, so that a dialog without a text input control of its own lets the
     * input method compose text and passes the composition to the procedure.
     *
     * @return {@code true} if the client's text route takes typed text, {@code false} otherwise
     * @implSpec Returns whether the typed line is open and the game has the window's input.
     */
    @Override
    public boolean isTakingText() {
        return this.chatPrompt.isOpen() && this.getInputState() == this.gameState;
    }


    /**
     * Adds the client-wide input handlers to the engine client: the recorder, the client-wide hotkeys and the steps before the dialogs.
     */
    void open() {
        this.client.addInputHandler(this.inputRecorder);
        this.client.addInputHandler(this.clientKeys);
        this.client.addInputHandler(this.leadingInput);
    }

    /**
     * Handles an input event that no layer took, as the input of the scene: the pending event goes to the active client state, and an event of the
     * window's composition goes to the typed line ({@link ChatPrompt#handleComposition}). A composition event that the line does not take and an
     * event that the client routed already are not used.
     *
     * @param event the event, its pointer position in logical units
     * @return {@code true} if the client used the event, {@code false} otherwise
     */
    boolean handleInput(@NotNull InputEvent event) {
        if (event.isCompositionEvent()) {
            return this.handleComposition(event);
        }

        return this.routePendingInput();
    }

    /**
     * Handles an input event the layer stack routes to a dialog: a pointer, key or character event, a wheel movement, dropped files no control
     * takes, or the composition of the input method while the client's own text route takes text.
     *
     * @param dialog the dialog the stack routes the event to
     * @param event  the event, pointer positions in the dialog's space
     * @return {@code true} if the procedure used the event, {@code false} to leave it to what lies under the dialog
     * @implSpec The pending event goes to the active client state with the dialog ({@link ClientState#handleDialogInput}), and a pointer move
     *         hovers the dialog's control ({@link ClientState#hoverDialog}). Every event is used except a composition event that the typed line
     *         does not take.
     */
    @Override
    public boolean handleInput(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
        if (event.isCompositionEvent()) {
            return this.handleComposition(event);
        }

        ClientState state = this.getInputState();
        InputEvent routed = this.takePendingInput();

        if (routed != null) {
            state.handleDialogInput(routed, dialog, event);
        }

        if (event.getType() == InputEvent.Type.POINTER_MOVED) {
            state.hoverDialog(dialog, event);
        }

        return true;
    }

    /**
     * Handles a pointer move while a dialog holds a press and the hover goes on to another layer ({@link UiLayer.MoveRouting#HOVER_UNDER_POINTER}):
     * the move drags the pressed control, and the dialog's hover stays as the stack set it.
     *
     * @param dialog the dialog that holds the press
     * @param event  the pointer move, its position in the dialog's space
     * @implSpec The pending move goes to the active client state with the dialog ({@link ClientState#handleDialogInput}).
     */
    @Override
    public void handleHeldMove(@NotNull ScrDialog dialog, @NotNull InputEvent event) {
        InputEvent routed = this.takePendingInput();

        if (routed != null) {
            this.getInputState().handleDialogInput(routed, dialog, event);
        }
    }

    /**
     * Routes a key or a typed character of a composition update ({@link InputMethod}) the way the window's keys go past the layers: its native
     * key state, the client-wide hotkeys, the steps before the dialogs, then the active client state.
     *
     * @param event the key event or typed character
     */
    void routeComposedInput(@NotNull InputEvent event) {
        this.recordInput(event);

        if (!this.handleClientKey(event) && !this.routeLeadingInput(event)) {
            this.routePendingInput();
        }
    }

    /**
     * Routes the present pointer position to the game's input again while the game has the window's input, which updates the dialogs' hover, the
     * running drag and the map pointer after the elements under the pointer moved.
     * <p>
     * A selection box ends without a selection once the simulation cleared the mouse button WORD ({@link MousePointer#getButtons()}). A drag follows
     * the pointer moves alone, not a position the simulation wrote.
     */
    void updatePointerTarget() {
        MousePointer mouse = this.pointer.getMouse();

        if (mouse.getButtons() == 0) {
            this.gameState.cancelSelectionBox();
        }

        if (this.getInputState() == this.gameState && !(mouse.isWritten() && this.capture.isCaptured())) {
            this.pendingInput.routePointer();
        }
    }

    /**
     * Routes the pointer move that a write of the moved bit to the mouse button WORD owes ({@link MousePointer#takeMove()}) while the game has the
     * window's input.
     */
    void routeWrittenMove() {
        if (this.pointer.getMouse().takeMove() && this.getInputState() == this.gameState) {
            this.pendingInput.routePointer();
        }
    }

    /**
     * Records the input state of an event of the engine client before the layers and the scene receive it: the pointer position of a pointer move,
     * the held-button bits of a button and the native key state of a key press or release, in framebuffer pixels, which the client's screens work in.
     * A button that the mouse button WORD refuses ({@link MousePointer#recordButton}) goes nowhere. The event becomes the pending event. A button
     * that the window reports away from the client's pointer (a pointer that a script moved) is routed at the client's pointer
     * ({@link PendingInput#routeAtPointer}); an event of the client's pointer is routed unchanged.
     *
     * @param event the event, its pointer position in logical units
     * @return {@code true} for a refused button and a button passed on at the client's pointer, {@code false} otherwise
     */
    private boolean recordInput(@NotNull InputEvent event) {
        InputEvent routed = this.geometry.toFramebufferEvent(event);

        if (!this.pendingInput.isRoutingAtPointer()) {
            switch (routed.getType()) {
                case POINTER_MOVED -> this.pointer.setPosition(routed.getX(), routed.getY());
                case BUTTON_PRESSED, BUTTON_RELEASED -> {
                    if (!this.pointer.getMouse().recordButton(routed)) {
                        return true;
                    }

                    if (routed.getX() != this.pointer.getX() || routed.getY() != this.pointer.getY()) {
                        this.pendingInput.routeAtPointer(routed.createAt(this.pointer.getX(), this.pointer.getY()));

                        return true;
                    }
                }
                case WHEEL_SCROLLED -> this.pointer.getMouse().storeDevice();
                case KEY_PRESSED, KEY_RELEASED -> this.localInput.recordKey(routed);
                default -> {
                }
            }
        }

        this.pendingInput.set(routed);

        return false;
    }

    /**
     * Runs the client-wide hotkeys of an event before the layers and the scene: the display keys and the popup accelerators
     * ({@link #handleDisplayKey}).
     *
     * @param event the event
     * @return {@code true} if the event is a hotkey that ran, {@code false} otherwise
     */
    private boolean handleClientKey(@NotNull InputEvent event) {
        if (!this.handleDisplayKey(event)) {
            return false;
        }

        this.pendingInput.take();

        return true;
    }

    /**
     * Runs the steps of the active client state that the native order puts before the dialogs on the pending event
     * ({@link ClientState#handleLeadingInput}); a pointer event that goes on to the layers finds the open dialogs at their anchors
     * ({@link ClientContext#moveDialogsToAnchors}).
     *
     * @param event the event, its pointer position in logical units
     * @return {@code true} if a step used the event, {@code false} otherwise
     */
    private boolean routeLeadingInput(@NotNull InputEvent event) {
        InputEvent pending = this.pendingInput.find();
        InputEvent routed = pending == null ? null : this.toStateEvent(pending);

        if (routed != null && this.getInputState().handleLeadingInput(routed)) {
            this.pendingInput.take();

            return true;
        }

        ClientContext context = this.contexts.find();

        if (context != null && event.hasPosition()) {
            context.moveDialogsToAnchors();
        }

        return false;
    }

    private boolean handleComposition(@NotNull InputEvent event) {
        return this.isTakingText() && this.chatPrompt.handleComposition(event);
    }

    /**
     * Routes the pending event to the active client state once, as no layer took it ({@link #takePendingInput}).
     *
     * @return {@code true} if an event was pending, {@code false} if the client routed it already
     */
    private boolean routePendingInput() {
        boolean pending = this.pendingInput.find() != null;
        InputEvent routed = this.takePendingInput();

        if (routed != null) {
            this.getInputState().onInput(routed);
        }

        return pending;
    }

    /**
     * Takes the pending event once, as the active client state receives it ({@link #toStateEvent}); the first dropped file is loaded.
     *
     * @return the event, or {@code null} if the client routed it already, for dropped files and for a button event that names no button
     */
    private @Nullable InputEvent takePendingInput() {
        InputEvent event = this.pendingInput.take();

        if (event == null) {
            return null;
        }

        if (event.getType() == InputEvent.Type.FILES_DROPPED) {
            List<LocalFile> files = event.getFiles();

            if (!files.isEmpty()) {
                this.requests.requestFile(files.getFirst());
            }

            return null;
        }

        return this.toStateEvent(event);
    }

    /**
     * Returns an event as the active client state receives it: a pointer move and a button at the recorded pointer position,
     * a button press with the double press of the window's detector, and every other event as it is.
     *
     * @param event the event, its pointer position in framebuffer pixels
     * @return the event, or {@code null} for dropped files, which go to no client state, and for a button event that names no button
     */
    private @Nullable InputEvent toStateEvent(@NotNull InputEvent event) {
        PointerButton button = event.findButton();

        return switch (event.getType()) {
            case POINTER_MOVED -> InputEvent.createPointerMoved(this.pointer.getX(), this.pointer.getY());
            case BUTTON_PRESSED -> button == null
                                   ? null
                                   : InputEvent.createButtonPressed(button, event.getModifiers(), this.pointer.getX(), this.pointer.getY(),
                                                                    event.isDoublePress());
            case BUTTON_RELEASED -> button == null
                                    ? null
                                    : InputEvent.createButtonReleased(button, event.getModifiers(), this.pointer.getX(), this.pointer.getY());
            case FILES_DROPPED -> null;
            default -> event;
        };
    }

    /**
     * Takes the global display keys of a window or scripted key before the active client state: Alt+Enter, F5 in the glue, the status toggles
     * and the game popup's accelerators.
     *
     * @param event the event
     * @return {@code true} if the event is a display key that ran, {@code false} otherwise
     */
    private boolean handleDisplayKey(@NotNull InputEvent event) {
        if (!event.isKeyEvent()) {
            return false;
        }

        Key key = event.getKey();
        InputEvent.Type type = event.getType();
        int modifiers = event.getModifiers();
        int held = modifiers & (KeyModifier.SHIFT.getMask() | KeyModifier.CONTROL.getMask() | KeyModifier.ALT.getMask());

        if (type == InputEvent.Type.KEY_PRESSED && (key == Key.ENTER || key == Key.KEYPAD_ENTER) && held == KeyModifier.ALT.getMask()) {
            this.display.toggleWindowMode();

            return true;
        }

        ScrClientScene scene = ScrClientScene.find(this.client);

        if (scene != null && scene.isShowingMenus() && type == InputEvent.Type.KEY_PRESSED && key == Key.F5 && held == 0) {
            this.glueState.toggleGraphics();

            return true;
        }

        // The status toggles work on every screen, ahead of the screen's own keys: in a session with the game's active accelerator table (the popup
        // table has no Ctrl+Alt+T), else with the play table.
        GameAccelerators.Mode mode = !this.games.isLoaded() ? GameAccelerators.Mode.PLAY : this.accelerators.getMode();
        int toggle = type == InputEvent.Type.KEY_RELEASED
                     ? GameAccelerators.NONE
                     : StatusOverlay.findToggle(mode, key, modifiers, type == InputEvent.Type.KEY_REPEATED);

        if (toggle == GameAccelerators.SHOW_FPS) {
            this.accelerators.toggleShowFrameRate();

            return true;
        }

        if (toggle == GameAccelerators.SHOW_TURN_RATE) {
            this.accelerators.toggleShowTurnRate();

            return true;
        }

        // The menus' popup over a game is a game popup: the popup table's accelerators run before it receives the key (its edit operations go to the
        // popup's focused edit).
        return this.glueState.isPopupOverGame() && type != InputEvent.Type.KEY_RELEASED &&
               this.accelerators.handle(key, modifiers, type == InputEvent.Type.KEY_REPEATED);
    }

    /**
     * Removes the client-wide input handlers from the engine client.
     */
    void close() {
        this.client.removeInputHandler(this.inputRecorder);
        this.client.removeInputHandler(this.clientKeys);
        this.client.removeInputHandler(this.leadingInput);
    }
}
