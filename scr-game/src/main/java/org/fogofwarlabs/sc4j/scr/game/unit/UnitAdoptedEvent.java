package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a unit has a new owner: after its new owner's unit counts, the order targets that became allied are cleared and the
 * building power is refreshed, before its turret follows. The engine {@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitOwnerChangedEvent}
 * comes earlier, when the owner BYTE changes.
 */
public final class UnitAdoptedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitAdoptedEvent> TYPE = EventType.post("scr.unit-adopted", UnitAdoptedEvent.class, UnitAdoptedEvent::new);

    private @Nullable Unit unit;
    private int instructionLimit;

    /**
     * Creates a {@link UnitAdoptedEvent} instance that is not filled.
     */
    private UnitAdoptedEvent() {
        this.unit             = null;
        this.instructionLimit = 0;
    }

    /**
     * @return the unit with its new owner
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
     * @return the instruction limit of each animation program run a listener starts
     */
    public int getInstructionLimit() {
        return this.instructionLimit;
    }


    /**
     * Fills the event.
     *
     * @param unit             the unit with its new owner
     * @param instructionLimit the instruction limit of each animation program run a listener starts
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, int instructionLimit) {
        this.checkFilling();

        this.unit             = unit;
        this.instructionLimit = instructionLimit;
    }
}
