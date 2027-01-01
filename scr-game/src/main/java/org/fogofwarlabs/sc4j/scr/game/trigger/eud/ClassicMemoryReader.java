package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Reads the classic StarCraft memory layout that SC4J serves from the state of a game ({@link ClassicAddressSpace}). A game has this memory with or
 * without EUD triggers ({@link ClassicMemoryAccess}).
 * <p>
 * The reader offers byte reads that stop at the first DWORD that cannot be read, the reason a DWORD cannot be read, and a search for a byte pattern.
 * No operation changes the game or the address space.
 */
public class ClassicMemoryReader {
    /**
     * The unsigned end of the 32-bit address space.
     */
    private static final long ADDRESS_END = 0x1_0000_0000L;
    /**
     * The maximum number of bytes that a search reads at once.
     */
    private static final int SEARCH_BLOCK_SIZE = 0x10000;

    /**
     * Finds the first occurrence of a pattern of at least one byte in the first bytes of an array.
     *
     * @param bytes   the array
     * @param length  the number of bytes searched
     * @param pattern the pattern
     * @return the index of the first match, or {@code -1} if there is none
     */
    private static int indexOf(byte @NotNull [] bytes, int length, byte @NotNull [] pattern) {
        for (int index = 0; index <= length - pattern.length; index++) {
            if (bytes[index] == pattern[0] && Arrays.equals(bytes, index, index + pattern.length, pattern, 0, pattern.length)) {
                return index;
            }
        }

        return -1;
    }


    private final @NotNull ClassicAddressSpace space;

    /**
     * Creates a {@link ClassicMemoryReader} instance over an address space.
     *
     * @param space the address space
     */
    public ClassicMemoryReader(@NotNull ClassicAddressSpace space) {
        this.space = space;
    }

    /**
     * @return the address space
     */
    @NotNull ClassicAddressSpace getSpace() {
        return this.space;
    }


    /**
     * Reads bytes with the values that the aligned DWORD reads of a trigger condition return, without reporting an access failure. The read stops
     * at the first DWORD that cannot be read ({@link #findRefusal}).
     *
     * @param address     the classic address of the first byte
     * @param destination the receiving array
     * @param offset      the first index written
     * @param length      the number of bytes
     * @return the number of bytes read, {@code length} unless the read stopped
     */
    public int read(int address, byte @NotNull [] destination, int offset, int length) {
        return this.space.readQuietly(address, destination, offset, length);
    }

    /**
     * Finds the reason that the DWORD at an address cannot be read.
     *
     * @param address the classic address of any byte of the aligned DWORD
     * @return the reason, or {@code null} if the DWORD can be read
     */
    public @Nullable ClassicMemoryRefusal findRefusal(int address) {
        try {
            this.space.readStateDword(address & ~ClassicRegion.DWORD_OFFSET_MASK);

            return null;
        } catch (ClassicAccessFailure failure) {
            return ClassicMemoryRefusal.EUD_FAILURE;
        } catch (UnsupportedOperationException exception) {
            return ClassicMemoryRefusal.UNSUPPORTED;
        }
    }

    /**
     * Finds the first occurrence of a byte pattern in a range. Bytes that cannot be read ({@link #read}) are skipped, and a match never spans them.
     *
     * @param pattern the bytes to find, at least one
     * @param from    the unsigned address of the first byte of the range
     * @param to      the unsigned address after the range, at most {@code 0x100000000}
     * @return the unsigned address of the first match that lies completely in the range, or {@code -1} if there is none
     * @throws IllegalArgumentException if the pattern is empty or an end of the range lies outside the 32-bit address space
     */
    public long find(byte @NotNull [] pattern, long from, long to) {
        if (pattern.length == 0) {
            throw Exceptions.newIllegalArgumentException("The pattern to find is empty.");
        }

        if (from < 0 || from > ADDRESS_END || to < 0 || to > ADDRESS_END) {
            throw Exceptions.newIllegalArgumentException("The range from {0} to {1} is not within the 32-bit address space.", from, to);
        }

        // The block starts with the last bytes read before it, so a match may span two blocks and two adjacent regions.
        byte[] block = new byte[pattern.length - 1 + SEARCH_BLOCK_SIZE];
        int carried = 0;
        long position = from;

        while (position < to) {
            long served = this.space.findServedAddress(position);

            if (served < 0 || served >= to) {
                return -1;
            }

            if (served != position) {
                position = served;
                carried  = 0;
            }

            int length = (int) Math.min(SEARCH_BLOCK_SIZE, Math.min(to, this.space.findRegionEnd(position)) - position);
            int count = this.space.readQuietly((int) position, block, carried, length);
            int available = carried + count;
            int match = indexOf(block, available, pattern);

            if (match >= 0) {
                return position - carried + match;
            }

            position += count;

            if (count < length) {
                position = (position & ~ClassicRegion.DWORD_OFFSET_MASK) + Integer.BYTES;
                carried  = 0;
            } else {
                carried = Math.min(available, pattern.length - 1);

                System.arraycopy(block, available - carried, block, 0, carried);
            }
        }

        return -1;
    }
}
