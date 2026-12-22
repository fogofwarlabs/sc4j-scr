package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a unit is completed, at the last step of completing a placed unit: after its unit counts, its cloaking and its
 * visibility. The engine {@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitCompletedEvent} comes earlier, when the unit's status gains the
 * completed flag, and for every completion.
 */
public final class ScrUnitCompletedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ScrUnitCompletedEvent> TYPE = EventType.post("scr.unit-completed", ScrUnitCompletedEvent.class,
                                                                                        ScrUnitCompletedEvent::new);

    private @Nullable Unit unit;

    /**
     * Creates a {@link ScrUnitCompletedEvent} instance that is not filled.
     */
    private ScrUnitCompletedEvent() {
        this.unit = null;
    }

    /**
     * @return the completed unit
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
     * @param unit the completed unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit) {
        this.checkFilling();

        this.unit = unit;
    }
}
