package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.production.QueueEntry;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads one slot of a producer's native build queue for the {@link ScrProductionSystem}: the slot counts from the producer's queue index
 * ({@link Unit#getBuildQueueIndex()}), wrapping at {@link Unit#BUILD_QUEUE_SLOTS}. The native queue keeps no target, so an entry is aimed at
 * nothing. An entry names its slot, so a reader keeps it only until the producer's queue changes. Only the production system creates entries;
 * readers get them as {@link QueueEntry}s ({@link ScrProductionSystem#getQueueEntries}).
 */
final class ScrQueueEntry implements QueueEntry {
    private static final int HASH_MULTIPLIER = 31;

    private final @NotNull ScrProductionSystem production;

    private final @NotNull Unit producer;
    private final int slot;

    /**
     * Creates a {@link ScrQueueEntry} instance for one slot of a producer's queue.
     *
     * @param production the production system that reads the queue
     * @param producer   the producing unit
     * @param slot       the queue slot, counted from the queue index
     */
    ScrQueueEntry(@NotNull ScrProductionSystem production, @NotNull Unit producer, int slot) {
        this.production = production;

        this.producer = producer;
        this.slot     = slot;
    }

    /**
     * @return the producing unit whose queue holds the entry
     */
    @Override
    public @NotNull Unit getProducer() {
        return this.producer;
    }

    /**
     * @return the queue slot of the entry, {@code 0} for the entry in progress
     */
    @Override
    public int getSlot() {
        return this.slot;
    }

    /**
     * @return the unit type the entry makes
     * @throws IndexOutOfBoundsException if the producer's queue no longer reaches the slot
     * @throws IllegalStateException     if the production system is not attached
     */
    @Override
    public @NotNull UnitType getType() {
        return this.production.getQueuedType(this.producer, this.slot);
    }

    /**
     * @return {@link OrderTarget#NONE}: the native queue keeps no target
     */
    @Override
    public @NotNull OrderTarget getTarget() {
        return OrderTarget.NONE;
    }

    /**
     * Checks whether the entry is one of a production system's.
     *
     * @param system the production system
     * @return {@code true} if the system created the entry, {@code false} otherwise
     */
    boolean isOf(@NotNull ScrProductionSystem system) {
        return this.production == system;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an entry of the same production system, producer and slot, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ScrQueueEntry entry && entry.production == this.production && entry.producer == this.producer &&
               entry.slot == this.slot;
    }

    /**
     * @return the hash of the producer and the slot
     */
    @Override
    public int hashCode() {
        return HASH_MULTIPLIER * this.producer.hashCode() + this.slot;
    }

    /**
     * @return the producer and the slot, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "(unit " + this.producer.getIndex() + ", slot " + this.slot + ")";
    }
}
