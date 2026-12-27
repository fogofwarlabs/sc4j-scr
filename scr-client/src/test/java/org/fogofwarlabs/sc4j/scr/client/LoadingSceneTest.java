package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Tests the loading scenes of the SC:R client on the engine's offscreen scene client: the loading covers the scene it interrupts and hands over to
 * it, a game loads within one pass after a frame of its own, also while the client's loading runs, a failed load returns to the menus or ends a
 * run with a frame limit, and a client that closes while it loads ends its tasks.
 */
@RequiresInstallation
final class LoadingSceneTest {
    private static final @NotNull String MELEE_MAP = "(4)Blood Bath.scm";
    private static final @NotNull String COMPUTER_RACE = "zerg";
    private static final @NotNull String GRAPHICS = "sd";
    private static final long FRAME_LIMIT = 10_000L;

    /**
     * Runs until it is cancelled.
     */
    private static final class EndlessTask implements LoadingTask {
        private int advances;
        private boolean cancelled;

        @Override
        public @NotNull String getTitle() {
            return "endless";
        }

        @Override
        public boolean isFinished() {
            return this.cancelled;
        }

        @Override
        public float advance(long budgetNanoseconds) {
            this.advances++;

            return 0;
        }

        @Override
        public void cancel() {
            this.cancelled = true;
        }
    }

    /**
     * Asserts that a replay dropped while the client's loading runs loads within the next pass, over which the loading goes on.
     */
    private static void assertReplayLoadsWhileLoading(@NotNull ClientSceneScenario scenario) throws Exception {
        Main main = scenario.getMain();
        ClientSession previous = main.session;
        EndlessTask task = new EndlessTask();

        main.getLoading().enqueue(task);
        scenario.runFrame();

        Assertions.assertInstanceOf(LoadingScene.class, scenario.getScene(), "the client's loading shows");

        int presented = scenario.getPresentedFrames();
        int advances = task.advances;

        scenario.dropFile(GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT));
        scenario.runFrame();

        Assertions.assertEquals(presented + 1, scenario.getPresentedFrames(), "the pass presents the frame of the load");
        Assertions.assertNotSame(previous, main.requireSession(), "the pass loads the replay");
        Assertions.assertFalse(main.isLoadPending());
        Assertions.assertInstanceOf(LoadingScene.class, scenario.getScene(), "the client's loading shows again");
        Assertions.assertInstanceOf(GameScene.class, scenario.getCoveredScene(), "the loading covers the game");
        Assertions.assertFalse(task.cancelled, "the load leaves the client's loading running");
        Assertions.assertEquals(advances + 1, task.advances, "the client's loading goes on in the pass of the load");
    }


    @Test
    void a_game_of_the_launch_options_shows_its_loading_over_the_game_scene_and_then_the_game(@TempDir @NotNull Path directory) throws Exception {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP);

        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("melee", mapPath.toString(), "computer", COMPUTER_RACE,
                                                                                      "renderer", GRAPHICS))) {
            Main main = scenario.getMain();

            scenario.runFrame();

            GameScene game = Assertions.assertInstanceOf(GameScene.class, scenario.getCoveredScene());
            ClientSession session = main.requireSession();

            Assertions.assertInstanceOf(LoadingScene.class, scenario.getScene(), "the graphics load once the game is loaded");
            Assertions.assertEquals(FrameContext.GAME, scenario.getScene().getFrameContext());
            Assertions.assertSame(game, main.findGameScene(), "the window shows the game under the loading scene");

            scenario.runFrames(() -> scenario.getCoveredScene() == null);

            Assertions.assertSame(game, scenario.getScene(), "the loading scene hands over to the game scene");
            Assertions.assertSame(session, main.session);
            Assertions.assertFalse(main.getLoading().isLoading());
        }
    }

    @Test
    void a_replay_loads_within_one_pass_after_a_frame_of_its_own(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", GRAPHICS))) {
            Main main = scenario.getMain();

            scenario.runToMenus();

            int presented = scenario.getPresentedFrames();

            scenario.dropFile(GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT));
            scenario.runFrame();

            Assertions.assertEquals(presented + 1, scenario.getPresentedFrames(), "the pass presents the frame of the load");
            Assertions.assertInstanceOf(GameScene.class, scenario.getScene(), "the pass of the load goes on in the game scene");
            Assertions.assertNull(scenario.getCoveredScene(), "no loading scene stays over the game");
            Assertions.assertFalse(main.requireSession().isLive());
            Assertions.assertFalse(main.isLoadPending());
        }
    }

    @Test
    void a_replay_loads_under_the_running_loading_of_the_client(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", GRAPHICS))) {
            scenario.runToMenus();

            assertReplayLoadsWhileLoading(scenario);

            scenario.getMain().getLoading().cancel();
            scenario.runFrame();

            Assertions.assertInstanceOf(GameScene.class, scenario.getScene(), "the game shows once the loading ended");

            assertReplayLoadsWhileLoading(scenario);
        }
    }

    @Test
    void a_replay_that_cannot_be_read_returns_to_the_menus(@TempDir @NotNull Path directory) throws Exception {
        Path replay = Files.writeString(directory.resolve("unreadable.rep"), "not a replay");

        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", GRAPHICS))) {
            scenario.runToMenus();
            scenario.dropFile(replay);
            scenario.runFrame();

            Assertions.assertInstanceOf(GlueScene.class, scenario.getScene(), "the menus show again after the failed load");
            Assertions.assertNull(scenario.getCoveredScene(), "no loading scene stays over the menus");
            Assertions.assertFalse(scenario.getMain().isGamePending(), "no game runs or waits after the failed load");
            Assertions.assertFalse(scenario.getClient().isQuitRequested(), "the client goes on in the menus");
        }
    }

    @Test
    void a_replay_that_cannot_be_read_ends_a_run_with_a_frame_limit(@TempDir @NotNull Path directory) throws Exception {
        Path replay = Files.writeString(directory.resolve("unreadable.rep"), "not a replay");

        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", GRAPHICS, "frames", FRAME_LIMIT))) {
            scenario.runToMenus();
            scenario.dropFile(replay);

            Assertions.assertThrows(UncheckedIOException.class, scenario::runFrame, "the failed load fails the pass");
            Assertions.assertFalse(scenario.getMain().isLoadPending(), "the failed load does not wait again");
        }
    }

    @Test
    void a_client_that_closes_while_it_loads_ends_its_tasks(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", GRAPHICS))) {
            Main main = scenario.getMain();
            EndlessTask task = new EndlessTask();

            main.getLoading().enqueue(task);

            scenario.runFrames(() -> task.advances > 0);

            Assertions.assertInstanceOf(LoadingScene.class, scenario.getScene());

            scenario.getClient().close();

            Assertions.assertTrue(task.cancelled, "the closing client cancels the running task");
            Assertions.assertFalse(main.getLoading().isLoading(), "the closed client runs no loading task");
        }
    }
}
