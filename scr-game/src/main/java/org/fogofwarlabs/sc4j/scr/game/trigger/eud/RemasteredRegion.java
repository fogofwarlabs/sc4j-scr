package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

/**
 * Translates one range of the memory of the StarCraft: Remastered program to game state. Offsets are relative to the address of the region. The
 * address and the size of a region are multiples of a DWORD.
 */
public interface RemasteredRegion {
    /**
     * The mask of the low BYTE.
     */
    int BYTE_MASK = 0xFF;
    /**
     * The mask of a byte's position inside its aligned DWORD.
     */
    int DWORD_OFFSET_MASK = Integer.BYTES - 1;

    /**
     * @return the address of the first byte ({@link MemoryLayout})
     */
    long getAddress();

    /**
     * @return the size in bytes
     */
    int getSize();


    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    int readByte(int offset);

    /**
     * Reads a little-endian DWORD.
     *
     * @param offset the byte offset of the DWORD, aligned to a DWORD
     * @return the DWORD
     */
    default int readDword(int offset) {
        return this.readByte(offset) | this.readByte(offset + 1) << Byte.SIZE | this.readByte(offset + 2) << 2 * Byte.SIZE |
               this.readByte(offset + 3) << 3 * Byte.SIZE;
    }

    /**
     * Stores one byte, changing the state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    void writeByte(int offset, int value);

    /**
     * Stores a little-endian DWORD, changing the state that holds it.
     *
     * @param offset the byte offset of the DWORD, aligned to a DWORD
     * @param value  the DWORD
     */
    default void writeDword(int offset, int value) {
        for (int index = 0; index < Integer.BYTES; index++) {
            this.writeByte(offset + index, value >>> (index * Byte.SIZE));
        }
    }
}
