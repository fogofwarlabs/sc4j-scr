package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrTriggerPlugin;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;

/**
 * A game extension of the tests, named by the service file of the tests, that creates a plugin only while a thread counts with it
 * ({@link #count}).
 * <p>
 * The plugin observes every write of the EUD address space, reads the memory around each written DWORD, counts the observed writes, the reached
 * triggers and the executed trigger actions, and writes its count of writes with the game snapshot if the plugins of the counting have a snapshot
 * form.
 */
public final class MemoryReadingPluginSource implements ScrGameExtension {
    /**
     * The bytes read around each written DWORD.
     */
    private static final int READ_LENGTH = 64;
    /**
     * The two halves of the 32-bit address space, each an observed range.
     */
    private static final int HALF_SPACE = Integer.MIN_VALUE;
    private static final int HALF_SPACE_SIZE = Integer.MAX_VALUE;

    /**
     * The counting of the games the current thread creates, or {@code null} while the thread does not count.
     */
    private static final @NotNull ThreadLocal<@Nullable Counting> COUNTINGS = new ThreadLocal<>();

    /**
     * Counts the writes, the created address spaces, the triggers and the trigger actions that the plugins of the games of a thread receive, and
     * holds whether the plugins have a snapshot form.
     */
    public static final class Counting {
        private final boolean snapshotForm;

        private long writes;
        private int addressSpaces;
        private long triggers;
        private long triggerActions;
        private int closes;

        /**
         * Creates a {@link Counting} instance without writes.
         *
         * @param snapshotForm whether the plugins write their count with the game snapshot
         */
        public Counting(boolean snapshotForm) {
            this.snapshotForm = snapshotForm;

            this.writes         = 0;
            this.addressSpaces  = 0;
            this.triggers       = 0;
            this.triggerActions = 0;
            this.closes         = 0;
        }

        /**
         * @return the number of writes that the plugins of the counting observed
         */
        public long getWrites() {
            return this.writes;
        }

        /**
         * @return the number of address spaces that were passed to the plugins of the counting
         */
        public int getAddressSpaces() {
            return this.addressSpaces;
        }

        /**
         * @return the number of triggers that were reported to the plugins of the counting, each once per evaluation
         */
        public long getTriggers() {
            return this.triggers;
        }

        /**
         * @return the number of executed trigger actions that were reported to the plugins of the counting
         */
        public long getTriggerActions() {
            return this.triggerActions;
        }

        /**
         * @return the number of plugins of the counting that were closed
         */
        public int getCloses() {
            return this.closes;
        }
    }

    /**
     * The plugin of a counting in one game.
     */
    public static final class MemoryReadingPlugin implements ScrTriggerPlugin, SnapshotContributor {
        private final @NotNull Counting counting;

        private long writes;

        private MemoryReadingPlugin(@NotNull Counting counting) {
            this.counting = counting;

            this.writes = 0;
        }

        /**
         * @return the number of writes that the plugin observed in its game, restored with the game's state
         */
        public long getWrites() {
            return this.writes;
        }

        /**
         * Called when the game's EUD address space is created, on the first EUD access of the game's triggers, and again when a restore of the game
         * drops the address space and a later access or restore creates a new one; the plugin may observe writes and read memory through the view
         * from then on.
         *
         * @param memory the read-only view of the address space
         */
        @Override
        public void onAddressSpaceCreated(@NotNull ClassicMemoryView memory) {
            byte[] bytes = new byte[READ_LENGTH];

            this.counting.addressSpaces++;

            for (int base : new int[]{0, HALF_SPACE}) {
                memory.observeWrites(base, HALF_SPACE_SIZE, (address, value) -> {
                    this.writes++;
                    this.counting.writes++;

                    memory.read(address - READ_LENGTH / 2, bytes, 0, READ_LENGTH);
                });
            }
        }

        /**
         * Called when the evaluation of a player's triggers reaches a trigger, before its conditions are tested or its waiting actions continue: once
         * for each trigger in each evaluation, also for a disabled trigger. The triggers after an action that ends the evaluation are not reached.
         *
         * @param player       the player whose triggers are evaluated
         * @param triggerIndex the position of the trigger in this evaluation of the player's triggers, from {@code 0}
         * @param address      the address of the conditions of the trigger in the classic memory, or {@code 0} if the game does not evaluate its triggers from the classic memory
         */
        @Override
        public void onTriggerReached(@NotNull Player player, int triggerIndex, int address) {
            this.counting.triggers++;
        }

        /**
         * Called after an action of the last reached trigger ({@link #onTriggerReached}) was executed. An action that waits is reported once, in the
         * evaluation in which its wait ends. A disabled action and No Action are not reported; an action whose type has no effect is.
         *
         * @param actionIndex the index of the action in the trigger, {@code 0} through {@code 63}
         * @param actionType  the type of the action, for example {@code 45} for Set Deaths
         */
        @Override
        public void onActionExecuted(int actionIndex, int actionType) {
            this.counting.triggerActions++;
        }

        /**
         * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
         * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
         * change once the game's systems are attached.
         *
         * @return {@code true} if this part can write and read its state, {@code false} otherwise
         */
        @Override
        public boolean canSnapshot() {
            return this.counting.snapshotForm;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         * @throws IllegalStateException if the plugins of the counting have no snapshot form
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            if (!this.counting.snapshotForm) {
                throw Exceptions.newIllegalStateException("The plugins of the counting have no snapshot form.");
            }

            writer.writeLong(this.writes);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException           if the snapshot ends early or its values do not fit this part
         * @throws IllegalStateException if the plugins of the counting have no snapshot form
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            if (!this.counting.snapshotForm) {
                throw Exceptions.newIllegalStateException("The plugins of the counting have no snapshot form.");
            }

            this.writes = reader.readLong();
        }

        /**
         * Called at most once, when the owner of the game closes the engine game ({@link org.fogofwarlabs.sc4j.engine.game.Game#close()}).
         * <p>
         * Counts the close.
         */
        @Override
        public void close() {
            this.counting.closes++;
        }
    }

    /**
     * Runs an action with this extension's plugin, which writes its count with the game snapshot, in every game the current thread creates.
     *
     * @param action the action
     * @return the number of writes that the plugins observed
     * @throws Throwable if the action fails
     */
    public static long count(@NotNull Executable action) throws Throwable {
        Counting counting = new Counting(true);

        count(counting, action);

        return counting.getWrites();
    }

    /**
     * Runs an action with this extension's plugin of a counting in every game the current thread creates.
     *
     * @param counting the counting
     * @param action   the action
     * @throws Throwable if the action fails
     */
    public static void count(@NotNull Counting counting, @NotNull Executable action) throws Throwable {
        COUNTINGS.set(counting);

        try {
            action.execute();
        } finally {
            COUNTINGS.remove();
        }
    }

    /**
     * Creates the extension's plugin of a game, once, when the game is created; the plugin lives as long as the game, so every new game, live,
     * replay or loaded saved game, starts with a new plugin. The simulation plugins of the game exist ({@link Game#findSimulationPlugin}).
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} while the thread does not count
     */
    @Override
    public @Nullable ScrGamePlugin createPlugin(@NotNull Game game) {
        Counting counting = COUNTINGS.get();

        return counting == null ? null : new MemoryReadingPlugin(counting);
    }
}
