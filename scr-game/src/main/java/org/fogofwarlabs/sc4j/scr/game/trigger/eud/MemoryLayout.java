package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.scr.data.color.ColorTable;
import org.jetbrains.annotations.NotNull;

/**
 * Names the StarCraft: Remastered programs whose memory a trigger can reach past its own tables ({@link RemasteredAddressSpace}), and provides
 * the addresses of that memory, the address arithmetic, the pointer size and the start values of the program.
 * <p>
 * In the classic address space ({@link ClassicAddressSpace}) the wireframe buffers and the status panel table depend on the program.
 * <p>
 * Every address is a byte offset from the start of the program image of build {@code 1.23.10.13515}.
 */
public enum MemoryLayout {
    /**
     * The 32-bit program: addresses wrap at 32 bits.
     */
    X86(Integer.BYTES, 0xFFFFFFFFL,
        0xB7EC00L, 0x10126DCL,
        0xDB8690L, 0xDB90A0L,
        0xDB8704L, 0xDB870CL, 0xDB8714L, 0xDB8734L, 0xDB873CL,
        0xDBCB90L,
        0xBA9068L, 0xDCB608L, 0xDCB730L, 0xB95F40L, 0xDB20B8L, 0xB308A8L, 0xB3CA58L),
    /**
     * The 64-bit program: the index of a table element is read unsigned.
     */
    X64(Long.BYTES, -1L,
        0xE41400L, 0x138F934L,
        0x10B0D30L, 0x10B17B0L,
        0x10B0E08L, 0x10B0E10L, 0x10B0E18L, 0x10B0E38L, 0x10B0E40L,
        0x10B55D0L,
        0xE7E040L, 0x10C4560L, 0x10C46A0L, 0xE61BE8L, 0x10A4658L, 0xDDF288L, 0xDEF7E8L);

    private static final @NotNull StormCrypt STORM_CRYPT = new StormCrypt();

    private final int pointerSize;
    private final long addressMask;

    private final long zeroedDataAddress;
    private final long zeroedDataEnd;

    private final long triggerGlobalsAddress;
    private final long triggerGlobalsEnd;

    private final long playerResultsAddress;
    private final long waitingAddress;
    private final long waitTimersAddress;
    private final long initiallyActiveAddress;
    private final long currentRecordAddress;

    private final long cryptTableAddress;

    private final long paletteAddress;
    private final long textColorsAddress;
    private final long nearestColorsAddress;
    private final long circleColorsAddress;
    private final long wireframeColorsAddress;
    private final long tintAddress;
    private final long sharedColorsAddress;

    MemoryLayout(int pointerSize, long addressMask,
                 long zeroedDataAddress, long zeroedDataEnd,
                 long triggerGlobalsAddress, long triggerGlobalsEnd,
                 long playerResultsAddress, long waitingAddress, long waitTimersAddress, long initiallyActiveAddress, long currentRecordAddress,
                 long cryptTableAddress,
                 long paletteAddress, long textColorsAddress, long nearestColorsAddress, long circleColorsAddress, long wireframeColorsAddress,
                 long tintAddress, long sharedColorsAddress) {
        this.pointerSize = pointerSize;
        this.addressMask = addressMask;

        this.zeroedDataAddress = zeroedDataAddress;
        this.zeroedDataEnd     = zeroedDataEnd;

        this.triggerGlobalsAddress = triggerGlobalsAddress;
        this.triggerGlobalsEnd     = triggerGlobalsEnd;

        this.playerResultsAddress   = playerResultsAddress;
        this.waitingAddress         = waitingAddress;
        this.waitTimersAddress      = waitTimersAddress;
        this.initiallyActiveAddress = initiallyActiveAddress;
        this.currentRecordAddress   = currentRecordAddress;

        this.cryptTableAddress = cryptTableAddress;

        this.paletteAddress         = paletteAddress;
        this.textColorsAddress      = textColorsAddress;
        this.nearestColorsAddress   = nearestColorsAddress;
        this.circleColorsAddress    = circleColorsAddress;
        this.wireframeColorsAddress = wireframeColorsAddress;
        this.tintAddress            = tintAddress;
        this.sharedColorsAddress    = sharedColorsAddress;
    }

    /**
     * @return the size of a pointer in bytes
     */
    public int getPointerSize() {
        return this.pointerSize;
    }

    /**
     * @return the address of the first byte of the writable data that is zero when the program starts, aligned to a DWORD
     */
    public long getZeroedDataAddress() {
        return this.zeroedDataAddress;
    }

    /**
     * @return the address after the last byte of the writable data that is zero when the program starts, aligned to a DWORD
     */
    public long getZeroedDataEnd() {
        return this.zeroedDataEnd;
    }

    /**
     * @return the address of the pending result bytes of players {@code 0}-{@code 7}
     */
    public long getPlayerResultsAddress() {
        return this.playerResultsAddress;
    }

    /**
     * @return the address of the waiting bytes of players {@code 0}-{@code 7}
     */
    public long getWaitingAddress() {
        return this.waitingAddress;
    }

    /**
     * @return the address of the wait DWORDs of players {@code 0}-{@code 7}
     */
    public long getWaitTimersAddress() {
        return this.waitTimersAddress;
    }

    /**
     * @return the address of the initially active bytes of players {@code 0}-{@code 7}
     */
    public long getInitiallyActiveAddress() {
        return this.initiallyActiveAddress;
    }

    /**
     * @return the address of the pointer to the running trigger record, which follows the initially active bytes
     */
    public long getCurrentRecordAddress() {
        return this.currentRecordAddress;
    }

    /**
     * @return the address after the fallback record of the trigger walk, the last of the trigger globals
     */
    public long getTriggerGlobalsEnd() {
        return this.triggerGlobalsEnd;
    }

    /**
     * Returns the address of the first byte of a table of the colours the program draws with.
     *
     * @param table the colour table
     * @return the address
     */
    public long getColorTableAddress(@NotNull ColorTable table) {
        return switch (table) {
            case PALETTE -> this.paletteAddress;
            case TEXT -> this.textColorsAddress;
            case NEAREST -> this.nearestColorsAddress;
            case CIRCLES -> this.circleColorsAddress;
            case WIREFRAME -> this.wireframeColorsAddress;
            case TINT -> this.tintAddress;
            case SHARED -> this.sharedColorsAddress;
        };
    }

    /**
     * Tests whether an address lies in the trigger globals: the cycle countdown, the current player, the record lists, the clock countdowns, the
     * values of the players, the pointer to the running record and the fallback record.
     *
     * @param address the address
     * @return {@code true} if the address lies in the trigger globals, {@code false} otherwise
     */
    public boolean isTriggerGlobal(long address) {
        return address >= this.triggerGlobalsAddress && address < this.triggerGlobalsEnd;
    }

    /**
     * Computes the address of a table element for any index: {@link #X86} wraps at 32 bits, {@link #X64} reads the index unsigned.
     *
     * @param tableAddress the address of the table
     * @param index        the element index, any value
     * @param elementSize  the size of an element in bytes
     * @return the address of the element
     */
    public long getElementAddress(long tableAddress, int index, int elementSize) {
        return tableAddress + Integer.toUnsignedLong(index) * elementSize & this.addressMask;
    }

    /**
     * Returns the value that a DWORD of the zeroed data holds when a map starts: the Storm crypt table at its place, else {@code 0}.
     *
     * @param address the address of the DWORD, aligned to a DWORD
     * @return the DWORD
     */
    public int getStartDword(long address) {
        long index = (address - this.cryptTableAddress) / Integer.BYTES;

        return address >= this.cryptTableAddress && index < StormCrypt.TABLE_SIZE ? STORM_CRYPT.getTableDword((int) index) : 0;
    }
}
