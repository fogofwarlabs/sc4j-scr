package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Announces that a building is destroyed, in its death before its hangar, nuclear and Nydus links are destroyed.
 */
public final class BuildingDestroyedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<BuildingDestroyedEvent> TYPE = EventType.post("scr.building-destroyed", BuildingDestroyedEvent.class,
                                                                                         BuildingDestroyedEvent::new);

    private @Nullable Unit unit;

    /**
     * Creates a {@link BuildingDestroyedEvent} instance that is not filled.
     */
    private BuildingDestroyedEvent() {
        this.unit = null;
    }

    /**
     * @return the destroyed building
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
     * @param unit the destroyed building
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit unit) {
        this.checkFilling();

        this.unit = unit;
    }
}
