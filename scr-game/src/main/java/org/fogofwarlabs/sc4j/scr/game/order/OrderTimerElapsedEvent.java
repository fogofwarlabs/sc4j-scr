package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that the order timer of a unit elapsed and its timed order runs: after the timer restarted and before the spell target flags
 * are cleared.
 */
public final class OrderTimerElapsedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<OrderTimerElapsedEvent> TYPE = EventType.post("scr.order-timer", OrderTimerElapsedEvent.class,
                                                                                         OrderTimerElapsedEvent::new);

    private @Nullable Unit unit;

    /**
     * Creates a {@link OrderTimerElapsedEvent} instance that is not filled.
     */
    private OrderTimerElapsedEvent() {
        this.unit = null;
    }

    /**
     * @return the unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getUnit() {
        Unit filled = this.unit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param unit the unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit) {
        this.checkFilling();

        this.unit = unit;
    }
}
