package org.fogofwarlabs.sc4j.scr.game.unit.finder;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks whether one unit blocks the placement of another where a pair of unit kinds is exempt from the layer rule of placement: for example a
 * producer that blocks the air units it produces, although they fly. The placement rule fills whether the units block each other by the layer
 * rule; a listener changes it ({@link #setBlocking}), and a later listener may change it again.
 * <p>
 * Searches between ticks publish the event too, so its listeners change no state and draw no random value.
 */
public final class PlacementExemptingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<PlacementExemptingEvent> TYPE = EventType.pre("scr.placement-exempting", PlacementExemptingEvent.class,
                                                                                         PlacementExemptingEvent::new);

    private @Nullable Unit unit;
    private @Nullable Unit otherUnit;

    private boolean blocking;

    /**
     * Creates a {@link PlacementExemptingEvent} instance that is not filled.
     */
    private PlacementExemptingEvent() {
        this.unit      = null;
        this.otherUnit = null;

        this.blocking = true;
    }

    /**
     * @return the unit being put down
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
     * @return the unit already there
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getOtherUnit() {
        Unit filled = this.otherUnit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return {@code true} if the other unit blocks the unit being put down, {@code false} otherwise
     */
    public boolean isBlocking() {
        return this.blocking;
    }

    /**
     * Sets whether the other unit blocks the unit being put down.
     *
     * @param blocking whether the other unit blocks
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setBlocking(boolean blocking) {
        this.checkDispatching();

        this.blocking = blocking;
    }


    /**
     * Fills the event.
     *
     * @param unit      the unit being put down
     * @param otherUnit the unit already there
     * @param blocking  whether the other unit blocks by the layer rule
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, @NotNull Unit otherUnit, boolean blocking) {
        this.checkFilling();

        this.unit      = unit;
        this.otherUnit = otherUnit;

        this.blocking = blocking;
    }
}
