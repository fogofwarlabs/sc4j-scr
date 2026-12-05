package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.entity.pool.AllocatedSlotRule;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Orders the free sprite slots as the native sprite pool does, in the links of the pool's free list, and keeps the row list links of the pool's
 * sprites, which share the native sprite's one pair of links with the free list. Sprite indices are zero-based; a free-list link is the slot
 * position (index {@code + 1}), {@link SlotList#NONE} for no sprite, and a row link is the sprite index, {@code -1} for no sprite.
 * <p>
 * The free list is doubly linked with a head and a tail, written as natively: a commit removes the head, links its neighbors to each other, moves
 * the tail back when the head was the tail and clears the slot's links, of the free list and of the row list; a freed slot goes right after the
 * head (the tail when the head was the tail), or becomes head and tail of an empty list with its links unchanged; added slots replace the free list
 * with the first added slot as head and tail, every further one inserted right after the head. The size of the engine free list is not kept. An
 * allocated sprite that a memory write linked in as the first free slot is handed out again ({@link #getAllocatedSlotRule()}).
 */
final class SpriteSlotPolicy extends NativeFreeListPolicy {
    /**
     * The previous sprite of a sprite's row list, {@code -1} for none.
     */
    static final @NotNull ColumnKey<IntColumn> PREVIOUS_ROW_COLUMN = ColumnKey.ofInt("spritePreviousRow", -1, ColumnReset.KEEP);
    /**
     * The next sprite of a sprite's row list, {@code -1} for none.
     */
    static final @NotNull ColumnKey<IntColumn> NEXT_ROW_COLUMN = ColumnKey.ofInt("spriteNextRow", -1, ColumnReset.KEEP);

    /**
     * Inserts a slot right after a linked one; the slot becomes the tail when the linked one was the tail.
     *
     * @param freeSlots the free list
     * @param linked    the slot to insert after
     * @param index     the slot to insert
     */
    private static void insertAfter(@NotNull SlotList freeSlots, int linked, int index) {
        if (freeSlots.getLast() == linked) {
            freeSlots.setLast(index);
        }

        int following = freeSlots.getNext(linked);

        freeSlots.setPrevious(index, linked);
        freeSlots.setNext(index, following);

        if (following != SlotList.NONE) {
            freeSlots.setPrevious(following, index);
        }

        freeSlots.setNext(linked, index);
    }

    private @Nullable IntColumn previousRows;
    private @Nullable IntColumn nextRows;

    /**
     * Creates a {@link SpriteSlotPolicy} instance for one pool, before the pool creates its columns.
     */
    SpriteSlotPolicy() {
        this.previousRows = null;
        this.nextRows     = null;
    }

    /**
     * @return {@link AllocatedSlotRule#REUSE}: a sprite that a map's memory write linked into the free list is handed out again when it is the first free slot, staying allocated in its place with the next generation
     */
    @Override
    public @NotNull AllocatedSlotRule getAllocatedSlotRule() {
        return AllocatedSlotRule.REUSE;
    }


    /**
     * Called when the columns of a new pool are created with their defaults, before {@link #initialize}: keeps the row list link columns of the
     * pool's sprites, which a commit clears.
     *
     * @param columns the columns of the pool, the definition's columns of the kind and then the declared ones
     * @throws IllegalArgumentException if the pool lacks a row list link column
     */
    @Override
    public void onColumnsCreated(@NotNull ColumnTable columns) {
        this.previousRows = columns.get(PREVIOUS_ROW_COLUMN);
        this.nextRows     = columns.get(NEXT_ROW_COLUMN);
    }

    /**
     * Unlinks the first free slot when an allocation commits it: the head becomes the slot's next link, the neighbors are linked to each other
     * through both links, the tail moves to the slot's previous link when the slot was the tail, and the slot's links of the free list and of the
     * row list are cleared.
     *
     * @param freeSlots the free list
     * @param index     the first free slot
     * @throws IllegalStateException if no pool created the columns of this policy
     */
    @Override
    public void unlink(@NotNull SlotList freeSlots, int index) {
        int previous = freeSlots.getPrevious(index);
        int next = freeSlots.getNext(index);

        freeSlots.setFirst(next);

        if (freeSlots.getLast() == index) {
            freeSlots.setLast(previous);
        }

        if (previous != SlotList.NONE) {
            freeSlots.setNext(previous, next);
        }

        if (next != SlotList.NONE) {
            freeSlots.setPrevious(next, previous);
        }

        freeSlots.setNext(index, SlotList.NONE);
        freeSlots.setPrevious(index, SlotList.NONE);

        IntColumn previousRowLinks = this.previousRows;
        IntColumn nextRowLinks = this.nextRows;

        if (previousRowLinks == null || nextRowLinks == null) {
            throw Exceptions.newIllegalStateException("The sprite slot policy has no pool yet.");
        }

        previousRowLinks.set(index - 1, -1);
        nextRowLinks.set(index - 1, -1);
    }

    /**
     * Links a freed slot into the free list: right after the head, becoming the tail when the head was the tail; into an empty list the slot
     * becomes head and tail with its links unchanged.
     *
     * @param freeSlots the free list
     * @param index     the freed slot, not linked
     */
    @Override
    public void release(@NotNull SlotList freeSlots, int index) {
        int first = freeSlots.getFirst();

        if (first == SlotList.NONE) {
            freeSlots.setFirst(index);
            freeSlots.setLast(index);

            return;
        }

        insertAfter(freeSlots, first, index);
    }

    /**
     * Replaces the free list with added slots: the first one becomes head and tail without links, then every further one is inserted right after
     * the head, so the list runs from the first added slot to the last one in descending order and the second added slot is the tail. The slots
     * of the previous free list stay free and unlinked from the head.
     *
     * @param freeSlots  the free list
     * @param firstIndex the first added slot, the previous capacity plus one
     * @param lastIndex  the last added slot, the new capacity
     */
    @Override
    public void append(@NotNull SlotList freeSlots, int firstIndex, int lastIndex) {
        freeSlots.setPrevious(firstIndex, SlotList.NONE);
        freeSlots.setNext(firstIndex, SlotList.NONE);
        freeSlots.setFirst(firstIndex);
        freeSlots.setLast(firstIndex);

        for (int index = firstIndex + 1; index <= lastIndex; index++) {
            insertAfter(freeSlots, firstIndex, index);
        }
    }
}
