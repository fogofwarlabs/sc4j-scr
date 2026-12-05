package org.fogofwarlabs.sc4j.scr.game.creep;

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
 * Holds the Zerg creep of one SC:R game: the creep field and the creep recession, which world initialization installs once the map is attached.
 * <p>
 * The SC:R game creates its creep system with itself, and the engine game registers that instance under {@link #KEY}, so the engine state hash
 * mixes the synchronized creep state through this system and its snapshot holds that state. The creep tiles themselves are map state.
 */
public final class ScrCreepSystem implements GameSystem, StateHashContributor, SnapshotContributor {
    /**
     * The key of the creep system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrCreepSystem> KEY = SystemKey.of("scr-creep", ScrCreepSystem.class);

    private @Nullable CreepField field;
    private @Nullable CreepRecession recession;

    /**
     * Creates a {@link ScrCreepSystem} instance without creep, before world initialization.
     */
    public ScrCreepSystem() {
        this.field     = null;
        this.recession = null;
    }

    /**
     * @return the creep field, or {@code null} before world initialization installs it
     */
    public @Nullable CreepField getField() {
        return this.field;
    }

    /**
     * Sets the creep field, which is installed once.
     *
     * @param field the initialized creep field
     * @throws IllegalStateException if the creep field is already installed
     */
    public void setField(@NotNull CreepField field) {
        if (this.field != null) {
            throw Exceptions.newIllegalStateException("Native creep is already initialized.");
        }

        this.field = field;
    }

    /**
     * @return the creep recession, or {@code null} before world initialization installs it
     */
    public @Nullable CreepRecession getRecession() {
        return this.recession;
    }

    /**
     * Sets the creep recession, which is installed once.
     *
     * @param recession the initialized creep recession
     * @throws IllegalStateException if the creep recession is already installed
     */
    public void setRecession(@NotNull CreepRecession recession) {
        if (this.recession != null) {
            throw Exceptions.newIllegalStateException("Native creep recession is already initialized.");
        }

        this.recession = recession;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The creep system uses nothing from the engine game: world initialization installs its parts.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Mixes this part of the simulation state into the hash.
     * <p>
     * Mixes whether the creep field is installed and its synchronized state ({@link CreepField#computeStateHash}), then whether the creep recession
     * is installed and its state ({@link CreepRecession#computeStateHash}).
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        CreepField creepField = this.field;
        CreepRecession creepRecession = this.recession;

        hash.mixBoolean(creepField != null);

        if (creepField != null) {
            hash.mix(creepField.computeStateHash(0));
        }

        hash.mixBoolean(creepRecession != null);

        if (creepRecession != null) {
            hash.mix(creepRecession.computeStateHash(0));
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the creep field is installed and its synchronized state ({@link CreepField#writeSnapshot}), then whether the creep recession
     * is installed and its state ({@link CreepRecession#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        CreepField creepField = this.field;
        CreepRecession creepRecession = this.recession;

        if (writer.writePresence(creepField)) {
            creepField.writeSnapshot(writer);
        }

        if (writer.writePresence(creepRecession)) {
            creepRecession.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: the state of the installed creep field and creep recession.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, its values do not fit the installed parts, or it installs a creep field or creep recession where this system has none, or the other way round
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        CreepField creepField = this.field;
        CreepRecession creepRecession = this.recession;

        if (reader.readPresence(creepField, "creep field")) {
            creepField.readSnapshot(reader);
        }

        if (reader.readPresence(creepRecession, "creep recession")) {
            creepRecession.readSnapshot(reader);
        }
    }
}
