package org.fogofwarlabs.sc4j.scr.game.extension;

/**
 * A mouse wheel movement of the local player over the map that a game plugin sees ({@link ScrInputPlugin#onMouseWheelInput}), with the map position
 * under the pointer.
 */
public final class ScrMouseWheelInput {
    private final double delta;
    private final int modifiers;

    private final int mapX;
    private final int mapY;

    /**
     * Creates a {@link ScrMouseWheelInput} instance.
     *
     * @param delta     the movement in wheel notches, positive away from the user
     * @param modifiers the held modifier keys ({@link ScrInputModifiers} bits)
     * @param mapX      the map X under the pointer in map pixels
     * @param mapY      the map Y under the pointer in map pixels
     */
    public ScrMouseWheelInput(double delta, int modifiers, int mapX, int mapY) {
        this.delta     = delta;
        this.modifiers = modifiers;

        this.mapX = mapX;
        this.mapY = mapY;
    }

    /**
     * @return the movement in wheel notches, positive away from the user; a touchpad or a smooth wheel gives fractions
     */
    public double getDelta() {
        return this.delta;
    }

    /**
     * @return the held modifier keys ({@link ScrInputModifiers} bits)
     */
    public int getModifiers() {
        return this.modifiers;
    }

    /**
     * @return the map X under the pointer in map pixels
     */
    public int getMapX() {
        return this.mapX;
    }

    /**
     * @return the map Y under the pointer in map pixels
     */
    public int getMapY() {
        return this.mapY;
    }
}
