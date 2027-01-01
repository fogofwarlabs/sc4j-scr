package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.player.LocalPlayerIds;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the inputs of unit creation and completion.
 */
public final class UnitCreationContext {
    /**
     * Creates a {@link UnitCreationContext} instance from the creation inputs a state snapshot holds ({@link #writeSnapshot}).
     *
     * @param reader         the reader of the snapshot
     * @param localPlayerIds the player IDs of the local machine, which keep their values, or {@code null} to create them from the snapshot
     * @return the created {@link UnitCreationContext} instance
     * @throws IOException if the snapshot ends early or a flag is no {@code boolean}
     */
    static @NotNull UnitCreationContext readSnapshot(@NotNull StateSnapshotReader reader, @Nullable LocalPlayerIds localPlayerIds) throws IOException {
        boolean preserveNegativeTypeCounts = reader.readBoolean();
        boolean registryPresent = reader.readBoolean();
        boolean foliageEnabled = reader.readBoolean();
        boolean completionRefreshSuppressed = reader.readBoolean();
        int localPlayer = reader.readInt();

        return new UnitCreationContext(preserveNegativeTypeCounts, registryPresent, foliageEnabled, completionRefreshSuppressed,
                                       localPlayerIds != null ? localPlayerIds : new LocalPlayerIds(localPlayer, localPlayer));
    }


    private final boolean preserveNegativeTypeCounts;
    private final boolean registryPresent;
    private final boolean foliageEnabled;
    private final boolean completionRefreshSuppressed;

    private final @NotNull LocalPlayerIds localPlayerIds;

    /**
     * Creates a {@link UnitCreationContext} instance with the creation inputs and player IDs of its own.
     *
     * @param preserveNegativeTypeCounts  whether negative accounting type counts are preserved
     * @param registryPresent             whether the unit registry exists
     * @param foliageEnabled              whether foliage is enabled
     * @param completionRefreshSuppressed whether the completion refresh is suppressed
     * @param localPlayer                 the native local player comparison DWORD
     */
    public UnitCreationContext(boolean preserveNegativeTypeCounts,
                               boolean registryPresent,
                               boolean foliageEnabled,
                               boolean completionRefreshSuppressed,
                               int localPlayer) {
        this(preserveNegativeTypeCounts, registryPresent, foliageEnabled, completionRefreshSuppressed, new LocalPlayerIds(localPlayer, localPlayer));
    }

    /**
     * Creates a {@link UnitCreationContext} instance with the creation inputs.
     *
     * @param preserveNegativeTypeCounts  whether negative accounting type counts are preserved
     * @param registryPresent             whether the unit registry exists
     * @param foliageEnabled              whether foliage is enabled
     * @param completionRefreshSuppressed whether the completion refresh is suppressed
     * @param localPlayerIds              the player IDs of the local machine
     */
    public UnitCreationContext(boolean preserveNegativeTypeCounts,
                               boolean registryPresent,
                               boolean foliageEnabled,
                               boolean completionRefreshSuppressed,
                               @NotNull LocalPlayerIds localPlayerIds) {
        this.preserveNegativeTypeCounts  = preserveNegativeTypeCounts;
        this.registryPresent             = registryPresent;
        this.foliageEnabled              = foliageEnabled;
        this.completionRefreshSuppressed = completionRefreshSuppressed;

        this.localPlayerIds = localPlayerIds;
    }

    /**
     * @return {@code true} if negative accounting type counts are preserved, {@code false} otherwise
     */
    public boolean preservesNegativeTypeCounts() {
        return this.preserveNegativeTypeCounts;
    }

    /**
     * @return {@code true} if the unit registry exists, {@code false} otherwise
     */
    public boolean isRegistryPresent() {
        return this.registryPresent;
    }

    /**
     * @return {@code true} if foliage is enabled, {@code false} otherwise
     */
    public boolean isFoliageEnabled() {
        return this.foliageEnabled;
    }

    /**
     * @return {@code true} if completion refresh is suppressed, {@code false} otherwise
     */
    public boolean isCompletionRefreshSuppressed() {
        return this.completionRefreshSuppressed;
    }

    /**
     * @return the native local player comparison DWORD
     */
    public int getLocalPlayer() {
        return this.localPlayerIds.getLocalPlayer();
    }

    /**
     * @return the player IDs of the local machine
     */
    public @NotNull LocalPlayerIds getLocalPlayerIds() {
        return this.localPlayerIds;
    }


    /**
     * Mixes the creation inputs that are the same on every machine into the state hash; the local player and the completion refresh
     * suppression flag stay out.
     *
     * @param hash the hash being computed
     */
    public void contributeStateHash(@NotNull StateHash hash) {
        hash.mixBoolean(this.preserveNegativeTypeCounts);
        hash.mixBoolean(this.registryPresent);
        hash.mixBoolean(this.foliageEnabled);
    }

    /**
     * Writes all creation inputs to a state snapshot, in the order of the constructor.
     *
     * @param writer the writer of the snapshot
     */
    void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.preserveNegativeTypeCounts);
        writer.writeBoolean(this.registryPresent);
        writer.writeBoolean(this.foliageEnabled);
        writer.writeBoolean(this.completionRefreshSuppressed);
        writer.writeInt(this.getLocalPlayer());
    }
}
