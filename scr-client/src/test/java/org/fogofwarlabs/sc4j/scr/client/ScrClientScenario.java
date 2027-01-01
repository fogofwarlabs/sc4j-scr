package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.InputMethod;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Creates {@link ScrClient} instances on an offscreen engine client that runs a mod without content. The client never opens, so no installation is
 * needed.
 */
final class ScrClientScenario implements AutoCloseable {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "empty", "name": {"en": "Empty"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.EmptyMod"}
                                                    """.formatted(EngineVersion.CURRENT);
    private static final int FRAME_WIDTH = 640;
    private static final int FRAME_HEIGHT = 480;

    private static final class EmptyMod implements Mod {
        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
        }

        @Override
        public void close() {
        }
    }

    private final @NotNull ModHost host;
    private final @NotNull SceneClient client;

    /**
     * Creates a {@link ScrClientScenario} instance.
     *
     * @param directory the folder of the mod's files
     * @throws Exception if the mod cannot be opened
     */
    ScrClientScenario(@NotNull Path directory) throws Exception {
        this.host   = TestModHost.open(ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)), new EmptyMod(), directory);
        this.client = new SceneClient(this.host.getRun(), LaunchRequest.CLIENT, new ImageCanvas(FRAME_WIDTH, FRAME_HEIGHT),
                                      new AudioMixer(new SilentAudioDevice(() -> 0)));
    }

    /**
     * @return the engine client
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * Creates a {@link ScrClient} instance without an installation and without Beacon.Link.
     *
     * @param arguments the command line arguments of the options
     * @return the created {@link ScrClient} instance
     * @throws SettingValuesException if an argument is no launch option or a value fails its option's checks
     */
    @NotNull ScrClient createScrClient(@NotNull String @NotNull ... arguments) throws SettingValuesException {
        return new ScrClient(this.client, ClientLaunchScenario.createOptions(arguments), null, BeaconLinkAccess.NONE, ScrTextPresenter.UNCHANGED, "");
    }

    /**
     * Creates the menus of a {@link ScrClient} instance without a game. They cannot open.
     *
     * @param options   the options of the run
     * @param selection the graphics selection of the menus
     * @return the created {@link GlueState} instance
     */
    @NotNull GlueState createGlueState(@NotNull ClientOptions options, GlueState.@NotNull GraphicsSelection selection) {
        ClientGames games = new ClientGames(options);
        ClientContextSource contexts = new ClientContextSource(this.client, options, games, new LoadingService(), null, BeaconLinkAccess.NONE,
                                                               ScrTextPresenter.UNCHANGED, new InputMethod(() -> null, event -> {
        }));

        return new GlueState(options, games, contexts, new AssetWarnings(), selection);
    }

    @Override
    public void close() {
        this.client.close();
        this.host.close();
    }
}
