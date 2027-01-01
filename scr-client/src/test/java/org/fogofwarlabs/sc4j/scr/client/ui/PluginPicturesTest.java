package org.fogofwarlabs.sc4j.scr.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that a picture keeps its texture from frame to frame, that the least recently used textures are released above the limit and that a
 * team colour mask does not change the drawn colours.
 */
final class PluginPicturesTest {
    private static final int CANVAS_SIZE = 8;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int RED = 0xFFFF0000;
    private static final int BLUE = 0xFF0000FF;

    /**
     * The size of a picture of 64 MiB; two of them fill the limit.
     */
    private static final int LARGE_SIZE = 4096;

    private static @NotNull Picture createLargePicture() {
        return new Picture(PixelStorage.ofRgba(LARGE_SIZE, LARGE_SIZE, new int[LARGE_SIZE * LARGE_SIZE]));
    }

    @Test
    void picture_should_keep_its_texture_from_frame_to_frame() {
        ImageCanvas canvas = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE);

        try (canvas; PluginPicturesScenario scenario = new PluginPicturesScenario(canvas, canvas.getDevice())) {
            PluginPictures pictures = scenario.getPictures();
            Picture picture = new Picture(PixelStorage.ofRgba(1, 1, new int[]{RED}));
            Texture texture = pictures.getTexture(picture);

            pictures.beginFrame();

            Assertions.assertSame(texture, pictures.getTexture(picture));
            Assertions.assertNotSame(texture, pictures.getTexture(new Picture(PixelStorage.ofRgba(1, 1, new int[]{RED}))));
        }
    }

    @Test
    void textures_above_the_limit_should_be_released_unless_the_frame_uses_them() {
        ImageCanvas canvas = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE);

        try (canvas; PluginPicturesScenario scenario = new PluginPicturesScenario(canvas, canvas.getDevice())) {
            PluginPictures pictures = scenario.getPictures();
            Picture first = createLargePicture();
            Picture second = createLargePicture();
            Texture firstTexture = pictures.getTexture(first);

            pictures.beginFrame();

            Texture secondTexture = pictures.getTexture(second);

            pictures.getTexture(createLargePicture());

            Assertions.assertSame(secondTexture, pictures.getTexture(second));
            Assertions.assertNotSame(firstTexture, pictures.getTexture(first));
        }
    }

    @Test
    void team_mask_should_not_change_the_drawn_colours() {
        ImageCanvas canvas = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE);

        try (canvas; PluginPicturesScenario scenario = new PluginPicturesScenario(canvas, canvas.getDevice())) {
            PixelStorage color = PixelStorage.ofRgba(2, 1, new int[]{RED, BLUE});
            PixelStorage mask = PixelStorage.ofAlpha(2, 1, new byte[]{(byte) 0xFF, (byte) 0x80});
            Picture masked = new Picture(color, mask, 0, 0, 0, 0, 0, 0);

            canvas.begin(CANVAS_SIZE, CANVAS_SIZE);
            canvas.drawTexture(scenario.getPictures().getTexture(masked), 0, 0, 2, 1, WHITE);
            canvas.end();

            Assertions.assertEquals(RED, canvas.getImage().getRGB(0, 0));
            Assertions.assertEquals(BLUE, canvas.getImage().getRGB(1, 0));
        }
    }
}
