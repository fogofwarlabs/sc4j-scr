package org.fogofwarlabs.screcorder.sample.unitlist;

import org.fogofwarlabs.screcorder.sample.Sample;
import org.jetbrains.annotations.NotNull;

/**
 * Contains unit pool IDs in their visible and hidden traversal order.
 */
public final class UnitListsSample implements Sample {
    private final int @NotNull [] visibleUnitIds;
    private final int @NotNull [] hiddenUnitIds;

    /**
     * Creates a {@link UnitListsSample} instance.
     *
     * @param visibleUnitIds the visible traversal to copy
     * @param hiddenUnitIds  the hidden traversal to copy
     */
    public UnitListsSample(int @NotNull [] visibleUnitIds, int @NotNull [] hiddenUnitIds) {
        this.visibleUnitIds = visibleUnitIds.clone();
        this.hiddenUnitIds  = hiddenUnitIds.clone();
    }


    /**
     * @return a copy of the visible traversal IDs
     */
    public int @NotNull [] getVisibleUnitIds() {
        return this.visibleUnitIds.clone();
    }

    /**
     * @return a copy of the hidden traversal IDs
     */
    public int @NotNull [] getHiddenUnitIds() {
        return this.hiddenUnitIds.clone();
    }

    int @NotNull [] getVisibleStorage() {
        return this.visibleUnitIds;
    }

    int @NotNull [] getHiddenStorage() {
        return this.hiddenUnitIds;
    }
}
