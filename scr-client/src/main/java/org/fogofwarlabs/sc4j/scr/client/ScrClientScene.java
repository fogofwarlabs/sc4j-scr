package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameRenderer;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.client.control.ControlledGames;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrExtensionRunUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Runs the SC:R client as scenes of the engine client shell: the shell owns the window, polls its events, runs the frames and presents them;
 * the current scene runs the pass of its frame ({@link #update}), picks the client state that takes the window's input
 * ({@link #getInputState}) and renders its frame with the client's own passes straight into the window's target ({@link #findFrameRenderer}).
 * <p>
 * Each glue screen is a scene of its own ({@link GlueScene}); the game, or the client while no glue screen shows, is the game scene
 * ({@link GameScene}). A scene queues what it loads as it is prepared ({@link #prepare}): a loading scene covers it while the pending game loads
 * ({@link GameLoadingScene}) and while the client's loading runs ({@link LoadingScene}). A scene that makes another scene current within its pass
 * runs the rest of the pass in it ({@link #handOver}). The scenes share one SC:R client, which opens with the first scene and ends with the
 * last ({@link ScrClient#openScene}, {@link ScrClient#closeScene}).
 */
public abstract class ScrClientScene implements ClientScene {
    private static final @NotNull Logger LOGGER = Logger.of(ScrClientScene.class);

    /**
     * Creates the first scene of an SC:R run on the engine client, the game scene: the client in the mod's files ({@link ModContext#getFiles}),
     * with the launch options, the replay and the input script of the launch request. The installation and the locale the mod chose stand in
     * for the launch options {@code --data} and {@code --locale}. If the client has a control, its script console gets the SC:R functions
     * ({@link ControlledGames}) and the client extensions register theirs ({@link ScrClientExtensionUtils#registerControlFunctions}).
     *
     * @param client        the engine client
     * @param installation  the opened StarCraft: Remastered installation of the mod's settings, which the client reads and the mod closes
     * @param locale        the installed locale the mod chose
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param build         the run's build identity, which the desync dumps of network games name
     * @return the created {@link ScrClientScene} instance
     * @throws ModException if the launch request names a Beacon.Link room to join or the launch options cannot be resolved
     */
    public static @NotNull ScrClientScene create(@NotNull SceneClient client, @NotNull ScrInstallation installation, @NotNull String locale,
                                                 @NotNull ScrTextPresenter textPresenter, @NotNull String build) throws ModException {
        LaunchRequest request = client.getLaunchRequest();
        JoinTarget join = request.findJoin();

        if (join != null && join.findAddress() == null) {
            throw ModException.create("The SC:R mod joins only LAN games from the command line, not {0}; join a Beacon.Link game from the " +
                                      "Multiplayer menu.", join);
        }

        Map<String, Object> savedValues = new LinkedHashMap<>();
        SettingValues launchOptions;

        savedValues.put(ScrLaunchOptions.DATA.getName(), installation.getDirectory().toString());
        savedValues.put(ScrLaunchOptions.LOCALE.getName(), locale);
        savedValues.putAll(request.getOptions().toSavedValues());

        try {
            launchOptions = SettingValues.resolve(ScrLaunchOptions.createSchema(), savedValues);
        } catch (SettingValuesException exception) {
            throw ModException.create(exception, "The SC:R client cannot start with the launch options {0}: {1}",
                                      savedValues, exception.getMessage());
        }

        ModContext context = client.getRun().getContext();

        ClientOptions.settlePermissions(launchOptions, request, context);
        ScrExtensionRunUtils.startClient(client.getRun(), launchOptions);

        BeaconLink beaconLink = client.getRun().getServices().findBeaconLink();
        InstallLayout layout = InstallLayout.of(context.getFiles());
        ClientControl control = client.findControl();
        ScrClient scrClient = ScrClient.create(client, client.getRun(), layout, installation, beaconLink, textPresenter, build, launchOptions,
                                               request);

        if (control != null) {
            ControlledGames games = ControlledGames.connect(client.getStage(), control);

            scrClient.clientStage.setListener(games);
            ScrClientExtensionUtils.registerControlFunctions(control, games::findLocalClient);
        }

        return new GameScene(scrClient);
    }

    /**
     * Finds the scene of the SC:R client that the window shows, also under a loading scene ({@link LoadingScene}).
     *
     * @param client the engine client
     * @return the scene, or {@code null} without a scene of the SC:R client
     */
    static @Nullable ScrClientScene find(@NotNull SceneClient client) {
        ClientScene covered = client.getScenes().findCoveredScene();
        ClientScene shown = covered != null ? covered : client.getScenes().findScene();

        return shown instanceof ScrClientScene scene ? scene : null;
    }


    private final @NotNull ScrClient scrClient;
    private final @NotNull FrameRenderer frameRenderer;

    private @Nullable SceneClient client;
    private boolean opened;

    /**
     * Creates a {@link ScrClientScene} instance of an SC:R client.
     *
     * @param scrClient the client, which the scenes share
     */
    ScrClientScene(@NotNull ScrClient scrClient) {
        this.scrClient     = scrClient;
        this.frameRenderer = this::render;

        this.client = null;
        this.opened = false;
    }

    /**
     * Finds the renderer of the scene's own render passes, which renders each frame into the window's target before the canvas drawing. The
     * default is none: the client draws a black background and then the scene on the canvas.
     *
     * @return the renderer, or {@code null} if the scene draws only on the canvas
     * @implSpec Renders the scene's frame ({@link ScrClient#renderFrame}) while the window's framebuffer has a size; the frame that ends the run ends
     *         the engine client.
     */
    @Override
    public @NotNull FrameRenderer findFrameRenderer() {
        return this.frameRenderer;
    }

    /**
     * @return the client the scenes share
     */
    @NotNull ScrClient getScrClient() {
        return this.scrClient;
    }

    /**
     * @return the engine client the scene is open on
     * @throws IllegalStateException if the scene is not open
     */
    @NotNull SceneClient requireClient() {
        SceneClient current = this.client;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The scene {0} is not open.", this.getClass().getSimpleName());
        }

        return current;
    }

    /**
     * @return the client state that takes the window's input while the scene is current
     */
    abstract @NotNull ClientState getInputState();

    /**
     * @return {@code true} if the scene shows the glue's menus and they take the window's input, {@code false} otherwise
     */
    abstract boolean isShowingMenus();


    /**
     * Prepares what the scene shows before a loading scene switches to it or while one covers it ({@link SceneSwitcher#cover}): queues the
     * {@link LoadingTask}s of what the scene still has to load, which the loading scene advances every frame and hands over to the scene once they
     * finished. The scene's next {@link #open} uses what its tasks loaded, and loads it itself when the scene was not prepared. A covered scene
     * stays open and uses it from its next {@link #update}; it is prepared again each time its tasks finished until it queues none. A
     * {@link SceneSwitcher} does not call it. The default queues none.
     *
     * @param loading the loading service of the loading scene
     * @implSpec Queues the load of the pending game, else what the client's graphics and the shown game still have to load
     *         ({@link ScrClient#prepareLoading}).
     */
    @Override
    public final void prepare(@NotNull LoadingService loading) {
        this.scrClient.prepareLoading(loading);
    }

    /**
     * Prepares the scene on the client's loading service ({@link ScrClient#getLoading}).
     *
     * @return {@code true} if a loading task runs, {@code false} otherwise or while the window's framebuffer has no size
     */
    final boolean prepareLoading() {
        LoadingService loading = this.scrClient.getLoading();

        this.prepare(loading);

        return this.scrClient.geometry.hasFramebuffer() && loading.isLoading();
    }

    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     *
     * @param context the client's shared services
     * @throws IOException if a resource of the scene cannot be read
     * @implSpec Opens the SC:R client on the engine client's window with the first scene ({@link ScrClient#openScene}) and enters what the scene
     *         shows ({@link #enter}). An open scene stays as it is.
     */
    @Override
    public final void open(@NotNull SceneClient context) throws IOException {
        if (this.opened) {
            return;
        }

        this.client = context;
        this.scrClient.openScene();

        try {
            this.enter();
        } catch (IOException | RuntimeException exception) {
            this.scrClient.closeScene();

            throw exception;
        }

        this.opened = true;
    }

    /**
     * Updates the scene at the supplied time.
     *
     * @param time the client time in milliseconds
     * @implSpec Begins the SC:R client's pass at the time ({@link ScrClient#beginPass}) and continues it ({@link #continuePass}).
     */
    @Override
    public final void update(long time) {
        this.scrClient.beginPass(time);

        this.continuePass(time);
    }

    /**
     * Draws the scene.
     *
     * @param surface the surface
     * @implSpec Draws nothing: the scene renders its whole frame with the SC:R client's own passes before the canvas ({@link #findFrameRenderer}).
     */
    @Override
    public final void draw(@NotNull Canvas surface) {
    }

    /**
     * Handles an input event while the scene is current and no layer over it took the event ({@link SceneSwitcher#handleInput}). A covered scene
     * gets only the events the covering scene hands on. The default returns {@code false}.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     * @implSpec Passes every event to the SC:R client ({@link ClientInput#handleInput(InputEvent)}): the client routes the event its client-wide
     *         input recorded to the client state the scene picks ({@link #getInputState}) unless an open dialog routed it, and passes a composition
     *         event to the chat prompt.
     */
    @Override
    public final boolean handleInput(@NotNull InputEvent event) {
        return this.scrClient.input.handleInput(event);
    }

    /**
     * Returns whether an edit control of the scene has the focus, for example a focused text input of its layer
     * ({@link UiLayer#isTakingText}): while it does, the client enables the window's input method and
     * hands the scene the composition events ({@link InputEvent#isCompositionEvent}). The default is
     * {@code false}: keys reach the scene as plain keys and typed characters.
     *
     * @return {@code true} if the scene takes composed text, {@code false} otherwise
     * @implSpec Returns whether the chat prompt takes text; the scene passes the composition events to the SC:R client, which shows them in the
     *         prompt ({@link ChatPrompt#handleComposition}). The open dialogs take the composition on the layers: into their edit controls, and for
     *         the chat prompt through their input procedure ({@link ScrDialog#isTakingText}).
     */
    @Override
    public final boolean isTakingText() {
        return this.scrClient.input.isTakingText();
    }

    /**
     * Enters what the scene shows once the scene is open, after the SC:R client is open.
     *
     * @throws IOException if a resource of what the scene shows cannot be read
     */
    abstract void enter() throws IOException;

    /**
     * Runs the scene's pass of a frame after the SC:R client began it ({@link ScrClient#beginPass}): its steps of the client, the glue it shows and
     * whether the engine client draws the frame. A scene that makes another scene current runs the rest of the pass in it
     * ({@link #handOver}).
     *
     * @param time the scene time in milliseconds
     */
    abstract void runPass(long time);

    /**
     * Continues the pass the SC:R client began: runs the scene's pass ({@link #runPass}), after the load of the pending game
     * ({@link GameRequests#isPending}), which a loading scene over this scene runs ({@link GameLoadingScene}).
     *
     * @param time the scene time in milliseconds
     */
    final void continuePass(long time) {
        if (this.scrClient.requests.isPending()) {
            this.coverWith(new GameLoadingScene(this.scrClient), time);
        } else {
            this.runPass(time);
        }
    }

    /**
     * Runs the rest of the pass in the scene that is current now, if it is another scene of the client.
     *
     * @param time the scene time in milliseconds
     * @return {@code true} if another scene ran the rest of the pass, {@code false} if this scene is still current
     */
    final boolean handOver(long time) {
        ClientScene current = this.requireClient().getScenes().findScene();

        if (current instanceof ScrClientScene next && next != this) {
            next.runPass(time);

            return true;
        }

        return false;
    }

    /**
     * Covers this scene with the loading scene while the client's loading runs ({@link LoadingScene}) and runs the rest of the pass in it.
     *
     * @param time the scene time in milliseconds
     */
    final void showLoading(long time) {
        this.coverWith(new LoadingScene(this.scrClient, this.scrClient.getLoading()), time);
    }

    /**
     * Covers this scene with a loading scene ({@link SceneSwitcher#cover}), which runs the rest of the pass. This scene stays open under it.
     */
    private void coverWith(@NotNull LoadingScene loading, long time) {
        if (this.requireClient().getScenes().cover(loading)) {
            loading.runPass(time);
        }
    }

    /**
     * Draws the frame of what the scene shows into the window's target, without the status overlay and the cursor.
     */
    abstract void drawFrame();

    /**
     * Draws the loading frame of what the scene shows into the window's target while the loading scene covers it, without the status overlay
     * and the cursor.
     */
    abstract void drawLoadingFrame();

    private void render(@NotNull GraphicsDevice device, @NotNull UiSurface surface) {
        if (!this.scrClient.geometry.hasFramebuffer()) {
            return;
        }

        SceneClient current = this.client;

        if (this.scrClient.renderFrame(this) && current != null) {
            current.requestQuit();
        }
    }

    /**
     * Leaves what the scene shows as the scene closes, before the last scene ends the SC:R client.
     */
    abstract void leave();


    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     *
     * @implSpec Leaves what the scene shows ({@link #leave}). The last open scene, the scene the window shows, first finishes the SC:R client's
     *         run (the live game's replay and the end report) and then releases the client's resources
     *         ({@link ScrClient#closeScene}), also when leaving what it shows failed.
     */
    @Override
    public final void close() {
        if (!this.opened) {
            return;
        }

        this.opened = false;

        boolean last = this.scrClient.isLastScene();

        if (last) {
            try {
                this.scrClient.finishRun();
            } catch (RuntimeException exception) {
                LOGGER.warning("CLIENT END FAILED: " + exception.getMessage());
            }
        }

        try {
            this.leave();
        } finally {
            this.scrClient.closeScene();
        }

        if (last) {
            LOGGER.info("CLIENT END");
        }
    }
}
