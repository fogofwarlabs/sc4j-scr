package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.presentation.HostStatusTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.StatusFunction;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

/**
 * Serves the classic status panel table from the status panel table of the game ({@link HostStatusTable}). Each unit type has a row of three
 * DWORDs: the unit ID, the check function and the draw function.
 * <p>
 * A written unit ID and the written address of a {@link StatusFunction}, {@code 0} for {@link StatusFunction#NONE}, change the table. Another value
 * written to a function leaves the function of the table unchanged; the region stores it and later reads return it.
 * <p>
 * The state hash and the state snapshot hold the table and the stored values.
 */
public final class ClassicStatusTableRegion implements ClassicRegion {
    /**
     * The classic address of the table.
     */
    public static final int BASE = 0x5193A0;
    /**
     * The size of a row.
     */
    public static final int ROW_SIZE = 3 * Integer.BYTES;
    /**
     * The offset of the check function in a row.
     */
    public static final int CHECK_FUNCTION_OFFSET = Integer.BYTES;
    /**
     * The offset of the draw function in a row.
     */
    public static final int DRAW_FUNCTION_OFFSET = 2 * Integer.BYTES;


    private final @NotNull HostStatusTable table;

    /**
     * The function DWORDs whose last written value names no function, by offset.
     */
    private final @NotNull TreeMap<@NotNull Integer, @NotNull Integer> storedValues;

    /**
     * Creates a {@link ClassicStatusTableRegion} instance over the table of a game.
     *
     * @param table the table
     */
    public ClassicStatusTableRegion(@NotNull HostStatusTable table) {
        this.table = table;

        this.storedValues = new TreeMap<>();
    }

    /**
     * @return the classic base address
     */
    @Override
    public int getBase() {
        return BASE;
    }

    /**
     * @return the size in bytes
     */
    @Override
    public int getSize() {
        return HostStatusTable.ROW_COUNT * ROW_SIZE;
    }


    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    @Override
    public int readByte(int offset) {
        return this.readByteFromDword(offset);
    }

    /**
     * Stores one byte, changing the domain state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        this.writeByteToDword(offset, value);
    }

    /**
     * Reads an aligned little-endian DWORD; regions whose domain values are DWORDs override it to read them whole.
     *
     * @param offset the byte offset of the DWORD, with four bytes inside the region
     * @return the DWORD
     */
    @Override
    public int readDword(int offset) {
        if ((offset & DWORD_OFFSET_MASK) != 0) {
            return ClassicRegion.super.readDword(offset);
        }

        Integer stored = this.storedValues.get(offset);

        if (stored != null) {
            return stored;
        }

        int row = offset / ROW_SIZE;

        return switch (offset % ROW_SIZE) {
            case CHECK_FUNCTION_OFFSET -> this.table.getCheckFunction(row).getClassicAddress();
            case DRAW_FUNCTION_OFFSET -> this.table.getDrawFunction(row).getClassicAddress();
            default -> this.table.getUnitId(row);
        };
    }

    /**
     * Stores a little-endian DWORD; regions whose domain values are DWORDs override it to store them whole.
     *
     * @param offset the byte offset of the DWORD, with four bytes inside the region
     * @param value  the DWORD
     */
    @Override
    public void writeDword(int offset, int value) {
        if ((offset & DWORD_OFFSET_MASK) != 0) {
            ClassicRegion.super.writeDword(offset, value);

            return;
        }

        int row = offset / ROW_SIZE;
        int fieldOffset = offset % ROW_SIZE;

        if (fieldOffset == 0) {
            this.table.setUnitId(row, value);

            return;
        }

        StatusFunction function = StatusFunction.findByClassicAddress(value);

        if (function == null) {
            this.storedValues.put(offset, value);

            return;
        }

        this.storedValues.remove(offset);

        if (fieldOffset == CHECK_FUNCTION_OFFSET) {
            this.table.setCheckFunction(row, function);
        } else {
            this.table.setDrawFunction(row, function);
        }
    }


    /**
     * Mixes the region's own state, which {@link #writeSnapshot} writes, into the state hash, as the pass of a scope holds it.
     * <p>
     * Mixes the table and the stored values with their offsets.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        this.table.contributeStateHash(hash);

        for (Map.Entry<Integer, Integer> stored : this.storedValues.entrySet()) {
            hash.mix(stored.getKey());
            hash.mix(stored.getValue());
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the table, then the number of stored values and each value after its offset.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.table.writeSnapshot(writer);

        writer.writeInt(this.storedValues.size());

        for (Map.Entry<Integer, Integer> stored : this.storedValues.entrySet()) {
            writer.writeInt(stored.getKey());
            writer.writeInt(stored.getValue());
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.table.readSnapshot(reader);

        this.storedValues.clear();

        int count = reader.readCount(2 * Integer.BYTES);

        for (int index = 0; index < count; index++) {
            int offset = reader.readInt();
            int value = reader.readInt();

            if (offset < 0 || offset >= this.getSize() || (offset & DWORD_OFFSET_MASK) != 0 || offset % ROW_SIZE == 0) {
                throw Exceptions.newIOException("The state snapshot holds a status function at the invalid offset {0}.", offset);
            }

            this.storedValues.put(offset, value);
        }
    }
}
