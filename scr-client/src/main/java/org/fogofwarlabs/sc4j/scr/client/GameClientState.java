package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewJumps;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.game.ScreenInput;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCard;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandInput;
import org.fogofwarlabs.sc4j.scr.client.ui.command.HotkeyPress;
import org.fogofwarlabs.sc4j.scr.client.ui.console.*;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrControl;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.input.GameAccelerators;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.AllianceDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.GameMenu;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ReplaySideBar;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrCameraDriver;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Routes window input through the running game, replay or loading interface. The steps before the dialogs run as a client-wide input handler
 * ({@link #handleLeadingInput}), the console dialogs handle the events that the layer stack routes to them ({@link #handleDialogInput}), and the
 * game screen's route handles the rest ({@link #createInputRoute}).
 * The drags of the interface run on the pointer capture of the client's layers.
 */
final class GameClientState implements ClientState {
    private static final @NotNull Logger LOGGER = Logger.of(GameClientState.class);

    /**
     * The menu button of the console dialog {@code stat_f10}.
     */
    private static final int CONSOLE_MENU_BUTTON = 1;
    /**
     * The last cargo slot of the selection panel {@code statdata} ({@code 18..32}); the group grid follows ({@code 33..44}).
     */
    private static final int LAST_CARGO_CONTROL = 32;
    /**
     * The minimap terrain button (minimap control {@code 2}).
     */
    private static final int MINIMAP_TERRAIN_BUTTON = 2;
    /**
     * The minimap Diplomacy button of a network game (minimap control {@code 4}), which opens the alliance dialog.
     */
    private static final int MINIMAP_DIPLOMACY_BUTTON = 4;
    /**
     * The minimap Message button of a network game (minimap control {@code 3}).
     */
    private static final int MINIMAP_MESSAGE_BUTTON = 3;

    /**
     * The asset warning prefix of a failed pointer move or map interaction.
     */
    private static final @NotNull String POINTER_WARNING_PREFIX = "Pointer: ";

    private static final int REPLAY_SEEK_CONTROL = 10;
    private static final int REPLAY_SEEK_LEFT_PADDING = 2;
    private static final int REPLAY_SEEK_RIGHT_PADDING = 3;

    private static final int TILE_ROUNDING_BIAS = TerrainTileset.TILE_SIZE - 1;
    private static final int VIEW_HALF_DIVISOR = 2;

    /**
     * Converts the modifier mask of a window input event to the modifier mask that the game's plugins receive.
     *
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return the held Shift, Control and Alt keys ({@link ScrInputModifiers} bits)
     */
    private static int toPluginModifiers(int modifiers) {
        int converted = 0;

        if (KeyModifier.SHIFT.isIn(modifiers)) {
            converted |= ScrInputModifiers.SHIFT;
        }

        if (KeyModifier.CONTROL.isIn(modifiers)) {
            converted |= ScrInputModifiers.CONTROL;
        }

        if (KeyModifier.ALT.isIn(modifiers)) {
            converted |= ScrInputModifiers.ALT;
        }

        return converted;
    }

    /**
     * @param button a window pointer button
     * @return the button that the game's plugins receive, or {@code null} for a button they do not receive
     */
    private static ScrMouseInput.@Nullable Button toPluginButton(@NotNull PointerButton button) {
        return switch (button) {
            case LEFT -> ScrMouseInput.Button.LEFT;
            case RIGHT -> ScrMouseInput.Button.RIGHT;
            case MIDDLE -> ScrMouseInput.Button.MIDDLE;
            default -> null;
        };
    }

    /**
     * @param event an input event
     * @return the button of a button press or release, or {@code null} for another event or a press or release without button
     */
    private static @Nullable PointerButton findButton(@NotNull InputEvent event) {
        InputEvent.Type type = event.getType();

        return type == InputEvent.Type.BUTTON_PRESSED || type == InputEvent.Type.BUTTON_RELEASED ? event.findButton() : null;
    }


    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull AssetWarnings warnings;

    private final @NotNull ViewGeometry geometry;
    private final @NotNull WindowPointer pointer;
    private final @NotNull GamePointer gamePointer;
    private final @NotNull ScrCameraDriver cameraDriver;
    private final @NotNull MouseCamera mouseCamera;

    private final @NotNull ChatPrompt chatPrompt;
    private final @NotNull ChatInput chatInput;
    private final @NotNull LocalInput localInput;
    private final @NotNull GameAcceleratorHandler accelerators;
    /**
     * The key and mouse button presses delivered to the game's plugins.
     */
    private final @NotNull GamePluginInput pluginInput;

    private final @NotNull GameDialogs dialogs;
    private final @NotNull GameDialogLayers dialogLayers;
    private final @NotNull PlayerDialogs playerDialogs;
    private final @NotNull ReplayPlayback playback;
    private final @NotNull UnitInspection inspection;
    private final @NotNull DeveloperHud developerHud;

    private final @NotNull InterfaceBuilder interfaceBuilder;

    /**
     * The drags of the game interface: button releases go to the running one first, and a modal dialog over the game or the window's focus loss
     * cancels it.
     */
    private final @NotNull InterfaceCapture capture;
    private final @NotNull MinimapDrag minimapDrag;
    private final @NotNull SelectionBoxDrag selectionBoxDrag;

    /**
     * The input route while no game screen is built: the key step, the console step without a HUD and the map step ({@link #getInputRoute}).
     */
    private final @NotNull ScreenInput route;

    /**
     * Whether the game view's current left press was a double press.
     */
    private boolean pendingDoubleClick;
    /**
     * Whether the last press was a double press of the game's detector.
     */
    private boolean lastPressDouble;

    /**
     * Creates a {@link GameClientState} instance.
     *
     * @param client           the engine client, whose scene holds the game screen
     * @param games            the client's loaded game
     * @param warnings         shows the warnings of a failed input
     * @param geometry         the geometry of the window
     * @param pointer          the client's pointer
     * @param gamePointer      the pointer over the loaded game
     * @param cameraDriver     the camera driver, whose Center View scroll ends a minimap drag
     * @param mouseCamera      the wheel zoom and the drag panning
     * @param capture          the pointer capture of the drags
     * @param chatPrompt       the typed line
     * @param chatInput        the input of the typed line
     * @param localInput       the input state that the running game reads
     * @param accelerators     the accelerators of the game
     * @param dialogs          determines whether a dialog is open over the game, which then keeps the wheel from the plugins
     * @param dialogLayers     the open dialogs of the game
     * @param playerDialogs    the alliance, vision and Messaging dialogs
     * @param playback         the playback, which Space and the replay seek bar control
     * @param inspection       the developer inspection of the clicked map placement
     * @param developerHud     the developer timeline, which a press seeks on
     * @param interfaceBuilder builds the interface of the loaded game for the present state of its session
     */
    GameClientState(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull AssetWarnings warnings,
                    @NotNull ViewGeometry geometry, @NotNull WindowPointer pointer, @NotNull GamePointer gamePointer,
                    @NotNull ScrCameraDriver cameraDriver, @NotNull MouseCamera mouseCamera, @NotNull InterfaceCapture capture,
                    @NotNull ChatPrompt chatPrompt, @NotNull ChatInput chatInput, @NotNull LocalInput localInput,
                    @NotNull GameAcceleratorHandler accelerators, @NotNull GameDialogs dialogs, @NotNull GameDialogLayers dialogLayers,
                    @NotNull PlayerDialogs playerDialogs, @NotNull ReplayPlayback playback, @NotNull UnitInspection inspection,
                    @NotNull DeveloperHud developerHud, @NotNull InterfaceBuilder interfaceBuilder) {
        this.client   = client;
        this.games    = games;
        this.warnings = warnings;

        this.geometry     = geometry;
        this.pointer      = pointer;
        this.gamePointer  = gamePointer;
        this.cameraDriver = cameraDriver;
        this.mouseCamera  = mouseCamera;

        this.chatPrompt   = chatPrompt;
        this.chatInput    = chatInput;
        this.localInput   = localInput;
        this.accelerators = accelerators;
        this.pluginInput  = new GamePluginInput();

        this.dialogs       = dialogs;
        this.dialogLayers  = dialogLayers;
        this.playerDialogs = playerDialogs;
        this.playback      = playback;
        this.inspection    = inspection;
        this.developerHud  = developerHud;

        this.interfaceBuilder = interfaceBuilder;

        this.capture          = capture;
        this.minimapDrag      = new MinimapDrag(this::followMinimapDrag, this::findMinimapDragClip);
        this.selectionBoxDrag = new SelectionBoxDrag(this::selectWithBox, this::closeSelectionBox, this::findSelectionBoxClip);

        this.route = this.createRoute(null);

        this.pendingDoubleClick = false;
        this.lastPressDouble    = false;
    }

    /**
     * Returns the input route while no game screen is built ({@link #createInputRoute}): the game interface's steps without the screen's HUD
     * step.
     *
     * @return the input route without a game screen
     */
    @NotNull ScreenInput getInputRoute() {
        return this.route;
    }

    /**
     * Creates the input route of a game screen, the game interface's steps in this order: the keys and typed characters ({@link #onKeyEvent},
     * {@link #onCharacterTyped}), the buttons the screen's HUD step routes to the HUD parts under the pointer, the cover of a game popup, the
     * replay side bar and the console plate among them ({@link #handleConsoleStep}), and the map step ({@link #handleMapStep}). A step takes the
     * events it used; a pointer move only follows.
     *
     * @param context the context of the screen being built
     * @return the input route of the game screen
     */
    @NotNull ScreenInput createInputRoute(GameScreen.@NotNull PartContext context) {
        return this.createRoute(context.getHudStep());
    }

    /**
     * Creates an input route with the game interface's steps: the key step, the console step and the map step.
     *
     * @param hudStep the HUD step of the game screen the console step runs, or {@code null} for a route without a game screen
     * @return the input route
     */
    private @NotNull ScreenInput createRoute(@Nullable InputHandler hudStep) {
        ScreenInput created = new ScreenInput();

        created.addHandler(this::handleKeyStep);
        created.addHandler(event -> this.handleConsoleStep(event, hudStep));
        created.addHandler(this::handleMapStep);

        return created;
    }

    /**
     * Cancels a running selection box without its release action: it selects nothing.
     */
    void cancelSelectionBox() {
        this.capture.cancel(this.selectionBoxDrag);
    }


    /**
     * Runs the steps the native order puts before the dialogs, after the client's hotkeys.
     * <p>
     * A pointer move gives the game and the console the pointer and refreshes the dialogs ({@link #followPointer}); a button notes the double press
     * and the console's pointer, ends a press a plugin consumed, refreshes the dialogs while a drag runs (a modal dialog cancels it), and while the
     * console is shown seeks on the replay seek bar and presses the open list of the Messaging dialog ({@link #handleLeadingButton}); a key press
     * goes to the game's plugins ({@link #pressPluginKey}) and a key release ends a key they hold.
     *
     * @param event the event, pointer positions in framebuffer pixels
     * @return {@code true} if a step took the event, so neither the layers nor the state's other steps receive it, {@code false} otherwise
     */
    @Override
    public boolean handleLeadingInput(@NotNull InputEvent event) {
        return switch (event.getType()) {
            case POINTER_MOVED -> {
                this.followPointer();

                yield false;
            }
            case BUTTON_PRESSED, BUTTON_RELEASED -> this.handleLeadingButton(event);
            case KEY_PRESSED -> this.pressPluginKey(event.getKey(), VirtualKeys.of(event.getKey()), event.getModifiers());
            case KEY_RELEASED -> {
                this.releasePluginKey(VirtualKeys.of(event.getKey()), event.getModifiers());

                yield false;
            }
            default -> false;
        };
    }

    /**
     * Handles an input event the layer stack routes to an open dialog: a left button goes to the dialog's control while the console takes input
     * ({@link #handleDialogButton}), and what the dialog does not take, and every other event, goes on through the game screen ({@link #onInput}).
     *
     * @param event       the event, pointer positions in framebuffer pixels
     * @param dialog      the dialog the layer stack routes the event to
     * @param dialogEvent the event in the dialog's space
     */
    @Override
    public void handleDialogInput(@NotNull InputEvent event, @NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent) {
        if (findButton(event) == PointerButton.LEFT && this.handleDialogButton(event, dialog, dialogEvent)) {
            return;
        }

        this.onInput(event);
    }

    /**
     * Hovers the control under a pointer move in the dialog the layer stack routes the move to while the console takes input, nothing while the
     * pointer is outside the game view, and stores the hovered command card slot (statbtn controls {@code 1..9}) whose tooltip shows.
     *
     * @param dialog      the dialog the layer stack routes the move to
     * @param dialogEvent the move in the dialog's space
     */
    @Override
    public void hoverDialog(@NotNull ScrDialog dialog, @NotNull InputEvent dialogEvent) {
        ConsoleLayout layout = this.dialogLayers.findConsoleLayout();

        if (layout == null) {
            return;
        }

        if (this.geometry.isPointerInView()) {
            dialog.hoverControl(dialogEvent);
        } else {
            dialog.setHovered(null);
        }

        Widget control = dialog.findHovered();
        ConsoleDialog hovered = this.dialogLayers.findConsoleDialog(dialog);

        if (hovered != null && hovered.getLayout() == layout.getCommandButtons() && control != null && control.getId() >= 1 &&
            control.getId() <= CommandCard.SLOT_COUNT) {
            this.games.requireConsoleView().setHoveredSlot(control.getId() - 1);
        }
    }

    /**
     * Handles one input event.
     *
     * @param event the event
     */
    @Override
    public void onInput(@NotNull InputEvent event) {
        GameScreen screen = GameScene.findScreen(this.client);

        if (screen != null) {
            screen.handleInput(event);
        } else {
            this.route.handleInput(event);
        }
    }

    /**
     * Passes the key events to {@link #onKeyEvent} and the typed characters to {@link #onCharacterTyped}, the key step of the input route.
     *
     * @param event the event
     * @return {@code true} if the game interface used the key or the character, {@code false} otherwise
     */
    private boolean handleKeyStep(@NotNull InputEvent event) {
        return switch (event.getType()) {
            case KEY_PRESSED, KEY_REPEATED, KEY_RELEASED -> this.onKeyEvent(event);
            case CHARACTER_TYPED -> this.onCharacterTyped(event.getCodePoint());
            default -> false;
        };
    }

    /**
     * Passes the pointer buttons no dialog took to the screen's HUD step while the console is shown, the console step of the input route: the HUD's
     * parts take the buttons on them ({@link ScrHudLayer}), the cover of a game popup every button, the replay side bar a left button, the console
     * plate every button on the console art ({@link ScrConsolePlate}) while the play view ends at the console, also while the game's plugins hide
     * the console, and the minimap of the drawn console the buttons on its bitmap ({@link ClientGames#findMinimapGeometry}); the other buttons go on
     * to the map step. While no game popup is open, a press on the minimap goes on to the map step's minimap, and the middle button to the map
     * step's camera pan, which starts anywhere in the window. Without a game screen there is no HUD: an open game popup takes every button, and
     * the other buttons go on to the map step, which has no map view then ({@link GamePointer#isOverMap}).
     *
     * @param event   the event
     * @param hudStep the HUD step of the game screen, or {@code null} without a game screen
     * @return {@code true} if a HUD part or, without a game screen, an open game popup took the button, {@code false} otherwise
     */
    private boolean handleConsoleStep(@NotNull InputEvent event, @Nullable InputHandler hudStep) {
        PointerButton button = findButton(event);

        if (button == null || !this.games.isConsoleShown()) {
            return false;
        }

        boolean popupOpen = this.games.isPopupOpen();

        if (hudStep == null) {
            return popupOpen;
        }

        int[] minimap = this.games.findMinimapGeometry(this.pointer.getX(), this.pointer.getY());
        boolean minimapPress = event.getType() == InputEvent.Type.BUTTON_PRESSED && ConsoleView.isInsideMinimap(minimap);

        if (!popupOpen && (button == PointerButton.MIDDLE || minimapPress)) {
            return false;
        }

        return hudStep.handleInput(event);
    }

    /**
     * Handles a pointer movement, a button or a wheel movement on the map, the map step of the input route: a pointer move follows the map pointer
     * ({@link #moveMapPointer}), a button goes to the minimap and the map while the console is shown ({@link #handleInterfaceButton}), else
     * starts a camera pan or selects ({@link #handleViewButton}), and a wheel movement goes to {@link #onScrolled}.
     *
     * @param event the event
     * @return {@code true} if the map took the event, {@code false} otherwise and for a pointer move
     */
    private boolean handleMapStep(@NotNull InputEvent event) {
        return switch (event.getType()) {
            case POINTER_MOVED -> {
                this.moveMapPointer();

                yield false;
            }
            case BUTTON_PRESSED, BUTTON_RELEASED -> {
                PointerButton button = event.findButton();
                boolean pressed = event.getType() == InputEvent.Type.BUTTON_PRESSED;

                yield button != null && (this.handleInterfaceButton(button, pressed, event.getModifiers()) || this.handleViewButton(button, pressed));
            }
            case WHEEL_SCROLLED -> this.onScrolled(event.getVerticalOffset());
            default -> false;
        };
    }

    /**
     * Starts a camera pan or selects at the pointer for a button the interface did not take: with {@code /pan} on, a middle press drags the camera
     * (a client feature), and a right press too without the game console, unless the game's plugins block the edge scroll; otherwise a left press
     * selects at the pointer, or seeks on the developer timeline.
     *
     * @param button  the button
     * @param pressed whether the button went down, else up
     * @return {@code true} if the press started a camera pan, selected or seeked, {@code false} otherwise
     */
    private boolean handleViewButton(@NotNull PointerButton button, boolean pressed) {
        if (this.mouseCamera.isPanButton(button)) {
            return pressed && this.mouseCamera.startPan(button);
        }

        if (button != PointerButton.LEFT || !pressed) {
            return false;
        }

        if (this.developerHud.seekOnTimeline()) {
            return true;
        }

        if (!this.games.isLoaded()) {
            return false;
        }

        this.games.requireSession().getPlacementSelection().selectAtScreen(this.pointer.getX(), this.pointer.getY());
        this.inspection.clear();

        return true;
    }

    /**
     * Handles a window key press, repeat or release; the game's plugins receive a play key before ({@link #handleLeadingInput}). A release only ends
     * the chat line's hold of the key and is never used.
     *
     * @param event the key event
     * @return {@code true} if the game interface used the key (the typed line, an accelerator, a popup, a hotkey or a key of the interface), {@code false} otherwise
     */
    boolean onKeyEvent(@NotNull InputEvent event) {
        WorldInterface world = this.games.findWorldInterface();
        ConsoleView console = this.games.findConsoleView();
        Key key = event.getKey();
        InputEvent.Type type = event.getType();
        int modifiers = event.getModifiers();

        // A press or a release ends the chat line's hold of the key; the line holds it again only if it takes the press.
        if (type != InputEvent.Type.KEY_REPEATED) {
            this.chatPrompt.releaseKey(key);
        }

        if (type == InputEvent.Type.KEY_RELEASED) {
            return false;
        }

        // Open chat editing takes text-input edit operations before the accelerators.
        if (this.chatInput.applyOperation(key, modifiers)) {
            return true;
        }

        // Routes accelerators before dialogs and the typed line.
        if (this.games.isLoaded() && this.accelerators.handle(key, modifiers, type == InputEvent.Type.KEY_REPEATED)) {
            return true;
        }

        if (type != InputEvent.Type.KEY_PRESSED) {
            return this.chatInput.repeatKey(key, modifiers);
        }

        // The client's own features have no keys: they are chat-line commands (/help lists them).
        // In-game popups (game menu, outcome box) take keys first, in games and in the replay viewer.
        if (!this.chatPrompt.isOpen() && this.games.isLoaded() && (this.games.isPopupOpen() || key == Key.F10) &&
            this.handleMenuKey(key)) {
            return true;
        }

        if (this.chatInput.pressKey(key, modifiers)) {
            return true;
        }

        if (this.games.isConsoleShown() && this.games.requireInterface().pressCommandHotkey(key, modifiers)) {
            return true;
        }

        if (this.handleMenuKey(key)) {
            return true;
        }

        if (this.pressSideBarKey(key, modifiers)) {
            return true;
        }

        if (this.handleLiveKey(key)) {
            return true;
        }

        // Applies the active game or replay escape action.
        if (key == Key.ESCAPE) {
            if (this.games.isLoaded()) {
                this.pressEscape();
            }

            return true;
        }

        if (key == Key.TAB) {
            // Tab toggles terrain; Shift+Tab cycles the player colour mode.
            if (console != null && !KeyModifier.SHIFT.isIn(modifiers)) {
                console.toggleMinimapTerrain();
            } else if (console != null && this.games.isLoaded()) {
                console.cycleMinimapColorMode(this.games.requireSession().getView().getLocalVision().isReplayOrObserver());
            }

            return true;
        }

        if (key == Key.SPACE) {
            // Centers on the active unit before changing replay playback.
            boolean centered = this.games.isReplayControls() && world != null && world.centerOnActiveUnit();

            if (!centered) {
                this.playback.setPlaying(this.games.isLoaded() && this.games.requireSession().canStep() && !this.playback.isPlaying());
            }

            return true;
        }

        return false;
    }

    /**
     * Handles the live keys that are no accelerator table entry ({@link GameAcceleratorHandler} runs those first): Esc cancels targeting and
     * placement or skips transmissions, Space jumps to the last alert; the replay viewer's keys are ignored.
     *
     * @param key the key
     * @return {@code true} if the key was consumed, {@code false} otherwise
     */
    private boolean handleLiveKey(@NotNull Key key) {
        if (!this.games.isLoaded() || !this.games.requireSession().isLive()) {
            return false;
        }

        return switch (key) {
            case ESCAPE -> {
                this.pressEscape();

                yield true;
            }

            case SPACE -> {
                ViewJumps jumps = this.games.findViewJumps();

                if (jumps != null) {
                    jumps.jumpToAlert();
                }

                yield true;
            }

            // The key live play shares with the viewer: Tab (minimap terrain / colour mode).
            case TAB -> false;
            // Every other key ends here in live play.
            default -> true;
        };
    }

    /**
     * Cancels targeting or placement; otherwise skips the current transmissions.
     */
    private void pressEscape() {
        WorldInterface world = this.games.findWorldInterface();
        ConsoleModel model = this.games.findConsoleModel();
        boolean targetingOrPlacing = world != null &&
                                     (world.getPlacementType() >= 0 ||
                                      model != null && model.getMode().isTargeting());

        if (targetingOrPlacing) {
            world.cancelMode();
        } else {
            this.games.requirePresenter().skipTransmissions();
        }
    }

    /**
     * Passes a key to the game menu and the outcome box ({@link GameMenus#handleKey}).
     *
     * @param key the key
     * @return {@code true} if a popup of the game took the key, {@code false} otherwise
     */
    private boolean handleMenuKey(@NotNull Key key) {
        GameMenus menus = this.games.findMenus();

        return menus != null && menus.handleKey(key);
    }

    /**
     * Handles a typed Unicode character.
     *
     * @param codePoint the Unicode code point
     * @return {@code true} if the game menu, a command hotkey or the open typed line took the character, {@code false} otherwise
     */
    boolean onCharacterTyped(int codePoint) {
        GameMenus menus = this.games.findMenus();

        if (!this.chatPrompt.isOpen() && menus != null && menus.pressCharacter(codePoint)) {
            return true;
        }

        // A hotkey bound to a character the key path does not map (punctuation, a non-ASCII letter).
        if (!this.chatPrompt.isOpen() && this.games.isConsoleShown() && this.games.requireInterface().pressCommandCharacter(codePoint)) {
            return true;
        }

        return this.chatInput.typeCharacter(codePoint);
    }

    /**
     * Handles a mouse wheel movement: the open message history scrolls, else the game's plugins see it ({@link #turnPluginWheel}), else the camera
     * zooms.
     *
     * @param verticalOffset the vertical wheel offset, negative toward the user
     * @return {@code true} if the message history scrolled, a plugin consumed the movement or the camera zoomed, {@code false} otherwise
     */
    boolean onScrolled(double verticalOffset) {
        GameMenus menus = this.games.findMenus();

        // The open message history consumes wheel events first.
        if (verticalOffset != 0 && menus != null && menus.scrollChatHistory(verticalOffset < 0)) {
            return true;
        }

        if (verticalOffset != 0 && this.turnPluginWheel(verticalOffset)) {
            return true;
        }

        return this.mouseCamera.zoom(verticalOffset);
    }

    /**
     * Delivers a key press to the game's plugins while the game takes play keys ({@link GameAccelerators.Mode#PLAY}: the chat box closed, no game
     * menu, dialog or trigger pause) and no network wait holds the game; the keys that open the chat box and the game menu and the presses that
     * run an interface accelerator ({@link GameAcceleratorHandler#isInterfaceAccelerator}) are not delivered. While only the triggers pause the
     * game ({@link GameAcceleratorHandler#isTriggerPauseOnly}) the press goes to the plugins that take keys then, except the presses that run a
     * popup accelerator.
     *
     * @param key        the key
     * @param virtualKey the key's Windows virtual-key code, or a negative value for a key without one
     * @param modifiers  the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if a plugin consumed the press, {@code false} otherwise
     */
    private boolean pressPluginKey(@NotNull Key key, int virtualKey, int modifiers) {
        ClientSession session = this.games.findSession();
        boolean triggerPaused = this.accelerators.isTriggerPauseOnly();

        if (session == null || virtualKey < 0 || key == Key.ENTER || key == Key.KEYPAD_ENTER || key == Key.F10 || !this.games.isConsoleShown() ||
            this.games.isWaitDialogOpen() || this.accelerators.getMode() != GameAccelerators.Mode.PLAY && !triggerPaused) {
            return false;
        }

        ScrInputPlugin[] plugins = session.getView().getGamePlugins().getInputPlugins();
        boolean accelerator = triggerPaused ? GameAccelerators.find(GameAccelerators.Mode.POPUP, key, modifiers, false) != null
                                            : this.accelerators.isInterfaceAccelerator(key, modifiers);

        if (plugins.length == 0 || accelerator) {
            return false;
        }

        boolean consumed = this.pluginInput.pressKey(plugins, virtualKey, toPluginModifiers(modifiers), triggerPaused);

        this.localInput.applyWrites();

        return consumed;
    }

    /**
     * Delivers a key release to the game's plugins if the key's press was delivered.
     *
     * @param virtualKey the key's Windows virtual-key code, or a negative value for a key without one
     * @param modifiers  the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    private void releasePluginKey(int virtualKey, int modifiers) {
        ClientSession session = this.games.findSession();

        if (session == null || virtualKey < 0) {
            return;
        }

        ScrInputPlugin[] plugins = session.getView().getGamePlugins().getInputPlugins();

        if (plugins.length == 0) {
            return;
        }

        this.pluginInput.releaseKey(plugins, virtualKey, toPluginModifiers(modifiers));
        this.localInput.applyWrites();
    }

    /**
     * Delivers a mouse button press to the game's plugins while the pointer is on the map view ({@link GamePointer#isOverMap()}), with the map
     * position under the pointer.
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if a plugin consumed the press, {@code false} otherwise
     */
    private boolean pressPluginButton(@NotNull PointerButton button, int modifiers) {
        ClientSession session = this.games.findSession();
        ScrMouseInput.Button pluginButton = toPluginButton(button);

        if (session == null || pluginButton == null || !this.gamePointer.isOverMap()) {
            return false;
        }

        ScrInputPlugin[] plugins = session.getView().getGamePlugins().getInputPlugins();

        if (plugins.length == 0) {
            return false;
        }

        this.localInput.supplyLocalInterface();

        ClientCamera camera = session.getCamera();
        boolean consumed = this.pluginInput.pressButton(plugins, pluginButton, toPluginModifiers(modifiers),
                                                        camera.getMapPixelX(this.pointer.getX()),
                                                        camera.getMapPixelY(this.pointer.getY()));

        this.localInput.applyWrites();

        return consumed;
    }

    /**
     * Delivers a mouse button release to the game's plugins if the button's press was delivered.
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if a plugin consumed the button's press, so the game does not receive the release, {@code false} otherwise
     */
    private boolean releasePluginButton(@NotNull PointerButton button, int modifiers) {
        ClientSession session = this.games.findSession();
        ScrMouseInput.Button pluginButton = toPluginButton(button);

        if (session == null || pluginButton == null) {
            return false;
        }

        ScrInputPlugin[] plugins = session.getView().getGamePlugins().getInputPlugins();

        if (plugins.length == 0) {
            return false;
        }

        this.localInput.supplyLocalInterface();

        ClientCamera camera = session.getCamera();
        boolean consumed = this.pluginInput.releaseButton(plugins, pluginButton, toPluginModifiers(modifiers),
                                                          camera.getMapPixelX(this.pointer.getX()),
                                                          camera.getMapPixelY(this.pointer.getY()));

        this.localInput.applyWrites();

        return consumed;
    }

    /**
     * Delivers a mouse wheel movement to the game's plugins while the pointer is on the map view ({@link GamePointer#isOverMap()}), not on the
     * minimap or the replay side bar, and no dialog is open over the game ({@link GameDialogs#isOpen()}), with the map position under the pointer.
     *
     * @param verticalOffset the vertical wheel offset, negative toward the user
     * @return {@code true} if a plugin consumed the movement, {@code false} otherwise
     */
    private boolean turnPluginWheel(double verticalOffset) {
        ClientSession session = this.games.findSession();

        if (session == null || !this.gamePointer.isOverMap() || this.dialogs.isOpen()) {
            return false;
        }

        float x = this.pointer.getX();
        float y = this.pointer.getY();

        if (this.gamePointer.isOverMinimap() || this.games.requireConsoleView().isSideBarHit(x, y)) {
            return false;
        }

        ScrInputPlugin[] plugins = session.getView().getGamePlugins().getInputPlugins();

        if (plugins.length == 0) {
            return false;
        }

        this.localInput.supplyLocalInterface();

        ClientCamera camera = session.getCamera();
        boolean consumed = this.pluginInput.turnWheel(plugins, verticalOffset, this.findHeldPluginModifiers(), camera.getMapPixelX(x),
                                                      camera.getMapPixelY(y));

        this.localInput.applyWrites();

        return consumed;
    }

    /**
     * Finds the modifier mask the game's plugins see from the keys that are down, for an input event without a modifier mask.
     *
     * @return the held Shift, Control and Alt keys ({@link ScrInputModifiers} bits)
     */
    private int findHeldPluginModifiers() {
        int modifiers = 0;

        if (this.client.isKeyDown(Key.LEFT_SHIFT) || this.client.isKeyDown(Key.RIGHT_SHIFT)) {
            modifiers |= ScrInputModifiers.SHIFT;
        }

        if (this.client.isKeyDown(Key.LEFT_CONTROL) || this.client.isKeyDown(Key.RIGHT_CONTROL)) {
            modifiers |= ScrInputModifiers.CONTROL;
        }

        if (this.client.isKeyDown(Key.LEFT_ALT) || this.client.isKeyDown(Key.RIGHT_ALT)) {
            modifiers |= ScrInputModifiers.ALT;
        }

        return modifiers;
    }

    /**
     * Resets the interface state of the client that belongs to one game, at the start of the next one: the Center View scroll, the menu
     * of the previous game, a drag, a pending double press and the typed line with the chat mode.
     */
    void resetGameInterface() {
        this.cameraDriver.reset();
        this.games.closeMenus();

        this.capture.cancel();

        this.pendingDoubleClick = false;
        this.lastPressDouble    = false;

        this.chatPrompt.close();
        this.pluginInput.reset();
    }

    /**
     * Updates the camera from the minimap drag; the pointer clip keeps the pointer on the minimap bitmap ({@link #findMinimapDragClip}).
     */
    private void followMinimapDrag() {
        if (this.games.findConsoleView() == null || !this.games.isLoaded()) {
            return;
        }

        this.followMinimap();
    }

    /**
     * Finds the clip of a minimap drag: the minimap bitmap of the drawn console, also while the MouseConfine option is off.
     *
     * @return the clip in the logical units of the client's surface, or {@code null} in a hidden run or without a drawn console or minimap
     */
    private @Nullable PointerClip findMinimapDragClip() {
        ConsoleView console = this.games.findConsoleView();
        PointerClip minimap = console != null && this.games.isConsoleDrawn() ? console.getMinimapClip() : null;

        return minimap != null ? this.geometry.findDragClip(minimap) : null;
    }

    /**
     * Finds the clip of a selection box: the play view of the game screen, also while the MouseConfine option is off.
     *
     * @return the clip in the logical units of the client's surface, or {@code null} in a hidden run
     */
    private @Nullable PointerClip findSelectionBoxClip() {
        return this.geometry.findDragClip(this.geometry.getViewport().getPlayClip());
    }

    /**
     * Follows the minimap pointer with the camera, rounding view dimensions up and snapping its target to whole tiles; a Center View scroll and
     * the game's plugins that block the minimap camera moves end the minimap drag.
     */
    private void followMinimap() {
        if (this.cameraDriver.isCenterViewActive() || this.games.isCameraInputBlocked(ScrCameraInput.MINIMAP)) {
            this.capture.cancel(this.minimapDrag);

            return;
        }

        int[] minimap = this.games.findMinimapGeometry(this.pointer.getX(), this.pointer.getY());

        if (minimap == null) {
            return;
        }

        ClientCamera camera = this.games.requireSession().getCamera();
        GameViewport viewport = this.geometry.getViewport();
        int viewWidth = viewport.getViewTileWidth(camera.getZoom());
        int viewHeight = viewport.getViewTileHeight(camera.getZoom());
        int tileWidth = ((viewWidth + TILE_ROUNDING_BIAS) / TerrainTileset.TILE_SIZE) << minimap[ConsoleView.MINIMAP_VIEW_SHIFT_INDEX];
        int tileHeight = ((viewHeight + TILE_ROUNDING_BIAS) / TerrainTileset.TILE_SIZE) << minimap[ConsoleView.MINIMAP_VIEW_SHIFT_INDEX];
        int halfWidth = tileWidth / (VIEW_HALF_DIVISOR * minimap[ConsoleView.MINIMAP_VIEW_SCALE_INDEX]);
        int halfHeight = tileHeight / (VIEW_HALF_DIVISOR * minimap[ConsoleView.MINIMAP_VIEW_SCALE_INDEX]);
        int localX = Math.clamp(minimap[ConsoleView.MINIMAP_LOCAL_X_INDEX] - halfWidth, 0, minimap[ConsoleView.MINIMAP_WIDTH_INDEX] - 1);
        int localY = Math.clamp(minimap[ConsoleView.MINIMAP_LOCAL_Y_INDEX] - halfHeight, 0, minimap[ConsoleView.MINIMAP_HEIGHT_INDEX] - 1);
        int targetX = (localX * minimap[ConsoleView.MINIMAP_PIXEL_SCALE_INDEX] >> TerrainTileset.TILE_SHIFT) << TerrainTileset.TILE_SHIFT;
        int targetY = (localY * minimap[ConsoleView.MINIMAP_PIXEL_SCALE_INDEX] >> TerrainTileset.TILE_SHIFT) << TerrainTileset.TILE_SHIFT;
        float left = camera.screenToWorldX(viewport.getGameLeft());

        camera.pan((targetX - left) * camera.getZoom(), (targetY - camera.getY()) * camera.getZoom());
    }

    /**
     * Gives the game and the console the pointer and refreshes the game's dialogs for a pointer move, before the layers route it: a modal dialog
     * that opened cancels the running drag before it follows the pointer, and the hovered command card slot is cleared until a dialog hovers it
     * ({@link #hoverDialog}).
     */
    private void followPointer() {
        this.localInput.supplyPointer();

        ConsoleView console = this.games.findConsoleView();

        if (console == null) {
            return;
        }

        console.setPointer(this.pointer.getX(), this.pointer.getY());
        console.setHoveredSlot(-1);

        this.dialogLayers.update();
    }

    /**
     * Runs the button steps before the dialogs: notes whether a press is a double press and the console's pointer at a left button, ends a press
     * a plugin consumed, refreshes the dialogs while a drag runs (a modal dialog cancels it, else the drag takes a release), and while the console
     * is shown seeks on the replay seek bar, which lies over the replay command buttons, and refreshes the dialogs for a left button, whose open
     * Messaging list takes a press first.
     *
     * @param event the button press or release
     * @return {@code true} if a plugin consumed the button's press, the seek bar or the Messaging list took the button, {@code false} otherwise
     */
    private boolean handleLeadingButton(@NotNull InputEvent event) {
        ConsoleView console = this.games.findConsoleView();
        PointerButton button = event.findButton();

        if (button == null) {
            return false;
        }

        boolean pressed = event.getType() == InputEvent.Type.BUTTON_PRESSED;

        if (pressed) {
            this.lastPressDouble = event.isDoublePress();
        }

        if (button == PointerButton.LEFT && console != null) {
            console.setPointer(this.pointer.getX(), this.pointer.getY());
        }

        if (!pressed && this.releasePluginButton(button, event.getModifiers())) {
            return true;
        }

        // A modal dialog that opened during the drag cancels it before the drag receives the event.
        if (this.capture.isCaptured()) {
            this.dialogLayers.update();

            if (!pressed && this.capture.isCaptured()) {
                return false;
            }
        }

        if (!this.games.isConsoleShown()) {
            return false;
        }

        this.interfaceBuilder.follow();

        ConsoleLayout layout = this.games.requireConsoleView().getLayout();

        if (button != PointerButton.LEFT || layout == null) {
            return false;
        }

        if (pressed && this.games.isReplayControls() && this.geometry.isPointerInView() && this.seekOnReplayBar(layout)) {
            return true;
        }

        if (this.games.findWorldInterface() == null) {
            return false;
        }

        this.dialogLayers.update();

        // The Messaging dialog's open list takes the press first (the list control keeps the capture while open).
        try {
            return pressed && console.pressMessagingList(this.pointer.getX(), this.pointer.getY());
        } catch (IOException exception) {
            this.warnings.show(GameDialogLayers.WARNING_PREFIX + exception.getMessage());

            return false;
        }
    }

    /**
     * Follows the map pointer while the console is shown: an open selection box follows the pointer over the console too, held inside the play
     * view ({@link GameViewport#getPlayClip}), else the pointer on the map view.
     */
    private void moveMapPointer() {
        WorldInterface world = this.games.findWorldInterface();

        if (world == null || !this.games.isConsoleShown()) {
            return;
        }

        boolean boxOpen = world.isDragSelecting();

        if (!boxOpen && !this.gamePointer.isOverMap()) {
            return;
        }

        try {
            ClientCamera camera = this.games.requireSession().getCamera();
            float pointerX = this.pointer.getX();
            float pointerY = this.pointer.getY();

            if (boxOpen) {
                PointerClip play = this.geometry.getViewport().getPlayClip();

                pointerX = Math.max(play.getLeft(), Math.min(pointerX, play.getRight() - 1));
                pointerY = Math.max(play.getTop(), Math.min(pointerY, play.getBottom() - 1));
            }

            world.handlePointerMove(camera.getMapPixelX(pointerX), camera.getMapPixelY(pointerY), pointerX, -1);
        } catch (IOException exception) {
            this.warnings.show(POINTER_WARNING_PREFIX + exception.getMessage());
        }
    }

    /**
     * Routes a mouse button that no dialog, game popup or HUD part took to the minimap and the map while the console is shown: the game's
     * plugins receive a press over the map view first, left presses select or target, right orders, middle keeps the camera drag.
     *
     * @param button    the button
     * @param pressed   whether the button went down, else up
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if the interface consumed the button, {@code false} otherwise
     */
    private boolean handleInterfaceButton(@NotNull PointerButton button, boolean pressed, int modifiers) {
        WorldInterface world = this.games.findWorldInterface();

        if (!this.games.isConsoleShown()) {
            return false;
        }

        boolean shift = KeyModifier.SHIFT.isIn(modifiers);
        int[] minimap = this.games.findMinimapGeometry(this.pointer.getX(), this.pointer.getY());
        boolean onMinimap = ConsoleView.isInsideMinimap(minimap);

        // The game's plugins receive a press over the map view before the map interaction.
        if (pressed && !onMinimap && this.pressPluginButton(button, modifiers)) {
            return true;
        }

        if (button == PointerButton.MIDDLE) {
            return false;
        }

        // The minimap drag takes the release of a press over the minimap (MinimapDrag).
        if (onMinimap && pressed && (button == PointerButton.LEFT || button == PointerButton.RIGHT)) {
            if (!this.games.isPopupOpen()) {
                this.pressMinimap(button, modifiers, minimap);
            }

            return true;
        }

        ClientCamera camera = this.games.requireSession().getCamera();
        int mapX = camera.getMapPixelX(this.pointer.getX());
        int mapY = camera.getMapPixelY(this.pointer.getY());

        try {
            if (button == PointerButton.LEFT && pressed && this.gamePointer.isOverMap()) {
                boolean doublePress = this.lastPressDouble;

                LOGGER.debug("UI LEFT PRESS: " + this.games.requireWorldInterface().handleLeftPress(mapX, mapY, shift));

                // Keeps whether the current game-view press was a double press; the selection box drag takes the release (SelectionBoxDrag).
                this.pendingDoubleClick = world.isDragSelecting() && doublePress;

                if (world.isDragSelecting()) {
                    this.capture.begin(this.selectionBoxDrag);
                }

                return true;
            }

            if (button == PointerButton.RIGHT && pressed && this.gamePointer.isOverMap()) {
                LOGGER.debug("UI RIGHT CLICK: " + this.games.requireWorldInterface().handleRightClick(mapX, mapY, shift));

                return true;
            }
        } catch (IOException exception) {
            this.warnings.show(POINTER_WARNING_PREFIX + exception.getMessage());

            return true;
        }

        return false;
    }

    /**
     * Runs a left or right press on the minimap: a left press targets while a command targets, pings in a live game while Alt is held and otherwise
     * moves the camera, a right press moves the camera while a command targets or a building is placed and otherwise gives an order.
     *
     * @param button    the left or right button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @param minimap   the minimap geometry of the pointer ({@link ClientGames#findMinimapGeometry})
     */
    private void pressMinimap(@NotNull PointerButton button, int modifiers, int @NotNull [] minimap) {
        WorldInterface world = this.games.findWorldInterface();
        ConsoleModel model = this.games.findConsoleModel();

        // Converts clamped minimap coordinates to map pixels.
        int pointX = Math.clamp(minimap[ConsoleView.MINIMAP_LOCAL_X_INDEX], 0, minimap[ConsoleView.MINIMAP_WIDTH_INDEX] - 1) *
                     minimap[ConsoleView.MINIMAP_PIXEL_SCALE_INDEX];
        int pointY = Math.clamp(minimap[ConsoleView.MINIMAP_LOCAL_Y_INDEX], 0, minimap[ConsoleView.MINIMAP_HEIGHT_INDEX] - 1) *
                     minimap[ConsoleView.MINIMAP_PIXEL_SCALE_INDEX];

        boolean targeting = model != null && model.getMode().isTargeting();
        boolean placing = world != null && world.getPlacementType() >= 0;
        boolean shift = KeyModifier.SHIFT.isIn(modifiers);
        boolean alternateHeld = KeyModifier.ALT.isIn(modifiers);

        if (button == PointerButton.LEFT && targeting && world != null) {
            LOGGER.debug("UI MINIMAP TARGET: " + world.handleMinimapTarget(pointX, pointY, shift));
        } else if (button == PointerButton.LEFT && alternateHeld && world != null && this.games.requireSession().isLive()) {
            LOGGER.debug("UI MINIMAP PING: " + world.handleMinimapPing(pointX, pointY));
        } else if (button == PointerButton.LEFT || targeting || placing) {
            // A navigation press follows the pointer while the button is held.
            this.capture.begin(this.minimapDrag);
            this.followMinimap();
        } else if (world != null) {
            LOGGER.debug("UI MINIMAP ORDER: " + world.handleMinimapRightClick(pointX, pointY, shift));
        }
    }

    /**
     * Selects with the open selection box at a left release: the box ends at the pointer held inside the play view, and the selection is limited
     * to the game view ({@link GameViewport}).
     *
     * @param event the left button release
     */
    private void selectWithBox(@NotNull InputEvent event) {
        boolean doubleClick = this.pendingDoubleClick;
        ClientSession session = this.games.findSession();
        WorldInterface world = this.games.findWorldInterface();

        this.pendingDoubleClick = false;

        if (session == null || world == null || !world.isDragSelecting()) {
            return;
        }

        int modifiers = event.getModifiers();
        ClientCamera camera = session.getCamera();
        GameViewport viewport = this.geometry.getViewport();
        PointerClip play = viewport.getPlayClip();
        float pointerX = Math.max(play.getLeft(), Math.min(this.pointer.getX(), play.getRight() - 1));
        float pointerY = Math.max(play.getTop(), Math.min(this.pointer.getY(), play.getBottom() - 1));
        int left = camera.getMapPixelX(viewport.getGameLeft());
        int top = camera.getMapPixelY(0);

        try {
            CommandInput.Result result = world.handleLeftRelease(camera.getMapPixelX(pointerX),
                                                                 camera.getMapPixelY(pointerY),
                                                                 KeyModifier.SHIFT.isIn(modifiers),
                                                                 KeyModifier.CONTROL.isIn(modifiers),
                                                                 KeyModifier.ALT.isIn(modifiers),
                                                                 doubleClick,
                                                                 left,
                                                                 top,
                                                                 left + viewport.getViewTileWidth(camera.getZoom()),
                                                                 top + viewport.getViewTileHeight(camera.getZoom()));

            LOGGER.debug("UI SELECT: " + result);
        } catch (IOException exception) {
            this.warnings.show(POINTER_WARNING_PREFIX + exception.getMessage());
        }
    }

    /**
     * Closes the open selection box without a selection or a command.
     */
    private void closeSelectionBox() {
        WorldInterface world = this.games.findWorldInterface();

        this.pendingDoubleClick = false;

        if (world != null) {
            world.cancelDragSelection();
        }
    }

    /**
     * Runs a left button on the dialog that the layer stack routes it to, while the console takes input. A press inside the game view, or anywhere
     * under a modal dialog, presses the dialog ({@link #pressDialog}), and a release goes to the press the dialog holds ({@link #releaseDialog}). A
     * release on a dialog without a press is taken only under a modal dialog.
     *
     * @param event       the left button event, its position in framebuffer pixels
     * @param layer       the dialog that the layer stack routes the event to
     * @param dialogEvent the event in the dialog's space
     * @return {@code true} if the dialog took the event, {@code false} if the rest of the interface handles it
     */
    private boolean handleDialogButton(@NotNull InputEvent event, @NotNull ScrDialog layer, @NotNull InputEvent dialogEvent) {
        ConsoleLayout layout = this.dialogLayers.findConsoleLayout();

        if (layout == null) {
            return false;
        }

        boolean queued = KeyModifier.SHIFT.isIn(event.getModifiers());
        boolean modal = this.dialogLayers.hasModal();

        if (event.getType() == InputEvent.Type.BUTTON_PRESSED) {
            if (!this.geometry.isPointerInView() && !modal) {
                return false;
            }

            this.pressDialog(layer, dialogEvent, layout, queued);

            return true;
        }

        if (!layer.hasPressedWidget()) {
            return modal;
        }

        this.releaseDialog(layer, dialogEvent, layout, queued);

        return true;
    }

    /**
     * Presses the control of a dialog under the pointer ({@link ScrDialog#pressControl}). A command button marks its press, a control of the
     * selection panel acts at once ({@link #pressSelectionPanel}), and the portrait centers the view on the active unit.
     *
     * @param layer       the dialog
     * @param dialogEvent the button press in the dialog's space
     * @param layout      the console layout
     * @param queued      whether Shift is held
     */
    private void pressDialog(@NotNull ScrDialog layer, @NotNull InputEvent dialogEvent, @NotNull ConsoleLayout layout, boolean queued) {
        ScrControl control = layer.pressControl(dialogEvent);
        ConsoleDialog console = this.dialogLayers.findConsoleDialog(layer);

        if (control == null || console == null) {
            return;
        }

        if (console.getLayout() == layout.getCommandButtons()) {
            // A command button marks its press and acts on release.
            HotkeyPress press = this.games.requireConsoleView().getHotkeyPress();

            press.pressMouse(this.games.requireConsoleModel().getCommandCard()::getPressCancellations, control.getId() - 1);
        } else if (console.getLayout() == layout.getSelectionPanel()) {
            this.pressSelectionPanel(control.getId(), queued);
        } else if (console.getLayout() == layout.getPortrait() && !this.games.isReplayControls() && this.games.findConsoleModel() != null &&
                   !this.games.requirePresenter().isTransmissionShown()) {
            this.games.requireWorldInterface().centerOnActiveUnit();
        }
    }

    /**
     * Runs a pressed control of the selection panel: a status control cancels the pending operation of the unit, a cargo slot unloads its unit,
     * and a unit of the group changes the selection.
     *
     * @param control the control ID
     * @param queued  whether Shift is held
     */
    private void pressSelectionPanel(int control, boolean queued) {
        WorldInterface world = this.games.requireWorldInterface();
        ConsoleView view = this.games.requireConsoleView();

        if (control <= CommandInput.EGG_ADDON_CONTROL) {
            CommandInput.Result status = world.getCommandInput().activateStatusControl(control, view.getStatusMode());

            LOGGER.debug("UI STATUS BUTTON: " + control + " " + status);

            return;
        }

        Unit unit = view.getPanelControlUnit(control);

        if (unit == null) {
            return;
        }

        if (control <= LAST_CARGO_CONTROL) {
            LOGGER.debug("UI UNLOAD: " + world.getCommandInput().unload(unit));

            return;
        }

        boolean controlHeld = this.client.isKeyDown(Key.LEFT_CONTROL) || this.client.isKeyDown(Key.RIGHT_CONTROL);
        boolean alternateHeld = this.client.isKeyDown(Key.LEFT_ALT) || this.client.isKeyDown(Key.RIGHT_ALT);
        CommandInput.Result selection = world.selectFromPanel(unit, view.getPanelUnits(), queued, controlHeld, alternateHeld);

        LOGGER.debug("UI PANEL SELECT: " + selection);
    }

    /**
     * Releases the press that a dialog holds ({@link ScrDialog#releaseControl}) and runs the released control: a command button, a button of the
     * console, a control of the alliance, Messaging and replay vision dialogs, of the network wait dialog, of the outcome box or of the game menu.
     *
     * @param layer       the dialog
     * @param dialogEvent the button release in the dialog's space
     * @param layout      the console layout
     * @param queued      whether Shift is held
     */
    private void releaseDialog(@NotNull ScrDialog layer, @NotNull InputEvent dialogEvent, @NotNull ConsoleLayout layout, boolean queued) {
        ScrControl control = layer.releaseControl(dialogEvent);
        ConsoleDialog console = this.dialogLayers.findConsoleDialog(layer);

        if (console != null && console.getLayout() == layout.getCommandButtons()) {
            this.releaseCommandButton(control, queued);

            return;
        }

        if (control == null) {
            return;
        }

        if (console != null) {
            this.releaseConsoleButton(console, control.getId(), layout);

            return;
        }

        if (this.releasePlayerDialog(layer, control.getId())) {
            return;
        }

        GameMenus menus = this.games.findMenus();

        if (menus != null && layer == menus.findWaitDialog()) {
            menus.pressWaitDialog(control.getId());
        } else if (menus != null) {
            menus.press(control.getId());
        }
    }

    /**
     * Ends the marked press of a command button and runs the button if its press is kept and the pointer is over it.
     *
     * @param control the released command button, or {@code null} if the pointer left it
     * @param queued  whether Shift is held at the release
     */
    private void releaseCommandButton(@Nullable ScrControl control, boolean queued) {
        HotkeyPress press = this.games.requireConsoleView().getHotkeyPress();

        if (control != null &&
            press.isMousePressKept(this.games.requireConsoleModel().getCommandCard()::getPressCancellations, control.getId() - 1)) {
            boolean ran = this.games.requireWorldInterface().getCommandButtons().pressButton(control.getId() - 1, queued);

            LOGGER.debug("UI BUTTON: slot " + control.getId() + (ran ? " ran" : " ignored"));
        }

        press.releaseMouse();
    }

    /**
     * Runs a released button of the console: the menu button or a button of the minimap.
     *
     * @param console the console dialog of the button
     * @param control the control ID
     * @param layout  the console layout
     */
    private void releaseConsoleButton(@NotNull ConsoleDialog console, int control, @NotNull ConsoleLayout layout) {
        if (console.getLayout() == layout.getMenu()) {
            GameMenus menus = this.games.findMenus();

            if (control == CONSOLE_MENU_BUTTON && menus != null) {
                menus.toggle();
            }
        } else if (console.getLayout() == layout.getMinimap()) {
            if (control == MINIMAP_TERRAIN_BUTTON) {
                this.games.requireConsoleView().toggleMinimapTerrain();
            } else if (control == MINIMAP_DIPLOMACY_BUTTON && !this.games.isReplayControls()) {
                this.playerDialogs.openAlliances();
            } else if (control == MINIMAP_MESSAGE_BUTTON) {
                this.playerDialogs.openMessaging();
            }
        }
    }

    /**
     * Runs a released control of the alliance, Messaging or replay vision dialog. A dialog asset that cannot be loaded shows a warning.
     *
     * @param layer   the dialog of the control
     * @param control the control ID
     * @return {@code true} if the dialog is one of the three or an asset could not be loaded, {@code false} for another dialog
     */
    private boolean releasePlayerDialog(@NotNull ScrDialog layer, int control) {
        ConsoleView view = this.games.requireConsoleView();

        try {
            if (layer == view.getAllianceLayer()) {
                if (view.activateAllianceControl(control)) {
                    AllianceDialog alliance = view.getAllianceDialog();

                    this.games.requireWorldInterface().submitAlliances(alliance.getPackedAlliances(), alliance.getVision());
                    LOGGER.debug("UI ALLIANCE: " + Integer.toHexString(alliance.getPackedAlliances()) + " vision " +
                                 Integer.toHexString(alliance.getVision()));
                }

                return true;
            }

            if (layer == view.getMessagingLayer()) {
                int recipient = view.activateMessagingControl(control);

                if (recipient >= 0 && this.games.isLoaded()) {
                    this.games.requireSession().getChat().setRecipient(recipient);
                }

                return true;
            }

            if (layer == view.getVisionLayer()) {
                if (view.activateVisionControl(control) && this.games.isLoaded()) {
                    LocalVision replayVision = this.games.requireSession().getView().getLocalVision();

                    LOGGER.debug("UI VISION: mask " + Integer.toHexString(replayVision.getReplayMask()) + " revealed " +
                                 replayVision.isRevealed());
                }

                return true;
            }
        } catch (IOException exception) {
            this.warnings.show(GameDialogLayers.WARNING_PREFIX + exception.getMessage());

            return true;
        }

        return false;
    }

    /**
     * Requests a replay seek from an interior point on the seek bar.
     *
     * @param layout the console layout
     * @return {@code true} if the pointer was on the seek bar, {@code false} otherwise
     */
    private boolean seekOnReplayBar(@NotNull ConsoleLayout layout) {
        if (!this.games.requireConsoleView().isConsoleDialogShown(layout.getCommandButtons())) {
            return false;
        }

        DialogLayout.Control bar;

        try {
            bar = layout.getCommandButtons().getControl(REPLAY_SEEK_CONTROL);
        } catch (RuntimeException exception) {
            return false;
        }

        float interfaceX = layout.toInterfaceX(this.pointer.getX());
        float interfaceY = layout.toInterfaceY(this.pointer.getY());
        int right = bar.getX() + bar.getWidth() - 1;

        if (interfaceX < bar.getX() + REPLAY_SEEK_LEFT_PADDING || interfaceX > right - REPLAY_SEEK_RIGHT_PADDING ||
            interfaceY < bar.getY() || interfaceY >= bar.getY() + bar.getHeight()) {
            return false;
        }

        long end = this.games.requireSession().getReplay().getHeader().getFrames();
        int width = right - bar.getX();
        long frame = width > 0 ? Math.min(end, (long) (end * (interfaceX - bar.getX()) / width))
                               : this.games.requireSession().getLastCompletedFrame();
        // The bar consumes the click even when the seek command is not sent.
        boolean sent = this.playback.canSendReplaySeek(frame, this.games.requireSession().getLastCompletedFrame(), end,
                                                       this.games.requireSession().getReplay().getHeader().getSpeed());

        if (sent) {
            this.games.requireSession().seekReplay((int) frame);
        }

        LOGGER.debug("UI SEEK: frame " + frame + (sent ? "" : " (not sent)"));

        return true;
    }

    /**
     * Applies a key to the replay side bar's hotkeys ({@link ReplaySideBar#pressKey}), only in the replay viewer's console.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if the key was the bar's, {@code false} otherwise
     */
    private boolean pressSideBarKey(@NotNull Key key, int modifiers) {
        ConsoleView console = this.games.findConsoleView();

        if (console == null || !this.games.isLoaded() || this.games.requireSession().isLive() ||
            !this.games.isReplayControls() || !this.games.isConsoleShown()) {
            return false;
        }

        ReplaySideBar.Action action = console.getReplaySideBar().pressKey(key, modifiers);

        this.performSideBarAction(action);

        return action != ReplaySideBar.Action.NONE;
    }

    /**
     * Applies a replay side-bar action, of a released icon of the bar ({@link ScrSideBarArea}) or of a hotkey, and ends minimap dragging when its
     * pane is hidden.
     *
     * @param action the side-bar action
     */
    void performSideBarAction(ReplaySideBar.@NotNull Action action) {
        switch (action) {
            case OPEN_DIPLOMACY -> this.playerDialogs.openVision();
            case OPEN_MENU -> {
                GameMenus menus = this.games.findMenus();

                if (menus != null) {
                    menus.openPage(GameMenu.Page.GAME);
                }
            }
            case TOGGLED -> {
                if (!this.games.requireConsoleView().getReplaySideBar().isShown(ReplaySideBar.Pane.MINIMAP)) {
                    this.capture.cancel(this.minimapDrag);
                }

                LOGGER.debug("UI SIDE BAR: panes changed");
            }
            case NONE -> {
            }
        }
    }
}
