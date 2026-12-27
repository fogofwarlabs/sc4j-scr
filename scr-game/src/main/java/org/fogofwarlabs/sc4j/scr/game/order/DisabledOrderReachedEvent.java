package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a disabled unit, or an immobile unit that cannot attack, runs its main order: before the rest of the main order runs.
 */
public final class DisabledOrderReachedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<DisabledOrderReachedEvent> TYPE = EventType.post("scr.disabled-order", DisabledOrderReachedEvent.class,
                                                                                            DisabledOrderReachedEvent::new);

    private @Nullable Unit unit;

    /**
     * Creates a {@link DisabledOrderReachedEvent} instance that is not filled.
     */
    private DisabledOrderReachedEvent() {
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
