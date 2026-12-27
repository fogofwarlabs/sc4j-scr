package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

/**
 * Fills rectangles in interface coordinates, such as the scan rows of a web panel's box.
 */
@FunctionalInterface
public interface RectanglePainter {
    /**
     * Fills an interface rectangle with a colour.
     *
     * @param positionX the interface left
     * @param positionY the interface top
     * @param width     the interface width
     * @param height    the interface height
     * @param color     the packed {@code 0xRRGGBBAA} colour
     */
    void fillRectangle(float positionX, float positionY, float width, float height, int color);
}
