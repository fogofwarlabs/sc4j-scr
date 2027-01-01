package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.scr.client.control.ScrSimulationEndUtils;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Tests the loading scenes of the SC:R client on the engine's offscreen scene client: the loading covers the scene it interrupts and hands over to
 * it, a game loads within one pass after a frame of its own, also while the client's loading runs, a failed load returns to the menus, also in a
 * controlled run, and a client that closes while it loads ends its tasks.
 */
@RequiresInstallation
final class LoadingSceneTest {
    private static final @NotNull String MELEE_MAP = "(4)Blood Bath.scm";
    private static final @NotNull String COMPUTER_RACE = "zerg";
    private static final @NotNull String GRAPHICS = "sd";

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
        ScrClient scrClient = scenario.getScrClient();
        ClientSession previous = scrClient.games.findSession();
        EndlessTask task = new EndlessTask();

        scrClient.getLoading().enqueue(task);
        scenario.runFrame();

        Assertions.assertInstanceOf(LoadingScene.class, scenario.getScene(), "the client's loading shows");

        int presented = scenario.getPresentedFrames();
        int advances = task.advances;

        scenario.dropFile(GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT));
        scenario.runFrame();

        Assertions.assertEquals(presented + 1, scenario.getPresentedFrames(), "the pass presents the frame of the load");
        Assertions.assertNotSame(previous, scrClient.games.requireSession(), "the pass loads the replay");
        Assertions.assertFalse(scrClient.requests.isPending());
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
            ScrClient scrClient = scenario.getScrClient();

            scenario.runFrame();

            GameScene game = Assertions.assertInstanceOf(GameScene.class, scenario.getCoveredScene());
            ClientSession session = scrClient.games.requireSession();

            Assertions.assertInstanceOf(LoadingScene.class, scenario.getScene(), "the graphics load once the game is loaded");
            Assertions.assertEquals(FrameContext.GAME, scenario.getScene().getFrameContext());
            Assertions.assertSame(game, GameScene.find(scrClient.getSceneClient()), "the window shows the game under the loading scene");

            scenario.runFrames(() -> scenario.getCoveredScene() == null);

            Assertions.assertSame(game, scenario.getScene(), "the loading scene hands over to the game scene");
            Assertions.assertSame(session, scrClient.games.findSession());
            Assertions.assertFalse(scrClient.getLoading().isLoading());
        }
    }

    @Test
    void a_replay_loads_within_one_pass_after_a_frame_of_its_own(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", GRAPHICS))) {
            ScrClient scrClient = scenario.getScrClient();

            scenario.runToMenus();

            int presented = scenario.getPresentedFrames();

            scenario.dropFile(GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT));
            scenario.runFrame();

            Assertions.assertEquals(presented + 1, scenario.getPresentedFrames(), "the pass presents the frame of the load");
            Assertions.assertInstanceOf(GameScene.class, scenario.getScene(), "the pass of the load goes on in the game scene");
            Assertions.assertNull(scenario.getCoveredScene(), "no loading scene stays over the game");
            Assertions.assertFalse(scrClient.games.requireSession().isLive());
            Assertions.assertFalse(scrClient.requests.isPending());
        }
    }

    @Test
    void a_replay_loads_under_the_running_loading_of_the_client(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", GRAPHICS))) {
            scenario.runToMenus();

            assertReplayLoadsWhileLoading(scenario);

            scenario.getScrClient().getLoading().cancel();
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
            Assertions.assertFalse(scenario.getScrClient().games.isLoaded(), "no game runs after the failed load");
            Assertions.assertFalse(scenario.getScrClient().requests.isPending(), "no game waits after the failed load");
            Assertions.assertFalse(scenario.getClient().isQuitRequested(), "the client goes on in the menus");
        }
    }

    @Test
    void a_replay_that_cannot_be_read_leaves_the_running_game_loaded(@TempDir @NotNull Path directory) throws Exception {
        Path replay = Files.writeString(directory.resolve("unreadable.rep"), "not a replay");

        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", GRAPHICS))) {
            ScrClient scrClient = scenario.getScrClient();

            scenario.runToMenus();
            scenario.dropFile(GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT));
            scenario.runFrame();

            ClientSession running = scrClient.games.requireSession();

            scenario.dropFile(replay);
            scenario.runFrame();

            Assertions.assertSame(running, scrClient.games.findSession(), "the failed load does not replace the game");
            Assertions.assertFalse(running.isClosed());

            scenario.dropFile(GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT));
            scenario.runFrame();

            Assertions.assertNotSame(running, scrClient.games.requireSession(), "the next replay replaces the game");
            Assertions.assertTrue(running.isClosed());
        }
    }

    @Test
    void a_replay_that_cannot_be_read_ends_with_a_load_error_in_a_controlled_run(@TempDir @NotNull Path directory) throws Exception {
        Path replay = Files.writeString(directory.resolve("unreadable.rep"), "not a replay");

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, Map.of("renderer", GRAPHICS))) {
            scenario.runToMenus();
            scenario.dropFile(replay);
            scenario.runFrame();

            SimulationEnd end = scenario.getStage().findEnd();

            Assertions.assertNotNull(end, "the failed load ends the game of the stage");
            Assertions.assertEquals(SimulationEnd.ERROR_REASON, end.getReason());
            Assertions.assertEquals(ScrSimulationEndUtils.LOAD_PHASE, end.getDetails().get(ScrSimulationEndUtils.PHASE_DETAIL));
            Assertions.assertFalse(scenario.getScrClient().requests.isPending(), "the failed load does not wait again");
        }
    }

    @Test
    void a_client_that_closes_while_it_loads_ends_its_tasks(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, Map.of("renderer", GRAPHICS))) {
            ScrClient scrClient = scenario.getScrClient();
            EndlessTask task = new EndlessTask();

            scrClient.getLoading().enqueue(task);

            scenario.runFrames(() -> task.advances > 0);

            Assertions.assertInstanceOf(LoadingScene.class, scenario.getScene());

            scenario.getClient().close();

            Assertions.assertTrue(task.cancelled, "the closing client cancels the running task");
            Assertions.assertFalse(scrClient.getLoading().isLoading(), "the closed client runs no loading task");
        }
    }
}
