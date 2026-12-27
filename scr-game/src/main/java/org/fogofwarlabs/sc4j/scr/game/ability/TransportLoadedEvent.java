package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a unit is loaded into a transport, before it is hidden in the transport.
 */
public final class TransportLoadedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<TransportLoadedEvent> TYPE = EventType.post("scr.transport-loaded", TransportLoadedEvent.class,
                                                                                       TransportLoadedEvent::new);

    private @Nullable Unit unit;

    /**
     * Creates a {@link TransportLoadedEvent} instance that is not filled.
     */
    private TransportLoadedEvent() {
        this.unit = null;
    }

    /**
     * @return the loaded unit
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
     * @param unit the loaded unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit) {
        this.checkFilling();

        this.unit = unit;
    }
}
