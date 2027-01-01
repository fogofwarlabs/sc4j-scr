package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.MemoryLayout;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.RemasteredRegion;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Serves the zeroed data of the StarCraft: Remastered program ({@link MemoryLayout#getZeroedDataAddress()}) as storage that
 * only the triggers read.
 * <p>
 * The region holds only the DWORDs that differ from their start value ({@link MemoryLayout#getStartDword}); the state hash and the state snapshot
 * hold the same DWORDs. The first write to each DWORD is logged.
 */
public final class RemasteredStorageRegion implements RemasteredRegion, SnapshotContributor {
    private static final @NotNull Logger LOGGER = Logger.of(RemasteredStorageRegion.class);

    private final @NotNull MemoryLayout layout;

    /**
     * The DWORDs that differ from their start value, by offset.
     */
    private final @NotNull TreeMap<@NotNull Integer, @NotNull Integer> changes;

    /**
     * The offsets of the DWORDs whose first write is logged.
     */
    private final @NotNull Set<@NotNull Integer> loggedOffsets;

    /**
     * Creates a {@link RemasteredStorageRegion} instance with the start values of a program.
     *
     * @param layout the memory layout of the program
     */
    public RemasteredStorageRegion(@NotNull MemoryLayout layout) {
        this.layout = layout;

        this.changes = new TreeMap<>();

        this.loggedOffsets = new HashSet<>();
    }

    /**
     * @return the address of the first byte ({@link MemoryLayout})
     */
    @Override
    public long getAddress() {
        return this.layout.getZeroedDataAddress();
    }

    /**
     * @return the size in bytes
     */
    @Override
    public int getSize() {
        return (int) (this.layout.getZeroedDataEnd() - this.layout.getZeroedDataAddress());
    }

    /**
     * @return {@code true} if a DWORD differs from its start value, {@code false} otherwise
     */
    public boolean hasChanges() {
        return !this.changes.isEmpty();
    }


    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    @Override
    public int readByte(int offset) {
        return this.readDword(offset & ~DWORD_OFFSET_MASK) >>> ((offset & DWORD_OFFSET_MASK) * Byte.SIZE) & BYTE_MASK;
    }

    /**
     * Reads a little-endian DWORD.
     *
     * @param offset the byte offset of the DWORD, aligned to a DWORD
     * @return the DWORD
     */
    @Override
    public int readDword(int offset) {
        Integer changed = this.changes.get(offset);

        return changed != null ? changed : this.layout.getStartDword(this.getAddress() + offset);
    }

    /**
     * Stores one byte, changing the state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        int dwordOffset = offset & ~DWORD_OFFSET_MASK;

        this.writeDword(dwordOffset, LittleEndianUtils.replaceByte(this.readDword(dwordOffset), (offset & DWORD_OFFSET_MASK) * Byte.SIZE, value));
    }

    /**
     * Stores a little-endian DWORD, changing the state that holds it.
     *
     * @param offset the byte offset of the DWORD, aligned to a DWORD
     * @param value  the DWORD
     */
    @Override
    public void writeDword(int offset, int value) {
        long address = this.getAddress() + offset;

        if (value == this.layout.getStartDword(address)) {
            this.changes.remove(offset);
        } else {
            this.changes.put(offset, value);
        }

        if (this.loggedOffsets.add(offset)) {
            LOGGER.info("TRIGGER MEMORY: a trigger wrote 0x{0} of the {1} program, which SC4J only stores", Long.toHexString(address), this.layout);
        }
    }

    /**
     * Mixes the changed DWORDs with their offsets into the state hash. A region without changes mixes nothing.
     *
     * @param hash the hash being computed
     */
    public void contributeStateHash(@NotNull StateHash hash) {
        for (Map.Entry<Integer, Integer> change : this.changes.entrySet()) {
            hash.mix(change.getKey());
            hash.mix(change.getValue());
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the number of the changed DWORDs, then, if there are any, the memory layout and the offset and the value of each.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.changes.size());

        if (this.changes.isEmpty()) {
            return;
        }

        writer.writeInt(this.layout.ordinal());

        for (Map.Entry<Integer, Integer> change : this.changes.entrySet()) {
            writer.writeInt(change.getKey());
            writer.writeInt(change.getValue());
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, or holds changed DWORDs of another memory layout or outside the region
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int count = reader.readCount(2 * Integer.BYTES);

        this.changes.clear();

        if (count == 0) {
            return;
        }

        if (reader.readInt() != this.layout.ordinal()) {
            throw Exceptions.newIOException("The state snapshot holds trigger memory of another program than {0}.", this.layout);
        }

        for (int index = 0; index < count; index++) {
            int offset = reader.readInt();
            int value = reader.readInt();

            if (offset < 0 || offset >= this.getSize() || (offset & DWORD_OFFSET_MASK) != 0) {
                throw Exceptions.newIOException("The state snapshot holds trigger memory at the invalid offset {0}.", offset);
            }

            this.changes.put(offset, value);
        }
    }
}
