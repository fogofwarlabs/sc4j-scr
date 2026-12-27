package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;

/**
 * Checks the timing and snapshot of the Sync records of a game.
 */
final class SyncRingTest {
    /**
     * The width and height of the map whose tile rows the records hash, its tileset and the random seed of the game.
     */
    private static final int MAP_SIZE = 4;
    private static final int TILESET_INDEX = 0;
    private static final int RANDOM_SEED = 0;

    /**
     * The local slot of the rings and the records the source ring makes before its snapshot.
     */
    private static final int LOCAL_SLOT = 0;
    private static final int RECORDS_BEFORE_CAPTURE = 5;

    /**
     * The records made at load and the count byte of a Sync command.
     */
    private static final int LOAD_RECORDS = 3;
    private static final int MINIMAP_COUNT_BYTE = 6;

    /**
     * Creates a {@link Game} instance whose tile rows have different flags and so different tile row hashes.
     *
     * @return the created {@link Game} instance
     */
    private static @NotNull Game createGame() {
        int[] tileFlags = new int[MAP_SIZE * MAP_SIZE];

        for (int index = 0; index < tileFlags.length; index++) {
            tileFlags[index] = index;
        }

        return Game.create(null, new GameMap(MAP_SIZE, MAP_SIZE, TILESET_INDEX, new int[tileFlags.length], tileFlags), RANDOM_SEED);
    }


    @Test
    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    void sample_visibility_after_commands_for_the_following_record(@NotNull InstallationTestResources resources) throws IOException {
        try (ReplayRuntime runtime = RunningGameScenario.startLiveGame(resources.getGameData())) {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();
                int local = RunningGameScenario.HUMAN;
                int peer = RunningGameScenario.COMPUTER;
                Sprite sprite = RunningGameScenario.findSelectableUnits(game, local)[0].requireSprite();
                SyncRing ring = new SyncRing(local, true);
                SyncRing control = new SyncRing(local, true);

                sprite.setVisibilityFlags(0);
                int localCount = SyncChecksumUtils.countMinimapUnits(game, local);
                int peerCount = SyncChecksumUtils.countMinimapUnits(game, peer);

                for (int record = 0; record < LOAD_RECORDS; record++) {
                    ring.sampleDrawing(game);
                    control.sampleDrawing(game);
                    ring.update(game);
                    control.update(game);
                }

                // Only one ring sees the visibility change of an unload during command execution.
                ring.sampleDrawing(game);
                control.sampleDrawing(game);
                control.update(game);
                sprite.setVisibilityFlags(1 << local | 1 << peer);
                ring.update(game);

                byte[] command = ring.createCommand();

                Assertions.assertArrayEquals(control.createCommand(), command);
                Assertions.assertEquals((byte) localCount, command[MINIMAP_COUNT_BYTE]);
                command[MINIMAP_COUNT_BYTE] = (byte) peerCount;
                Assertions.assertNull(ring.check(command, peer));

                // Hide the unit before the next drawing so only the previous post-command sample saw it.
                sprite.setVisibilityFlags(0);
                ring.sampleDrawing(game);
                control.sampleDrawing(game);
                ring.update(game);
                control.update(game);

                byte[] expected = control.createCommand();
                expected[MINIMAP_COUNT_BYTE] = (byte) (localCount + 1);

                Assertions.assertArrayEquals(expected, ring.createCommand(),
                                             "The count changes, but the kind, index, WORD, fold and row stay the same.");
                expected[MINIMAP_COUNT_BYTE] = (byte) peerCount;
                Assertions.assertNotNull(ring.check(expected, peer));
                expected[MINIMAP_COUNT_BYTE] = (byte) (peerCount + 1);
                Assertions.assertNull(ring.check(expected, peer));

                ring.sampleDrawing(game);
                control.sampleDrawing(game);
                ring.update(game);
                control.update(game);

                Assertions.assertArrayEquals(control.createCommand(), ring.createCommand());
                Assertions.assertNull(ring.check(expected, peer), "The earlier record retains its own parity.");
                command = ring.createCommand();
                command[MINIMAP_COUNT_BYTE] = (byte) peerCount;
                Assertions.assertNull(ring.check(command, peer));
            });
        }
    }

    @Test
    void read_snapshot_should_restore_the_records_and_the_sampled_next_record() throws IOException {
        Game game = createGame();
        SyncRing source = new SyncRing(LOCAL_SLOT, false);
        SyncRing target = new SyncRing(LOCAL_SLOT, false);

        for (int record = 0; record < RECORDS_BEFORE_CAPTURE; record++) {
            source.sampleDrawing(game);
            source.update(game);
        }

        source.sampleDrawing(game);

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(RECORDS_BEFORE_CAPTURE, target.getUpdates());
        Assertions.assertTrue(target.isSampled());
        Assertions.assertArrayEquals(source.createCommand(), target.createCommand());

        source.update(game);
        target.update(game);

        Assertions.assertArrayEquals(source.createCommand(), target.createCommand(), "The next record follows the restored records.");
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(source), SystemSnapshotScenario.captureSnapshot(target));
    }
}
