package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.scr.game.trigger.eud.MemoryLayout;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.RemasteredRegion;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the bytes of the trigger globals after the pointer to the running record: the unused bytes of {@link MemoryLayout#X64} and the fallback
 * record of the trigger walk ({@link ScrTriggerContext#fallbackRecord}). A write that changes a byte has the record decoded again at its next run.
 */
final class FallbackRecordRegion implements RemasteredRegion {
    private final @NotNull ScrTriggerContext context;

    private final long address;
    private final int size;
    /**
     * The index in {@link ScrTriggerContext#fallbackRecord} of the first byte of the region.
     */
    private final int firstIndex;

    /**
     * Creates a {@link FallbackRecordRegion} instance.
     *
     * @param context the trigger context that holds the record
     * @param layout  the memory layout that gives the place of the record
     */
    FallbackRecordRegion(@NotNull ScrTriggerContext context, @NotNull MemoryLayout layout) {
        this.context = context;

        this.address    = layout.getCurrentRecordAddress() + layout.getPointerSize();
        this.size       = (int) (layout.getTriggerGlobalsEnd() - this.address);
        this.firstIndex = context.fallbackRecord.length - this.size;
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
        return this.context.fallbackRecord[this.firstIndex + offset] & BYTE_MASK;
    }

    /**
     * Stores one byte, changing the state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        int index = this.firstIndex + offset;

        if (this.context.fallbackRecord[index] != (byte) value) {
            this.context.fallbackRecord[index] = (byte) value;

            // Decodes the fallback record again on its next run.
            this.context.emptyTrigger = null;
        }
    }
}
