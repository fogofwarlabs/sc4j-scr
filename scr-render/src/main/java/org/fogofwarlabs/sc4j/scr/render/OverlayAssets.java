package org.fogofwarlabs.sc4j.scr.render;

import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.scr.data.format.image.IndexedPictureUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.type.constant.ImageIds;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the palette indices of the health-bar colors and names the selection-circle images.
 * <p>
 * The twenty circle images start at image {@code 561}: ten solid circles {@code o022..o224} followed by ten dashed circles {@code od022..od224}.
 */
public final class OverlayAssets {
    /**
     * The first selection-circle image.
     */
    public static final int FIRST_CIRCLE_IMAGE = ImageIds.SELECTION_CIRCLE_22PIXELS;
    /**
     * The number of selection-circle images, solid and dashed.
     */
    public static final int CIRCLE_IMAGE_COUNT = 20;

    /**
     * The number of {@code thpbar} entries.
     */
    private static final int BAR_COLOR_COUNT = 19;

    /**
     * Creates an {@link OverlayAssets} instance with the {@code 19} health-bar colors of {@code game/thpbar.pcx}.
     *
     * @param resources the resource provider of the installation
     * @return the created {@link OverlayAssets} instance
     * @throws IOException if the table is missing or malformed
     */
    public static @NotNull OverlayAssets load(@NotNull ScrResourceProvider resources) throws IOException {
        SpriteSheet barPicture = resources.load(ResourceTypes.SPRITE_SHEET, ScrResourceKeys.ofPcx("game/thpbar.pcx"));

        return new OverlayAssets(IndexedPictureUtils.copyIndices(barPicture, BAR_COLOR_COUNT, 1));
    }


    private final byte @NotNull [] barIndices;

    private OverlayAssets(byte @NotNull [] barIndices) {
        this.barIndices = barIndices;
    }

    /**
     * @param index the health-bar color index from {@code 0} through {@code 18}
     * @return the palette index of that color
     */
    public int getBarPaletteIndex(int index) {
        return Byte.toUnsignedInt(this.barIndices[index]);
    }
}
