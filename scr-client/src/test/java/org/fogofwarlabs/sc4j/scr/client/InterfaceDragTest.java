package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks the drags of the game interface in a pointer capture: which release ends the minimap drag, the selection box and the camera drag,
 * that the minimap drag follows the pointer and the camera drag the client's pointer, and that a cancelled selection box selects nothing. The
 * minimap drag and the selection box keep the pointer in their area, the camera drag does not.
 */
final class InterfaceDragTest {
    private static final float START_X = 100.0f;
    private static final float START_Y = 80.0f;
    private static final float MOVED_X = 130.0f;
    private static final float MOVED_Y = 60.0f;

    /**
     * A pointer position in the logical units of the layers' pointer capture, which the camera drag does not read.
     */
    private static final float LOGICAL_X = 7.0f;
    private static final float LOGICAL_Y = 9.0f;

    /**
     * The area of a drag, and the area after the interface moved.
     */
    private static final @NotNull PointerClip AREA = PointerClip.of(10.0f, 20.0f, 140.0f, 150.0f);
    private static final @NotNull PointerClip MOVED_AREA = PointerClip.of(30.0f, 40.0f, 160.0f, 170.0f);

    /**
     * Holds the client's pointer the camera drag reads, in framebuffer pixels.
     */
    private static final class TestPointer implements CameraPanDrag.Pointer {
        private float x;
        private float y;

        private TestPointer() {
            this.x = 0.0f;
            this.y = 0.0f;
        }

        @Override
        public float getX() {
            return this.x;
        }

        @Override
        public float getY() {
            return this.y;
        }

        private void moveTo(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    /**
     * @param button the button
     * @return a release of the button without modifiers
     */
    private static @NotNull InputEvent release(@NotNull PointerButton button) {
        return InputEvent.createButtonReleased(button, 0, START_X, START_Y);
    }

    @Test
    void minimap_drag_follows_the_pointer_until_a_left_or_right_release() {
        int[] follows = new int[1];
        MinimapDrag drag = new MinimapDrag(() -> follows[0]++, () -> null);
        PointerCapture capture = new PointerCapture();

        capture.begin(drag);
        Assertions.assertFalse(capture.handleInput(InputEvent.createPointerMoved(MOVED_X, MOVED_Y)), "a move is not taken");
        Assertions.assertEquals(1, follows[0]);

        Assertions.assertTrue(capture.handleInput(release(PointerButton.MIDDLE)), "the capture takes every release");
        Assertions.assertSame(drag, capture.findDrag(), "a middle release does not end the minimap drag");

        Assertions.assertTrue(capture.handleInput(release(PointerButton.RIGHT)));
        Assertions.assertFalse(capture.isCaptured(), "a right release ends the minimap drag");

        capture.begin(drag);
        Assertions.assertTrue(capture.handleInput(release(PointerButton.LEFT)));
        Assertions.assertFalse(capture.isCaptured(), "a left release ends the minimap drag");
    }

    @Test
    void minimap_drag_and_selection_box_keep_the_pointer_in_their_current_area() {
        PointerClip[] area = {AREA};
        PointerCapture capture = new PointerCapture();

        for (PointerDrag drag : List.of(new MinimapDrag(() -> {
        }, () -> area[0]), new SelectionBoxDrag(event -> {
        }, () -> {
        }, () -> area[0]))) {
            area[0] = AREA;
            capture.begin(drag);

            Assertions.assertEquals(AREA, capture.findClip());

            area[0] = MOVED_AREA;

            Assertions.assertEquals(MOVED_AREA, capture.findClip(), "the area may move during the drag");

            area[0] = null;

            Assertions.assertNull(capture.findClip(), "a drag without an area leaves the pointer free");

            area[0] = AREA;
            capture.handleInput(release(PointerButton.LEFT));

            Assertions.assertNull(capture.findClip(), "the end of the drag frees the pointer");
        }

        CameraPanDrag pan = new CameraPanDrag((horizontal, vertical) -> {
        }, new TestPointer());

        pan.start(PointerButton.MIDDLE);
        capture.begin(pan);

        Assertions.assertNull(capture.findClip(), "the camera drag leaves the pointer free");
    }

    @Test
    void camera_drag_pans_against_the_client_pointer_and_ends_on_its_own_button() {
        List<float[]> pans = new ArrayList<>();
        TestPointer pointer = new TestPointer();
        CameraPanDrag drag = new CameraPanDrag((horizontal, vertical) -> pans.add(new float[]{horizontal, vertical}), pointer);
        PointerCapture capture = new PointerCapture();

        pointer.moveTo(START_X, START_Y);
        drag.start(PointerButton.MIDDLE);
        capture.begin(drag);

        Assertions.assertFalse(capture.handleInput(InputEvent.createPointerMoved(LOGICAL_X, LOGICAL_Y)), "a move is not taken");
        Assertions.assertTrue(pans.isEmpty(), "a pointer that did not move does not pan");

        pointer.moveTo(MOVED_X, MOVED_Y);
        capture.handleInput(InputEvent.createPointerMoved(LOGICAL_X, LOGICAL_Y));

        Assertions.assertEquals(1, pans.size(), "the drag follows the client's pointer, not the units of the capture's moves");
        Assertions.assertEquals(START_X - MOVED_X, pans.getFirst()[0]);
        Assertions.assertEquals(START_Y - MOVED_Y, pans.getFirst()[1]);

        Assertions.assertTrue(capture.handleInput(release(PointerButton.LEFT)));
        Assertions.assertSame(drag, capture.findDrag(), "the left button does not end the camera drag");

        Assertions.assertTrue(capture.handleInput(release(PointerButton.MIDDLE)));
        Assertions.assertFalse(capture.isCaptured(), "the release of the starting button ends the camera drag");

        drag.start(PointerButton.RIGHT);
        capture.begin(drag);
        capture.handleInput(release(PointerButton.MIDDLE));

        Assertions.assertSame(drag, capture.findDrag(), "a right-button camera drag goes on after a middle release");

        capture.handleInput(release(PointerButton.RIGHT));

        Assertions.assertFalse(capture.isCaptured());
    }

    @Test
    void selection_box_selects_on_the_left_release_and_a_cancel_selects_nothing() {
        List<InputEvent> selections = new ArrayList<>();
        int[] closes = new int[1];
        SelectionBoxDrag drag = new SelectionBoxDrag(selections::add, () -> closes[0]++, () -> null);
        PointerCapture capture = new PointerCapture();

        capture.begin(drag);
        Assertions.assertTrue(capture.handleInput(release(PointerButton.RIGHT)));
        Assertions.assertTrue(selections.isEmpty(), "a right release does not select");
        Assertions.assertSame(drag, capture.findDrag());

        InputEvent left = release(PointerButton.LEFT);

        Assertions.assertTrue(capture.handleInput(left));
        Assertions.assertEquals(List.of(left), selections, "the left release selects with the box");
        Assertions.assertFalse(capture.isCaptured());
        Assertions.assertEquals(0, closes[0]);

        capture.begin(drag);
        capture.cancel();
        Assertions.assertEquals(1, closes[0], "a cancel closes the box");
        Assertions.assertEquals(1, selections.size(), "a cancelled box selects nothing");

        Assertions.assertFalse(capture.handleInput(release(PointerButton.LEFT)), "a release after the cancel is not the box's");
        Assertions.assertEquals(1, selections.size());
    }
}
