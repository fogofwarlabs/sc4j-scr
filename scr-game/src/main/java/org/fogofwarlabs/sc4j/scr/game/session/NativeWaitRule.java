package org.fogofwarlabs.sc4j.scr.game.session;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * The native rule of the waiting-for-players dialog: the countdown never holds. It counts down from its full count, or from two less than the
 * last count when the previous dialog closed less than two minutes before, one second per second, to zero, at which a person may drop the
 * awaited players.
 */
public final class NativeWaitRule implements WaitRule {
    /**
     * Creates a {@link NativeWaitRule} instance.
     */
    public NativeWaitRule() {
    }

    /**
     * Tells whether the countdown holds at its count.
     *
     * @param links        the connection states of the awaited players and observers
     * @param waitedMillis the time since the last receive that took every turn, in milliseconds
     * @return {@code false} always: the countdown counts down
     */
    @Override
    public boolean holdsCountdown(@NotNull List<@NotNull WaitingLink> links, long waitedMillis) {
        return false;
    }
}
