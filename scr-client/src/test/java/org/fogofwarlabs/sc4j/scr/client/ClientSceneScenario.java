package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessHostWindow;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.InstanceModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.ScrMod;
import org.fogofwarlabs.sc4j.scr.ScrModTestResources;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Runs the scenes of the SC:R client headless on the engine's offscreen scene client, with the installed game data and a test install folder. The
 * scene time advances by {@value #FRAME_MILLISECONDS} ms a client frame.
 */
final class ClientSceneScenario implements AutoCloseable {
    private static final int FRAME_WIDTH = 1280;
    private static final int FRAME_HEIGHT = 720;
    private static final long FRAME_MILLISECONDS = 16L;

    /**
     * The client frames a loading may take.
     */
    private static final int LOADING_FRAME_LIMIT = 1500;

    private static @NotNull ModHost openHost(@NotNull Path directory) throws IOException, ManifestException, SettingValuesException, ModException {
        ModManifest manifest = ScrModTestResources.readManifest();
        SettingValues values = SettingValues.resolve(manifest.getRunSettings(),
                                                     Map.of(ScrMod.GAME_FOLDER_SETTING, ExternalInput.INSTALLATION.getPath().toString()));
        ModHostOptions options = TestModHost.createOptions(directory.resolve("install")).setSettings(values).build();

        return ModHost.open(InstanceModSource.of(manifest, new ScrMod()), options);
    }


    private final @NotNull ModHost host;
    private final @NotNull SceneClient client;
    private final @NotNull Main main;

    private long time;

    /**
     * Creates a {@link ClientSceneScenario} instance whose client is started on its first scene.
     *
     * @param directory the folder of the test install
     * @param options   the launch options by name
     */
    ClientSceneScenario(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options) throws IOException, ManifestException,
                                                                                                                SettingValuesException, ModException {
        LaunchRequest request = new LaunchRequest.Builder().setOptions(SettingValues.resolve(ScrLaunchOptions.SCHEMA, options)).build();

        this.host   = openHost(directory);
        this.client = new SceneClient(this.host.getRun(), request, new ImageCanvas(FRAME_WIDTH, FRAME_HEIGHT),
                                      new AudioMixer(new SilentAudioDevice(() -> 0)));

        this.client.start(this.host.findClient());

        this.main = ((ScrClientScene) this.client.getScenes().requireScene()).getMain();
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
    @NotNull Main getMain() {
        return this.main;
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
        return this.client.getScenes().getCoveredScene();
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
        this.client.handleInput(InputEvent.createFilesDropped(List.of(file), 0, 0));
    }

    /**
     * Runs one client frame.
     *
     * @throws IOException if the frame fails
     */
    void runFrame() throws IOException {
        this.time += FRAME_MILLISECONDS;

        this.client.runFrame(this.time, FRAME_WIDTH, FRAME_HEIGHT);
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
     * Runs client frames until the loading of the start is over and a menu shows.
     *
     * @throws IOException if a frame fails
     */
    void runToMenus() throws IOException {
        this.runFrames(() -> this.getCoveredScene() != null);
        this.runFrames(() -> this.getCoveredScene() == null && !this.main.getLoading().isLoading());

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
