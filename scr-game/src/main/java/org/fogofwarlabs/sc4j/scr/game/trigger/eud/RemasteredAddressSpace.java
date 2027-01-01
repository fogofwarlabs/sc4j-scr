package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.RemasteredStorageRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Represents the memory of the StarCraft: Remastered program that a trigger action reaches when it indexes past its own table. The memory of the
 * classic program, which EUD conditions and actions address, is the {@link ClassicAddressSpace}.
 * <p>
 * The regions given at creation show the state of the game. The rest of the zeroed data of the program ({@link MemoryLayout}) is storage
 * ({@link RemasteredStorageRegion}), except the trigger globals that no region shows. Every other address is refused with an
 * {@link UnsupportedOperationException}.
 * <p>
 * The state hash and the state snapshot of the space hold the storage; the state that the other regions show belongs to its owners.
 */
public final class RemasteredAddressSpace implements SnapshotContributor {
    /**
     * Tests whether an address lies in a region.
     *
     * @param region  the region
     * @param address the address
     * @return {@code true} if the region holds the address, {@code false} otherwise
     */
    private static boolean contains(@NotNull RemasteredRegion region, long address) {
        return address >= region.getAddress() && address < region.getAddress() + region.getSize();
    }


    private final @NotNull MemoryLayout layout;

    private final @NotNull RemasteredRegion @NotNull [] regions;
    private final @NotNull RemasteredStorageRegion storage;

    /**
     * Creates a {@link RemasteredAddressSpace} instance whose storage holds the start values of the program.
     *
     * @param layout  the memory layout of the program
     * @param regions the regions that show the state of the game, without overlap
     * @throws IllegalArgumentException if two regions overlap
     */
    public RemasteredAddressSpace(@NotNull MemoryLayout layout, @NotNull List<@NotNull RemasteredRegion> regions) {
        this.layout = layout;

        this.regions = regions.toArray(RemasteredRegion[]::new);
        this.storage = new RemasteredStorageRegion(layout);

        for (int index = 0; index < this.regions.length; index++) {
            RemasteredRegion region = this.regions[index];

            for (int other = 0; other < index; other++) {
                if (contains(this.regions[other], region.getAddress()) || contains(region, this.regions[other].getAddress())) {
                    throw Exceptions.newIllegalArgumentException("The regions at 0x{0} and 0x{1} overlap.",
                                                                 Long.toHexString(this.regions[other].getAddress()),
                                                                 Long.toHexString(region.getAddress()));
                }
            }
        }
    }

    /**
     * @return the memory layout of the program
     */
    public @NotNull MemoryLayout getLayout() {
        return this.layout;
    }

    /**
     * Finds the region that holds an address.
     *
     * @param address the address
     * @return the region, or {@code null} if the address is not represented
     */
    private @Nullable RemasteredRegion findRegion(long address) {
        for (RemasteredRegion region : this.regions) {
            if (contains(region, address)) {
                return region;
            }
        }

        return contains(this.storage, address) && !this.layout.isTriggerGlobal(address) ? this.storage : null;
    }

    /**
     * Returns the region that holds an address.
     *
     * @param address the address
     * @return the region
     * @throws UnsupportedOperationException if the address is not represented
     */
    public @NotNull RemasteredRegion requireRegion(long address) {
        RemasteredRegion region = this.findRegion(address);

        if (region == null) {
            throw Exceptions.newUnsupportedOperationException("The memory at 0x{0} of the {1} program is not represented.",
                                                              Long.toHexString(address), this.layout);
        }

        return region;
    }


    /**
     * Reads the unsigned byte at an address.
     *
     * @param address the address
     * @return the unsigned byte
     * @throws UnsupportedOperationException if the address is not represented
     */
    public int readByte(long address) {
        RemasteredRegion region = this.requireRegion(address);

        return region.readByte((int) (address - region.getAddress()));
    }

    /**
     * Reads the little-endian DWORD at an address.
     *
     * @param address the address, aligned to a DWORD
     * @return the DWORD
     * @throws UnsupportedOperationException if the address is not represented
     */
    public int readDword(long address) {
        RemasteredRegion region = this.requireRegion(address);

        return region.readDword((int) (address - region.getAddress()));
    }

    /**
     * Stores a byte at an address.
     *
     * @param address the address
     * @param value   the byte value in the low eight bits
     * @throws UnsupportedOperationException if the address is not represented
     */
    public void writeByte(long address, int value) {
        RemasteredRegion region = this.requireRegion(address);

        region.writeByte((int) (address - region.getAddress()), value);
    }

    /**
     * Stores a little-endian DWORD at an address.
     *
     * @param address the address, aligned to a DWORD
     * @param value   the DWORD
     * @throws UnsupportedOperationException if the address is not represented
     */
    public void writeDword(long address, int value) {
        RemasteredRegion region = this.requireRegion(address);

        region.writeDword((int) (address - region.getAddress()), value);
    }

    /**
     * @return {@code true} if a DWORD of the storage differs from its start value, {@code false} otherwise
     */
    public boolean hasStoredChanges() {
        return this.storage.hasChanges();
    }

    /**
     * Mixes the changed DWORDs of the storage into the state hash. Storage that holds its start values mixes nothing.
     *
     * @param hash the hash being computed
     */
    public void contributeStateHash(@NotNull StateHash hash) {
        this.storage.contributeStateHash(hash);
    }

    /**
     * Writes this part of the simulation state.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.storage.writeSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.storage.readSnapshot(reader);
    }
}
