package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the stored position beside the position of the pointer device, and the mouse button WORD: the bits of the held buttons, the presses and
 * releases it refuses, and the moved bit.
 */
final class MousePointerTest {
    private static final int NO_MODIFIERS = 0;

    private static final float DEVICE_X = 300.0f;
    private static final float DEVICE_Y = 200.0f;
    private static final float WRITTEN_X = 20.0f;
    private static final float WRITTEN_Y = 10.0f;

    private static @NotNull InputEvent createPress(@NotNull PointerButton button) {
        return InputEvent.createButtonPressed(button, NO_MODIFIERS, DEVICE_X, DEVICE_Y, false);
    }

    private static @NotNull InputEvent createRelease(@NotNull PointerButton button) {
        return InputEvent.createButtonReleased(button, NO_MODIFIERS, DEVICE_X, DEVICE_Y);
    }

    @Test
    void store_should_leave_the_device_until_its_next_event() {
        MousePointer pointer = new MousePointer();

        pointer.move(DEVICE_X, DEVICE_Y);
        pointer.store(WRITTEN_X, WRITTEN_Y);

        Assertions.assertTrue(pointer.isWritten());
        Assertions.assertEquals(WRITTEN_X, pointer.getX());
        Assertions.assertEquals(WRITTEN_Y, pointer.getY());
        Assertions.assertEquals(DEVICE_X, pointer.getDeviceX());
        Assertions.assertEquals(DEVICE_Y, pointer.getDeviceY());

        // A press comes with the position of the device.
        Assertions.assertTrue(pointer.recordButton(createPress(PointerButton.LEFT)));
        Assertions.assertFalse(pointer.isWritten());
        Assertions.assertEquals(DEVICE_X, pointer.getX());
        Assertions.assertEquals(DEVICE_Y, pointer.getY());
    }

    @Test
    void record_button_should_refuse_events_while_another_button_bit_is_set() {
        MousePointer pointer = new MousePointer();

        Assertions.assertTrue(pointer.recordButton(createPress(PointerButton.LEFT)));
        Assertions.assertEquals(MousePointer.LEFT_BIT, pointer.getButtons());
        Assertions.assertFalse(pointer.recordButton(createPress(PointerButton.RIGHT)));
        Assertions.assertFalse(pointer.recordButton(createRelease(PointerButton.RIGHT)));
        Assertions.assertEquals(MousePointer.LEFT_BIT, pointer.getButtons());

        // A written bit of another button refuses the release as well, and the button stays held.
        pointer.setButtons(MousePointer.LEFT_BIT | MousePointer.MIDDLE_BIT);

        Assertions.assertFalse(pointer.recordButton(createRelease(PointerButton.LEFT)));
        Assertions.assertEquals(MousePointer.LEFT_BIT | MousePointer.MIDDLE_BIT, pointer.getButtons());

        pointer.setButtons(MousePointer.LEFT_BIT);

        Assertions.assertTrue(pointer.recordButton(createRelease(PointerButton.LEFT)));
        Assertions.assertEquals(0, pointer.getButtons());
    }

    @Test
    void take_move_should_clear_the_moved_bit_once() {
        MousePointer pointer = new MousePointer();

        Assertions.assertFalse(pointer.takeMove());

        pointer.setButtons(MousePointer.MOVED_BIT | MousePointer.LEFT_BIT);

        // The moved bit is no button and refuses no press.
        Assertions.assertTrue(pointer.recordButton(createPress(PointerButton.LEFT)));
        Assertions.assertTrue(pointer.takeMove());
        Assertions.assertEquals(MousePointer.LEFT_BIT, pointer.getButtons());
        Assertions.assertFalse(pointer.takeMove());
    }

    @Test
    void restored_values_should_hold_a_written_position_or_follow_the_device() {
        MousePointer pointer = new MousePointer();
        StatePart.SavedValues unwritten = pointer.saveValues();

        pointer.store(WRITTEN_X, WRITTEN_Y);

        StatePart.SavedValues written = pointer.saveValues();

        pointer.move(DEVICE_X, DEVICE_Y);
        written.restore();

        Assertions.assertTrue(pointer.isWritten());
        Assertions.assertEquals(WRITTEN_X, pointer.getX());
        Assertions.assertEquals(DEVICE_X, pointer.getDeviceX());

        unwritten.restore();

        Assertions.assertFalse(pointer.isWritten());
        Assertions.assertEquals(DEVICE_X, pointer.getX());
    }
}
