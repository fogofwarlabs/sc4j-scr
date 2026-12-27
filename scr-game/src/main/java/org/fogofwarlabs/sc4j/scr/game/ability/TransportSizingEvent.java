package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks for the transport capacity of a unit; a unit with capacity {@code 0} is no transport. The unit queries fill the space the unit type
 * provides; a listener changes it ({@link #setCapacity}), and a later listener reads the capacity an earlier one left.
 * <p>
 * Queries between ticks publish the event too, so its listeners change no state and draw no random value.
 */
public final class TransportSizingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<TransportSizingEvent> TYPE = EventType.pre("scr.transport-sizing", TransportSizingEvent.class,
                                                                                      TransportSizingEvent::new);

    private @Nullable Unit unit;

    private int capacity;

    /**
     * Creates a {@link TransportSizingEvent} instance that is not filled.
     */
    private TransportSizingEvent() {
        this.unit = null;

        this.capacity = 0;
    }

    /**
     * @return the unit, no hallucination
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
     * @return the transport capacity of the unit
     */
    public int getCapacity() {
        return this.capacity;
    }

    /**
     * Sets the transport capacity of the unit.
     *
     * @param capacity the capacity, {@code 0} for no transport
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setCapacity(int capacity) {
        this.checkDispatching();

        this.capacity = capacity;
    }


    /**
     * Fills the event.
     *
     * @param unit     the unit, no hallucination
     * @param capacity the space the unit type provides
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, int capacity) {
        this.checkFilling();

        this.unit = unit;

        this.capacity = capacity;
    }
}
