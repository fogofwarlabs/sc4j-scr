package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

/**
 * Tests the sizes a client measures of its window, before and after the window opens, and the positions it converts between the window and the
 * framebuffer. The drags of a hidden run never clip the pointer.
 */
final class ViewGeometryTest {
    private static final @NotNull String @NotNull [] HIDDEN_CLIENT_ARGUMENTS = {"--replay", "absent.rep", "--hidden", "--control", "0",
                                                                                "--content-scale", "2"};
    private static final @NotNull String @NotNull [] SHOWN_CLIENT_ARGUMENTS = {"--replay", "absent.rep"};

    private static final float SCALE = 2;
    private static final float DELTA = 1e-4f;

    private static final int POINTER_X = 160;
    private static final int POINTER_Y = 120;

    /**
     * The width and height of a drag's area in framebuffer pixels.
     */
    private static final float AREA_SIZE = 100.0f;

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
    void the_view_takes_the_size_of_the_window_and_the_content_scale_of_a_hidden_run() throws SettingValuesException {
        ViewGeometry geometry = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS).geometry;
        HostWindow window = this.scenario.getClient().getDisplay().getWindow();

        Assertions.assertTrue(geometry.hasFramebuffer(), "a view has a size before the window is measured");

        geometry.update();
        geometry.updateViewport();

        Assertions.assertEquals(window.getFramebufferWidth(), geometry.getFramebufferWidth());
        Assertions.assertEquals(window.getFramebufferHeight(), geometry.getFramebufferHeight());
        Assertions.assertEquals(window.getFramebufferWidth(), geometry.getViewWidth());
        Assertions.assertEquals(window.getFramebufferHeight(), geometry.getViewHeight());
        Assertions.assertEquals(geometry.getViewWidth(), geometry.getViewport().getWindowWidth());
        Assertions.assertEquals(geometry.getViewHeight(), geometry.getViewport().getWindowHeight());

        Assertions.assertEquals(DisplayScale.of(SCALE, 1), geometry.getSurface().getScale());
        Assertions.assertEquals(1, geometry.toWindowFraction(window.getFramebufferHeight()), DELTA);
    }

    @Test
    void the_opening_pointer_is_the_one_of_a_shown_window() throws SettingValuesException {
        ScrClient shown = this.scenario.createScrClient(SHOWN_CLIENT_ARGUMENTS);
        ScrClient hidden = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);

        shown.geometry.update();
        shown.geometry.moveWindowPointer(POINTER_X, POINTER_Y);
        shown.geometry.placeOpeningPointer();
        hidden.geometry.update();
        hidden.geometry.placeOpeningPointer();

        Assertions.assertEquals(POINTER_X, shown.windowPointer.getX(), DELTA);
        Assertions.assertEquals(POINTER_Y, shown.windowPointer.getY(), DELTA);
        Assertions.assertEquals(0, hidden.windowPointer.getX(), DELTA);
        Assertions.assertEquals(0, hidden.windowPointer.getY(), DELTA);
    }

    @Test
    void hidden_run_never_clips_the_pointer_during_a_drag() throws SettingValuesException {
        PointerClip area = PointerClip.of(0.0f, 0.0f, AREA_SIZE, AREA_SIZE);
        ViewGeometry hidden = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS).geometry;
        ViewGeometry shown = this.scenario.createScrClient(SHOWN_CLIENT_ARGUMENTS).geometry;

        Assertions.assertNull(hidden.findDragClip(area));
        Assertions.assertEquals(area, shown.findDragClip(area));
    }
}
