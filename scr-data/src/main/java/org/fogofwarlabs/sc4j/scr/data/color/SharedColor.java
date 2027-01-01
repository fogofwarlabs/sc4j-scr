package org.fogofwarlabs.sc4j.scr.data.color;

/**
 * Names the colours of {@link ColorTable#SHARED} in the order of the table, which drawing reads directly and not through the palette.
 */
public enum SharedColor {
    /**
     * The colour of the drag box and of update rectangles.
     */
    GREEN(16 / 255f, 252 / 255f, 24 / 255f),
    /**
     * The colour of shadows, of the dim behind a popup and of the shield cells of an SD wireframe without shields.
     */
    BLACK(0, 0, 0),
    /**
     * Red. No drawing reads it.
     */
    RED(1, 0.1f, 0.1f),
    /**
     * The colour the whole screen is multiplied by.
     */
    WHITE(1, 1, 1),
    /**
     * Blue. No drawing reads it.
     */
    BLUE(0.1f, 0.1f, 1),
    /**
     * Dark red. No drawing reads it.
     */
    DARK_RED(108 / 255f, 0, 0);

    private final float red;
    private final float green;
    private final float blue;

    SharedColor(float red, float green, float blue) {
        this.red   = red;
        this.green = green;
        this.blue  = blue;
    }

    /**
     * @return the red channel at the start of a game
     */
    public float getStartRed() {
        return this.red;
    }

    /**
     * @return the green channel at the start of a game
     */
    public float getStartGreen() {
        return this.green;
    }

    /**
     * @return the blue channel at the start of a game
     */
    public float getStartBlue() {
        return this.blue;
    }
}
