package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;

/**
 * Holds the visibility bytes of the three replay overlay panels. The display panels create it with every panel hidden.
 */
public final class ReplayOverlay {
    /**
     * The mask of a visibility byte.
     */
    private static final int BYTE_MASK = 0xFF;

    private final int firstPanelVisible;
    private final int secondPanelVisible;
    private final int thirdPanelVisible;

    /**
     * Creates a {@link ReplayOverlay} instance with the given visibility bytes. Each value keeps its low byte.
     *
     * @param firstPanelVisible  the first panel visibility byte
     * @param secondPanelVisible the second panel visibility byte
     * @param thirdPanelVisible  the third panel visibility byte
     */
    public ReplayOverlay(int firstPanelVisible, int secondPanelVisible, int thirdPanelVisible) {
        this.firstPanelVisible  = firstPanelVisible & BYTE_MASK;
        this.secondPanelVisible = secondPanelVisible & BYTE_MASK;
        this.thirdPanelVisible  = thirdPanelVisible & BYTE_MASK;
    }

    /**
     * Checks that all three panels are hidden, so the overlay draws nothing.
     *
     * @throws UnsupportedOperationException if a panel is visible
     */
    public void update() {
        if (this.firstPanelVisible != 0 || this.secondPanelVisible != 0 || this.thirdPanelVisible != 0) {
            throw Exceptions.newUnsupportedOperationException("An active replay overlay requires its asset and draw context.");
        }
    }
}
