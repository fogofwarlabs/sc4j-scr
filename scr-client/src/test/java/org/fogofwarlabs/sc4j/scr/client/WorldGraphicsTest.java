package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueCanvas;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

/**
 * Tests the graphics that a client without readable game data shows: the selected ones until their images load, then the SD graphics.
 */
final class WorldGraphicsTest {
    /**
     * The launch options of a hidden client whose data folder does not exist.
     */
    private static final @NotNull String @NotNull [] CLIENT_ARGUMENTS = {"--replay", "absent.rep", "--hidden", "--control", "0",
                                                                         "--data", "absent-data"};

    private @NotNull ScrClientScenario scenario;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    @Test
    void hd_graphics_without_readable_images_become_sd_graphics_with_a_warning() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(CLIENT_ARGUMENTS);
        WorldGraphics graphics = client.graphics;

        Assertions.assertEquals(HdRenderAssets.Quality.HD2, graphics.getQuality(), "the graphics of an unknown device");
        Assertions.assertEquals(GlueCanvas.HD2_PREFIX, graphics.getGlueQualityPrefix());
        Assertions.assertEquals(HdRenderAssets.Quality.HD2.name(), graphics.findLoadingCaption());

        graphics.select(HdRenderAssets.Quality.HD);

        Assertions.assertNull(graphics.getQuality());
        Assertions.assertEquals(GlueCanvas.SD_PREFIX, graphics.getGlueQualityPrefix());
        Assertions.assertNull(graphics.findLoadingCaption());

        String warning = client.warnings.findWarning();

        Assertions.assertNotNull(warning);
        Assertions.assertTrue(warning.startsWith("HD renderer unavailable: "), warning);
        Assertions.assertFalse(client.getLoading().isLoading());
    }

    @Test
    void sd_graphics_load_nothing() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(CLIENT_ARGUMENTS);

        client.graphics.select(null);
        client.graphics.prepareLoading(client.getLoading());

        Assertions.assertNull(client.graphics.getQuality());
        Assertions.assertNull(client.warnings.findWarning());
        Assertions.assertFalse(client.getLoading().isLoading());
        Assertions.assertNull(client.contexts.find(), "the client resources stay closed");
    }
}
