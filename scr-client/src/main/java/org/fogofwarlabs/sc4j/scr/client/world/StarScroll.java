package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.StarFieldFile;
import org.jetbrains.annotations.NotNull;

/**
 * Holds how far the layers of the star background ({@link StarFieldFile}) are scrolled. The layers follow the camera, the nearer ones faster, and
 * wrap at the view extended by {@value #MARGIN} pixels. A scroll step keeps the offsets between {@code 0} and that extent; a camera jump of any
 * distance leaves the remainder of the extent, which is negative after a jump past the start.
 * <p>
 * The offsets belong to the client's display and carry over from game to game.
 */
public final class StarScroll implements StatePart {
    /**
     * The pixels by which the wrapped area exceeds the view on each axis.
     */
    public static final int MARGIN = 8;

    /**
     * The offset units of one pixel as a shift.
     */
    private static final int UNIT_SHIFT = 8;
    /**
     * The offset units a layer moves by for each map pixel of the camera, the nearest layer first.
     */
    private static final int @NotNull [] RATES = {0x24, 0x1F, 0x1A, 0x15, 0x10};

    private static int calculateLimit(int viewExtent) {
        return (viewExtent + MARGIN) << UNIT_SHIFT;
    }

    private static int step(int offset, int amount, int limit) {
        int moved = offset + amount;

        if (amount > 0 && moved > limit) {
            return moved - limit;
        }

        return amount < 0 && moved < 0 ? moved + limit : moved;
    }

    private final int @NotNull [] offsetsX;
    private final int @NotNull [] offsetsY;

    private int limitX;
    private int limitY;

    private int cameraX;
    private int cameraY;

    /**
     * Creates a {@link StarScroll} instance at the start of every layer, with the camera at the map's top-left corner.
     *
     * @param viewWidth  the view width in interface pixels
     * @param viewHeight the view height in interface pixels
     */
    public StarScroll(int viewWidth, int viewHeight) {
        this.offsetsX = new int[RATES.length];
        this.offsetsY = new int[RATES.length];

        this.limitX = calculateLimit(viewWidth);
        this.limitY = calculateLimit(viewHeight);

        this.cameraX = 0;
        this.cameraY = 0;
    }

    /**
     * @param layer the layer index
     * @return the layer's offset across in whole pixels
     */
    public int getOffsetX(int layer) {
        return this.offsetsX[layer] >> UNIT_SHIFT;
    }

    /**
     * @param layer the layer index
     * @return the layer's offset down in whole pixels
     */
    public int getOffsetY(int layer) {
        return this.offsetsY[layer] >> UNIT_SHIFT;
    }

    /**
     * Sets the size of the view, which the layers wrap at from the next move on.
     *
     * @param viewWidth  the view width in interface pixels
     * @param viewHeight the view height in interface pixels
     */
    public void setViewSize(int viewWidth, int viewHeight) {
        this.limitX = calculateLimit(viewWidth);
        this.limitY = calculateLimit(viewHeight);
    }


    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the offsets of the layers and the position of the camera they follow. The size of the view stays as it is.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        int[] savedOffsetsX = this.offsetsX.clone();
        int[] savedOffsetsY = this.offsetsY.clone();

        int savedCameraX = this.cameraX;
        int savedCameraY = this.cameraY;

        return () -> {
            System.arraycopy(savedOffsetsX, 0, this.offsetsX, 0, savedOffsetsX.length);
            System.arraycopy(savedOffsetsY, 0, this.offsetsY, 0, savedOffsetsY.length);

            this.cameraX = savedCameraX;
            this.cameraY = savedCameraY;
        };
    }

    /**
     * Scrolls the layers for a camera that was set to a position; nothing moves for the position it has.
     *
     * @param x the map x of the view's left edge
     * @param y the map y of the view's top edge
     */
    public void jump(int x, int y) {
        for (int layer = 0; layer < RATES.length; layer++) {
            this.offsetsX[layer] = (this.offsetsX[layer] + RATES[layer] * (this.cameraX - x)) % this.limitX;
            this.offsetsY[layer] = (this.offsetsY[layer] + RATES[layer] * (this.cameraY - y)) % this.limitY;
        }

        this.cameraX = x;
        this.cameraY = y;
    }

    /**
     * Scrolls the layers for a scroll step of the camera to a position.
     *
     * @param x the map x of the view's left edge
     * @param y the map y of the view's top edge
     */
    public void step(int x, int y) {
        for (int layer = 0; layer < RATES.length; layer++) {
            this.offsetsX[layer] = step(this.offsetsX[layer], RATES[layer] * (this.cameraX - x), this.limitX);
            this.offsetsY[layer] = step(this.offsetsY[layer], RATES[layer] * (this.cameraY - y), this.limitY);
        }

        this.cameraX = x;
        this.cameraY = y;
    }
}
