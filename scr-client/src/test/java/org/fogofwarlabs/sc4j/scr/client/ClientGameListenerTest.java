package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Verifies that the client reports each loaded game as left once and passes the session to its listener at the return to the menus.
 */
@RequiresInstallation
final class ClientGameListenerTest {
    private static final @NotNull String LOADED = "loaded";
    private static final @NotNull String LEFT = "left";
    private static final @NotNull String TAKEN = "taken";
    private static final @NotNull String CLOSED = "closed";

    /**
     * Records the calls about the start and the end of the games.
     */
    private static final class RecordingListener implements ClientGameListener {
        private final @NotNull List<@NotNull String> calls;

        private RecordingListener() {
            this.calls = new ArrayList<>();
        }

        @Override
        public void onGameLoaded(@NotNull ClientSession session) {
            this.calls.add(LOADED);
        }

        @Override
        public void onGameLeft() {
            this.calls.add(LEFT);
        }

        @Override
        public void takeSession(@NotNull ClientSession session) {
            Assertions.assertFalse(session.isClosed());

            this.calls.add(TAKEN);

            ClientGameListener.super.takeSession(session);
        }

        @Override
        public void onClientClosed() {
            this.calls.add(CLOSED);
        }
    }

    private static @NotNull Map<@NotNull String, @NotNull Object> createMeleeOptions() {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, "(4)Blood Bath.scm");

        return Map.of("melee", map.toString(), "computer", "zerg", "renderer", "sd");
    }

    /**
     * Runs client frames until a game other than the previous one shows its console, and closes its startup tips with the Escape key.
     */
    private static @NotNull ClientSession runToGame(@NotNull ClientSceneScenario scenario,
                                                    @NotNull List<@NotNull ClientSession> previous) throws IOException {
        ScrClient scrClient = scenario.getScrClient();

        scenario.runFrames(() -> scrClient.games.isLoaded() && !previous.contains(scrClient.games.findSession()) && scrClient.games.isConsoleShown());

        if (scrClient.dialogs.isSinglePlayerPaused()) {
            scenario.pressKey(Key.ESCAPE);
        }

        return scrClient.games.requireSession();
    }

    @Test
    void each_loaded_game_is_left_once_and_its_session_is_taken_for_the_menus(@TempDir @NotNull Path directory) throws Exception {
        RecordingListener listener = new RecordingListener();

        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, createMeleeOptions())) {
            scenario.getScrClient().clientStage.setListener(listener);

            ClientSession first = runToGame(scenario, List.of());

            Objects.requireNonNull(first.getLiveGame()).requestRestartGame();

            ClientSession second = runToGame(scenario, List.of(first));

            Assertions.assertTrue(first.isClosed());

            scenario.getScrClient().games.requirePresenter().presentOutcome(ScrTriggerContext.OUTCOME_DEFEAT_SCREEN);
            scenario.runFrames(() -> !scenario.getScrClient().games.isLoaded());

            Assertions.assertTrue(second.isClosed());
        }

        Assertions.assertEquals(List.of(LOADED, LEFT, LOADED, LEFT, TAKEN, CLOSED), listener.calls);
    }

    @Test
    void a_running_game_is_left_before_the_client_closes(@TempDir @NotNull Path directory) throws Exception {
        RecordingListener listener = new RecordingListener();

        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, createMeleeOptions())) {
            scenario.getScrClient().clientStage.setListener(listener);

            runToGame(scenario, List.of());
        }

        Assertions.assertEquals(List.of(LOADED, LEFT, CLOSED), listener.calls);
    }

    @Test
    void a_failed_load_without_a_previous_game_leaves_no_game(@TempDir @NotNull Path directory) throws Exception {
        Map<String, Object> options = Map.of("ums", directory.resolve("missing.scx").toString(), "skip-briefing", true, "renderer", "sd");
        RecordingListener listener = new RecordingListener();

        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, options)) {
            scenario.getScrClient().clientStage.setListener(listener);
            scenario.runFrames(() -> scenario.getStage().findEnd() != null);
        }

        Assertions.assertEquals(List.of(CLOSED), listener.calls);
    }
}
