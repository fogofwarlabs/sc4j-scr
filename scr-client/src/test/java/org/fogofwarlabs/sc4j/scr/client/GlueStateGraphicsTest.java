package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.*;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies the graphics option on a fresh install: HD by default, and every F5 press selects the next graphics and keeps them in the run's options
 * at once, under the option the options popup writes ({@code graphics.renderer}), so that the next start reads them from the saved options.
 */
final class GlueStateGraphicsTest {
    private static final @NotNull SettingKey<GraphicsChoice> RENDERER = SettingKey.of("graphics.renderer", GraphicsChoice.class);

    /**
     * The client's graphics as {@code Main} keeps them, recording every selection.
     */
    private static final class RecordingSelection implements GlueState.GraphicsSelection {
        private final @NotNull List<GraphicsChoice> selected;

        private HdRenderAssets.@Nullable Quality quality;

        private RecordingSelection(HdRenderAssets.@Nullable Quality quality) {
            this.selected = new ArrayList<>();

            this.quality = quality;
        }

        @Override
        public HdRenderAssets.@Nullable Quality getQuality() {
            return this.quality;
        }

        @Override
        public void select(HdRenderAssets.@Nullable Quality selectedQuality) {
            this.quality = selectedQuality;
            this.selected.add(GraphicsChoice.of(selectedQuality));
        }
    }

    private static @NotNull OptionStore createStore() throws SettingValuesException {
        return new OptionStore(SettingValues.ofDefaults(ScrOptions.SCHEMA), SettingValues.ofDefaults(EngineSettings.SCHEMA));
    }

    @TempDir
    @Nullable Path root;

    private @NotNull InstallLayout createLayout() {
        Path directory = this.root;

        Assertions.assertNotNull(directory);

        return ClientLaunchScenario.createLayout(directory);
    }

    @Test
    void fresh_install_defaults_to_hd() throws SettingValuesException {
        InstallLayout layout = this.createLayout();
        OptionStore store = createStore();

        Assertions.assertTrue(store.getOptions().toSavedValues().isEmpty());
        Assertions.assertEquals(HdRenderAssets.Quality.HD, ClientLaunchScenario.createOptions(layout, store).getSceneQuality());
    }

    @Test
    void f5_selects_the_next_graphics_and_keeps_them_at_once() throws SettingValuesException {
        InstallLayout layout = this.createLayout();
        OptionStore store = createStore();
        ClientOptions options = ClientLaunchScenario.createOptions(layout, store);
        RecordingSelection selection = new RecordingSelection(options.getSceneQuality());
        GlueState glueState = new GlueState(options, selection);

        for (GraphicsChoice expected : List.of(GraphicsChoice.CLASSIC, GraphicsChoice.HD2, GraphicsChoice.HD)) {
            long changes = store.getOptions().getChangeCount();

            Assertions.assertEquals(expected, glueState.cycleGraphics());
            Assertions.assertEquals(expected, selection.selected.getLast());

            Assertions.assertEquals(expected, store.getOptions().get(RENDERER));
            Assertions.assertTrue(store.getOptions().getChangeCount() > changes);

            OptionStore saved = new OptionStore(SettingValues.resolve(ScrOptions.SCHEMA, store.getOptions().toSavedValues()),
                                                store.getEngineSettings());

            Assertions.assertEquals(expected.getQuality(), ClientLaunchScenario.createOptions(layout, saved).getSceneQuality());
        }

        Assertions.assertEquals(List.of(GraphicsChoice.CLASSIC, GraphicsChoice.HD2, GraphicsChoice.HD), selection.selected);
    }
}
