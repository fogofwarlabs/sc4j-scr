package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks when sent, executed and undone selection commands make the comparison of the selections ready.
 */
final class SelectionCorrectionTest {
    /**
     * A system snapshot part that writes and reads the local section of a selection correction.
     */
    private static final class CorrectionPart implements SnapshotContributor {
        private final @NotNull SelectionCorrection correction;

        /**
         * Creates a {@link CorrectionPart} instance.
         *
         * @param correction the selection correction
         */
        private CorrectionPart(@NotNull SelectionCorrection correction) {
            this.correction = correction;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.correction.writeLocalSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.correction.readLocalSnapshot(reader);
        }
    }

    private final @NotNull SelectionCorrection correction = new SelectionCorrection();
    private final @NotNull CorrectionPart part = new CorrectionPart(this.correction);

    @Test
    void a_restore_before_a_sent_command_makes_the_comparison_ready_once_the_command_runs_again() throws IOException {
        byte[] snapshot = SystemSnapshotScenario.captureSnapshot(this.part);

        this.correction.onCommand(true);
        this.correction.onExecution(1);

        Assertions.assertFalse(this.correction.isReady());

        SystemSnapshotScenario.restoreSnapshot(snapshot, this.part);

        Assertions.assertFalse(this.correction.isReady(), "the command is in transit again");

        this.correction.onExecution(1);

        Assertions.assertTrue(this.correction.isReady());

        this.correction.complete();

        Assertions.assertFalse(this.correction.isReady());
    }

    @Test
    void a_restore_after_every_command_makes_no_comparison_ready() throws IOException {
        this.correction.onCommand(true);

        byte[] snapshot = SystemSnapshotScenario.captureSnapshot(this.part);

        this.correction.onExecution(1);
        SystemSnapshotScenario.restoreSnapshot(snapshot, this.part);
        this.correction.onExecution(1);

        Assertions.assertFalse(this.correction.isReady());
    }

    @Test
    void a_command_of_a_repeated_tick_makes_the_comparison_ready_without_a_command_in_transit() {
        this.correction.onCommand(false);

        Assertions.assertTrue(this.correction.isReady());

        this.correction.onCommand(true);

        Assertions.assertFalse(this.correction.isReady());
    }

    @Test
    void another_comparison_follows_the_one_after_a_command_that_was_not_sent() {
        this.correction.onCommand(false);

        Assertions.assertTrue(this.correction.isCommandUnsent());

        this.correction.complete();

        Assertions.assertTrue(this.correction.isReady());
        Assertions.assertFalse(this.correction.isCommandUnsent());

        this.correction.complete();

        Assertions.assertFalse(this.correction.isReady());
    }

    @Test
    void a_restore_takes_back_the_end_of_a_comparison() throws IOException {
        this.correction.onCommand(false);

        byte[] snapshot = SystemSnapshotScenario.captureSnapshot(this.part);

        this.correction.complete();
        SystemSnapshotScenario.restoreSnapshot(snapshot, this.part);

        Assertions.assertTrue(this.correction.isReady());
    }

    @Test
    void executed_commands_beyond_the_sent_ones_do_not_count() throws IOException {
        this.correction.onExecution(1);

        byte[] snapshot = SystemSnapshotScenario.captureSnapshot(this.part);

        this.correction.onCommand(true);
        SystemSnapshotScenario.restoreSnapshot(snapshot, this.part);

        Assertions.assertFalse(this.correction.isReady());
    }

    @Test
    void a_command_that_a_map_wrote_into_the_sent_turn_counts_as_sent() {
        this.correction.onCommand(false);
        this.correction.onCommand(true);
        this.correction.onTurnSent(2);
        this.correction.onExecution(1);

        Assertions.assertFalse(this.correction.isReady());

        this.correction.onExecution(1);

        Assertions.assertTrue(this.correction.isReady());
    }

    @Test
    void a_command_that_a_map_cut_from_the_sent_turn_does_not_count() {
        this.correction.onCommand(false);
        this.correction.onCommand(true);
        this.correction.onTurnSent(0);

        Assertions.assertTrue(this.correction.isReady());
    }
}
