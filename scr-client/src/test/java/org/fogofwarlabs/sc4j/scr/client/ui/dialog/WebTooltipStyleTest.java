package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks the inset of the web pages' tooltip box and that the box fills its rectangle with rounded corners, at the scale of its pages.
 */
final class WebTooltipStyleTest {
    private static final float SCALE = 2.5f;

    private static final float LEFT = 30;
    private static final float TOP = 40;
    private static final float WIDTH = 100;
    private static final float HEIGHT = 50;

    /**
     * The border and the padding in CSS pixels, and the corner radius.
     */
    private static final float INSET = 6;
    private static final float RADIUS = 4;

    /**
     * Draws the box of a style.
     *
     * @param scale the interface units of one CSS pixel
     * @return the filled rectangles as {@code {left, top, width, height}}, in drawing order
     */
    private static @NotNull List<float @NotNull []> drawBox(float scale) {
        List<float[]> fills = new ArrayList<>();
        Canvas canvas = (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class}, (proxy, method, arguments) -> {
            fills.add(new float[]{(float) arguments[0], (float) arguments[1], (float) arguments[2], (float) arguments[3]});

            return null;
        });

        new WebTooltipStyle(scale).draw(canvas, LEFT, TOP, WIDTH, HEIGHT);

        return fills;
    }

    @Test
    void get_inset_should_be_the_border_and_the_padding_in_the_scale() {
        Assertions.assertEquals(INSET, WebTooltipStyle.getInset(1));
        Assertions.assertEquals(INSET * SCALE, WebTooltipStyle.getInset(SCALE));
    }

    @Test
    void draw_should_fill_the_rectangle_with_corners_rounded_in_the_scale() {
        for (float scale : new float[]{1, SCALE}) {
            List<float[]> fills = drawBox(scale);
            float left = Float.MAX_VALUE;
            float top = Float.MAX_VALUE;
            float right = 0;
            float bottom = 0;

            for (float[] fill : fills) {
                left   = Math.min(left, fill[0]);
                top    = Math.min(top, fill[1]);
                right  = Math.max(right, fill[0] + fill[2]);
                bottom = Math.max(bottom, fill[1] + fill[3]);
            }

            Assertions.assertArrayEquals(new float[]{LEFT, TOP, LEFT + WIDTH, TOP + HEIGHT}, new float[]{left, top, right, bottom});
            Assertions.assertArrayEquals(new float[]{LEFT, TOP + RADIUS * scale, 1, HEIGHT - 2 * RADIUS * scale}, fills.getFirst(),
                                         "The straight part of the left border lies between the corners.");
        }
    }
}
