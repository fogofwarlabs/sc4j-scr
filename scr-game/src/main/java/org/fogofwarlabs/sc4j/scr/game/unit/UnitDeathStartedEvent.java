package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a unit dies and leaves the systems it provides for: in its death, before it leaves its gatherers, transported units, the
 * unit finder and its production. The engine {@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent} comes later, when the dead
 * unit is moved to the dead units.
 */
public final class UnitDeathStartedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitDeathStartedEvent> TYPE = EventType.post("scr.unit-death-started", UnitDeathStartedEvent.class,
                                                                                        UnitDeathStartedEvent::new);

    private @Nullable Unit unit;

    /**
     * Creates a {@link UnitDeathStartedEvent} instance that is not filled.
     */
    private UnitDeathStartedEvent() {
        this.unit = null;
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
     * Fills the event.
     *
     * @param unit the dying unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit) {
        this.checkFilling();

        this.unit = unit;
    }
}
