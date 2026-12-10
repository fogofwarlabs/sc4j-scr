package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the trigger context of one SC:R game: the trigger scheduling and record state ({@link ScrTriggerContext}), which world initialization
 * installs.
 * <p>
 * The engine game registers the instance under {@link #KEY}. The engine state hash and the state snapshot hold the trigger context through this
 * system; the local section of the snapshot holds the context's values that follow the local player
 * ({@link ScrTriggerContext#writeLocalSnapshot}).
 */
public final class ScrTriggerContextSystem implements GameSystem, StateHashContributor, SnapshotContributor, LocalSnapshotContributor {
    /**
     * The key of the trigger context system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrTriggerContextSystem> KEY = SystemKey.of("scr-trigger-context", ScrTriggerContextSystem.class);

    private @Nullable ScrTriggerContext context;

    /**
     * Creates a {@link ScrTriggerContextSystem} instance without trigger context, before world initialization.
     */
    public ScrTriggerContextSystem() {
        this.context = null;
    }

    /**
     * @return the trigger context, or {@code null} before world initialization installs it
     */
    public @Nullable ScrTriggerContext getContext() {
        return this.context;
    }

    /**
     * Sets the trigger context.
     *
     * @param context the trigger scheduling and record state
     */
    public void setContext(@NotNull ScrTriggerContext context) {
        this.context = context;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Does nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Mixes this part of the simulation state into the hash.
     * <p>
     * Mixes whether the trigger context is installed, then its state ({@link ScrTriggerContext#computeStateHash}).
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        ScrTriggerContext triggerContext = this.context;

        hash.mixBoolean(triggerContext != null);

        if (triggerContext != null) {
            hash.mix(triggerContext.computeStateHash(0));
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the trigger context is installed, then its state ({@link ScrTriggerContext#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        ScrTriggerContext triggerContext = this.context;

        if (writer.writePresence(triggerContext)) {
            triggerContext.writeSnapshot(writer);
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
        ScrTriggerContext triggerContext = this.context;

        if (reader.readPresence(triggerContext, "trigger context")) {
            triggerContext.readSnapshot(reader);
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes whether the trigger context is installed, then its values that follow the local player ({@link ScrTriggerContext#writeLocalSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        ScrTriggerContext triggerContext = this.context;

        if (writer.writePresence(triggerContext)) {
            triggerContext.writeLocalSnapshot(writer);
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        ScrTriggerContext triggerContext = this.context;

        if (reader.readPresence(triggerContext, "trigger context")) {
            triggerContext.readLocalSnapshot(reader);
        }
    }
}
