package org.fogofwarlabs.sc4j.scr.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.GrpSheetUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Holds one SD frame of an engine {@link SpriteSheet} on the sheet's full frame box: the palette indices and the coverage of the
 * frame rectangle at its place, zero elsewhere.
 * <p>
 * The coverage marks the nonzero pixels: in a sheet imported from a GRP, palette index {@code 0} is transparent
 * ({@link GrpSheetUtils}).
 */
public final class ClassicFrame {
    /**
     * Creates a {@link ClassicFrame} instance of one frame of a sheet.
     *
     * @param sheet      the sprite sheet, an indexed one
     * @param frameIndex the frame index
     * @return the created {@link ClassicFrame} instance
     * @throws IndexOutOfBoundsException if the sheet has no such frame
     * @throws IllegalArgumentException  if the sheet has no colour layer or the frame leaves the frame box
     * @throws IllegalStateException     if the colour layer stores packed colours or compressed blocks
     */
    public static @NotNull ClassicFrame of(@NotNull SpriteSheet sheet, int frameIndex) {
        SpriteLayout layout = sheet.getLayout();
        SpriteFrame frame = layout.getFrame(frameIndex);
        int width = layout.getBoxWidth();
        int height = layout.getBoxHeight();

        if (!(sheet.getLayer(LayerRoles.COLOR).getStorage() instanceof PixelStorage indices)) {
            throw Exceptions.newIllegalStateException("The colour layer stores compressed blocks.");
        }

        if (frame.getX() < 0 || frame.getY() < 0 || frame.getX() + frame.getWidth() > width || frame.getY() + frame.getHeight() > height) {
            throw Exceptions.newIllegalArgumentException("The frame {0} leaves the {1}x{2} frame box.", frameIndex, width, height);
        }

        byte[] pixels = new byte[width * height];
        byte[] coverage = new byte[pixels.length];

        for (int row = 0; row < frame.getHeight(); row++) {
            int destination = (frame.getY() + row) * width + frame.getX();

            indices.copyBytes(frame.getAtlasX(), frame.getAtlasY() + row, frame.getWidth(), 1, pixels, destination);

            for (int column = 0; column < frame.getWidth(); column++) {
                coverage[destination + column] = pixels[destination + column] == 0 ? 0 : (byte) 1;
            }
        }

        return new ClassicFrame(frame.getX(), frame.getY(), width, height, frame.getWidth(), frame.getHeight(), pixels, coverage);
    }


    private final int xOffset;
    private final int yOffset;

    private final int width;
    private final int height;

    private final int frameWidth;
    private final int frameHeight;

    private final byte @NotNull [] pixels;
    private final byte @NotNull [] coverage;

    private ClassicFrame(int xOffset, int yOffset,
                         int width, int height,
                         int frameWidth, int frameHeight,
                         byte @NotNull [] pixels, byte @NotNull [] coverage) {
        this.xOffset = xOffset;
        this.yOffset = yOffset;

        this.width  = width;
        this.height = height;

        this.frameWidth  = frameWidth;
        this.frameHeight = frameHeight;

        this.pixels   = pixels;
        this.coverage = coverage;
    }

    /**
     * @return the left of the frame rectangle in the frame box
     */
    public int getXOffset() {
        return this.xOffset;
    }

    /**
     * @return the top of the frame rectangle in the frame box
     */
    public int getYOffset() {
        return this.yOffset;
    }

    /**
     * @return the frame box width
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the frame box height
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the frame rectangle width
     */
    public int getFrameWidth() {
        return this.frameWidth;
    }

    /**
     * @return the frame rectangle height
     */
    public int getFrameHeight() {
        return this.frameHeight;
    }

    /**
     * @return the palette indices of the frame box in row-major order
     */
    public byte @NotNull [] getPixels() {
        return this.pixels;
    }

    /**
     * @return the coverage of the frame box, {@code 1} for a drawn pixel and {@code 0} for a transparent one
     */
    public byte @NotNull [] getCoverage() {
        return this.coverage;
    }
}
