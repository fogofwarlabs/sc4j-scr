package org.fogofwarlabs.sc4j.scr.data.resource.importer;

import org.fogofwarlabs.sc4j.engine.resource.graphics.FrameProperty;
import org.jetbrains.annotations.NotNull;

/**
 * Declares the frame properties of the HD anim frames that only SC:R reads, and the bits of the frame flags.
 */
public final class ScrFrameProperties {
    /**
     * The flag word of an HD anim frame ({@link #isCanvasPlaced}, {@link #isUnlit}), {@code 0} by default.
     */
    public static final @NotNull FrameProperty<Integer> FLAGS = new FrameProperty<>("flags", Integer.class, 0);

    /**
     * The frame flag of a frame placed by its offset in the anim canvas ({@link #isCanvasPlaced}).
     */
    public static final int CANVAS_PLACED = 1;
    /**
     * The frame flag of a frame without lighting data.
     */
    private static final int UNLIT = 8;

    /**
     * Checks whether a frame is placed by its offset in the anim canvas. A frame without the flag is an SD frame scaled by {@code 4} whose
     * stored offset is the GRP offset; it is drawn from the image's SD map position.
     *
     * @param flags the frame flags ({@link #FLAGS})
     * @return {@code true} if the frame is placed by its canvas offset, {@code false} otherwise
     */
    public static boolean isCanvasPlaced(int flags) {
        return (flags & CANVAS_PLACED) != 0;
    }

    /**
     * Checks whether a frame has no lighting data.
     *
     * @param flags the frame flags ({@link #FLAGS})
     * @return {@code true} if the frame has no lighting data, {@code false} otherwise
     */
    public static boolean isUnlit(int flags) {
        return (flags & UNLIT) != 0;
    }

    private ScrFrameProperties() {
    }
}
