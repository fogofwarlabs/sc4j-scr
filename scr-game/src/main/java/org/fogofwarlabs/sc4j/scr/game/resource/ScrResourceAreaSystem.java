package org.fogofwarlabs.sc4j.scr.game.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the resource areas of one SC:R game ({@link ResourceAreas}), which the map postprocessing of world initialization installs.
 * <p>
 * The SC:R game creates its resource area system with itself, and the engine game registers that instance under {@link #KEY}, so the engine
 * state hash and the state snapshot hold the resource areas through this system.
 */
public final class ScrResourceAreaSystem implements GameSystem, StateHashContributor, SnapshotContributor {
    /**
     * The key of the resource area system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrResourceAreaSystem> KEY = SystemKey.of("scr-resource-areas", ScrResourceAreaSystem.class);

    private @Nullable ResourceAreas areas;

    /**
     * Creates a {@link ScrResourceAreaSystem} instance without resource areas, before world initialization.
     */
    public ScrResourceAreaSystem() {
        this.areas = null;
    }

    /**
     * @return the resource areas, or {@code null} before the map postprocessing installs them
     */
    public @Nullable ResourceAreas getAreas() {
        return this.areas;
    }

    /**
     * Sets the resource areas initialized by the map postprocessing; they are installed once.
     *
     * @param areas the initialized resource areas
     * @throws IllegalStateException if the resource areas are already installed
     */
    public void setAreas(@NotNull ResourceAreas areas) {
        if (this.areas != null) {
            throw Exceptions.newIllegalStateException("Native resource areas are already initialized.");
        }

        this.areas = areas;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The resource area system uses nothing from the engine game: world initialization installs its resource areas.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Mixes this part of the simulation state into the hash.
     * <p>
     * Mixes whether the resource areas are installed, then their state ({@link ResourceAreas#contributeStateHash}).
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        ResourceAreas resourceAreas = this.areas;

        hash.mixBoolean(resourceAreas != null);

        if (resourceAreas != null) {
            resourceAreas.contributeStateHash(hash);
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the resource areas are installed, then their state ({@link ResourceAreas#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        ResourceAreas resourceAreas = this.areas;

        if (writer.writePresence(resourceAreas)) {
            resourceAreas.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: the state of the installed resource areas.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, does not fit the installed resource areas or differs in whether they are installed
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        ResourceAreas resourceAreas = this.areas;

        if (reader.readPresence(resourceAreas, "resource areas")) {
            resourceAreas.readSnapshot(reader);
        }
    }
}
