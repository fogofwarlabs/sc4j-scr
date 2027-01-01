package org.fogofwarlabs.sc4j.scr.game.terrain;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that writes of the map size WORDs change the size of a running game's map, that the game runs on with any size and that a snapshot
 * holds the size.
 */
@RequiresInstallation
final class MapSizeWriteTest {
    /**
     * The classic address of the map size WORDs, the width first.
     */
    private static final int MAP_SIZE = 0x57F1D4;
    /**
     * The written sizes in tiles: {width, height} rows.
     */
    private static final int @NotNull [] @NotNull [] SIZES = {
            {64, 64}, {96, 128}, {128, 96}, {256, 256}, {1, 1}, {0, 0}, {0, 128}, {128, 0}, {255, 255}, {300, 20}, {20, 300}, {0xFFFF, 0xFFFF}, {0x8000, 1}
    };
    /**
     * The frames of the replay before the first write, when its players grow creep and fight, and after every write.
     */
    private static final int START_FRAME = 9000;
    private static final int FRAMES_PER_SIZE = 200;
    /**
     * The frame whose snapshots are restored, the size in tiles written at it, and the frames that run after it.
     */
    private static final int RERUN_START_FRAME = 4000;
    private static final int RERUN_WIDTH = 96;
    private static final int RERUN_HEIGHT = 112;
    private static final int RERUN_FRAMES = 100;

    private static void runTo(@NotNull ReplayRuntime runtime, int frame) {
        while (runtime.getGame().getCurrentFrame() < frame) {
            Assertions.assertTrue(runtime.step(0), () -> "The replay stopped: " + runtime.getFailure());
        }
    }

    private static @NotNull List<Long> runFrames(@NotNull ReplayRuntime runtime) {
        List<Long> hashes = new ArrayList<>();

        for (int frame = 0; frame < RERUN_FRAMES; frame++) {
            Assertions.assertTrue(runtime.step(0), () -> "The replay stopped: " + runtime.getFailure());

            hashes.add(runtime.getSimulation().getGame().computeStateHash());
        }

        return hashes;
    }


    @Test
    void a_running_game_should_run_on_with_every_written_map_size() throws Exception {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.startClientReplay(gameData, GameTestResources.REPLAY_PVZ_JUDGEMENT_DAY);
            Game game = runtime.getGame();
            GameMap map = game.getMap();
            ClassicAddressSpace space = ClassicAddressSpace.create(game);

            runTo(runtime, START_FRAME);

            for (int[] size : SIZES) {
                space.writeDword(MAP_SIZE, size[0] | size[1] << Short.SIZE);

                Assertions.assertEquals(size[0], map.getWidth());
                Assertions.assertEquals(size[1], map.getHeight());

                runTo(runtime, game.getCurrentFrame() + FRAMES_PER_SIZE);
            }
        }
    }

    @Test
    void a_restored_game_should_run_as_before_with_the_size_of_its_snapshot() throws Exception {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.startClientReplay(gameData, GameTestResources.REPLAY_PVZ_JUDGEMENT_DAY);
            Simulation simulation = runtime.getSimulation();
            GameMap map = runtime.getGame().getMap();
            int loadedWidth = map.getWidth();
            int loadedHeight = map.getHeight();
            StateSnapshotBuffer beforeWrite = new StateSnapshotBuffer();
            StateSnapshotBuffer afterWrite = new StateSnapshotBuffer();

            runTo(runtime, RERUN_START_FRAME);
            beforeWrite.capture(simulation.getGame(), true);

            List<Long> loadedSizeHashes = runFrames(runtime);

            simulation.restore(beforeWrite, false);
            ClassicAddressSpace.create(runtime.getGame()).writeDword(MAP_SIZE, RERUN_WIDTH | RERUN_HEIGHT << Short.SIZE);
            afterWrite.capture(simulation.getGame(), true);

            List<Long> writtenSizeHashes = runFrames(runtime);

            Assertions.assertNotEquals(loadedSizeHashes, writtenSizeHashes);

            simulation.restore(beforeWrite, false);

            Assertions.assertEquals(loadedWidth, map.getWidth());
            Assertions.assertEquals(loadedHeight, map.getHeight());
            Assertions.assertFalse(map.isResized());
            Assertions.assertEquals(loadedSizeHashes, runFrames(runtime));

            simulation.restore(afterWrite, false);

            Assertions.assertEquals(RERUN_WIDTH, map.getWidth());
            Assertions.assertEquals(RERUN_HEIGHT, map.getHeight());
            Assertions.assertEquals(writtenSizeHashes, runFrames(runtime));
        }
    }
}
