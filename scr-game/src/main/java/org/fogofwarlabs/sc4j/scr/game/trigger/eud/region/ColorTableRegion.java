package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTable;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.MemoryLayout;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.RemasteredRegion;
import org.jetbrains.annotations.NotNull;

/**
 * Writes to a table of the colours of the game. The colours are local state, so the simulation cannot read them.
 */
public final class ColorTableRegion implements RemasteredRegion {
    private final @NotNull ColorTables colors;
    private final @NotNull ColorTable table;

    private final long address;

    /**
     * Creates a {@link ColorTableRegion} instance.
     *
     * @param colors the colours of the game
     * @param table  the table the region writes to
     * @param layout the memory layout that gives the place of the table
     */
    public ColorTableRegion(@NotNull ColorTables colors, @NotNull ColorTable table, @NotNull MemoryLayout layout) {
        this.colors = colors;
        this.table  = table;

        this.address = layout.getColorTableAddress(table);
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
        return this.table.getSize();
    }


    /**
     * Reads the unsigned byte at an offset.
     * <p>
     * Always throws.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return never
     * @throws UnsupportedOperationException always
     */
    @Override
    public int readByte(int offset) {
        throw Exceptions.newUnsupportedOperationException("The simulation cannot read the colour table {0}: byte 0x{1}.",
                                                          this.table, Integer.toHexString(offset));
    }

    /**
     * Stores one byte, changing the state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        this.colors.writeByte(this.table, offset, value);
    }

    /**
     * Stores a little-endian DWORD, changing the state that holds it.
     *
     * @param offset the byte offset of the DWORD, aligned to a DWORD
     * @param value  the DWORD
     */
    @Override
    public void writeDword(int offset, int value) {
        this.colors.writeDword(this.table, offset, value);
    }
}
