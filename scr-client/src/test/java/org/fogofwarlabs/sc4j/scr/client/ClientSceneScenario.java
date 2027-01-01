package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.app.ClientDisplay;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.cursor.HeadlessCursorSurface;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessHostWindow;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.ScrModTestResources;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueContext;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueScreen;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.LanLaunch;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.net.room.ScrRoomClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Runs the scenes of the SC:R client headless on the engine's offscreen scene client, with the installed game data and a test install folder. The
 * scene time advances by {@value #FRAME_MILLISECONDS} ms a client frame.
 */
final class ClientSceneScenario implements AutoCloseable {
    private static final int FRAME_WIDTH = 1280;
    private static final int FRAME_HEIGHT = 720;
    private static final long FRAME_MILLISECONDS = 16L;

    private static final int RIGHT_CLICK_SIZE = 11;

    /**
     * The client frames a loading may take.
     */
    private static final int LOADING_FRAME_LIMIT = 1500;

    /**
     * The dialog path of a menu screen without a dialog, and the folder of its palette.
     */
    private static final @NotNull String NO_DIALOG = "";
    private static final @NotNull String PALETTE_FOLDER = "glue/palmm";

    /**
     * Requests a game as it opens.
     */
    private static final class StartScreen extends GlueScreen {
        private final @NotNull GlueGameRequest request;

        private StartScreen(@NotNull GlueGameRequest request) {
            super(NO_DIALOG, PALETTE_FOLDER, null);

            this.request = request;
        }

        /**
         * Called after the dialog is loaded: hide, disable or fill controls here.
         *
         * @param glueContext the shared services
         */
        @Override
        protected void onOpen(@NotNull GlueContext glueContext) {
            glueContext.getNavigator().start(this.request);
        }

        /**
         * Called when a control is activated by a click, its hotkey, Esc or Enter.
         *
         * @param control the control id
         */
        @Override
        protected void onActivate(int control) {
        }
    }

    /**
     * Sets the room client of the menus as it opens.
     */
    private static final class RoomScreen extends GlueScreen {
        private final @NotNull ScrRoomClient client;

        private RoomScreen(@NotNull ScrRoomClient client) {
            super(NO_DIALOG, PALETTE_FOLDER, null);

            this.client = client;
        }

        /**
         * Called after the dialog is loaded: hide, disable or fill controls here.
         *
         * @param glueContext the shared services
         */
        @Override
        protected void onOpen(@NotNull GlueContext glueContext) {
            glueContext.setRoomClient(this.client);
        }

        /**
         * Called when a control is activated by a click, its hotkey, Esc or Enter.
         *
         * @param control the control id
         */
        @Override
        protected void onActivate(int control) {
        }
    }

    /**
     * Sets the room client and the launched LAN game of the menus as it opens and goes on to the screen that carries out the launch.
     */
    private static final class LaunchScreen extends GlueScreen {
        private final @NotNull ScrRoomClient client;
        private final @NotNull LanLaunch launch;

        private LaunchScreen(@NotNull ScrRoomClient client, @NotNull LanLaunch launch) {
            super(NO_DIALOG, PALETTE_FOLDER, null);

            this.client = client;
            this.launch = launch;
        }

        /**
         * Called after the dialog is loaded: hide, disable or fill controls here.
         *
         * @param glueContext the shared services
         */
        @Override
        protected void onOpen(@NotNull GlueContext glueContext) {
            glueContext.setExpansion(true);
            glueContext.setMultiplayer(true);
            glueContext.setRoomClient(this.client);
            glueContext.setLanLaunch(this.launch);

            glueContext.getNavigator().show(this.launch.getScreen());
        }

        /**
         * Called when a control is activated by a click, its hotkey, Esc or Enter.
         *
         * @param control the control id
         */
        @Override
        protected void onActivate(int control) {
        }
    }

    private static @NotNull ModHost openHost(@NotNull Path directory) throws IOException, ManifestException, SettingValuesException, ModException {
        return ScrModTestResources.openHost(directory.resolve("install"), ExternalInput.INSTALLATION.getPath().toString(),
                                            CompletableFuture::completedFuture);
    }

    /**
     * Creates a {@link ClientSceneScenario} instance whose client has a control port; each loaded game is held before its first frame.
     *
     * @param directory the folder of the test install
     * @param options   the launch options by name
     * @return the created {@link ClientSceneScenario} instance, closed by the caller
     * @throws IOException            if the client cannot be started
     * @throws ManifestException      if the manifest of the test install is not valid
     * @throws SettingValuesException if an option is not valid
     * @throws ModException           if the mod cannot be started
     */
    static @NotNull ClientSceneScenario openControlled(@NotNull Path directory,
                                                       @NotNull Map<@NotNull String, @NotNull Object> options) throws IOException, ManifestException,
                                                                                                                      SettingValuesException, ModException {
        return new ClientSceneScenario(directory, options, null, true, false);
    }

    /**
     * Creates a {@link ClientSceneScenario} instance whose client has a control port and a minimized window, which has no framebuffer.
     *
     * @param directory the folder of the test install
     * @param options   the launch options by name
     * @return the created {@link ClientSceneScenario} instance, closed by the caller
     * @throws IOException            if the client cannot be started
     * @throws ManifestException      if the manifest of the test install is not valid
     * @throws SettingValuesException if an option is not valid
     * @throws ModException           if the mod cannot be started
     */
    static @NotNull ClientSceneScenario openControlledMinimized(@NotNull Path directory,
                                                                @NotNull Map<@NotNull String, @NotNull Object> options) throws IOException,
                                                                                                                               ManifestException,
                                                                                                                               SettingValuesException,
                                                                                                                               ModException {
        return new ClientSceneScenario(directory, options, null, true, true);
    }

    /**
     * Creates a {@link ClientSceneScenario} instance whose client has a control port and plays a replay.
     *
     * @param directory the folder of the test install
     * @param options   the launch options by name
     * @param replay    the replay file
     * @return the created {@link ClientSceneScenario} instance, closed by the caller
     * @throws IOException            if the client cannot be started
     * @throws ManifestException      if the manifest of the test install is not valid
     * @throws SettingValuesException if an option is not valid
     * @throws ModException           if the mod cannot be started
     */
    static @NotNull ClientSceneScenario openControlledReplay(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options,
                                                             @NotNull Path replay) throws IOException, ManifestException, SettingValuesException,
                                                                                          ModException {
        return new ClientSceneScenario(directory, options, replay, true, false);
    }

    /**
     * Queues the command that selects the first worker of the local player and the command that sends it to a map position.
     */
    static void orderWorker(@NotNull ClientSession session, int targetX, int targetY) {
        LiveGame live = Objects.requireNonNull(session.getLiveGame());
        UnitPool units = session.getGame().getUnitSystem().requireUnitPool();

        for (int index = units.getFirstCreatedIndex(true); index != 0; index = units.getNextCreatedIndex(index)) {
            Unit unit = units.getUnit(index);
            int type = unit.getUnitId();

            if (unit.getOwnerIndex() == live.getLocalPlayer() &&
                (type == ScrUnitIds.TERRAN_SCV || type == ScrUnitIds.ZERG_DRONE || type == ScrUnitIds.PROTOSS_PROBE)) {
                ByteBuffer select = ByteBuffer.allocate(Byte.BYTES + Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
                ByteBuffer order = ByteBuffer.allocate(RIGHT_CLICK_SIZE).order(ByteOrder.LITTLE_ENDIAN);

                select.put((byte) 1).putInt(units.getHandle(index));
                order.putShort((short) targetX).putShort((short) targetY).putInt(0).putShort((short) ScrUnitIds.NONE).put((byte) 0);

                Assertions.assertTrue(live.submit(ReplayCommandIds.SELECT_121, select.array()));
                Assertions.assertTrue(live.submit(ReplayCommandIds.RIGHT_CLICK_121, order.array()));

                return;
            }
        }

        Assertions.fail("The local player has no worker.");
    }

    /**
     * Loads and starts the playback of a replay without a client.
     */
    static @NotNull ClientSession startReplay(@NotNull Path replay) throws IOException {
        ClientSession session = ClientSession.load(TestWorkUtils.getScope(), LocalFolder.of(ExternalInput.INSTALLATION.getPath()),
                                                   LocalFile.of(replay));

        session.getCamera().setViewportSize(FRAME_WIDTH, FRAME_HEIGHT);
        session.startReplay();

        return session;
    }

    /**
     * Creates the window of a minimized client: a headless window without a framebuffer.
     */
    private static @NotNull HostWindow createMinimizedWindow() {
        HostWindow window = new HeadlessPlatform().createHost().createWindow(new WindowSettings.Builder("Minimized", FRAME_WIDTH, FRAME_HEIGHT)
                                                                                     .build());
        InvocationHandler handler = (proxy, method, arguments) -> {
            if (method.getName().startsWith("getFramebuffer")) {
                return 0;
            }

            try {
                return method.invoke(window, arguments);
            } catch (InvocationTargetException exception) {
                throw exception.getCause();
            }
        };

        return (HostWindow) Proxy.newProxyInstance(HostWindow.class.getClassLoader(), new Class<?>[]{HostWindow.class}, handler);
    }


    private final @NotNull ModHost host;
    private final @NotNull SceneClient client;
    private final @NotNull ScrClient scrClient;
    private final boolean minimized;

    private long time;

    /**
     * Creates a {@link ClientSceneScenario} instance whose client is started on its first scene.
     *
     * @param directory the folder of the test install
     * @param options   the launch options by name
     * @throws IOException            if the client cannot be started
     * @throws ManifestException      if the manifest of the test install is not valid
     * @throws SettingValuesException if an option is not valid
     * @throws ModException           if the mod cannot be started
     */
    ClientSceneScenario(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options) throws IOException, ManifestException,
                                                                                                                SettingValuesException, ModException {
        this(directory, options, null, false, false);
    }

    private ClientSceneScenario(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options, @Nullable Path replay,
                                boolean controlled, boolean minimized) throws IOException, ManifestException, SettingValuesException, ModException {
        this.host = openHost(directory);

        LaunchRequest request = new LaunchRequest.Builder()
                .setOptions(SettingValues.resolve(ScrLaunchOptions.SCHEMA, options))
                .setReplay(replay != null ? ReplayRequest.find(LocalFile.of(replay), this.host.getRun().getReplays().getFormats()) : null)
                .setControlPort(controlled ? 0 : null)
                .build();

        ImageCanvas canvas = new ImageCanvas(FRAME_WIDTH, FRAME_HEIGHT);
        AudioMixer audio = new AudioMixer(new SilentAudioDevice(() -> 0));

        this.client = minimized
                      ? new SceneClient(new HeadlessPlatform(), this.host.getRun(), request,
                                        new ClientDisplay(createMinimizedWindow(), this.host.getRun().getContext().getSettings()),
                                        canvas, audio, new HeadlessCursorSurface())
                      : new SceneClient(this.host.getRun(), request, canvas, audio);

        this.client.start(this.host.findClient());

        this.scrClient = ((ScrClientScene) this.client.getScenes().requireScene()).getScrClient();
        this.minimized = minimized;

        this.time = 0L;
    }

    /**
     * @return the engine client the scenes run on
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the SC:R client the scenes share
     */
    @NotNull ScrClient getScrClient() {
        return this.scrClient;
    }

    /**
     * @return the stage of the client's games
     */
    @NotNull GameStage getStage() {
        return this.client.getStage();
    }

    /**
     * @return the control of the client's games
     */
    @NotNull SimulationControl getControl() {
        return Objects.requireNonNull(this.client.findControl()).getSimulationControl();
    }

    /**
     * @return the current scene, the covering scene while there is one
     */
    @NotNull ClientScene getScene() {
        return this.client.getScenes().requireScene();
    }

    /**
     * @return the covered scene, or {@code null} if no scene covers the current scene
     */
    @Nullable ClientScene getCoveredScene() {
        return this.client.getScenes().findCoveredScene();
    }

    /**
     * @return the frames a scene presented within its passes ({@link SceneClient#presentFrame})
     */
    int getPresentedFrames() {
        return ((HeadlessHostWindow) this.client.getDisplay().getWindow()).getPresentedFrameCount();
    }

    /**
     * Drops a file on the window.
     *
     * @param file the file
     */
    void dropFile(@NotNull Path file) {
        this.client.handleInput(InputEvent.createFilesDropped(List.of(LocalFile.of(file)), List.of(), 0, 0));
    }

    /**
     * Runs one client frame.
     *
     * @throws IOException if the frame fails
     */
    void runFrame() throws IOException {
        this.time += FRAME_MILLISECONDS;

        this.client.runFrame(this.time, this.minimized ? 0 : FRAME_WIDTH, this.minimized ? 0 : FRAME_HEIGHT);
    }

    /**
     * Runs client frames until the condition holds after a frame.
     *
     * @param condition the condition that ends the frames
     * @throws IOException if a frame fails
     */
    void runFrames(@NotNull BooleanSupplier condition) throws IOException {
        for (int frame = 0; frame < LOADING_FRAME_LIMIT; frame++) {
            this.runFrame();

            if (condition.getAsBoolean()) {
                return;
            }
        }

        Assertions.fail("The condition did not hold within " + LOADING_FRAME_LIMIT + " frames.");
    }

    /**
     * Presses and releases a key without modifiers.
     *
     * @param key the key
     */
    void pressKey(@NotNull Key key) {
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0));
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, 0));
    }

    /**
     * Runs a number of client frames.
     *
     * @param frames the number of frames
     * @throws IOException if a frame fails
     */
    void runFrames(int frames) throws IOException {
        for (int frame = 0; frame < frames; frame++) {
            this.runFrame();
        }
    }

    /**
     * Runs client frames until a loaded game is held.
     *
     * @throws IOException if a frame fails
     */
    void runToHeldGame() throws IOException {
        this.runFrames(() -> this.getControl().getState() == SimulationControl.State.HELD);
    }

    /**
     * Advances the held game, or the next one that loads, and runs client frames until the advance is done.
     *
     * @param ticks the maximum number of ticks
     * @return the advance
     * @throws IOException if a frame fails
     */
    @NotNull SimulationAdvance advance(int ticks) throws IOException {
        return this.advance(new SimulationAdvance.Builder(ticks).build());
    }

    /**
     * Advances the held game, or the next one that loads, and runs client frames until the advance is done.
     *
     * @param advance the advance
     * @return the advance
     * @throws IOException if a frame fails
     */
    @NotNull SimulationAdvance advance(@NotNull SimulationAdvance advance) throws IOException {
        this.getControl().advance(advance);
        this.runFrames(advance::isDone);

        return advance;
    }

    /**
     * Starts a game from the menu that shows, as its screens do; the client loads the game in a later frame.
     *
     * @param request the game
     */
    void startGame(@NotNull GlueGameRequest request) {
        this.showScreen(new StartScreen(request));
    }

    /**
     * Shows a screen without a dialog whose menus use a room client; the menus close the client.
     *
     * @param client the room client
     */
    void showRoom(@NotNull ScrRoomClient client) {
        this.showScreen(new RoomScreen(client));
    }

    /**
     * Shows the screen that carries out a LAN game of the launch options on a room client; the menus close the client.
     *
     * @param client the room client
     * @param launch the launched game
     */
    void showLaunch(@NotNull ScrRoomClient client, @NotNull LanLaunch launch) {
        this.showScreen(new LaunchScreen(client, launch));
    }

    private void showScreen(@NotNull GlueScreen screen) {
        GlueState glue = Assertions.assertInstanceOf(GlueState.class, ((GlueScene) this.getScene()).getInputState());

        this.client.getScenes().switchTo(new GlueScene(this.scrClient, glue, screen));
    }

    /**
     * Runs client frames until the loading of the start is over and a menu shows.
     *
     * @throws IOException if a frame fails
     */
    void runToMenus() throws IOException {
        this.runFrames(() -> this.getCoveredScene() != null);
        this.runFrames(() -> this.getCoveredScene() == null && !this.scrClient.getLoading().isLoading());

        Assertions.assertInstanceOf(GlueScene.class, this.getScene());
    }

    @Override
    public void close() throws IOException, ModException {
        try {
            this.client.close();
        } finally {
            this.host.close();
        }
    }
}
