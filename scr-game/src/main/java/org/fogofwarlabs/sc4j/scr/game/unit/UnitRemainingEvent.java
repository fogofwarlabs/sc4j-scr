package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks whether a dying unit in the world stays as something else, at the point of its death after it left its owner. A listener that keeps the
 * unit turns it into what remains of it and cancels the event ({@link #setCancelled}); the death then ends there. A listener may change the game
 * here, for example remove the creep of a dying Extractor.
 * <p>
 * Every enabled listener is called, also once one cancelled the event; a listener that keeps the unit checks {@link #isCancelled()} first, so
 * only the first one that keeps it changes it.
 */
public final class UnitRemainingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitRemainingEvent> TYPE = EventType.pre("scr.unit-remaining", UnitRemainingEvent.class,
                                                                                    UnitRemainingEvent::new);

    private @Nullable Unit unit;
    private int instructionLimit;

    private boolean cancelled;

    /**
     * Creates a {@link UnitRemainingEvent} instance that is not filled.
     */
    private UnitRemainingEvent() {
        this.unit             = null;
        this.instructionLimit = 0;

        this.cancelled = false;
    }

    /**
     * @return the dying unit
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
     * @return {@code true} if a listener kept the unit, which ends its death, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * Sets whether the death is cancelled because the unit stays as something else; a later listener may set it again.
     *
     * @param cancelled whether the unit stays in the world
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setCancelled(boolean cancelled) {
        this.checkDispatching();

        this.cancelled = cancelled;
    }


    /**
     * Fills the event and clears the cancellation.
     *
     * @param unit             the dying unit
     * @param instructionLimit the instruction limit of each animation program run a listener starts
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, int instructionLimit) {
        this.checkFilling();

        this.unit             = unit;
        this.instructionLimit = instructionLimit;

        this.cancelled = false;
    }
}
