package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies that the star layers follow the camera at their own rates and wrap at the extended view, and where a star is placed.
 */
final class StarScrollTest {
    private static final int VIEW_WIDTH = 640;
    private static final int VIEW_HEIGHT = 480;

    private static final int NEAREST_LAYER = 0;
    private static final int FARTHEST_LAYER = 4;

    /**
     * A camera distance by which the nearest layer moves {@code 9} pixels and the farthest layer {@code 4}.
     */
    private static final int DISTANCE = 64;
    private static final int NEAREST_MOVE = 9;
    private static final int FARTHEST_MOVE = 4;

    @Test
    void steps_move_each_layer_at_its_rate_and_wrap_at_the_extended_view() {
        StarScroll scroll = new StarScroll(VIEW_WIDTH, VIEW_HEIGHT);

        scroll.step(DISTANCE, DISTANCE);

        Assertions.assertEquals(VIEW_WIDTH + StarScroll.MARGIN - NEAREST_MOVE, scroll.getOffsetX(NEAREST_LAYER));
        Assertions.assertEquals(VIEW_HEIGHT + StarScroll.MARGIN - NEAREST_MOVE, scroll.getOffsetY(NEAREST_LAYER));
        Assertions.assertEquals(VIEW_WIDTH + StarScroll.MARGIN - FARTHEST_MOVE, scroll.getOffsetX(FARTHEST_LAYER));

        scroll.step(0, 0);

        Assertions.assertEquals(VIEW_WIDTH + StarScroll.MARGIN, scroll.getOffsetX(NEAREST_LAYER), "the extent itself does not wrap");
    }

    @Test
    void a_jump_keeps_the_signed_remainder() {
        StarScroll scroll = new StarScroll(VIEW_WIDTH, VIEW_HEIGHT);

        scroll.jump(DISTANCE, 0);

        Assertions.assertEquals(-NEAREST_MOVE, scroll.getOffsetX(NEAREST_LAYER));
        Assertions.assertEquals(0, scroll.getOffsetY(NEAREST_LAYER));

        scroll.jump(DISTANCE, 0);

        Assertions.assertEquals(-NEAREST_MOVE, scroll.getOffsetX(NEAREST_LAYER), "the same position moves nothing");
    }

    @Test
    void restored_values_hold_the_offsets_and_the_camera_they_follow() {
        StarScroll scroll = new StarScroll(VIEW_WIDTH, VIEW_HEIGHT);

        scroll.jump(DISTANCE, 0);

        StatePart.SavedValues saved = scroll.saveValues();

        scroll.jump(0, DISTANCE);
        saved.restore();

        Assertions.assertEquals(-NEAREST_MOVE, scroll.getOffsetX(NEAREST_LAYER));
        Assertions.assertEquals(0, scroll.getOffsetY(NEAREST_LAYER));

        scroll.jump(DISTANCE, 0);

        Assertions.assertEquals(-NEAREST_MOVE, scroll.getOffsetX(NEAREST_LAYER));
    }

    @Test
    void a_star_is_placed_in_the_extended_view_and_wraps_past_it() {
        int area = VIEW_WIDTH + StarScroll.MARGIN;

        Assertions.assertEquals(-StarScroll.MARGIN, StarBackground.place(0, area, VIEW_WIDTH, 0));
        Assertions.assertEquals(100 - StarScroll.MARGIN, StarBackground.place(200, 2 * area, VIEW_WIDTH, 0), "a layer is scaled to the view");
        Assertions.assertEquals(area - StarScroll.MARGIN, StarBackground.place(100, area, VIEW_WIDTH, area - 100));
        Assertions.assertEquals(1 - StarScroll.MARGIN, StarBackground.place(100, area, VIEW_WIDTH, area - 99));
    }
}
