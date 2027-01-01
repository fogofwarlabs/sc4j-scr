package org.fogofwarlabs.sc4j.scr.data.format.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads pictures of palette indices.
 */
public final class IndexedPictureUtils {
    /**
     * Copies the palette indices of a one-frame picture of known size, such as an indexed PCX table.
     *
     * @param picture the picture
     * @param width   the expected width in pixels
     * @param height  the expected height in pixels
     * @return the row-major palette indices
     * @throws IOException if the picture has other dimensions
     */
    public static byte @NotNull [] copyIndices(@NotNull SpriteSheet picture, int width, int height) throws IOException {
        SpriteLayout layout = picture.getLayout();
        SpriteFrame frame = layout.getFrameCount() == 1 ? layout.getFrame(0) : null;

        if (layout.getBoxWidth() != width || layout.getBoxHeight() != height || frame == null || frame.getWidth() != width ||
            frame.getHeight() != height) {
            throw Exceptions.newIOException("Unexpected indexed PCX dimensions or encoding.");
        }

        byte[] result = new byte[width * height];

        ((PixelStorage) picture.getLayer(LayerRoles.COLOR).getStorage()).copyBytes(frame.getAtlasX(), frame.getAtlasY(), width, height, result, 0);

        return result;
    }

    private IndexedPictureUtils() {
    }
}
