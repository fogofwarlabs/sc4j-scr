package org.fogofwarlabs.sc4j.scr.game.movement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks whether a transport picks a unit up instead of the unit moving to a point by itself. A listener that arranges the pickup sets
 * {@link #setPickupRequired}; the unit then does not move by itself.
 * <p>
 * Every enabled listener is called, also once one arranged a pickup; a listener that arranges one checks {@link #isPickupRequired()} first, so
 * only the first one arranges it.
 */
public final class PickupRequestingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<PickupRequestingEvent> TYPE = EventType.pre("scr.pickup-requesting", PickupRequestingEvent.class,
                                                                                       PickupRequestingEvent::new);

    private @Nullable Unit unit;
    private int positionX;
    private int positionY;

    private boolean pickupRequired;

    /**
     * Creates a {@link PickupRequestingEvent} instance that is not filled.
     */
    private PickupRequestingEvent() {
        this.unit      = null;
        this.positionX = 0;
        this.positionY = 0;

        this.pickupRequired = false;
    }

    /**
     * @return the unit about to move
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
     * @return the x coordinate of the destination
     */
    public int getPositionX() {
        return this.positionX;
    }

    /**
     * @return the y coordinate of the destination
     */
    public int getPositionY() {
        return this.positionY;
    }

    /**
     * @return {@code true} if a listener arranged a pickup and the unit does not move by itself, {@code false} otherwise
     */
    public boolean isPickupRequired() {
        return this.pickupRequired;
    }

    /**
     * Sets whether a transport picks the unit up; a later listener may set it again.
     *
     * @param pickupRequired whether a transport picks the unit up and the unit does not move by itself
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setPickupRequired(boolean pickupRequired) {
        this.checkDispatching();

        this.pickupRequired = pickupRequired;
    }


    /**
     * Fills the event; no pickup is arranged.
     *
     * @param unit      the unit about to move
     * @param positionX the x coordinate of the destination
     * @param positionY the y coordinate of the destination
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, int positionX, int positionY) {
        this.checkFilling();

        this.unit      = unit;
        this.positionX = positionX;
        this.positionY = positionY;

        this.pickupRequired = false;
    }
}
