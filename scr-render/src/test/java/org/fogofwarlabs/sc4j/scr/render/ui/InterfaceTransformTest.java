package org.fogofwarlabs.sc4j.scr.render.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.Affine2;
import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.CanvasState;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the transforms of interface pixels applied to a screen canvas map an interface point where the interface mapping puts the
 * transformed point.
 */
final class InterfaceTransformTest {
    private static final float SCALE = 1.5f;
    private static final float OFFSET_X = 10;
    private static final float OFFSET_Y = 20;
    private static final float DELTA = 1e-3f;

    /**
     * A point in interface pixels.
     */
    private static final float POINT_X = 7;
    private static final float POINT_Y = -3;

    /**
     * Maps interface pixels with {@link #SCALE} and the offset {@link #OFFSET_X}, {@link #OFFSET_Y}.
     */
    private static final class TestTransform implements InterfaceTransform {
        @Override
        public float getScale() {
            return SCALE;
        }

        @Override
        public float getLogicalWidth() {
            return ORIGINAL_WIDTH;
        }

        @Override
        public float toScreenX(float x) {
            return OFFSET_X + x * SCALE;
        }

        @Override
        public float toScreenY(float y) {
            return OFFSET_Y + y * SCALE;
        }
    }

    /**
     * Keeps the transform of the following drawing and draws nothing.
     */
    private static final class TransformCanvas implements Canvas {
        private final @NotNull Affine2 transform;

        private TransformCanvas() {
            this.transform = new Affine2();
        }

        @Override
        public void begin(int width, int height) {
        }

        @Override
        public int getWidth() {
            return 0;
        }

        @Override
        public int getHeight() {
            return 0;
        }

        @Override
        public @NotNull CanvasState save() {
            return () -> {
            };
        }

        @Override
        public void translate(float x, float y) {
            this.transform.translate(x, y);
        }

        @Override
        public void scale(float x, float y) {
            this.transform.scale(x, y);
        }

        @Override
        public void rotate(float radians) {
            this.transform.rotate(radians);
        }

        @Override
        public void transform(@NotNull Affine2 transform) {
            this.transform.concatenate(transform);
        }

        @Override
        public void setClip(int x, int y, int width, int height) {
        }

        @Override
        public float getOpacity() {
            return 1;
        }

        @Override
        public void setOpacity(float opacity) {
        }

        @Override
        public @NotNull BlendMode getBlendMode() {
            return BlendMode.ALPHA_COVERAGE;
        }

        @Override
        public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors, @NotNull TextureSampling sampling) {
            throw Exceptions.newUnsupportedOperationException("The test canvas uploads no textures.");
        }

        @Override
        public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
        }

        @Override
        public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                                float left, float top, float right, float bottom,
                                int color) {
        }

        @Override
        public void fillRectangle(float x, float y, float width, float height, int color) {
        }

        @Override
        public void drawRectangle(float x, float y, float width, float height, float thickness, int color) {
        }

        @Override
        public void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color) {
        }

        @Override
        public void end() {
        }
    }

    private static void assertMapsAs(@NotNull InterfaceTransform mapping, @NotNull TransformCanvas screen, @NotNull Affine2 expected) {
        float screenX = mapping.toScreenX(POINT_X);
        float screenY = mapping.toScreenY(POINT_Y);

        Assertions.assertEquals(mapping.toScreenX(expected.transformX(POINT_X, POINT_Y)), screen.transform.transformX(screenX, screenY), DELTA);
        Assertions.assertEquals(mapping.toScreenY(expected.transformY(POINT_X, POINT_Y)), screen.transform.transformY(screenX, screenY), DELTA);
    }

    @Test
    void translate_moves_by_interface_pixels() {
        InterfaceTransform mapping = new TestTransform();
        TransformCanvas screen = new TransformCanvas();

        InterfaceTransform.translate(mapping, screen, 4, 6);

        assertMapsAs(mapping, screen, new Affine2().translate(4, 6));
    }

    @Test
    void scale_rotate_and_transform_turn_about_the_interface_origin() {
        InterfaceTransform mapping = new TestTransform();
        TransformCanvas screen = new TransformCanvas();
        Affine2 applied = new Affine2(1, 0.5f, 3, 0, 1, -2);

        InterfaceTransform.translate(mapping, screen, 4, 6);
        InterfaceTransform.rotate(mapping, screen, (float) Math.PI / 3);
        InterfaceTransform.scale(mapping, screen, 2, 0.5f);
        InterfaceTransform.transform(mapping, screen, applied);

        assertMapsAs(mapping, screen, new Affine2().translate(4, 6).rotate((float) Math.PI / 3).scale(2, 0.5f).concatenate(applied));
    }
}
