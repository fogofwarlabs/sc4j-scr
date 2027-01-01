package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.*;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

/**
 * Verifies the menu choices of a run whose launch options set run values apart from the kept options: a toggle starts from the live value, and a
 * toggle or display mode the options held already still applies to the client.
 */
final class GlueStateOptionsTest {
    /**
     * The client's graphics, which these choices leave as they are.
     */
    private static final class FixedSelection implements GlueState.GraphicsSelection {
        private final HdRenderAssets.@Nullable Quality quality;

        private FixedSelection(HdRenderAssets.@Nullable Quality quality) {
            this.quality = quality;
        }

        @Override
        public HdRenderAssets.@Nullable Quality getQuality() {
            return this.quality;
        }

        @Override
        public HdRenderAssets.@NotNull Quality getDeviceQuality() {
            return HdRenderAssets.Quality.HD;
        }

        @Override
        public void select(HdRenderAssets.@Nullable Quality selectedQuality) {
            Assertions.fail("The choices select no graphics.");
        }
    }

    private @NotNull ScrClientScenario scenario;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    private @NotNull GlueState createGlueState(@NotNull ClientOptions options) {
        return this.scenario.createGlueState(options, new FixedSelection(options.getSceneQuality(GraphicsChoice.HD_VIDEO_MEMORY)));
    }

    @Test
    void toggle_mouse_confine_should_confine_a_cursor_that_a_launch_option_freed(@TempDir @NotNull Path root) throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of());
        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(root), store, "--no-grab");
        GlueState glueState = this.createGlueState(options);

        Assertions.assertTrue(options.isNoGrab());
        Assertions.assertTrue(store.getOptions().get(ScrOptions.MOUSE_CONFINE));

        Assertions.assertTrue(glueState.toggleMouseConfine());
        Assertions.assertFalse(options.isNoGrab());
        Assertions.assertTrue(store.getOptions().get(ScrOptions.MOUSE_CONFINE));

        Assertions.assertFalse(glueState.toggleMouseConfine());
        Assertions.assertTrue(options.isNoGrab());
        Assertions.assertFalse(store.getOptions().get(ScrOptions.MOUSE_CONFINE));
    }

    @Test
    void toggles_flip_the_live_values_and_keep_them(@TempDir @NotNull Path root) throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of());
        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(root), store);
        GlueState glueState = this.createGlueState(options);

        Assertions.assertFalse(glueState.toggleMusicEnabled());
        Assertions.assertFalse(options.getSoundSettings().isMusicEnabled());
        Assertions.assertFalse(glueState.toggleSoundEffectsEnabled());
        Assertions.assertFalse(options.getSoundSettings().isSoundEffectsEnabled());
        Assertions.assertTrue(glueState.toggleShowFrameRate());
        Assertions.assertTrue(options.getInterfaceSettings().isFrameRateShown());
        Assertions.assertTrue(glueState.toggleShowTurnRate());
        Assertions.assertTrue(options.getInterfaceSettings().isTurnRateShown());

        Assertions.assertFalse(store.getOptions().get(ScrOptions.MUSIC_ENABLED));
        Assertions.assertFalse(store.getOptions().get(ScrOptions.SOUND_EFFECTS_ENABLED));
        Assertions.assertTrue(store.getOptions().get(ScrOptions.SHOW_FRAME_RATE));
        Assertions.assertTrue(store.getOptions().get(ScrOptions.SHOW_TURN_RATE));
    }

    @Test
    void set_display_mode_should_leave_a_window_that_a_launch_option_kept(@TempDir @NotNull Path root) throws SettingValuesException {
        OptionStore store = ClientLaunchScenario.createStore(Map.of());

        store.getEngineSettings().set(EngineSettings.WINDOW_MODE, DisplayMode.BORDERLESS);

        ClientOptions options = ClientLaunchScenario.createOptions(ClientLaunchScenario.createLayout(root), store, "--window", "640x480");
        GlueState glueState = this.createGlueState(options);
        long changes = store.getEngineSettings().getChangeCount();

        Assertions.assertEquals(DisplayMode.WINDOWED, options.getDisplayMode());

        glueState.setDisplayMode(DisplayMode.BORDERLESS);

        Assertions.assertNull(options.findDisplayModeOverride());
        Assertions.assertEquals(DisplayMode.BORDERLESS, options.getDisplayMode());
        Assertions.assertEquals(changes, store.getEngineSettings().getChangeCount(), "the setting held the mode already");

        glueState.setDisplayMode(DisplayMode.WINDOWED);

        Assertions.assertEquals(DisplayMode.WINDOWED, options.getDisplayMode());
        Assertions.assertEquals(DisplayMode.WINDOWED, store.getEngineSettings().get(EngineSettings.WINDOW_MODE));
    }
}
