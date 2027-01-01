package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.player.LocalPlayerIds;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * A four-byte shadowed host region. A read returns the shadow while the region is shadowed, else the host DWORD. A write changes the DWORD a read
 * returns: a result below {@value #HOST_VALUE_LIMIT} goes to the host and ends the shadowing, any other result stays in the shadow, and the host
 * keeps its value. The four such regions serve the player IDs of the local machine ({@link LocalPlayerIds}).
 */
public final class ClassicShadowedHostRegion implements ClassicRegion {
    /**
     * The classic address of the active player.
     */
    private static final int ACTIVE_PLAYER = 0x512678;
    /**
     * The classic address of the active human.
     */
    private static final int ACTIVE_HUMAN = 0x51267C;
    /**
     * The classic address of the local player.
     */
    private static final int LOCAL_PLAYER = 0x512684;
    /**
     * The classic address of the local human.
     */
    private static final int LOCAL_HUMAN = 0x512688;

    /**
     * The first unsigned value that a write keeps from the host.
     */
    private static final int HOST_VALUE_LIMIT = 8;


    /**
     * Creates {@link ClassicRegion} instances for the four player IDs of the local machine.
     *
     * @param ids the player IDs the regions read and write
     * @return the four player ID regions
     */
    public static @NotNull List<ClassicRegion> createLocalPlayerRegions(@NotNull LocalPlayerIds ids) {
        return List.of(new ClassicShadowedHostRegion(ACTIVE_PLAYER, ids::getActivePlayer, ids::setActivePlayer),
                       new ClassicShadowedHostRegion(ACTIVE_HUMAN, ids::getActiveHuman, ids::setActiveHuman),
                       new ClassicShadowedHostRegion(LOCAL_PLAYER, ids::getLocalPlayer, ids::setLocalPlayer),
                       new ClassicShadowedHostRegion(LOCAL_HUMAN, ids::getLocalHuman, ids::setLocalHuman));
    }


    private final int base;
    private final @NotNull IntSupplier host;
    private final @NotNull IntConsumer hostWriter;

    private boolean shadowed;
    private int shadow;


    /**
     * Creates a {@link ClassicShadowedHostRegion} instance.
     *
     * @param base       the classic base
     * @param host       the host DWORD
     * @param hostWriter the writer of the host DWORD
     */
    public ClassicShadowedHostRegion(int base, @NotNull IntSupplier host, @NotNull IntConsumer hostWriter) {
        this.base       = base;
        this.host       = host;
        this.hostWriter = hostWriter;

        this.shadowed = false;
        this.shadow   = 0;
    }


    /**
     * @return the classic base address
     */
    @Override
    public int getBase() {
        return this.base;
    }

    /**
     * @return the size in bytes
     */
    @Override
    public int getSize() {
        return Integer.BYTES;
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
     * Reads an aligned little-endian DWORD; regions whose domain values are DWORDs override it to read them whole.
     *
     * @param offset the byte offset of the DWORD, with four bytes inside the region
     * @return the DWORD
     */
    @Override
    public int readDword(int offset) {
        return this.shadowed ? this.shadow : this.host.getAsInt();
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
     * Stores a little-endian DWORD; regions whose domain values are DWORDs override it to store them whole.
     *
     * @param offset the byte offset of the DWORD, with four bytes inside the region
     * @param value  the DWORD
     */
    @Override
    public void writeDword(int offset, int value) {
        this.shadow   = value;
        this.shadowed = Integer.compareUnsigned(value, HOST_VALUE_LIMIT) >= 0;

        if (!this.shadowed) {
            this.hostWriter.accept(value);
        }
    }

    /**
     * Mixes the region's own state, which {@link #writeSnapshot} writes, into the state hash, as the pass of a scope holds it.
     * <p>
     * Mixes whether the region is shadowed and the shadow, which start from the host DWORD of the machine, so only the full pass mixes them.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        if (scope == StateScope.MACHINE) {
            hash.mixBoolean(this.shadowed);
            hash.mix(this.shadow);
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the region is shadowed and the shadow; the host DWORD belongs to the player IDs.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.shadowed);
        writer.writeInt(this.shadow);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.shadowed = reader.readBoolean();
        this.shadow   = reader.readInt();
    }
}
