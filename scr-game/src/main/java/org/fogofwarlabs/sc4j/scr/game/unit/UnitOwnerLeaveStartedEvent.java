package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a unit leaves its owner, by death or by an owner change: when its death is requested, again in its death after its gatherers and
 * transported units are released, and first in an owner change. The engine {@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent} comes
 * once, when the dead unit is moved to the dead units, and not for an owner change.
 */
public final class UnitOwnerLeaveStartedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitOwnerLeaveStartedEvent> TYPE = EventType.post("scr.unit-owner-leave-started",
                                                                                             UnitOwnerLeaveStartedEvent.class,
                                                                                             UnitOwnerLeaveStartedEvent::new);

    private @Nullable Unit unit;
    private boolean death;

    /**
     * Creates a {@link UnitOwnerLeaveStartedEvent} instance that is not filled.
     */
    private UnitOwnerLeaveStartedEvent() {
        this.unit  = null;
        this.death = false;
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
     * @return {@code true} if the unit dies, {@code false} if it changes owner
     */
    public boolean isDeath() {
        return this.death;
    }


    /**
     * Fills the event.
     *
     * @param unit  the unit
     * @param death {@code true} if the unit dies, {@code false} if it changes owner
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit, boolean death) {
        this.checkFilling();

        this.unit  = unit;
        this.death = death;
    }
}
