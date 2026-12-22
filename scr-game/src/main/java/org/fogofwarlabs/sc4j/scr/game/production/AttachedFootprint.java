package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;

/**
 * Describes a second footprint that comes with a building's site ({@link ScrPlacementRules#findAttachedFootprint}): the footprint of a building
 * type, centered at an offset from the site's center.
 * <p>
 * Positions are world units. An attached footprint is immutable.
 */
public final class AttachedFootprint {
    private final @NotNull UnitType type;

    private final int offsetX;
    private final int offsetY;

    /**
     * Creates an {@link AttachedFootprint} instance.
     *
     * @param type    the building type whose footprint is attached
     * @param offsetX the x offset of the attached footprint's center from the site's center
     * @param offsetY the y offset of the attached footprint's center from the site's center
     */
    public AttachedFootprint(@NotNull UnitType type, int offsetX, int offsetY) {
        this.type = type;

        this.offsetX = offsetX;
        this.offsetY = offsetY;
    }

    /**
     * @return the building type whose footprint is attached
     */
    public @NotNull UnitType getType() {
        return this.type;
    }

    /**
     * @return the x offset of the attached footprint's center from the site's center
     */
    public int getOffsetX() {
        return this.offsetX;
    }

    /**
     * @return the y offset of the attached footprint's center from the site's center
     */
    public int getOffsetY() {
        return this.offsetY;
    }


    /**
     * Returns the x coordinate of the attached footprint's center for a site.
     *
     * @param siteX the x coordinate of the site's center
     * @return the x coordinate of the attached footprint's center
     */
    public int getCenterX(int siteX) {
        return siteX + this.offsetX;
    }

    /**
     * Returns the y coordinate of the attached footprint's center for a site.
     *
     * @param siteY the y coordinate of the site's center
     * @return the y coordinate of the attached footprint's center
     */
    public int getCenterY(int siteY) {
        return siteY + this.offsetY;
    }

    /**
     * @return the type and the offset, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.type + " at " + this.offsetX + "," + this.offsetY;
    }
}
