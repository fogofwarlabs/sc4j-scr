package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies how the launch options and an input script determine the use of the window's pointer, and where the client's pointer lies.
 */
final class WindowPointerTest {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 480;

    private static @NotNull WindowPointer createPointer(boolean inputScripted, @NotNull String @NotNull ... arguments) throws SettingValuesException {
        WindowPointer pointer = new WindowPointer(ClientLaunchScenario.createOptions(arguments), () -> inputScripted, () -> true);

        pointer.setPosition(0, 0);

        return pointer;
    }

    @Test
    void the_pointer_of_a_normal_run_is_the_pointer_of_the_window() throws SettingValuesException {
        WindowPointer pointer = createPointer(false);

        Assertions.assertFalse(pointer.isInputDriven());
        Assertions.assertFalse(pointer.isCursorDrawn());
        Assertions.assertTrue(pointer.isOpeningAtWindow());

        Assertions.assertTrue(pointer.isScrolling(true, WIDTH, HEIGHT));
        Assertions.assertTrue(pointer.canConfine(true));

        Assertions.assertFalse(pointer.isScrolling(false, WIDTH, HEIGHT));
        Assertions.assertFalse(pointer.canConfine(false));
    }

    @Test
    void a_controlled_run_does_not_use_the_pointer_of_the_window() throws SettingValuesException {
        WindowPointer pointer = createPointer(false, "--control", "0");

        Assertions.assertTrue(pointer.isInputDriven());
        Assertions.assertTrue(pointer.isCursorDrawn());
        Assertions.assertFalse(pointer.isOpeningAtWindow());
        Assertions.assertTrue(pointer.isScrolling(false, WIDTH, HEIGHT));
    }

    @Test
    void a_client_that_may_not_clip_the_pointer_neither_confines_nor_moves_it() throws SettingValuesException {
        WindowPointer pointer = new WindowPointer(ClientLaunchScenario.createOptions(), () -> false, () -> false);

        Assertions.assertFalse(pointer.canConfine(true));
    }

    @Test
    void an_input_script_scrolls_without_the_focus_and_confines_the_pointer_of_a_focused_window() throws SettingValuesException {
        WindowPointer pointer = createPointer(true);

        Assertions.assertTrue(pointer.isInputDriven());
        Assertions.assertTrue(pointer.isCursorDrawn());
        Assertions.assertTrue(pointer.isOpeningAtWindow());
        Assertions.assertTrue(pointer.isScrolling(false, WIDTH, HEIGHT));
        Assertions.assertTrue(pointer.canConfine(true));
    }

    @Test
    void the_pointer_lies_in_the_area_from_its_first_to_before_its_last_edge() throws SettingValuesException {
        WindowPointer pointer = createPointer(true);

        pointer.setPosition(WIDTH - 1, HEIGHT - 1);

        Assertions.assertTrue(pointer.isWithin(WIDTH, HEIGHT));
        Assertions.assertTrue(pointer.isScrolling(false, WIDTH, HEIGHT));

        pointer.setPosition(WIDTH, 0);

        Assertions.assertFalse(pointer.isWithin(WIDTH, HEIGHT));
        Assertions.assertFalse(pointer.isScrolling(false, WIDTH, HEIGHT));

        pointer.setPosition(0, -1);

        Assertions.assertFalse(pointer.isWithin(WIDTH, HEIGHT));
    }

    @Test
    void a_written_position_does_not_scroll() throws SettingValuesException {
        WindowPointer pointer = createPointer(true);

        pointer.setPosition(WIDTH, 0);
        pointer.getMouse().store(0, 0);

        Assertions.assertTrue(pointer.isWithin(WIDTH, HEIGHT));
        Assertions.assertFalse(pointer.isScrolling(true, WIDTH, HEIGHT), "the device lies outside the area");
    }

    @Test
    void a_pointer_without_a_reported_position_does_not_scroll() throws SettingValuesException {
        WindowPointer pointer = new WindowPointer(ClientLaunchScenario.createOptions(), () -> true, () -> true);

        Assertions.assertFalse(pointer.isScrolling(true, WIDTH, HEIGHT));

        pointer.setPosition(0, 0);

        Assertions.assertTrue(pointer.isScrolling(true, WIDTH, HEIGHT));
    }
}
