package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that the rows of the drawn sprites are a machine input of the game.
 */
final class DrawnSpriteRowsTest {
    private static final int ROW = 7;
    private static final int OTHER_ROW = 8;
    private static final byte ROW_VALUE = 0x24;

    /**
     * Writes and reads the machine inputs of the rows as a snapshot.
     */
    private static final class MachineInputPart implements SnapshotContributor {
        private final @NotNull DrawnSpriteRows rows;

        private MachineInputPart(@NotNull DrawnSpriteRows rows) {
            this.rows = rows;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.rows.writeMachineInputs(writer);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.rows.readMachineInputs(reader);
        }
    }

    @Test
    void read_machine_inputs_should_restore_the_rows() throws IOException {
        DrawnSpriteRows source = new DrawnSpriteRows();
        DrawnSpriteRows target = new DrawnSpriteRows();

        source.startCounting(new boolean[0]);
        source.getRows()[ROW]       = ROW_VALUE;
        target.getRows()[OTHER_ROW] = ROW_VALUE;

        SystemSnapshotScenario.copySnapshot(new MachineInputPart(source), new MachineInputPart(target));

        Assertions.assertArrayEquals(source.getRows(), target.getRows());

        SystemSnapshotScenario.copySnapshot(new MachineInputPart(new DrawnSpriteRows()), new MachineInputPart(target));

        Assertions.assertArrayEquals(new byte[DrawnSpriteRows.SIZE], target.getRows(), "Rows that nothing counted are empty.");
    }
}
