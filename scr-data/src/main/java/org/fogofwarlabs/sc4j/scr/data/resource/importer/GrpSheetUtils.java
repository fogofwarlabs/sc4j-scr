package org.fogofwarlabs.sc4j.scr.data.resource.importer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SheetLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasPacker;
import org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasPlan;
import org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasRequest;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Imports a GRP file as an engine {@link SpriteSheet}: the GRP canvas is the frame box with its anchor at the center
 * ({@code width / 2}, {@code height / 2}), each GRP frame is one {@link SpriteFrame} of its encoded rectangle, and the
 * decoded palette indices are one {@link LayerRoles#COLOR} layer of
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.PixelFormat#INDEXED_8} pixels, the frame rectangles packed by an
 * {@link AtlasPacker}.
 * <p>
 * Palette index {@code 0} is transparent: the RLE runs of every installed GRP cover exactly its nonzero pixels. Frames
 * that share their line data in the GRP (the low {@code 31} bits of the frame data offset, with the same rectangle size)
 * share one atlas rectangle, so a renderer recognizes a repeated frame by {@link SpriteFrame#hasSamePixels}.
 * The sheet has no team colour mask and no shadow: SC:R draws them with remapping palettes and draw functions.
 */
public final class GrpSheetUtils {
    /**
     * The {@code 31} low bits of a GRP frame data offset, which tell whether two frames share their line data.
     */
    private static final int FRAME_DATA_OFFSET_MASK = 0x7FFFFFFF;
    /**
     * The divisor that halves the canvas size to its center.
     */
    private static final int HALF_DIVISOR = 2;
    /**
     * The bits of a rectangle size in the frame sharing key, above the data offset.
     */
    private static final int SIZE_BITS = 16;
    /**
     * The largest atlas width and height in pixels.
     */
    private static final int ATLAS_MAXIMUM_EXTENT = 16384;

    /**
     * Creates a {@link SpriteSheet} instance of every frame of a GRP file.
     *
     * @param file the GRP file
     * @return the created {@link SpriteSheet} instance
     * @throws IOException if the canvas is empty, a frame leaves the canvas or cannot be decoded, or the frames do not fit an atlas
     */
    public static @NotNull SpriteSheet createSheet(@NotNull GrpFile file) throws IOException {
        if (file.getWidth() < 1 || file.getHeight() < 1) {
            throw Exceptions.newIOException("The GRP canvas is empty: {0}x{1}", file.getWidth(), file.getHeight());
        }

        int frameCount = file.getFrameCount();
        List<AtlasRequest> requests = new ArrayList<>(frameCount);

        for (int frameIndex = 0; frameIndex < frameCount; frameIndex++) {
            int left = file.getFrameXOffset(frameIndex);
            int top = file.getFrameYOffset(frameIndex);
            int width = file.getFrameWidth(frameIndex);
            int height = file.getFrameHeight(frameIndex);
            long sharingKey = (long) (file.getFrameDataOffset(frameIndex) & FRAME_DATA_OFFSET_MASK) << SIZE_BITS << SIZE_BITS |
                              (long) width << SIZE_BITS | height;

            if (left < 0 || top < 0 || left + width > file.getWidth() || top + height > file.getHeight()) {
                throw Exceptions.newIOException("The GRP frame {0} leaves the {1}x{2} canvas.", frameIndex, file.getWidth(), file.getHeight());
            }

            requests.add(new AtlasRequest(width, height, sharingKey));
        }

        AtlasPlan plan;

        try {
            plan = new AtlasPacker(ATLAS_MAXIMUM_EXTENT, ATLAS_MAXIMUM_EXTENT, 1, 0).pack(requests);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The GRP frames do not fit an atlas: {0}", exception.getMessage());
        }

        byte[] atlas = new byte[plan.getWidth() * plan.getHeight()];
        Set<Object> copiedKeys = new HashSet<>();
        SpriteLayout.Builder layout = SpriteLayout.builder(file.getWidth(), file.getHeight(), plan.getWidth(), plan.getHeight())
                                                  .setAnchor(file.getWidth() / HALF_DIVISOR, file.getHeight() / HALF_DIVISOR);

        for (int frameIndex = 0; frameIndex < frameCount; frameIndex++) {
            int left = file.getFrameXOffset(frameIndex);
            int top = file.getFrameYOffset(frameIndex);
            int width = file.getFrameWidth(frameIndex);
            int height = file.getFrameHeight(frameIndex);
            int atlasX = plan.getX(frameIndex);
            int atlasY = plan.getY(frameIndex);

            if (copiedKeys.add(requests.get(frameIndex).getContentKey())) {
                byte[] canvas = file.decodeFrame(frameIndex).getPixels();

                for (int row = 0; row < height; row++) {
                    System.arraycopy(canvas, (top + row) * file.getWidth() + left, atlas, (atlasY + row) * plan.getWidth() + atlasX, width);
                }
            }

            layout.addFrame(new SpriteFrame(left, top, width, height, atlasX, atlasY));
        }

        PixelStorage pixels = PixelStorage.ofIndexed(plan.getWidth(), plan.getHeight(), atlas);

        return new SpriteSheet(layout.build(), List.of(SheetLayer.of(LayerRoles.COLOR, pixels)));
    }

    private GrpSheetUtils() {
    }
}
