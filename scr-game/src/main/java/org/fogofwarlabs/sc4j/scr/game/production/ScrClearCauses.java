package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.production.ClearCause;
import org.fogofwarlabs.sc4j.engine.production.QueueEntryClearedEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the clear causes of the SC:R production queues ({@link QueueEntryClearedEvent}) beyond the engine's made and cancelled entries.
 */
public final class ScrClearCauses {
    /**
     * The trained unit could not be placed: the unit is cancelled with a full refund and its entry leaves the queue.
     */
    public static final @NotNull ClearCause PLACEMENT_FAILED = new ClearCause("placement-failed");


    private ScrClearCauses() {
    }
}
