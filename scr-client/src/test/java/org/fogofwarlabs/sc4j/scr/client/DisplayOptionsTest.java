package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.ClientDisplay;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessHostWindow;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.ScrModTestResources;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Tests that the client applies the display mode, the vertical sync and the frame rate limit of its launch options and of a controlled run
 * without changing the run's saved engine settings.
 */
@RequiresInstallation
final class DisplayOptionsTest {
    private static final int FRAME_WIDTH = 1280;
    private static final int FRAME_HEIGHT = 720;
    private static final long FRAME_MILLISECONDS = 16L;

    private static final int LAUNCH_WINDOW_WIDTH = 320;
    private static final int LAUNCH_WINDOW_HEIGHT = 240;

    private static final int SAVED_GAME_FRAME_LIMIT = 250;
    private static final int SAVED_MENU_FRAME_LIMIT = 90;
    private static final int OPTION_FRAME_LIMIT = 144;

    private static @NotNull SceneClient startClient(@NotNull ModHost host, @NotNull Map<@NotNull String, @NotNull Object> options,
                                                    boolean controlled) throws IOException, SettingValuesException, ModException {
        LaunchRequest request = new LaunchRequest.Builder()
                .setOptions(SettingValues.resolve(ScrLaunchOptions.SCHEMA, options))
                .setControlPort(controlled ? 0 : null)
                .build();
        SceneClient client = new SceneClient(host.getRun(), request, new ImageCanvas(FRAME_WIDTH, FRAME_HEIGHT),
                                             new AudioMixer(new SilentAudioDevice(() -> 0)));

        client.start(host.findClient());

        return client;
    }

    /**
     * Checks that the saved engine settings are those of {@link #openHost}.
     */
    private static void assertSettingsKept(@NotNull ModHost host) {
        SettingValues settings = host.getRun().getContext().getSettings();

        Assertions.assertEquals(List.of(DisplayMode.BORDERLESS, VsyncMode.ON, SAVED_GAME_FRAME_LIMIT, SAVED_MENU_FRAME_LIMIT),
                                List.of(settings.get(EngineSettings.WINDOW_MODE), settings.get(EngineSettings.VSYNC),
                                        settings.get(EngineSettings.GAME_FRAME_LIMIT), settings.get(EngineSettings.MENU_FRAME_LIMIT)));
    }


    private @NotNull Path install;
    private long time;

    DisplayOptionsTest() {
        this.install = Path.of("");
        this.time    = 0L;
    }

    @BeforeEach
    void setUp(@TempDir @NotNull Path directory) {
        this.install = directory.resolve("install");
    }

    /**
     * Opens a host whose saved engine settings hold a borderless window, the vertical sync and frame limits of their own.
     *
     * @return the opened {@link ModHost} instance, closed by the caller
     */
    private @NotNull ModHost openHost() throws IOException, ManifestException, SettingValuesException, ModException {
        ModHost host = ScrModTestResources.openHost(this.install, ExternalInput.INSTALLATION.getPath().toString(), CompletableFuture::completedFuture);
        SettingValues settings = host.getRun().getContext().getSettings();

        settings.set(EngineSettings.WINDOW_MODE, DisplayMode.BORDERLESS);
        settings.set(EngineSettings.VSYNC, VsyncMode.ON);
        settings.set(EngineSettings.GAME_FRAME_LIMIT, SAVED_GAME_FRAME_LIMIT);
        settings.set(EngineSettings.MENU_FRAME_LIMIT, SAVED_MENU_FRAME_LIMIT);

        return host;
    }

    private void runFrame(@NotNull SceneClient client) throws IOException {
        this.time += FRAME_MILLISECONDS;

        client.runFrame(this.time, FRAME_WIDTH, FRAME_HEIGHT);
    }

    @Test
    void a_launch_window_size_opens_a_window_of_the_size_and_keeps_the_saved_mode() throws Exception {
        String size = LAUNCH_WINDOW_WIDTH + "x" + LAUNCH_WINDOW_HEIGHT;

        try (ModHost host = this.openHost();
             SceneClient client = startClient(host, Map.of("window", size), false)) {
            HeadlessHostWindow window = (HeadlessHostWindow) client.getDisplay().getWindow();

            this.runFrame(client);

            Assertions.assertEquals(DisplayMode.WINDOWED, window.findDisplayMode());
            Assertions.assertEquals(VsyncMode.ON, window.findVsync());
            assertSettingsKept(host);
            Assertions.assertEquals(LAUNCH_WINDOW_WIDTH, window.getWindowedWidth());
            Assertions.assertEquals(LAUNCH_WINDOW_HEIGHT, window.getWindowedHeight());

            host.getRun().getContext().getSettings().set(EngineSettings.WINDOW_MODE, DisplayMode.FULLSCREEN);
            this.runFrame(client);

            Assertions.assertEquals(DisplayMode.FULLSCREEN, window.findDisplayMode(), "a chosen mode replaces the one of the launch option");
        }
    }

    @Test
    void the_window_mode_toggle_returns_from_a_launch_window_to_the_saved_fullscreen_mode() throws Exception {
        String size = LAUNCH_WINDOW_WIDTH + "x" + LAUNCH_WINDOW_HEIGHT;

        try (ModHost host = this.openHost()) {
            SettingValues settings = host.getRun().getContext().getSettings();

            settings.set(EngineSettings.WINDOW_MODE, DisplayMode.FULLSCREEN);

            try (SceneClient client = startClient(host, Map.of("window", size), false)) {
                this.runFrame(client);

                Assertions.assertEquals(DisplayMode.WINDOWED, client.getDisplay().getWindow().findDisplayMode());

                client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, KeyModifier.ALT.getMask()));
                this.runFrame(client);

                Assertions.assertEquals(DisplayMode.FULLSCREEN, client.getDisplay().getWindow().findDisplayMode());
                Assertions.assertEquals(DisplayMode.FULLSCREEN, settings.get(EngineSettings.WINDOW_MODE));
            }
        }
    }

    @Test
    void a_controlled_client_opens_a_window_without_vertical_sync_and_keeps_the_saved_settings() throws Exception {
        try (ModHost host = this.openHost();
             SceneClient client = startClient(host, Map.of(), true)) {
            HeadlessHostWindow window = (HeadlessHostWindow) client.getDisplay().getWindow();

            this.runFrame(client);

            Assertions.assertEquals(DisplayMode.WINDOWED, window.findDisplayMode());
            Assertions.assertEquals(VsyncMode.OFF, window.findVsync());
            assertSettingsKept(host);
        }
    }

    @Test
    void the_frame_rate_limit_of_the_options_applies_and_keeps_the_saved_limits() throws Exception {
        try (ModHost host = this.openHost()) {
            SettingValues options = host.getRun().getOptions();

            host.getRun().getContext().getSettings().set(EngineSettings.VSYNC, VsyncMode.OFF);
            options.set(ScrOptions.FRAME_RATE_LIMIT, OPTION_FRAME_LIMIT);
            options.set(ScrOptions.FRAME_RATE_LIMIT_ENABLED, true);

            try (SceneClient client = startClient(host, Map.of(), false)) {
                ClientDisplay display = client.getDisplay();

                this.runFrame(client);

                Assertions.assertEquals(OPTION_FRAME_LIMIT, display.getAppliedFrameLimit());
                Assertions.assertEquals(SAVED_GAME_FRAME_LIMIT, display.getFrameLimit(FrameContext.GAME));
                Assertions.assertEquals(SAVED_MENU_FRAME_LIMIT, display.getFrameLimit(FrameContext.MENU));

                options.set(ScrOptions.FRAME_RATE_LIMIT_ENABLED, false);
                this.runFrame(client);

                Assertions.assertEquals(display.getFrameLimit(display.getFrameContext()), display.getAppliedFrameLimit());
            }
        }
    }
}
