package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraControl;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewJumps;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandDisplay;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.video.VideoClipDecoder;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundTable;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.InterfaceSettings;
import org.fogofwarlabs.sc4j.scr.client.cursor.ScrCursorResolver;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatSurface;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.PluginPictures;
import org.fogofwarlabs.sc4j.scr.client.ui.command.*;
import org.fogofwarlabs.sc4j.scr.client.ui.console.*;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.client.ui.input.LocalViewAlertPosition;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.ChatHistory;
import org.fogofwarlabs.sc4j.scr.client.ui.portrait.PortraitPlayer;
import org.fogofwarlabs.sc4j.scr.client.world.*;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandExecutor;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrCommandType;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Locale;
import java.util.function.IntPredicate;

/**
 * Represents the interface of a loaded game: its console view, and the console model and the world interface of the game's present state. The
 * view and the sound names live until the interface closes; {@link #follow} builds the model and the world interface again when a reset of the
 * session gives the game another state. The interface has no console view if the view cannot be opened.
 */
final class GameInterface implements StatePart, AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(GameInterface.class);

    /**
     * The slot count of the view jumps, which keep no camera slots: the slots are the saved screens of the game context ({@link #storeView}).
     */
    private static final int NO_CAMERA_SLOTS = 0;
    /**
     * The alignment of a centered camera position in pixels.
     */
    private static final int VIEW_SNAP = 8;
    private static final float CENTER_FRACTION = 0.5f;

    private static final int HD2_ASSET_SCALE = 2;
    private static final int HD_ASSET_SCALE = 4;

    /**
     * Runs the command of the command-card slot whose hotkey press was released.
     *
     * @param world the world interface that runs the command
     * @param press the hotkey press
     * @param slot  the released slot
     */
    private static void runReleasedSlot(@NotNull WorldInterface world, @NotNull HotkeyPress press, int slot) {
        CommandInput.Result result = world.getCommandInput().pressSlot(slot, press.isReleasedQueued(), true);

        LOGGER.debug("UI HOTKEY RELEASE: slot " + slot + " " + result);
    }

    private final @NotNull LoadedGame game;
    private final @NotNull ClientSession session;
    private final @NotNull SceneClient client;
    private final @NotNull ClientContext context;
    private final @NotNull ClientOptions options;

    private final @NotNull GameViewport viewport;
    private final @NotNull GamePointer pointer;
    private final @NotNull ReplayPlayback playback;
    private final @NotNull AssetWarnings warnings;

    private @Nullable ConsoleView consoleView;
    /**
     * The sound names of the session ({@code rez/sfx.json}), or {@code null} if they could not be loaded.
     */
    private @Nullable SoundTable soundTable;
    /**
     * The textures of the pictures of the game's plugins, or {@code null} before their first use.
     */
    private @Nullable PluginPictures pluginPictures;
    /**
     * The painter of the draw lists of the game's plugins, or {@code null} before its first use.
     */
    private @Nullable PluginDrawPainter pluginPainter;

    private @Nullable ConsoleModel consoleModel;
    private @Nullable WorldInterface worldInterface;
    private @Nullable ScrCursorResolver cursorResolver;
    /**
     * The camera that the keys and clicks of the interface jump, or {@code null} before {@link #follow}.
     */
    private @Nullable CameraControl jumpCamera;
    private @Nullable ViewJumps viewJumps;
    /**
     * The game menu of the game's state, or {@code null} before the first state.
     */
    private @Nullable GameMenus menus;

    /**
     * The message history, which every state of a live game starts anew.
     */
    private @NotNull ChatHistory chatHistory;
    /**
     * The shown texts of the game's chat lines, which listen to the chat of its message lines.
     */
    private @Nullable GameChatTexts chatTexts;

    /**
     * Creates a {@link GameInterface} instance without a console view and a console model.
     *
     * @param game     the loaded game
     * @param client   the engine client
     * @param context  the client resources
     * @param options  the options of the run
     * @param viewport the screen geometry of the game
     * @param pointer  the pointer over the game, whose place chooses the cursor
     * @param playback the playback that the commands of a replay control
     * @param warnings shows the parts of the interface that cannot be opened
     */
    GameInterface(@NotNull LoadedGame game, @NotNull SceneClient client, @NotNull ClientContext context, @NotNull ClientOptions options,
                  @NotNull GameViewport viewport, @NotNull GamePointer pointer, @NotNull ReplayPlayback playback, @NotNull AssetWarnings warnings) {
        this.game    = game;
        this.session = game.getSession();
        this.client  = client;
        this.context = context;
        this.options = options;

        this.viewport = viewport;
        this.pointer  = pointer;
        this.playback = playback;
        this.warnings = warnings;

        this.consoleView    = null;
        this.soundTable     = null;
        this.pluginPictures = null;
        this.pluginPainter  = null;

        this.consoleModel   = null;
        this.worldInterface = null;
        this.cursorResolver = null;
        this.jumpCamera     = null;
        this.viewJumps      = null;
        this.menus          = null;

        this.chatHistory = new ChatHistory();
        this.chatTexts   = null;
    }

    /**
     * @return the console view, or {@code null} without one
     */
    @Nullable ConsoleView findConsoleView() {
        return this.consoleView;
    }

    /**
     * @return the sound names of the session, or {@code null} if they could not be loaded
     */
    @Nullable SoundTable findSoundTable() {
        return this.soundTable;
    }

    /**
     * @return the textures of the pictures of the game's plugins, or {@code null} before their first use
     */
    @Nullable PluginPictures findPluginPictures() {
        return this.pluginPictures;
    }

    /**
     * @return the console model of the game's state, or {@code null} before {@link #follow}
     */
    @Nullable ConsoleModel findConsoleModel() {
        return this.consoleModel;
    }

    /**
     * @return the world interface of the game's state, or {@code null} before {@link #follow}
     */
    @Nullable WorldInterface findWorldInterface() {
        return this.worldInterface;
    }

    /**
     * @return the resolver of the cursor over the game, or {@code null} before {@link #follow}
     */
    @Nullable ScrCursorResolver findCursorResolver() {
        return this.cursorResolver;
    }

    /**
     * @return the stored views and the jumps to them, or {@code null} before {@link #follow}
     */
    @Nullable ViewJumps findViewJumps() {
        return this.viewJumps;
    }

    /**
     * @return the game menu of the game's state, or {@code null} before the first {@link #setMenus}
     */
    @Nullable GameMenus findMenus() {
        return this.menus;
    }

    /**
     * @return {@code true} if a popup of the game is open, a page of the game menu or an outcome box, {@code false} otherwise
     */
    boolean isPopupOpen() {
        return this.menus != null && this.menus.isOpen() || this.game.getOutcomes().isOpen();
    }

    /**
     * Sets the game menu of a state that {@link #follow} built, and closes the menu of the previous state.
     *
     * @param menus the game menu
     */
    void setMenus(@NotNull GameMenus menus) {
        if (this.menus != null) {
            this.menus.close();
        }

        this.menus = menus;
    }

    /**
     * @return the message history of the game
     */
    @NotNull ChatHistory getChatHistory() {
        return this.chatHistory;
    }

    /**
     * @return the shown texts of the game's chat lines, or {@code null} before {@link #follow}
     */
    @Nullable GameChatTexts findChatTexts() {
        return this.chatTexts;
    }

    /**
     * Opens the console view; its textures follow the palette of the map's tileset. If the view cannot be opened, a warning is shown. The view
     * draws its message area again after a change of the game that was not presented ({@link ClientSession#setResyncListener}). The interface
     * becomes a part of the saved states of a started game.
     *
     * @param tileset the tileset of the map
     */
    void open(int tileset) {
        GameSession running = this.session.getGameSession();

        if (running != null) {
            running.getSimulation().addStatePart(this);
        }

        this.session.setResyncListener(this::redrawMessages);

        try {
            // The client data (text tables, sound table, portrait and panel tables) loaded at the client start: a game start reads only its
            // map and tileset.
            TextTables text = this.context.getTextTables(this.session.getLocale());

            this.consoleView = new ConsoleView(this.context.getResources(),
                                               this.context.getInterfaceRenderer(),
                                               this.preparePluginPictures(),
                                               this.context.getGameFonts(),
                                               this.context.getCursor(),
                                               text.getStatText(),
                                               this.context.getTimers(),
                                               this.client::getTime,
                                               this.context.getSheetFrameRecords(),
                                               this.context::getTilesetAssets,
                                               this.context.getPlayerColorMode(),
                                               this.context.getInputMethod());
            this.consoleView.setGluText(text.getGluText());
            this.consoleView.setTextLocale(this.session.getLocale());
            this.consoleView.setHotkeyProfile(HotkeyProfile.selectForGame(this.options.getHotkeyProfile(), this.session.getGameFlags()),
                                              this.options.getHotkeys());
            this.consoleView.setSkin(this.options.getHdSkin());
            this.consoleView.setControlText(text.getControl());
            this.consoleView.setNetworkText(text.getNetwork());

            // The sound names of sfx.json, for the sounds played by name in games and replays alike.
            this.soundTable = this.context.getSoundTable();

            try {
                this.consoleView.setObserverProduction(this.context.getObserverProduction());
            } catch (IOException | RuntimeException exception) {
                this.warnings.show("Production panel unavailable: " + exception.getMessage());
            }

            try {
                this.consoleView.setPortraitPlayer(
                        new PortraitPlayer(this.context.getWork(), this.session.getResources(), this.context.getPortraitTables(),
                                           VideoClipDecoder.of(this.client.getPlatform().getVideoDecoder()))
                );
            } catch (IOException | RuntimeException | LinkageError exception) {
                this.warnings.show("Portraits unavailable: " + exception.getMessage());
            }

            this.consoleView.setHdVariant(this.options.getInterfaceSettings().isConsoleSplit()
                                          ? HdConsoleLayout.Variant.WIDE
                                          : HdConsoleLayout.Variant.CENTERED);
            this.consoleView.loadTileset(tileset);
        } catch (IOException | RuntimeException exception) {
            this.close();
            this.warnings.show("Console: " + exception.getMessage());
        }
    }

    /**
     * Builds the console model and the world interface if the session has another game state than theirs. The world interface of a live game
     * sends its commands to the session; the commands of a replay's interface are reported and not executed.
     *
     * @return {@code true} if they were built, {@code false} if they are those of the session's state
     */
    boolean follow() {
        ScrGameView state = this.session.getView();

        if (this.consoleModel != null && this.consoleModel.getView() == state) {
            return false;
        }

        // The camera jumps of keys and clicks leave the camera where it is while the game's plugins block them.
        CameraControl jumpCamera = new LockableCameraControl(GameScreenCamera.ofPlayView(this.session.getCamera(), this.viewport),
                                                             () -> state.isCameraInputBlocked(ScrCameraInput.HOTKEYS));

        InterfaceLink link = this.session.getPresentation().getInterfaceLink();
        ConsoleModel model = new ConsoleModel(state, this.session.getPresentation());
        ViewJumps jumps = new ViewJumps(jumpCamera, new LocalViewAlertPosition(link.getLocalView()), NO_CAMERA_SLOTS, VIEW_SNAP);

        this.consoleModel = model;
        this.jumpCamera   = jumpCamera;
        this.viewJumps    = jumps;

        if (!link.getLocalView().isAlertKnown()) {
            jumps.startAlert();
        }

        // The game's plugins read and set the zoom of the shown game's camera.
        link.setCameraZoom(new ClientCameraZoom(this.session.getCamera()));

        ScrTextPresenter textPresenter = this.context.getTextPresenter();
        Locale textTarget = GameLocaleUtils.toLocale(this.session.getLocale());
        boolean live = this.session.isLive();
        IntPredicate humanSenders = sender -> {
            if (PlayerTable.isObserverSlot(sender)) {
                return true;
            }

            Player player = sender >= 0 && sender < PlayerTable.PLAYER_SLOTS ? state.getPlayerTable().getPlayer(sender) : null;

            return player != null && player.getType() == PlayerTypes.HUMAN;
        };

        state.setTextPresenter(textPresenter, textTarget);

        if (live) {
            this.chatHistory = new ChatHistory();
        }

        // The chat of the other human players and the whispers they and players outside the game send show as the presenter chooses, in
        // the chat history and the message area alike.
        GameChatTexts chatTexts = new GameChatTexts(textPresenter, textTarget, live ? ScrChatSurface.GAME : ScrChatSurface.REPLAY,
                                                    humanSenders, live ? this.chatHistory : null);

        this.chatTexts = chatTexts;

        link.getMessageLines().setChatListener(chatTexts);

        if (this.consoleView != null) {
            this.consoleView.installMessageLines(model.getPresentation(), textPresenter, textTarget, chatTexts);
        }

        // The interface issues the command types of the running game; a game that has not started issues those of a dispatcher of its own.
        CommandRegistry<ScrCommandType<?>> runningTypes = this.session.getCommandTypes();
        CommandRegistry<ScrCommandType<?>> commandTypes = runningTypes != null ? runningTypes : new ReplayCommandExecutor().getCommandTypes();
        CommandSink sink = live ? this.createLiveSink() : this.createReplaySink();
        WorldInterface world = new WorldInterface(model, sink, commandTypes, live, this.session::getInterfaceTime);

        this.worldInterface = world;
        this.cursorResolver = new ScrCursorResolver(world, this.pointer);

        world.setViewJumps(jumps);
        link.setLocalSelection(world);

        if (live) {
            this.session.setLocalInterfaceMode(world);
            model.setOwnLocalSelection(this.session.getLocalPlayer());
            world.setAltKey(() -> this.client.isKeyDown(Key.LEFT_ALT) || this.client.isKeyDown(Key.RIGHT_ALT));
        } else {
            // The replay viewer's selection is the local array EUD reads see; hatching adds nothing (no commands).
            link.setSaveRequester(this.session.getSaves().createReplaySaveRequester());
            this.session.setLocalInterfaceMode(world);
            this.connectReplayControls(world);
        }

        return true;
    }

    /**
     * Creates the command sink of a live game: a command is added to the turn buffer of the session and executes at the next frame.
     *
     * @return the command sink
     */
    private @NotNull CommandSink createLiveSink() {
        return new EncodedCommandSink((player, typeId, payload) -> {
            if (!this.session.submitLocalCommand(player, typeId, payload)) {
                LOGGER.debug("UI COMMAND: 0x" + Integer.toHexString(typeId) + " is not recorded in live play");
            }
        });
    }

    /**
     * Creates the command sink of a replay: a command is logged and shown as a warning, and does not execute.
     *
     * @return the command sink
     */
    private @NotNull CommandSink createReplaySink() {
        return new EncodedCommandSink((player, typeId, payload) -> {
            StringBuilder bytes = new StringBuilder();

            for (byte value : payload) {
                bytes.append(String.format(Locale.ROOT, " %02X", Byte.toUnsignedInt(value)));
            }

            String message = String.format(Locale.ROOT, "UI command 0x%02X of player %d not executed during replay playback:%s",
                                           typeId, player, bytes);

            LOGGER.debug("UI COMMAND: " + message);
            this.warnings.show(message);
        });
    }

    /**
     * Connects the replay controls of the console with the session, and the replay commands of the session with the playback.
     *
     * @param world the world interface whose commands control the replay
     */
    private void connectReplayControls(@NotNull WorldInterface world) {
        world.getCommandInput().setReplayControls(new CommandInput.ReplayControls() {
            /**
             * Toggles replay playback.
             */
            @Override
            public void playOrPause() {
                GameInterface.this.session.playOrPauseReplay();
            }

            /**
             * Decreases replay speed.
             */
            @Override
            public void decreaseSpeed() {
                GameInterface.this.session.decreaseReplaySpeed();
            }

            /**
             * Increases replay speed.
             */
            @Override
            public void increaseSpeed() {
                GameInterface.this.session.increaseReplaySpeed();
            }
        });

        this.session.setReplayPlaybackControl(new ReplayCommandExecutor.PlaybackControl() {
            /**
             * @return {@code true} if the viewer's playback is paused, {@code false} otherwise
             */
            @Override
            public boolean isPlaybackPaused() {
                return !GameInterface.this.playback.isPlaying();
            }

            /**
             * Sets whether the viewer's playback is paused.
             *
             * @param paused whether playback pauses
             */
            @Override
            public void setPlaybackPaused(boolean paused) {
                GameInterface.this.playback.setPlaying(!paused && GameInterface.this.session.canStep());
            }

            /**
             * Seeks the viewer's playback to a frame: a frame before the current one restores the game from a snapshot first, or restarts a
             * replay whose game cannot snapshot.
             *
             * @param targetFrame the frame to reach, the replay's frame count at most
             */
            @Override
            public void seekReplay(int targetFrame) {
                GameInterface.this.playback.requestSeek(Integer.toUnsignedLong(targetFrame));
            }
        });
    }

    /**
     * Returns the textures of the pictures of the game's plugins, created at the first call.
     *
     * @return the textures, which close with the interface
     */
    @NotNull PluginPictures preparePluginPictures() {
        PluginPictures pictures = this.pluginPictures;

        if (pictures == null) {
            pictures            = new PluginPictures(this.context.getInterfaceRenderer(), this.context.getResources(), this.client.getUploads());
            this.pluginPictures = pictures;
        }

        return pictures;
    }

    /**
     * Returns the painter of the draw lists of the game's plugins, created at the first call.
     *
     * @return the painter, which draws with the interface renderer of the client
     */
    @NotNull PluginDrawPainter preparePluginPainter() {
        PluginDrawPainter painter = this.pluginPainter;

        if (painter == null) {
            painter            = new PluginDrawPainter(this.context.getInterfaceRenderer(), this.preparePluginPictures(),
                                                       this.context.getGameFonts());
            this.pluginPainter = painter;
        }

        return painter;
    }

    /**
     * Sets the HD scale of the console from the shown graphics and its aspect ratio from the graphics settings: HD graphics use the widescreen HD
     * console pieces, SD graphics the SD console at {@code 4:3}. Does nothing without a console view.
     *
     * @param quality the HD quality of the shown graphics, or {@code null} for SD graphics
     */
    void selectGraphics(HdRenderAssets.@Nullable Quality quality) {
        ConsoleView console = this.consoleView;

        if (console != null) {
            console.setHdScale(quality == null ? 0 : quality == HdRenderAssets.Quality.HD2 ? HD2_ASSET_SCALE : HD_ASSET_SCALE);
            console.setOriginalAspectRatio(this.options.getGraphicsSettings().isOriginalAspectRatio());
        }
    }

    /**
     * Draws the message area again from the line memory of the game's message lines after a change of the game that was not presented, a
     * restore or a seek ({@link ClientSession#setResyncListener}).
     */
    private void redrawMessages() {
        if (this.consoleView != null) {
            this.consoleView.redrawMessages();
        }
    }

    /**
     * Formats a recipient or observer label and installs it for the opened chat mode.
     *
     * @param mode the opened chat mode
     */
    void showChatLabel(int mode) {
        ConsoleView console = this.consoleView;

        if (console == null) {
            return;
        }

        try {
            String label = null;

            if (mode == ChatPrompt.MODE_RECIPIENT && this.session.isNetworkGame()) {
                label = this.session.getChat().formatLabel(console.getChatRecipientFormat());
            } else if (mode == ChatPrompt.MODE_OBSERVERS) {
                TextTables text = this.context.getTextTables(this.session.getLocale());

                label = text.getControl().get("textbox-6").replace("{name}", text.getGluText().get("lobbyScreen_observers"));
            }

            console.setChatLabel(mode, label);
        } catch (IOException exception) {
            this.warnings.show("Chat box: " + exception.getMessage());
        }
    }

    /**
     * Presses the command-card button of a pressed key: the button whose hotkey is the key, Escape or a letter; a key with Control or Alt
     * presses none, and Shift queues. The console is shown ({@link ClientGames#isConsoleShown}).
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return {@code true} if a command button accepted the key, {@code false} otherwise
     */
    boolean pressCommandHotkey(@NotNull Key key, int modifiers) {
        return key != Key.UNKNOWN && this.pressCommandHotkey(Hotkey.of(key, modifiers), KeyModifier.SHIFT.isIn(modifiers));
    }

    /**
     * Presses the command-card button of a hotkey, the first enabled slot that has it ({@link CommandCardButtons#findSlot}), while the command
     * buttons show.
     *
     * @param hotkey the pressed key or the typed character, with the held modifiers
     * @param queued whether the command is queued (Shift)
     * @return {@code true} if a command button accepted the hotkey, {@code false} otherwise
     */
    private boolean pressCommandHotkey(@NotNull Hotkey hotkey, boolean queued) {
        ConsoleView console = this.consoleView;
        ConsoleModel model = this.consoleModel;
        WorldInterface world = this.worldInterface;

        if (console == null || model == null || world == null) {
            return false;
        }

        ConsoleLayout layout = console.getLayout();

        if (layout != null && !console.isConsoleDialogShown(layout.getCommandButtons())) {
            return false;
        }

        int slot = world.getCommandButtons().findSlot(hotkey);

        if (slot == CommandCardButtons.NO_SLOT) {
            return false;
        }

        // The hotkey presses the button like a mouse press; the command runs at the release 20 ms later (HotkeyPress), or at once when the key is
        // pressed again while the button is still pressed.
        HotkeyPress press = console.getHotkeyPress();
        int released = press.press(model.getCommandCard()::getPressCancellations, slot, queued, this.session.getInterfaceTime());

        LOGGER.debug("UI HOTKEY: " + hotkey + " PRESSED " + slot);

        if (released >= 0) {
            runReleasedSlot(world, press, released);
        }

        return true;
    }

    /**
     * Presses the command-card button of a typed character that no key press matches: punctuation, a digit or a non-ASCII character, as the
     * hotkey of the character ({@link CommandCardButtons#findHotkey}); Shift queues. The console is shown ({@link ClientGames#isConsoleShown}).
     *
     * @param codePoint the typed character
     * @return {@code true} if a command button accepted the character, {@code false} otherwise
     */
    boolean pressCommandCharacter(int codePoint) {
        if (!Character.isBmpCodePoint(codePoint) || codePoint < ' ' ||
            codePoint >= 'A' && codePoint <= 'Z' || codePoint >= 'a' && codePoint <= 'z') {
            return false;
        }

        Hotkey hotkey = CommandCardButtons.findHotkey((char) codePoint);
        boolean shift = this.client.isKeyDown(Key.LEFT_SHIFT) || this.client.isKeyDown(Key.RIGHT_SHIFT);

        return hotkey != null && this.pressCommandHotkey(hotkey, shift);
    }

    /**
     * Polls the release of the pressed command hotkey and runs the command of a released slot.
     */
    void pollHotkeyPress() {
        ConsoleView console = this.consoleView;
        ConsoleModel model = this.consoleModel;
        WorldInterface world = this.worldInterface;

        if (console == null || model == null || world == null) {
            return;
        }

        HotkeyPress press = console.getHotkeyPress();
        int released = press.poll(model.getCommandCard()::getPressCancellations, this.session.getInterfaceTime());

        if (released >= 0) {
            runReleasedSlot(world, press, released);
        }
    }

    /**
     * Updates the console for the state after a pass's frames: the console model from the recorded selection, the buttons of the command display,
     * the console's options, the replay state, the observer inputs, the expired markers and the APM display.
     *
     * @param player         the player whose console is shown
     * @param replayControls whether the console shows the controls of the replay viewer
     * @param windowed       whether the window is not full screen
     * @param commands       the command display of the game screen, or {@code null} without one
     * @throws IllegalStateException if the console view or the state of the game ({@link #follow}) is missing
     */
    void update(int player, boolean replayControls, boolean windowed, @Nullable CommandDisplay commands) {
        ConsoleView console = this.consoleView;
        ConsoleModel model = this.consoleModel;
        WorldInterface world = this.worldInterface;

        if (console == null || model == null || world == null) {
            throw Exceptions.newIllegalStateException("No game console exists.");
        }

        // The options popup changes the Mini-Map Position and the portraits at once.
        InterfaceSettings settings = this.options.getInterfaceSettings();

        console.setHdVariant(settings.isConsoleSplit() ? HdConsoleLayout.Variant.WIDE : HdConsoleLayout.Variant.CENTERED);
        console.setPortraitMode(settings.getUnitPortraits());

        try {
            CommandCard.Perspective perspective = replayControls ? CommandCard.Perspective.NATIVE_REPLAY : CommandCard.Perspective.PLAYER;
            GameSpeed timing = this.session.getFrameTiming();
            ActionRates rates = this.game.getActionRates();

            model.update(player, perspective, !this.playback.isPlaying(), timing.getSpeedIndex(), timing.getFactor());
            world.getCommandButtons().update(console.getHotkeyProfile(), console::isCommandSlotShown, commands);

            // Hide tooltips while the game menu is open.
            console.setSideBarTooltipsHidden(this.isPopupOpen());

            if (replayControls) {
                rates.updateStatistics(console);
            }

            ReplayHeader header = this.session.getReplay().getHeader();

            console.setReplayState(Math.max(0, this.session.getLastCompletedFrame()), header.getFrames(), header.getSpeed(),
                                   timing.getSpeedIndex(), timing.getFactor(), !this.playback.isPlaying(), this.playback.getSeekTarget());
            world.expireMarkers(this.session.getView().getCurrentFrame(), WorldInterface.MARKER_LIFETIME);

            console.setWindowed(windowed);
            console.setMultiplayerButtons(this.session.hasMultiplayerMinimapButtons());
            console.setMultiplayerGame(this.session.isLive() && this.session.isNetworkGame());
            console.setShowTimer(settings.isGameTimer());

            rates.updateDisplay(console, this.soundTable, replayControls);
        } catch (RuntimeException exception) {
            this.warnings.show("Console: " + exception);
        }
    }

    /**
     * Saves the view position in a saved screen of the game context ({@link GameContext#setSavedScreen}), as a local action of the game
     * ({@link InterfaceLink#runLocalAction}).
     *
     * @param slot the slot from {@code 0} through {@code 2}
     */
    void storeView(int slot) {
        CameraControl camera = this.jumpCamera;

        if (camera == null) {
            return;
        }

        GameContext context = this.session.getView().getGameContext();
        int x = (int) camera.getX();
        int y = (int) camera.getY();

        this.session.getPresentation().getInterfaceLink().runLocalAction(() -> context.setSavedScreen(slot, x, y));
    }

    /**
     * Jumps to a saved screen of the game context.
     *
     * @param slot the slot from {@code 0} through {@code 2}
     */
    void recallView(int slot) {
        CameraControl camera = this.jumpCamera;

        if (camera == null) {
            return;
        }

        GameContext context = this.session.getView().getGameContext();

        camera.moveTo(context.getSavedScreenX(slot), context.getSavedScreenY(slot));
    }

    /**
     * Resets the camera zoom around the center of the game view, unless the game's plugins block the zoom
     * ({@link ScrGameView#isCameraInputBlocked}).
     */
    void resetZoom() {
        if (this.session.getView().isCameraInputBlocked(ScrCameraInput.ZOOM)) {
            return;
        }

        ClientCamera camera = this.session.getCamera();

        camera.zoomAt(1f / camera.getZoom(), (this.viewport.getGameLeft() + this.viewport.getGameRight()) * CENTER_FRACTION,
                      this.viewport.getWindowHeight() * CENTER_FRACTION);
    }

    /**
     * Toggles the player rows of the leaderboard.
     */
    void toggleLeaderboardPlayers() {
        if (this.consoleView != null) {
            this.consoleView.toggleLeaderboardPlayers();
        }
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the values of the console view and the world interface. The restore creates the command buttons of the console view again.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        ConsoleView console = this.consoleView;
        WorldInterface world = this.worldInterface;

        StatePart.SavedValues panels = console != null ? console.saveValues() : null;
        StatePart.SavedValues input = world != null ? world.saveValues() : null;

        return () -> {
            if (panels != null) {
                panels.restore();
            }

            if (input != null) {
                input.restore();
            }

            // A hotkey finds the restored buttons before the next update.
            if (console != null && world != null) {
                world.getCommandButtons().update(console.getHotkeyProfile(), console::isCommandSlotShown, null);
            }
        };
    }

    /**
     * Closes the console view and the textures of the plugins' pictures.
     */
    @Override
    public void close() {
        if (this.consoleView != null) {
            this.consoleView.close();
        }

        if (this.pluginPictures != null) {
            this.pluginPictures.close();
        }

        this.consoleView    = null;
        this.pluginPictures = null;
        this.pluginPainter  = null;
    }
}
