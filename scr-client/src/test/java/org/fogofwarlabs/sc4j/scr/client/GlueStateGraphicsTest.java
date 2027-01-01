package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Verifies the graphics option: HD by default at the quality the graphics device takes, F5 toggles SD and HD graphics and keeps the choice
 * in the run's options at once, under the option the options popup writes ({@code graphics.renderer}) and the next start reads, and
 * {@code /graphics} shows an exact quality while the options keep only the choice of SD or HD graphics.
 */
final class GlueStateGraphicsTest {
    private static final @NotNull SettingKey<GraphicsChoice> RENDERER = SettingKey.of("graphics.renderer", GraphicsChoice.class);

    /**
     * The reported video memory of a device that takes the half resolution HD quality: 1 GiB.
     */
    private static final long SMALL_VIDEO_MEMORY = 1L << 30;
    /**
     * The reported video memory of a device that takes the full resolution HD quality: 4 GiB.
     */
    private static final long LARGE_VIDEO_MEMORY = 4L << 30;

    /**
     * The client's graphics as {@link WorldGraphics} keeps them, recording every selection.
     */
    private static final class RecordingSelection implements GlueState.GraphicsSelection {
        private final HdRenderAssets.@NotNull Quality deviceQuality;
        private final @NotNull List<HdRenderAssets.@Nullable Quality> selected;

        private HdRenderAssets.@Nullable Quality quality;

        private RecordingSelection(HdRenderAssets.@NotNull Quality deviceQuality, HdRenderAssets.@Nullable Quality quality) {
            this.deviceQuality = deviceQuality;
            this.selected      = new ArrayList<>();

            this.quality = quality;
        }

        @Override
        public HdRenderAssets.@Nullable Quality getQuality() {
            return this.quality;
        }

        @Override
        public HdRenderAssets.@NotNull Quality getDeviceQuality() {
            return this.deviceQuality;
        }

        @Override
        public void select(HdRenderAssets.@Nullable Quality selectedQuality) {
            this.quality = selectedQuality;
            this.selected.add(selectedQuality);
        }
    }

    private static @NotNull OptionStore createStore() throws SettingValuesException {
        return new OptionStore(SettingValues.ofDefaults(ScrOptions.SCHEMA), SettingValues.ofDefaults(EngineSettings.SCHEMA));
    }

    private static @NotNull OptionStore reload(@NotNull OptionStore store) throws SettingValuesException {
        return new OptionStore(SettingValues.resolve(ScrOptions.SCHEMA, store.getOptions().toSavedValues()), store.getEngineSettings());
    }

    @TempDir
    @Nullable Path root;

    private @NotNull ScrClientScenario scenario;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    private @NotNull InstallLayout createLayout() {
        Path directory = this.root;

        Assertions.assertNotNull(directory);

        return ClientLaunchScenario.createLayout(directory);
    }

    @Test
    void fresh_install_defaults_to_hd_at_the_device_quality() throws SettingValuesException {
        OptionStore store = createStore();
        ClientOptions options = ClientLaunchScenario.createOptions(this.createLayout(), store);

        Assertions.assertTrue(store.getOptions().toSavedValues().isEmpty());
        Assertions.assertEquals(HdRenderAssets.Quality.HD, options.getSceneQuality(LARGE_VIDEO_MEMORY));
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, options.getSceneQuality(SMALL_VIDEO_MEMORY));
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, options.getSceneQuality(0), "a device that reports no video memory takes HD2");
    }

    @Test
    void f5_toggles_sd_and_hd_at_the_device_quality_and_keeps_them_at_once() throws SettingValuesException {
        InstallLayout layout = this.createLayout();
        OptionStore store = createStore();
        ClientOptions options = ClientLaunchScenario.createOptions(layout, store);
        RecordingSelection selection = new RecordingSelection(HdRenderAssets.Quality.HD2, options.getSceneQuality(SMALL_VIDEO_MEMORY));
        GlueState glueState = this.scenario.createGlueState(options, selection);

        for (GraphicsChoice expected : List.of(GraphicsChoice.SD, GraphicsChoice.HD, GraphicsChoice.SD)) {
            long changes = store.getOptions().getChangeCount();

            Assertions.assertEquals(expected, glueState.toggleGraphics());

            ClientOptions next = ClientLaunchScenario.createOptions(layout, reload(store));

            Assertions.assertEquals(expected, store.getOptions().get(RENDERER));
            Assertions.assertTrue(store.getOptions().getChangeCount() > changes);
            Assertions.assertEquals(selection.getQuality(), next.getSceneQuality(SMALL_VIDEO_MEMORY), "the next start shows the same graphics");
        }

        Assertions.assertEquals(Arrays.asList(null, HdRenderAssets.Quality.HD2, null), selection.selected);
    }

    @Test
    void graphics_command_shows_an_exact_quality_and_keeps_sd_or_hd() throws SettingValuesException {
        OptionStore store = createStore();
        ClientOptions options = ClientLaunchScenario.createOptions(this.createLayout(), store);
        RecordingSelection selection = new RecordingSelection(HdRenderAssets.Quality.HD, options.getSceneQuality(LARGE_VIDEO_MEMORY));
        GlueState glueState = this.scenario.createGlueState(options, selection);

        glueState.selectGraphics(GraphicsChoice.HD2);

        Assertions.assertEquals(List.of(HdRenderAssets.Quality.HD2), selection.selected, "the exact quality loads once");
        Assertions.assertEquals(GraphicsChoice.HD, store.getOptions().get(RENDERER));

        glueState.selectGraphics(GraphicsChoice.SD);

        Assertions.assertNull(selection.getQuality());
        Assertions.assertEquals(GraphicsChoice.SD, store.getOptions().get(RENDERER));

        Assertions.assertEquals(GraphicsChoice.HD, glueState.toggleGraphics());
        Assertions.assertEquals(HdRenderAssets.Quality.HD, selection.getQuality(), "F5 shows the device's quality");
    }

    @Test
    void kept_hd2_reads_as_hd_at_the_device_quality() throws SettingValuesException {
        OptionStore store = createStore();

        store.getOptions().set(RENDERER, GraphicsChoice.HD2);

        ClientOptions options = ClientLaunchScenario.createOptions(this.createLayout(), reload(store));

        Assertions.assertEquals(HdRenderAssets.Quality.HD, options.getSceneQuality(LARGE_VIDEO_MEMORY));
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, options.getSceneQuality(SMALL_VIDEO_MEMORY));
    }

    @Test
    void chosen_lighting_replaces_the_one_of_a_launch_option_and_selects_the_shown_graphics() throws SettingValuesException {
        OptionStore store = createStore();
        ClientOptions options = ClientLaunchScenario.createOptions(this.createLayout(), store, "--hd-lighting");
        RecordingSelection selection = new RecordingSelection(HdRenderAssets.Quality.HD, HdRenderAssets.Quality.HD);

        this.scenario.createGlueState(options, selection);

        store.getOptions().set(ScrOptions.HD_LIGHTING, false);

        Assertions.assertFalse(options.isHdLighting());
        Assertions.assertEquals(List.of(HdRenderAssets.Quality.HD), selection.selected);
    }

    @Test
    void chosen_lighting_that_applies_already_does_not_select_the_graphics_again() throws SettingValuesException {
        OptionStore store = createStore();
        ClientOptions options = ClientLaunchScenario.createOptions(this.createLayout(), store, "--hd-lighting", "false");
        RecordingSelection selection = new RecordingSelection(HdRenderAssets.Quality.HD, HdRenderAssets.Quality.HD);

        this.scenario.createGlueState(options, selection);

        store.getOptions().set(ScrOptions.HD_LIGHTING, false);

        Assertions.assertFalse(options.isHdLighting());
        Assertions.assertEquals(List.of(), selection.selected);
    }
}
