package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.MemoryLayout;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.RemasteredRegion;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the values that the trigger globals hold for players {@code 0}-{@code 7}: the pending result bytes, the waiting bytes, the wait DWORDs and
 * the initially active bytes, in this order.
 */
final class PlayerGlobalsRegion implements RemasteredRegion {
    /**
     * The mask of a player's result byte in the pass results.
     */
    private static final long RESULT_MASK = 0xFF;

    private final @NotNull ScrTriggerContext context;

    private final long address;
    private final int waitingOffset;
    private final int waitTimersOffset;
    private final int initiallyActiveOffset;
    private final int size;

    /**
     * Creates a {@link PlayerGlobalsRegion} instance.
     *
     * @param context the trigger context that holds the values
     * @param layout  the memory layout that gives the places of the values
     */
    PlayerGlobalsRegion(@NotNull ScrTriggerContext context, @NotNull MemoryLayout layout) {
        this.context = context;

        this.address               = layout.getPlayerResultsAddress();
        this.waitingOffset         = (int) (layout.getWaitingAddress() - this.address);
        this.waitTimersOffset      = (int) (layout.getWaitTimersAddress() - this.address);
        this.initiallyActiveOffset = (int) (layout.getInitiallyActiveAddress() - this.address);
        this.size                  = (int) (layout.getCurrentRecordAddress() - this.address);
    }

    /**
     * @return the address of the first byte ({@link MemoryLayout})
     */
    @Override
    public long getAddress() {
        return this.address;
    }

    /**
     * @return the size in bytes
     */
    @Override
    public int getSize() {
        return this.size;
    }


    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    @Override
    public int readByte(int offset) {
        if (offset < this.waitingOffset) {
            return (int) (this.context.playerEvaluationFlags >>> (offset * Byte.SIZE)) & BYTE_MASK;
        }

        if (offset < this.waitTimersOffset) {
            return this.context.waitingPlayers[offset - this.waitingOffset] & BYTE_MASK;
        }

        if (offset < this.initiallyActiveOffset) {
            int index = offset - this.waitTimersOffset;

            return this.context.waitTimers[index / Integer.BYTES] >>> (index % Integer.BYTES * Byte.SIZE) & BYTE_MASK;
        }

        return this.context.initiallyActive[offset - this.initiallyActiveOffset] & BYTE_MASK;
    }

    /**
     * Stores one byte, changing the state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        if (offset < this.waitingOffset) {
            int shift = offset * Byte.SIZE;

            this.context.playerEvaluationFlags = this.context.playerEvaluationFlags & ~(RESULT_MASK << shift) | (long) (value & BYTE_MASK) << shift;
        } else if (offset < this.waitTimersOffset) {
            this.context.waitingPlayers[offset - this.waitingOffset] = (byte) value;
        } else if (offset < this.initiallyActiveOffset) {
            int index = offset - this.waitTimersOffset;
            int player = index / Integer.BYTES;

            this.context.waitTimers[player] = LittleEndianUtils.replaceByte(this.context.waitTimers[player],
                                                                            index % Integer.BYTES * Byte.SIZE, value);
        } else {
            this.context.initiallyActive[offset - this.initiallyActiveOffset] = (byte) value;
        }
    }
}
