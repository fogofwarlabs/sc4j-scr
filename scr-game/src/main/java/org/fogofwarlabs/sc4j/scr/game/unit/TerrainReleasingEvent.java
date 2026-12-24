package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks a dying unit to release what it provides to the terrain around it (for example the ground cover a building spreads), at the point of its
 * death where it stops changing the terrain. A listener releases its part and clears {@link #isReleased()} when a release must be retried before
 * the unit is released; a later listener reads the value an earlier one left.
 */
public final class TerrainReleasingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<TerrainReleasingEvent> TYPE = EventType.pre("scr.terrain-releasing", TerrainReleasingEvent.class,
                                                                                       TerrainReleasingEvent::new);

    private @Nullable Unit unit;

    private boolean released;

    /**
     * Creates a {@link TerrainReleasingEvent} instance that is not filled.
     */
    private TerrainReleasingEvent() {
        this.unit = null;

        this.released = true;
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
     * @return {@code true} if every release so far is finished, {@code false} if one must be retried before the unit is released
     */
    public boolean isReleased() {
        return this.released;
    }

    /**
     * Sets whether every release so far is finished.
     *
     * @param released whether every release so far is finished
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setReleased(boolean released) {
        this.checkDispatching();

        this.released = released;
    }


    /**
     * Fills the event; the terrain counts as released.
     *
     * @param unit the dying unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit) {
        this.checkFilling();

        this.unit = unit;

        this.released = true;
    }
}
