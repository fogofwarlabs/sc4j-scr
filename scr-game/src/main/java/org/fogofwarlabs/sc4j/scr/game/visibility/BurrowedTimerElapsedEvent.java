package org.fogofwarlabs.sc4j.scr.game.visibility;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that the order timer of a burrowed unit with a computer record elapsed; the timer is already restarted.
 */
public final class BurrowedTimerElapsedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<BurrowedTimerElapsedEvent> TYPE = EventType.post("scr.burrowed-timer", BurrowedTimerElapsedEvent.class,
                                                                                            BurrowedTimerElapsedEvent::new);

    private @Nullable Unit unit;
    private int instructionLimit;

    /**
     * Creates a {@link BurrowedTimerElapsedEvent} instance that is not filled.
     */
    private BurrowedTimerElapsedEvent() {
        this.unit             = null;
        this.instructionLimit = 0;
    }

    /**
     * @return the burrowed unit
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
     * @param unit             the burrowed unit
     * @param instructionLimit the instruction limit of each animation program run a listener starts
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, int instructionLimit) {
        this.checkFilling();

        this.unit             = unit;
        this.instructionLimit = instructionLimit;
    }
}
