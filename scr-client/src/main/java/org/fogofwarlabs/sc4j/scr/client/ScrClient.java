package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.session.TickWatch;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingArgumentsUtils;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.configuration.*;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.InputMethod;
import org.fogofwarlabs.sc4j.scr.client.ui.overlay.StatusOverlay;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrWorldPass;
import org.fogofwarlabs.sc4j.scr.client.world.StarBackground;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.render.hd.HdImageSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Runs the SC:R client on the engine client: creates its objects, opens and closes it with its scenes ({@link ScrClientScene}) and runs the steps of
 * a pass and a frame in their order.
 */
final class ScrClient {
    private static final @NotNull Logger LOGGER = Logger.of(ScrClient.class);

    /**
     * Milliseconds in one game-clock or host-clock second.
     */
    private static final int MILLISECONDS_PER_SECOND = 1000;

    /**
     * Writes the running live game's replay for a tick that does not return.
     */
    private final class StallListener implements TickWatch.Listener {
        /**
         * Creates a {@link StallListener} instance.
         */
        private StallListener() {
        }

        /**
         * Called once for a tick that has run for {@value TickWatch#STALL_MILLIS} ms.
         * <p>
         * Writes the replay ({@link LiveReplayWriter#saveStalled}).
         *
         * @param tick         the tick
         * @param milliseconds the time that the tick has run in milliseconds
         */
        @Override
        public void onTickStalled(int tick, long milliseconds) {
            ScrClient.this.replayWriter.saveStalled(ScrClient.this.games.findSession());
        }
    }

    /**
     * Creates the client of a run in the mod's files: relative launch paths resolve in the mod's storage folder, the client folders (maps,
     * replays, saves, characters) are the mod's ({@link InstallLayout}), and the client starts from the run's options and keeps the menus'
     * choices in them. The engine client shell runs the client ({@link ScrClientScene}). The log is the runtime's: the client opens no log file
     * of its own.
     *
     * @param client        the engine client of the run
     * @param run           the run of the client
     * @param layout        the client's folders in the mod's files
     * @param installation  the mod's opened installation, which the client reads and the mod closes
     * @param beaconLink    the run's Beacon.Link, or {@code null} if the run offers none
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param build         the run's build identity, which the desync dumps of network games name
     * @param launchOptions the values of the launch options ({@link ScrLaunchOptions#createSchema()}), those of the extensions included
     * @param request       the launch request, which gives the replay, the input script, the control port and the hidden window
     * @return the created {@link ScrClient} instance
     */
    static @NotNull ScrClient create(@NotNull SceneClient client, @NotNull ModRun run, @NotNull InstallLayout layout,
                                     @NotNull ScrInstallation installation, @Nullable BeaconLink beaconLink, @NotNull ScrTextPresenter textPresenter,
                                     @NotNull String build, @NotNull SettingValues launchOptions, @NotNull LaunchRequest request) {
        OptionStore store = new OptionStore(run.getOptions(), run.getContext().getSettings());
        ClientOptions options = ClientOptions.create(launchOptions, request, layout, store);
        List<String> arguments = SettingArgumentsUtils.toArguments(launchOptions.getSchema(), launchOptions.toSavedValues());

        Logging.setLevel(options.getLogLevel());
        LOGGER.info("CLIENT START: {0} replay {1}", String.join(" ", arguments), options.getReplayPath());

        return new ScrClient(client, options, installation, new BeaconLinkAccess(beaconLink, run.getIdentity()), textPresenter, build);
    }

    /**
     * The engine client the client runs on.
     */
    private final @NotNull SceneClient sceneClient;
    private final @NotNull HostWindow hostWindow;
    final @NotNull ClientOptions options;

    /**
     * The number of open scenes of the client ({@link ScrClientScene}): the client opens with the first ({@link #openScene}) and ends with the
     * last ({@link #closeScene}).
     */
    private int openScenes;

    /**
     * The typed line of the game: chat text or a command.
     */
    final @NotNull ChatPrompt chatPrompt;
    /**
     * The client's loading service: startup, graphics changes (F5, glue included) and game start run their tasks here.
     */
    private final @NotNull LoadingService loading;

    /**
     * The loaded game with its interface.
     */
    final @NotNull ClientGames games;
    final @NotNull AssetWarnings warnings;
    /**
     * The client resources for the whole run ({@link ClientContext}), opened on first use.
     */
    final @NotNull ClientContextSource contexts;

    final @NotNull WorldGraphics graphics;
    /**
     * The client's pointer in framebuffer pixels.
     */
    final @NotNull WindowPointer windowPointer;
    final @NotNull ViewGeometry geometry;
    private final @NotNull WindowCursor cursor;
    final @NotNull ReplayPlayback playback;
    final @NotNull UnitInspection inspection;

    /**
     * The games on the stage of the engine client.
     */
    final @NotNull ClientStage clientStage;

    /**
     * The pending game and the request of the played one.
     */
    final @NotNull GameRequests requests;
    /**
     * The writer of the live games' replays: at the end, from the thread of the tick watch, under a chosen name.
     */
    private final @NotNull LiveReplayWriter replayWriter;
    /**
     * The listener of the client's tick watch, which writes the running game's replay for a tick that does not return.
     */
    private final TickWatch.@NotNull Listener stallListener;
    /**
     * The time of the client's passes.
     */
    final @NotNull PassClock passClock;
    private final @NotNull RunPacing runPacing;

    /**
     * The out-of-game menus, shown while no session runs ({@code org.fogofwarlabs.sc4j.scr.client.glue}).
     */
    final @NotNull GlueState glueState;
    private final @NotNull StagedLatency stagedLatency;
    private final @NotNull WindowDisplay display;
    final @NotNull GameDialogs dialogs;

    final @NotNull ClientSound sound;
    private final @NotNull GameExit exit;

    final @NotNull DeveloperHud developerHud;
    /**
     * The target of the client's camera, replay, console and preview commands.
     */
    final @NotNull ClientCommandTarget commandTarget;
    final @NotNull GameScreenFactory screens;
    final @NotNull ClientCommands commands;

    private final @NotNull StarBackground starBackground;
    /**
     * The SC:R sections of the engine client's frame profile.
     */
    private final @NotNull ClientProfile clientProfile;

    /**
     * The input state that the interface of the running game reads and writes.
     */
    final @NotNull LocalInput localInput;
    final @NotNull InterfaceBuilder interfaceBuilder;
    final @NotNull GameClientState gameClientState;
    final @NotNull ClientInput input;

    private final @NotNull ConsolePainter consolePainter;
    /**
     * The picture of a frame, which the scenes draw.
     */
    final @NotNull ClientFrame frame;

    private final @NotNull SessionPlayback sessionPlayback;
    private final @NotNull SessionLoader loader;

    /**
     * Creates a {@link ScrClient} instance on an engine client. The client opens with its first scene ({@link #openScene}).
     *
     * @param sceneClient   the engine client the client runs on
     * @param options       the configured launch and live client settings
     * @param installation  the mod's opened installation, or {@code null} to open one from the game directory
     * @param beaconLink    the access to the run's Beacon.Link ({@link BeaconLinkAccess#NONE} if the run offers none)
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param build         the run's build identity, which the desync dumps of network games name
     */
    ScrClient(@NotNull SceneClient sceneClient, @NotNull ClientOptions options, @Nullable ScrInstallation installation,
              @NotNull BeaconLinkAccess beaconLink, @NotNull ScrTextPresenter textPresenter, @NotNull String build) {
        this.sceneClient = sceneClient;
        this.hostWindow  = sceneClient.getDisplay().getWindow();
        this.options     = options;

        this.openScenes = 0;

        InputMethod inputMethod = new InputMethod(this.hostWindow::getTextInputMethod, this::routeComposedInput);

        this.chatPrompt = new ChatPrompt(ScrClientExtensionUtils.allowsChatCaretKeys(), inputMethod);
        this.loading    = new LoadingService();

        this.games    = new ClientGames(options);
        this.warnings = new AssetWarnings();
        this.contexts = new ClientContextSource(sceneClient, options, this.games, this.loading, installation, beaconLink, textPresenter,
                                                inputMethod);

        this.graphics      = new WorldGraphics(sceneClient, options, this.games, this.warnings, this.loading, this.contexts);
        this.windowPointer = new WindowPointer(options, sceneClient::isInputScripted, sceneClient::canClipPointer);
        this.geometry      = new ViewGeometry(sceneClient, options, this.games, this.graphics.getSkin(), this.windowPointer);
        this.cursor        = new WindowCursor(sceneClient, options, this.games, this.contexts, this.warnings, this.geometry, this.windowPointer);
        this.playback      = new ReplayPlayback(options.getSpeedIndex());
        this.inspection    = new UnitInspection();

        this.clientStage = new ClientStage(sceneClient);

        this.requests      = new GameRequests(sceneClient, options);
        this.replayWriter  = new LiveReplayWriter(options);
        this.stallListener = new StallListener();
        this.passClock     = new PassClock(sceneClient, this.games);
        this.runPacing     = new RunPacing(options, sceneClient);

        this.glueState     = new GlueState(options, this.games, this.contexts, this.warnings, this.graphics);
        this.stagedLatency = new StagedLatency(this.games, this.glueState);
        this.display       = new WindowDisplay(sceneClient, options, this.games, this.glueState);

        this.glueState.setScreenSwitch(new GlueScenes(this, this.glueState, sceneClient.getScenes()));
        this.glueState.setOptionAvailability(this::isOptionAvailable);
        // The Network tab's latency radio: the running game's latency (a staged choice shows at once), sent at the close.
        this.glueState.setLatencyAccess(this.stagedLatency::getShown, this.stagedLatency::stage);

        this.dialogs = new GameDialogs(sceneClient, this.games, this.glueState);

        PlayerDialogs playerDialogs = new PlayerDialogs(this.games);
        InterfaceCapture capture = new InterfaceCapture(this.contexts);
        GameDialogLayers dialogLayers = new GameDialogLayers(sceneClient, this.games, this.contexts, this.warnings, this.chatPrompt, this.glueState,
                                                             capture);
        TriggerSounds triggerSounds = new TriggerSounds(options, this.games);

        this.sound = new ClientSound(sceneClient, options, this.games, this.contexts, triggerSounds);
        this.exit  = new GameExit(sceneClient, this.games, this.clientStage, this.contexts, this.requests, this.replayWriter, this.glueState,
                                  this.playback, triggerSounds, this.cursor, dialogLayers);

        ScoreScreens scoreScreens = new ScoreScreens(options, this.games, triggerSounds, this.replayWriter, this.requests, this.exit);
        GameViewport viewport = this.geometry.getViewport();
        StatusOverlay statusOverlay = new StatusOverlay();

        this.developerHud = new DeveloperHud(options, this.games, this.playback, this.inspection, this.warnings, this.contexts,
                                             this.graphics.getSkin(), viewport, this.windowPointer, statusOverlay);

        ReplaySeek seek = new ReplaySeek(this.games, this.geometry, this.graphics, this.playback, this.inspection, this.developerHud);
        MouseCamera mouseCamera = new MouseCamera(this.games, this.geometry, this.windowPointer, capture);

        this.commandTarget = new ClientCommandTarget(this.games, viewport, this.playback, this.inspection, mouseCamera, this.requests, seek);
        this.screens       = new GameScreenFactory(sceneClient, options, this.games, this.contexts, this.geometry, this.windowPointer, this.cursor,
                                                   this.dialogs, this.chatPrompt, capture, this.commandTarget);
        this.commands      = new ClientCommands(sceneClient, options, this.games, this.warnings, this.glueState, this.developerHud,
                                                this.commandTarget);

        this.starBackground = new StarBackground(viewport, this.screens.getCameraDriver().getStarScroll());

        PluginOverlay pluginOverlay = new PluginOverlay(this.games, this.contexts, this.graphics, this.geometry, textPresenter);
        SessionWorldContext worldContext = new SessionWorldContext(options, this.games, this.contexts, this.warnings, this.graphics, pluginOverlay,
                                                                   this.screens.getCameraDriver(), this.starBackground);
        PlacementPreviewLayer placementLayer = new PlacementPreviewLayer(this.games::findSession, this.inspection, worldContext);
        ScrWorldPass worldPass = new ScrWorldPass(worldContext, List.of(placementLayer));

        placementLayer.setPass(worldPass);

        this.clientProfile = new ClientProfile(sceneClient.getProfile(), sceneClient.getUpdateSection(), sceneClient.getDrawSection(), worldPass,
                                               this.graphics.getSkin()::getHdScene);

        GamePointer gamePointer = new GamePointer(sceneClient, this.games, this.windowPointer, viewport, this.screens.getCameraDriver());
        PendingInput pendingInput = new PendingInput(sceneClient, this.windowPointer);

        this.localInput = new LocalInput(sceneClient, this.games, this.geometry, this.windowPointer, pendingInput, this.glueState, this.chatPrompt);

        GameAcceleratorHandler accelerators = new GameAcceleratorHandler(sceneClient, this.games, this.chatPrompt, this.glueState, this.dialogs,
                                                                         this.display);
        ChatInput chatInput = new ChatInput(sceneClient, this.games, this.chatPrompt, this.localInput, this.commands, this.sound, this.exit);

        this.interfaceBuilder = new InterfaceBuilder(sceneClient, options, this.games, this.contexts, this.warnings, viewport, gamePointer,
                                                     this.playback, this.display, textPresenter, this.glueState, this.dialogs, triggerSounds,
                                                     this.exit);
        this.gameClientState  = new GameClientState(sceneClient, this.games, this.warnings, this.geometry, this.windowPointer, gamePointer,
                                                    this.screens.getCameraDriver(), mouseCamera, capture, this.chatPrompt, chatInput,
                                                    this.localInput, accelerators, this.dialogs, dialogLayers, playerDialogs,
                                                    this.playback, this.inspection, this.developerHud, this.interfaceBuilder);
        this.input            = new ClientInput(sceneClient, this.games, this.contexts, this.display, this.geometry, this.windowPointer,
                                                this.glueState, this.gameClientState, accelerators, this.chatPrompt, this.localInput, pendingInput,
                                                capture, this.requests);

        this.contexts.setDialogInput(this.input);

        this.consolePainter = new ConsolePainter(sceneClient, this.games, this.contexts, this.warnings, this.graphics, this.geometry, pluginOverlay,
                                                 this.developerHud, this.screens, this.chatPrompt, this.input, capture, this.cursor);
        this.frame          = new ClientFrame(sceneClient, options, this.loading, this.games, this.contexts, this.warnings, this.graphics,
                                              this.geometry, worldPass, this.consolePainter, this.glueState, this.developerHud, statusOverlay,
                                              this.clientProfile);

        EndNotice endNotice = new EndNotice(this.games, this.contexts, this.glueState);

        this.sessionPlayback = new SessionPlayback(options, this.games, this.clientStage, this.playback, seek, this.input, this.localInput,
                                                   this.glueState, this.dialogs, this.requests, this.exit, endNotice, this.replayWriter);

        LoadedGameFactory gameFactory = new LoadedGameFactory(sceneClient, options, this.games, this.contexts, this.warnings, this.clientStage,
                                                              viewport, this.screens.getCameraDriver(), triggerSounds, this.localInput,
                                                              endNotice, scoreScreens);
        GameInstaller installer = new GameInstaller(this.games, this.clientStage, gameFactory, this.graphics, this.contexts, this.replayWriter,
                                                    this.playback, triggerSounds, this.sound, this.gameClientState, this.exit,
                                                    this.interfaceBuilder);
        GameStarter starter = new GameStarter(sceneClient, options, this.games, this.contexts, this.geometry, this.runPacing, this.replayWriter,
                                              scoreScreens, build);
        OpeningView openingView = new OpeningView(options, this.geometry, this.inspection, this.playback);

        this.loader = new SessionLoader(sceneClient, options, this.games, this.clientStage, this.requests, starter, installer, openingView,
                                        this.graphics, placementLayer, this.loading, this.playback, this.runPacing, this.passClock, this.glueState,
                                        this.warnings, this.developerHud);
    }

    /**
     * @return the engine client the client runs on
     */
    @NotNull SceneClient getSceneClient() {
        return this.sceneClient;
    }

    /**
     * @return the client's loading service, which runs the loading of the start, the graphics changes and the terrain of a started game
     */
    @NotNull LoadingService getLoading() {
        return this.loading;
    }

    private boolean isOptionAvailable(@NotNull SettingKey<?> key) {
        if (key.equals(ScrOptions.GAME_SPEED)) {
            return !this.games.isLoaded() || this.games.requireSession().isLive() && !this.games.requireSession().isNetworkGame();
        }

        if (key.equals(ScrOptions.MOUSE_CONFINE)) {
            return !this.display.isFullScreen();
        }

        if (key.equals(ScrOptions.CINEMATIC_SUBTITLES) || key.equals(ScrOptions.ORIGINAL_UNIT_VOICES) || key.equals(ScrOptions.ORIGINAL_CAMPAIGN)) {
            return !this.games.isLoaded();
        }

        // Disable Hardware Cursor while Mouse Scaling is enabled.
        if (key.equals(ScrOptions.HARDWARE_CURSOR)) {
            return !this.options.getInterfaceSettings().isMouseScaling();
        }

        return true;
    }


    /**
     * Opens a scene of the client ({@link ScrClientScene}); the first scene opens the client on the engine client ({@link #open}).
     *
     * @throws IOException if the world renderer cannot be created
     */
    void openScene() throws IOException {
        if (this.openScenes == 0) {
            this.open();
        }

        this.openScenes++;
    }

    /**
     * @return {@code true} if one scene of the client is open, whose close ends the client, {@code false} otherwise
     */
    boolean isLastScene() {
        return this.openScenes == 1;
    }

    /**
     * Closes a scene of the client; the last scene ends the client ({@link #close}).
     */
    void closeScene() {
        this.openScenes--;

        if (this.openScenes == 0) {
            this.close();
        }
    }

    /**
     * Opens the client on the engine client: applies the display options to its window, selects the starting graphics and creates the world
     * renderer ({@link WorldGraphics#open}), registers the frame profile command ({@link ClientCommands#open}) and adds the client-wide input
     * handlers ({@link ClientInput#open}) and the listener of the ticks that do not return ({@link StallListener}); compositions and dropped files
     * arrive as input events. The client's scenes run the passes and render the frames ({@link ScrClientScene}); the engine client shell presents
     * them.
     *
     * @throws IOException if the world renderer cannot be created
     */
    private void open() throws IOException {
        // Set the archive locale before opening maps. The configured language takes effect on the next startup; languages other than enUS, deDE,
        // esES, frFR and itIT use enUS for map archives.
        MpqArchive.setLocale(MpqArchive.toStormLocale(this.contexts.getTextLocale()));

        SceneClient client = this.sceneClient;

        this.display.open();
        this.graphics.open();

        this.commands.open();

        this.geometry.update();
        this.geometry.placeOpeningPointer();

        // A double press needs the second press on the same pixel, as in the native client.
        client.getDoublePresses().setDistanceLimit(0);

        this.input.open();

        client.getTickWatch().addListener(this.stallListener);

        GraphicsDevice device = this.hostWindow.getGraphicsDevice();
        long videoMemory = device.getCapabilities().getVideoMemory();

        LOGGER.debug("GRAPHICS: " + device.getCapabilities().getDescription() + ", video memory " +
                     (videoMemory >> HdImageSet.MEBIBYTE_SHIFT) + " MiB");

        this.passClock.finish(client.getTime());
    }

    /**
     * Begins the pass of one client frame, which the current scene then runs ({@link ScrClientScene#update}): stamps the clocks, takes the
     * interface ticks the pass runs and applies the window, display, pacing and graphics options. A pass that follows a game load or a loading step
     * takes no time: it restarts the pass clock at its own scene time and restamps the interface clock of a loaded game.
     *
     * @param time the scene time in milliseconds
     */
    void beginPass(long time) {
        this.clientProfile.follow(this.games.findSession());

        this.passClock.begin(time);

        this.display.update();
        this.sessionPlayback.applyGameSpeedOption();

        this.geometry.update();
        // The screen geometry of this pass, before input reads it (edge scroll, minimap, camera jumps).
        this.geometry.updateViewport();

        this.display.applyGamma();
        this.graphics.applySettings();
    }

    /**
     * Runs the client's steps of a pass without loading: the session pass of a running game ({@link #updateInput}: its camera, screen parts
     * and playback), the sound and the pointer speed, for the scene time since the previous pass ({@link PassClock#measure}).
     * A pass whose frame is not drawn (a live game under its draw throttle before the next client frame, a graphics load the pass started) skips
     * the frame ({@link SceneClient#skipFrame}): the engine client neither draws nor presents it and runs the next frame at once.
     *
     * @param time the scene time in milliseconds
     * @return {@code true} if the engine client draws the frame of the pass, {@code false} if the pass skipped it or the window has no framebuffer
     */
    boolean updateClient(long time) {
        this.updateInput(this.passClock.measure(time));
        this.sound.update();
        this.cursor.updateSpeed();

        this.passClock.finish(time);

        if (!this.geometry.hasFramebuffer()) {
            return false;
        }

        if (this.loading.isLoading()) {
            // A graphics change during this pass's input (F5, the options, /graphics) started a load: the next pass draws its first loading
            // frame instead of building the HD scene on a set still loading.
            this.sceneClient.skipFrame();

            return false;
        }

        if (!this.display.takePresentDue()) {
            this.sceneClient.skipFrame();

            return false;
        }

        return true;
    }

    /**
     * Renders the frame of a scene into the window's target, completed with the status overlay and the cursor ({@link ClientFrame#complete}); the
     * engine client presents it afterwards.
     *
     * @param shown the scene whose frame shows ({@link ScrClientScene#drawFrame})
     * @return {@code true} for the frame that ends the run: the playback that {@code --play} started stopped, {@code false} otherwise
     */
    boolean renderFrame(@NotNull ScrClientScene shown) {
        shown.drawFrame();
        this.frame.complete();

        return this.runPacing.isEndingWithPlayback() && !this.playback.isPlaying() && this.playback.getSeekTarget() < 0;
    }

    /**
     * Finishes a run whose frame loop ended normally: saves the live game's replay and reports the automatic playback's end.
     */
    void finishRun() {
        ClientSession finished = this.games.findSession();

        this.replayWriter.saveAtEnd(finished);

        if (this.runPacing.isPlaybackStarted() && finished != null) {
            if (finished.isFinished() || finished.getFailureBoundary() != null) {
                LOGGER.info("PLAYBACK END: completed frame " + finished.getLastCompletedFrame() + ", status " + finished.getStatus());
            } else {
                LOGGER.info("PLAYBACK STOPPED: completed frame " + finished.getLastCompletedFrame() + " of " +
                            finished.getReplay().getHeader().getFrames());
            }

            LOGGER.debug("JAVA RNG DIAGNOSTIC: state " + Integer.toUnsignedString(finished.getView().getRandomState()) +
                         ", calls " + finished.getView().getRandomCallCount() +
                         "; original runtime state not collected.");
        }
    }

    /**
     * Ends a run, also after a failure: restores the pointer speed, saves the live game's replay, leaves the running game and closes its session,
     * then closes the menus with their network and releases the client resources; the window and its pointer belong to the engine client.
     */
    private void close() {
        this.cursor.restoreSpeed();

        // An exception out of the frame loop ends the running game too: write its replay before the session closes.
        try {
            this.replayWriter.saveAtEnd(this.games.findSession());
        } catch (RuntimeException exception) {
            LOGGER.warning("LIVE REPLAY SAVE FAILED: " + exception);
        }

        // A failing step is logged and the later steps still run. The session of a network game leaves over the network of the menus, which
        // therefore closes after it; the GL objects are released before the windows and the host.
        IgnoreException.execute(
                this::removeClientListeners,
                this::endProfile,
                this.loading::cancel,
                this.exit::closeInterface,
                this.clientStage::leave,
                this.clientStage::close,
                this::closeSession,
                this.glueState::close,
                this.graphics::closeImageSet,
                this.graphics::closeScenes,
                this.starBackground::close,
                this.contexts::close,
                this.graphics::close
        );
    }

    /**
     * Removes the client-wide input handlers and the listener of the tick watch from the engine client.
     */
    private void removeClientListeners() {
        this.input.close();

        this.sceneClient.getTickWatch().removeListener(this.stallListener);
    }

    private void closeSession() {
        ClientSession running = this.games.findSession();

        if (running != null) {
            running.close();
        }
    }

    /**
     * Ends the profile session of the running game.
     */
    private void endProfile() {
        // The report of the session describes the sources that the client's profile then removes.
        this.clientStage.endProfile();
        this.clientProfile.follow(null);
    }

    /**
     * Routes a key or a typed character of a composition update to the input of the client ({@link ClientInput#routeComposedInput}).
     *
     * @param event the key event or typed character
     */
    private void routeComposedInput(@NotNull InputEvent event) {
        this.input.routeComposedInput(event);
    }

    /**
     * Updates the glue a client frame of a scene shows at the scene time. While no session runs and no game loads, the glue's screens show, opened on
     * first use, at the screen the last game resumes at ({@link GlueState#leaveGame}), which makes their scene current; a game or exit that the glue
     * requests is passed on. Once a session exists the one glue stays open with its empty screen over the game ({@link #updateGlueOverGame}).
     *
     * @param time         the scene time in milliseconds
     * @param loadingShown whether the frame is a loading frame of the loading scene ({@link LoadingScene})
     */
    void updateGlue(long time, boolean loadingShown) {
        if (this.games.isLoaded()) {
            this.updateGlueOverGame(time, loadingShown);

            return;
        }

        // While a game loads the glue stays open; a failed start returns to it.
        if (this.requests.isPending()) {
            return;
        }

        this.glueState.openOnFirstUse();

        if (!this.glueState.isOpen()) {
            return;
        }

        this.glueState.leaveGame();

        boolean inside = this.cursor.showGlueCursor();
        GlueGameRequest request = this.glueState.update(time, this.windowPointer.getX(), this.windowPointer.getY(), inside, this.loading.isLoading());

        if (this.glueState.isExitRequested()) {
            this.hostWindow.requestClose();
        }

        if (request != null) {
            this.requests.request(request);
        }
    }

    /**
     * Updates the glue over a running game: a loading frame opens it there, the glue enters the game, which makes the game scene current
     * ({@link GlueScenes#showGame}), and the glue updates while it shows its popup (the options popup of the game menu, a modal dialog) or the
     * loading panel over the game.
     *
     * @param time         the scene time in milliseconds
     * @param loadingShown whether the frame is a loading frame, which shows the loading panel
     */
    private void updateGlueOverGame(long time, boolean loadingShown) {
        if (loadingShown) {
            this.glueState.openOverGame();
        } else {
            this.glueState.enterGame();
        }

        if (!this.glueState.isOverGame() || !loadingShown && !this.glueState.isPopupOpen()) {
            return;
        }

        boolean inside = this.windowPointer.isWithin(this.geometry.getFramebufferWidth(), this.geometry.getFramebufferHeight());

        this.glueState.update(time, this.windowPointer.getX(), this.windowPointer.getY(), inside, loadingShown);
    }

    /**
     * Updates the running game's camera, the screen's parts, the playback and the console for the elapsed time of the pass.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     */
    private void updateInput(long elapsedMilliseconds) {
        if (!this.games.isLoaded()) {
            return;
        }

        double elapsedSeconds = elapsedMilliseconds / (double) MILLISECONDS_PER_SECOND;
        ClientCamera camera = this.games.requireSession().getCamera();
        GameScreen screen = GameScene.findScreen(this.sceneClient);
        int interfaceTicks = this.passClock.getInterfaceTicks();

        // The client's animated zoom (wheel zoom, /zoom) advances on the scene time before the scroll reads the camera.
        camera.advanceZoom(elapsedSeconds);

        float startX = camera.getX();
        float startY = camera.getY();

        // The screen's parts move the camera by the native scroll and the Center View scroll once per interface tick, at the screen's pointer,
        // and cycle the display palette. Without a game screen the camera does not scroll.
        if (screen != null) {
            screen.updateParts(elapsedMilliseconds, interfaceTicks);
        }

        if (interfaceTicks > 0) {
            LOGGER.debug(() -> "CAMERA SCROLL: " + startX + "," + startY + " -> " + camera.getX() + "," + camera.getY() +
                               " ticks " + interfaceTicks +
                               " edge " + this.screens.getCameraDriver().getScrollEdgeX() + "," +
                               this.screens.getCameraDriver().getScrollEdgeY() +
                               " pointer " + this.windowPointer.getMouse().getDeviceX() + "," +
                               this.windowPointer.getMouse().getDeviceY() +
                               " inWindow " + this.screens.isPointerInWindow() +
                               " view " + this.geometry.getViewWidth() + "x" + this.geometry.getViewHeight());
        }

        this.sessionPlayback.advance(elapsedMilliseconds);

        this.clientStage.checkEnd();

        this.stagedLatency.send();

        // The interface loop pumps the client's timer list once per pass; in game this is the console's step, which then updates the console for
        // the state after the pass's frames. A timer that ends the game (the defeat box's close shows the score screen) leaves no console.
        if (this.games.isConsoleShown()) {
            this.games.requireConsoleView().pumpTimers();
        }

        if (this.games.isConsoleShown()) {
            this.interfaceBuilder.updateConsole();

            if (this.runPacing.isPreparingInterface()) {
                this.consolePainter.prepareInterface();
            }
        }
    }

    /**
     * Queues what the client's scenes have to load: a pending game ({@link GameLoadTask}). Without one, and while the window's framebuffer has a
     * size, makes sure the image set of the selected graphics loads (at startup and after a graphics change) and creates the HD scene of a new game
     * (its map terrain loads with it). While a task runs, the loading scene shows the loading frame ({@link LoadingScene}) instead of the glue or the
     * game, whose input and simulation wait.
     *
     * @param loading the loading service of the loading scene
     */
    void prepareLoading(@NotNull LoadingService loading) {
        PendingGame game = this.requests.findPending();

        if (game != null) {
            loading.enqueue(new GameLoadTask(this.loader, game));

            return;
        }

        if (this.geometry.hasFramebuffer()) {
            this.graphics.prepareLoading(loading);
        }
    }
}
