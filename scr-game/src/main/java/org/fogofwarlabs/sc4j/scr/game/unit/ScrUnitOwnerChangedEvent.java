package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that the owner change of a unit is finished: after its turret and its speed upgrade flags followed. The engine
 * {@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitOwnerChangedEvent} comes earlier, when the owner BYTE changes.
 */
public final class ScrUnitOwnerChangedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ScrUnitOwnerChangedEvent> TYPE = EventType.post("scr.unit-owner-changed", ScrUnitOwnerChangedEvent.class,
                                                                                           ScrUnitOwnerChangedEvent::new);

    private @Nullable Unit unit;
    private int instructionLimit;

    /**
     * Creates a {@link ScrUnitOwnerChangedEvent} instance that is not filled.
     */
    private ScrUnitOwnerChangedEvent() {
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
