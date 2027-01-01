package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerScores;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Translates one range of classic addresses to game state. Offsets are relative to the base. The byte layout exists only at this interface;
 * a region need not keep its bytes in memory.
 * <p>
 * A region is a part of the state snapshot of its address space ({@link ClassicAddressSpace#writeSnapshot}): a region that shows the state of
 * a game part writes nothing, since that part writes its own state, and a region with state of its own (emulation storage, shadows of host
 * values, links) writes that state. The state hash of the address space ({@link ClassicAddressSpace#contributeStateHash}) holds the same state of
 * each region ({@link #contributeStateHash}); the state that follows the machine, a whole region ({@link #isMachineState()}) or a part of its own
 * state, is in the full pass only.
 */
public interface ClassicRegion extends SnapshotContributor {
    /**
     * The mask of the low BYTE.
     */
    int BYTE_MASK = 0xFF;
    /**
     * The mask of a byte's position inside its aligned DWORD.
     */
    int DWORD_OFFSET_MASK = Integer.BYTES - 1;

    /**
     * @return the classic base address
     */
    int getBase();

    /**
     * @return the size in bytes
     */
    int getSize();

    /**
     * Returns whether the address space accepts writes without calling the region or changing its state. The answer stays the same for the
     * life of the region; the address space reads it when the region is added.
     *
     * @return {@code true} if writes are ignored, {@code false} otherwise
     */
    default boolean isWriteIgnored() {
        return false;
    }

    /**
     * Returns whether the region ignores a DWORD write that changes the byte at an offset. Unlike {@link #isWriteIgnored()}, the result can depend
     * on the offset and on the current state of the game.
     *
     * @param offset the byte offset, below {@link #getSize()}, in a DWORD that the region can read
     * @return {@code true} if the write is ignored, {@code false} otherwise
     */
    default boolean isWriteIgnored(int offset) {
        return this.isWriteIgnored();
    }

    /**
     * Returns whether the region's bytes are plain memory: reading them has no effect, and a DWORD read at any offset and a
     * range read give what the byte reads give.
     *
     * @return {@code true} if the region's bytes are plain memory, {@code false} otherwise
     */
    default boolean isPlainMemory() {
        return false;
    }

    /**
     * Returns the size of the range the region serves to the access after one it served: an address in that range stays with the region although
     * another region starts there ({@link ClassicAddressSpace}). Past {@link #getSize()} the region reads {@code 0} and drops writes. The answer
     * stays the same for the life of the region; the address space reads it when the region is added.
     *
     * @return the size in bytes, {@link #getSize()} for a region that no other region starts in
     */
    default int getReach() {
        return this.getSize();
    }

    /**
     * Returns the array that holds the region's bytes from offset {@code 0} when every read of the region gives the bytes the array holds at
     * that moment: the address space then reads aligned DWORDs from the array instead of calling {@link #readDword}. Writes still go through
     * the region. The array stays the same for the life of the region; the address space reads it when the region is added.
     *
     * @return the array the region's reads give, which callers only read, or {@code null} if reads go through the region
     */
    default byte @Nullable [] getPlainBytes() {
        return null;
    }

    /**
     * Returns whether the region is served from the emulation's own storage: zero-initialized memory, a write-protected value or the emulation's
     * own node bytes, which no game state holds and a memory source may serve instead ({@link ClassicMemorySource}).
     *
     * @return {@code true} if the region is emulation storage, {@code false} otherwise
     */
    default boolean isEmulatorStorage() {
        return false;
    }

    /**
     * Returns whether the whole region follows the machine: each machine places it or fills it from its own local player or game information. The
     * shared pass of the state hash leaves such a region out, the full pass holds it ({@link ClassicAddressSpace#contributeStateHash}).
     *
     * @return {@code true} if the region follows the machine, {@code false} otherwise
     */
    default boolean isMachineState() {
        return false;
    }

    /**
     * Returns a count that grows with every write that changes the region's bytes, for regions that track their changes so
     * readers can keep what they derived from unchanged bytes ({@link #findChangeSince}).
     *
     * @return the change count, or {@code -1} if the region does not track changes
     */
    default long getChangeCount() {
        return -1;
    }


    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    int readByte(int offset);

    /**
     * Stores one byte, changing the domain state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     * @throws UnsupportedOperationException if the region, or this part of it, rejects writes
     */
    void writeByte(int offset, int value);

    /**
     * Finds the first byte of a range that may have changed after a change count of {@link #getChangeCount()} was
     * observed; a region may answer a byte before the first change, never one after it.
     *
     * @param offset      the first byte offset, with {@code length} bytes inside the region
     * @param length      the number of bytes, at least {@code 1}
     * @param changeCount a change count observed earlier
     * @return the index in the range of that byte, or {@code -1} only if the range surely holds the bytes it held then; {@code 0} for untracked regions
     */
    default int findChangeSince(int offset, int length, long changeCount) {
        return 0;
    }

    /**
     * Copies a range of bytes, as consecutive {@link #readByte} calls do; regions backed by a byte array override it.
     *
     * @param offset            the first byte offset, with {@code length} bytes inside the region
     * @param destination       the receiving array
     * @param destinationOffset the first index written
     * @param length            the number of bytes
     */
    default void read(int offset, byte @NotNull [] destination, int destinationOffset, int length) {
        for (int index = 0; index < length; index++) {
            destination[destinationOffset + index] = (byte) this.readByte(offset + index);
        }
    }

    /**
     * Reads an aligned little-endian DWORD; regions whose domain values are DWORDs override it to read them whole.
     *
     * @param offset the byte offset of the DWORD, with four bytes inside the region
     * @return the DWORD
     */
    default int readDword(int offset) {
        return this.readByte(offset) | this.readByte(offset + 1) << Byte.SIZE | this.readByte(offset + 2) << 2 * Byte.SIZE |
               this.readByte(offset + 3) << 3 * Byte.SIZE;
    }

    /**
     * Reads the unsigned byte at an offset from the aligned DWORD that holds it ({@link #readDword}), for regions whose
     * domain values are DWORDs.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    default int readByteFromDword(int offset) {
        return this.readDword(offset & ~DWORD_OFFSET_MASK) >>> ((offset & DWORD_OFFSET_MASK) * Byte.SIZE) & BYTE_MASK;
    }

    /**
     * Stores one byte into the aligned DWORD that holds it: reads the DWORD ({@link #readDword}), replaces the byte and
     * stores the DWORD ({@link #writeDword}), for regions whose domain values are DWORDs.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    default void writeByteToDword(int offset, int value) {
        int shift = (offset & DWORD_OFFSET_MASK) * Byte.SIZE;
        int previous = this.readDword(offset & ~DWORD_OFFSET_MASK);

        this.writeDword(offset & ~DWORD_OFFSET_MASK, LittleEndianUtils.replaceByte(previous, shift, value));
    }

    /**
     * Stores a little-endian DWORD; regions whose domain values are DWORDs override it to store them whole.
     *
     * @param offset the byte offset of the DWORD, with four bytes inside the region
     * @param value  the DWORD
     */
    default void writeDword(int offset, int value) {
        for (int index = 0; index < Integer.BYTES; index++) {
            this.writeByte(offset + index, value >>> (index * Byte.SIZE));
        }
    }

    /**
     * Computes the DWORD an unmasked SetDeaths modification of an aligned DWORD stores ({@link #writeModified}). Set To stores the amount without
     * reading the current value; other modifiers read and modify it. A region that stores the amount whatever the modifier overrides this method.
     *
     * @param offset   the byte offset of the DWORD, with four bytes inside the region
     * @param modifier the trigger modifier ({@link TriggerModifiers})
     * @param amount   the amount
     * @return the DWORD
     */
    default int computeModified(int offset, int modifier, int amount) {
        return modifier == TriggerModifiers.SET_TO ? amount : PlayerScores.modify(this.readDword(offset), modifier, amount);
    }

    /**
     * Applies an unmasked SetDeaths modification to an aligned DWORD: stores the DWORD of {@link #computeModified}.
     *
     * @param offset   the byte offset of the DWORD, with four bytes inside the region
     * @param modifier the trigger modifier ({@link TriggerModifiers})
     * @param amount   the amount
     */
    default void writeModified(int offset, int modifier, int amount) {
        this.writeDword(offset, this.computeModified(offset, modifier, amount));
    }


    /**
     * Mixes the region's own state, which {@link #writeSnapshot} writes, into the state hash, as the pass of a scope holds it.
     * <p>
     * A region that shows the state of a game part mixes nothing; a region with state of its own overrides this method. State that each machine
     * fills from its own local player or game information is machine state, which a region mixes only in the full pass. A region that follows the
     * machine as a whole ({@link #isMachineState()}) is part of the full pass only.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    default void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
    }

    /**
     * Writes this part of the simulation state.
     *
     * @param writer the writer of the snapshot
     * @implSpec Writes nothing.
     */
    @Override
    default void writeSnapshot(@NotNull StateSnapshotWriter writer) {
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     * @implSpec Reads nothing.
     */
    @Override
    default void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
    }
}
