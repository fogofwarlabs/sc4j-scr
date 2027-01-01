package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.FailureTextUtils;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionStatus;
import org.fogofwarlabs.sc4j.base.permission.Permissions;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Loads the pending game ({@link GameRequests}): starts its session, builds its world renderer and installs both as the loaded game.
 * A failed load leaves no session and no renderer of its own open and shows its error.
 */
final class SessionLoader {
    private static final @NotNull Logger LOGGER = Logger.of(SessionLoader.class);

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull ClientStage stage;
    private final @NotNull GameRequests requests;

    private final @NotNull GameStarter starter;
    private final @NotNull GameInstaller installer;
    private final @NotNull OpeningView openingView;

    private final @NotNull WorldGraphics graphics;
    private final @NotNull PlacementPreviewLayer placementLayer;
    private final @NotNull LoadingService loading;

    private final @NotNull ReplayPlayback playback;
    private final @NotNull RunPacing runPacing;
    private final @NotNull PassClock passClock;

    private final @NotNull GlueState glueState;
    private final @NotNull AssetWarnings warnings;
    private final @NotNull DeveloperHud developerHud;

    /**
     * Creates a {@link SessionLoader} instance.
     *
     * @param client         the engine client, whose held time restarts the clocks
     * @param options        the options of the run, which start the playback or a seek
     * @param games          the client's loaded game
     * @param stage          the stage, which shows the loaded game or ends with the load error
     * @param requests       holds the pending game
     * @param starter        starts the session of the game
     * @param installer      makes the session the loaded game
     * @param openingView    places the camera of the loaded game
     * @param graphics       creates the world renderer of the game
     * @param placementLayer the map placements of a preview, which load their images again for the game
     * @param loading        the loading service, which loads the image set of the selected graphics
     * @param playback       the playback, which the load stops
     * @param runPacing      determines whether the playback of a replay starts
     * @param passClock      the time of the passes, which the load does not count in
     * @param glueState      the menus, which show the load error
     * @param warnings       the asset warnings of the previous game, which the load clears
     * @param developerHud   shows the load error
     */
    SessionLoader(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull ClientStage stage,
                  @NotNull GameRequests requests, @NotNull GameStarter starter, @NotNull GameInstaller installer, @NotNull OpeningView openingView,
                  @NotNull WorldGraphics graphics, @NotNull PlacementPreviewLayer placementLayer, @NotNull LoadingService loading,
                  @NotNull ReplayPlayback playback, @NotNull RunPacing runPacing, @NotNull PassClock passClock, @NotNull GlueState glueState,
                  @NotNull AssetWarnings warnings, @NotNull DeveloperHud developerHud) {
        this.client   = client;
        this.options  = options;
        this.games    = games;
        this.stage    = stage;
        this.requests = requests;

        this.starter     = starter;
        this.installer   = installer;
        this.openingView = openingView;

        this.graphics       = graphics;
        this.placementLayer = placementLayer;
        this.loading        = loading;

        this.playback  = playback;
        this.runPacing = runPacing;
        this.passClock = passClock;

        this.glueState    = glueState;
        this.warnings     = warnings;
        this.developerHud = developerHud;
    }


    /**
     * Asks the user for the files that the load of a pending game reads ({@link PendingGame#findFiles}) as far as they lie outside the folders of
     * the mod.
     *
     * @param game the pending game
     * @return the future of the answer, complete if there was nothing to ask
     */
    @NotNull CompletableFuture<@NotNull PermissionStatus> requestFiles(@NotNull PendingGame game) {
        List<LocalFile> files = game.findFiles(this.options.getInstallLayout().getFiles());
        Permissions permissions = this.client.getRun().getContext().getPermissions();

        return permissions.request(files.stream().map(file -> Permission.ofReadFile(file.getLocation())).toArray(Permission[]::new));
    }

    /**
     * Loads the pending game and starts the playback or the seek of the options. The load runs after the scene time of its pass was taken, so neither
     * that pass nor the next one takes time ({@link PassClock#markLoaded}). If the client time is held after the load, the clocks restart at the held
     * time in this pass. Does nothing if no game is pending.
     */
    void loadPending() {
        PendingGame game = this.requests.takePending();

        if (game == null) {
            return;
        }

        // Queues the image set load of a game started before the selected graphics loaded (--ums, --replay); it runs on the loading
        // screen after the map loads below, with the images the game data's mods add.
        this.graphics.ensureImageSet(this.loading);

        boolean loaded = this.load(game);

        this.passClock.markLoaded();

        if (this.options.getSeekFrame() >= 0 && this.games.isLoaded() && this.games.requireSession().isPlaybackRequested()) {
            this.playback.requestSeek(this.options.getSeekFrame());
        }

        if (this.options.isPlayRequested() && this.games.isLoaded() && this.games.requireSession().canStep()) {
            this.playback.setPlaying(true);
            this.runPacing.markPlaybackStarted();
        }

        if (loaded) {
            this.playback.setPlaying(this.playback.isPlaying() || this.runPacing.isPlayingOnLoad() && this.games.requireSession().canStep());

            this.stage.load(this.games.requireSession());

            if (this.client.isTimeHeld()) {
                this.passClock.restartHeld();
            }
        }
    }

    /**
     * Loads a game, which replaces the running one. A failed load closes what it created and shows its error; the running game stays loaded
     * if the load failed before the installation ({@link GameInstaller#install}).
     *
     * @param game the game
     * @return {@code true} if the game was loaded, {@code false} if the load failed
     */
    private boolean load(@NotNull PendingGame game) {
        ClientSession session = null;
        WorldRenderer renderer = null;

        this.playback.setPlaying(false);
        this.warnings.clear();
        this.developerHud.clearError();
        this.placementLayer.clearUnavailableUnitTypes();

        try {
            session = this.starter.start(game);

            this.openingView.checkPlacement(session);

            renderer = this.graphics.createRenderer(session);

            int frameCount = this.openingView.prepare(session, renderer);

            this.installer.install(session, renderer);
            this.openingView.show(session, frameCount);

            GameMap map = session.getView().getMap();

            LOGGER.info((session.isLive() ? "MAP LOADED: " : "REPLAY LOADED: ") + game + " | " + map.getWidth() + "x" + map.getHeight() +
                        " tiles | " + session.getPlacements().size() + " map placements");
            LOGGER.debug("INITIALIZATION INPUTS: " + session.getInitializationRequests().size() + " THG2/UNIT records; " + session.getStatus());

            return true;
        } catch (IOException | RuntimeException exception) {
            if (renderer != null && renderer != this.graphics.findRenderer()) {
                renderer.close();
            }

            if (session != null && session != this.games.findSession()) {
                session.close();
            }

            String message = "Load failed: " + FailureTextUtils.describe(exception);

            this.developerHud.showError(message);
            LOGGER.error(message);

            this.glueState.showReplayLoadError();

            this.stage.leave();
            this.stage.failLoad(exception);

            return false;
        }
    }
}
