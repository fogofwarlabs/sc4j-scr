package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleLayout;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameScreenCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonSetTable;
import org.fogofwarlabs.sc4j.scr.game.extension.VirtualKeys;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalDisplay;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalKeyStates;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.jetbrains.annotations.NotNull;

/**
 * Supplies the input state of the client to the interface of the running game and applies the writes of the game to the client: the position and the
 * mouse button WORD of the pointer ({@link MousePointer}), the chat mode ({@link ChatPrompt#getMode()}), the native key states, the glue palette and
 * the displayed button set. The state is supplied before each frame. The mouse buttons and the key states stay over a change of the game.
 */
final class LocalInput implements StatePart {
    private static final @NotNull Logger LOGGER = Logger.of(LocalInput.class);

    /**
     * The native key state of a held key.
     */
    private static final byte KEY_DOWN = 1;
    /**
     * The native key state of a released key.
     */
    private static final byte KEY_UP = 0;
    /**
     * The number of digit keys, {@code 0..9}.
     */
    private static final int DIGIT_KEY_COUNT = 10;
    /**
     * The virtual key of the digit {@code 9}, the last digit key after {@link VirtualKeys#DIGIT_0}.
     */
    private static final int LAST_DIGIT_VIRTUAL_KEY = VirtualKeys.DIGIT_0 + DIGIT_KEY_COUNT - 1;
    /**
     * The last virtual key of the asynchronous key range that starts at {@link VirtualKeys#DIGIT_0}.
     */
    private static final int LAST_ASYNC_VIRTUAL_KEY = 0x3B;

    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull ViewGeometry geometry;
    private final @NotNull WindowPointer pointer;
    private final @NotNull PendingInput pendingInput;
    private final @NotNull GlueState glueState;
    private final @NotNull ChatPrompt chatPrompt;

    /**
     * The mouse position supplied for the frame or written by the simulation, in game-surface pixels.
     */
    private int suppliedMouseX;
    private int suppliedMouseY;

    /**
     * The native key states of the virtual keys.
     */
    private final byte @NotNull [] keyStates;

    /**
     * Creates a {@link LocalInput} instance without held keys.
     *
     * @param client       the engine client, which holds the keys and the window
     * @param games        the client's loaded game, whose interface reads and writes the state
     * @param geometry     the geometry of the window
     * @param pointer      the client's pointer
     * @param pendingInput routes the pointer moves of the client
     * @param glueState    the menus, which hold the glue palette
     * @param chatPrompt   the typed line, which holds the chat mode
     */
    LocalInput(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull ViewGeometry geometry, @NotNull WindowPointer pointer,
               @NotNull PendingInput pendingInput, @NotNull GlueState glueState, @NotNull ChatPrompt chatPrompt) {
        this.client       = client;
        this.games        = games;
        this.geometry     = geometry;
        this.pointer      = pointer;
        this.pendingInput = pendingInput;
        this.glueState    = glueState;
        this.chatPrompt   = chatPrompt;

        this.suppliedMouseX = 0;
        this.suppliedMouseY = 0;

        this.keyStates = new byte[LocalKeyStates.SIZE];
    }


    /**
     * Records the native key state of a key press or release.
     *
     * @param event the key press or release
     */
    void recordKey(@NotNull InputEvent event) {
        int virtualKey = VirtualKeys.of(event.getKey());

        if (virtualKey >= 0 && virtualKey < LocalKeyStates.SIZE) {
            this.keyStates[virtualKey] = event.getType() == InputEvent.Type.KEY_PRESSED ? KEY_DOWN : KEY_UP;
        }
    }

    /**
     * Supplies the native key states to the interface of the loaded game, with the digit keys that the window holds down as the asynchronous states.
     */
    void supplyKeyStates() {
        LocalKeyStates keys = this.games.requireSession().getPresentation().getInterfaceLink().getLocalKeyStates();

        keys.setStates(this.keyStates.clone());

        for (int virtualKey = VirtualKeys.DIGIT_0; virtualKey <= LAST_ASYNC_VIRTUAL_KEY; virtualKey++) {
            keys.setAsyncPressed(virtualKey,
                                 virtualKey <= LAST_DIGIT_VIRTUAL_KEY && this.client.isKeyDown(Key.ofDigit(virtualKey - VirtualKeys.DIGIT_0)));
        }
    }

    /**
     * Supplies the pointer position in interface units, the units of the screen space of the plugins' draw lists, to the running game.
     */
    void supplyPointer() {
        if (!this.games.isLoaded()) {
            return;
        }

        LocalDisplay display = this.games.requireSession().getPresentation().getInterfaceLink().getLocalDisplay();
        GameViewport viewport = this.geometry.getViewport();

        display.setPointer(viewport.toInterfaceX(this.pointer.getX()), viewport.toInterfaceY(this.pointer.getY()));
    }

    /**
     * Supplies camera geometry, interface pointer coordinates and the displayed local-interface state to the running game.
     * <p>
     * A mouse position the simulation wrote is supplied as it was written until the next event of the pointer device
     * ({@link MousePointer#isWritten()}).
     */
    void supplyView() {
        ConsoleView console = this.games.findConsoleView();

        if (!this.games.isLoaded()) {
            return;
        }

        this.supplyPointer();

        ClientCamera camera = this.games.requireSession().getCamera();
        int viewX = camera.getGameScreenMapX();
        int viewY = camera.getGameScreenMapY();

        if (!this.pointer.getMouse().isWritten()) {
            boolean gameScreenKnown = (console != null && console.getLayout() != null) || !camera.isNativeZoom();

            this.suppliedMouseX = gameScreenKnown ? camera.screenToGameScreenX(this.pointer.getX()) : (int) Math.floor(this.pointer.getX());
            this.suppliedMouseY = gameScreenKnown ? camera.screenToGameScreenY(this.pointer.getY()) : (int) Math.floor(this.pointer.getY());
        }

        LocalView localView = this.games.requireSession().getPresentation().getInterfaceLink().getLocalView();
        GameViewport viewport = this.geometry.getViewport();
        int screenHeight = viewport.getViewTileHeight(camera.getZoom());
        int playViewRows = this.games.isPlayViewFullHeight() ? screenHeight : LocalView.calculatePlayViewRows(screenHeight);

        localView.setView(viewX, viewY, this.suppliedMouseX, this.suppliedMouseY);

        // The game screen size at the current zoom, which the single-player Center View scroll target also reads (presentTriggerEvent), and the
        // play view rows the Center View centers in, the whole height while the console covers none.
        localView.setScreenGeometry(viewport.getViewTileWidth(camera.getZoom()), screenHeight, playViewRows,
                                    Math.round(camera.getMaximumScreenX()), Math.round(camera.getMaximumScreenY()));

        this.supplyLocalInterface();
    }

    /**
     * Supplies the mouse button WORD, the chat mode, the glue palette and the displayed button set to the running game.
     */
    void supplyLocalInterface() {
        if (!this.games.isLoaded()) {
            return;
        }

        ConsoleModel model = this.games.findConsoleModel();
        LocalInterfaceState local = this.games.requireSession().getPresentation().getInterfaceLink().getLocalInterface();

        local.setMouseButtons(this.pointer.getMouse().getButtons());
        local.setChatMode(this.chatPrompt.getMode());
        local.setGluePalette(this.glueState.getGluePalette());
        local.setDisplayedButtonSet(model == null ? ButtonSetTable.NO_SET : model.getCommandCard().getDisplayedSet());
    }

    /**
     * Applies the EUD interface and view writes made between frames, such as by the input of the game's plugins, for the next render
     * ({@link #applyInterfaceWrite}, {@link #moveView}); the writes of a frame come as presentation effects of the frame.
     */
    void applyWrites() {
        if (!this.games.isLoaded()) {
            return;
        }

        LocalInterfaceState local = this.games.requireSession().getPresentation().getInterfaceLink().getLocalInterface();

        if (local.takeWritten()) {
            this.applyInterfaceWrite(local.getMouseButtons(), local.getChatMode(), local.getGluePalette(), local.getDisplayedButtonSet());
        }

        LocalView view = this.games.requireSession().getPresentation().getInterfaceLink().getLocalView();

        if (view.takeWritten()) {
            this.moveView(view.getScreenX(), view.getScreenY(), view.getMouseX(), view.getMouseY());
        }
    }

    /**
     * Applies a write of the simulation to the local interface values that the client supplies before every tick.
     * <p>
     * The written values replace the mouse button word, the chat mode, the glue palette and the displayed button set the client supplies.
     *
     * @param mouseButtons       the mouse button state
     * @param chatMode           the chat mode
     * @param gluePalette        the glue palette
     * @param displayedButtonSet the displayed button set
     */
    void applyInterfaceWrite(int mouseButtons, int chatMode, int gluePalette, int displayedButtonSet) {
        ConsoleModel model = this.games.findConsoleModel();

        this.pointer.getMouse().setButtons(mouseButtons);
        this.chatPrompt.setMode(chatMode);
        this.glueState.setGluePalette(gluePalette);

        if (model != null) {
            model.getCommandCard().setDisplayedSet(displayedButtonSet);
        }
    }

    /**
     * Moves the local view after a write of the simulation to it.
     * <p>
     * Moves the play view camera to the written screen position and stores a written mouse position that differs from the supplied one
     * ({@link #storeMouse}).
     *
     * @param screenX the horizontal screen position
     * @param screenY the vertical screen position
     * @param mouseX  the horizontal mouse position
     * @param mouseY  the vertical mouse position
     */
    void moveView(int screenX, int screenY, int mouseX, int mouseY) {
        LOGGER.debug(() -> "CAMERA EUD WRITE: screen " + screenX + "," + screenY + " at frame " +
                           this.games.requireSession().getView().getCurrentFrame());
        GameScreenCamera.ofPlayView(this.games.requireSession().getCamera(), this.geometry.getViewport()).moveTo(screenX, screenY);

        if (mouseX != this.suppliedMouseX || mouseY != this.suppliedMouseY) {
            this.storeMouse(mouseX, mouseY);
        }
    }

    /**
     * Stores a written mouse position as the client's pointer ({@link MousePointer#store}); the pointer of the window stays where it is.
     *
     * @param mouseX the written horizontal mouse position, in the pixels {@link #supplyView()} supplies
     * @param mouseY the written vertical mouse position
     */
    private void storeMouse(int mouseX, int mouseY) {
        ClientCamera camera = this.games.requireSession().getCamera();
        ConsoleView console = this.games.findConsoleView();
        ConsoleLayout layout = console == null ? null : console.getLayout();
        MousePointer mouse = this.pointer.getMouse();

        this.suppliedMouseX = mouseX;
        this.suppliedMouseY = mouseY;

        if (!camera.isNativeZoom()) {
            mouse.store(camera.worldToScreenX(camera.getGameScreenMapX() + mouseX), camera.worldToScreenY(camera.getGameScreenMapY() + mouseY));
        } else if (layout != null) {
            mouse.store(layout.toScreenX(mouseX), layout.toScreenY(mouseY));
        } else {
            mouse.store(mouseX, mouseY);
        }
    }

    /**
     * Moves the client's pointer to surface coordinates through the current layout, and the pointer of the focused visible window with it.
     *
     * @param surfaceX the surface column
     * @param surfaceY the surface row
     */
    void moveMouse(int surfaceX, int surfaceY) {
        ConsoleView console = this.games.findConsoleView();
        ConsoleLayout layout = console == null ? null : console.getLayout();
        float x = layout != null ? layout.toScreenX(surfaceX) : surfaceX;
        float y = layout != null ? layout.toScreenY(surfaceY) : surfaceY;

        LOGGER.debug(() -> "MOUSE MOVE: surface " + surfaceX + "," + surfaceY + " -> framebuffer " + x + "," + y);

        this.pendingInput.movePointer(x, y);

        if (this.pointer.canConfine(this.client.getDisplay().getWindow().isFocused())) {
            this.geometry.moveWindowPointer(x, y);
        }
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the written position of the pointer ({@link MousePointer#saveValues()}), the supplied mouse position and the chat mode. The chat mode
     * is restored if the typed line is open or closed as it was. The key states follow the keyboard and stay as they are.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        StatePart.SavedValues position = this.pointer.getMouse().saveValues();

        int savedMouseX = this.suppliedMouseX;
        int savedMouseY = this.suppliedMouseY;

        boolean savedOpen = this.chatPrompt.isOpen();
        int savedChatMode = this.chatPrompt.getMode();

        return () -> {
            position.restore();

            this.suppliedMouseX = savedMouseX;
            this.suppliedMouseY = savedMouseY;

            if (this.chatPrompt.isOpen() == savedOpen) {
                this.chatPrompt.setMode(savedChatMode);
            }
        };
    }
}
