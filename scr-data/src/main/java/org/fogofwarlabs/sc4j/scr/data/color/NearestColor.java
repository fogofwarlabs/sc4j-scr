package org.fogofwarlabs.sc4j.scr.data.color;

/**
 * Names the interface colours that a game draws with a palette entry, in the order of {@link ColorTable#NEAREST}. The entry is the one nearest to
 * the target colour when the game starts ({@link ColorTables#load}).
 */
public enum NearestColor {
    /**
     * The gray levels, from white to black.
     */
    WHITE(0xFFFFFF),
    GRAY_E0(0xE0E0E0),
    GRAY_D0(0xD0D0D0),
    GRAY_C0(0xC0C0C0),
    GRAY_B0(0xB0B0B0),
    GRAY_A0(0xA0A0A0),
    GRAY_90(0x909090),
    GRAY_80(0x808080),
    GRAY_70(0x707070),
    GRAY_60(0x606060),
    GRAY_50(0x505050),
    GRAY_40(0x404040),
    GRAY_30(0x303030),
    GRAY_20(0x202020),
    GRAY_10(0x101010),
    BLACK(0x000000),
    /**
     * The border of a tooltip.
     */
    BLUE(0x004BE3),
    /**
     * The minimap colour of allied units.
     */
    YELLOW(0xFFFF4F),
    /**
     * The minimap colour of the local player's units.
     */
    GREEN(0x00E32B),
    /**
     * Dark green. No drawing reads it.
     */
    DARK_GREEN(0x007115),
    /**
     * The minimap colour of enemy units.
     */
    RED(0xCF0000),
    /**
     * Orange, purple, brown and pink. No drawing reads them.
     */
    ORANGE(0xFF9218),
    PURPLE(0x5A18BA),
    BROWN(0x5C3C24),
    PINK(0xDC54AE),
    /**
     * The minimap colour of resources.
     */
    CYAN(0x00FFFF);

    private final int target;

    NearestColor(int target) {
        this.target = target;
    }

    /**
     * @return the packed {@code 0xRRGGBB} target colour
     */
    public int getTarget() {
        return this.target;
    }
}
