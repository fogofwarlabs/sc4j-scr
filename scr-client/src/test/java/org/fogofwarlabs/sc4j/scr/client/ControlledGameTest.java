package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Verifies that a controlled run has the same shared state hash as a normal run, and that the full state hash of a controlled run does not depend
 * on the host time, the split of the advances, captured frames or the briefing before the game.
 */
@RequiresInstallation
final class ControlledGameTest {
    private static final long RANDOM_SEED = 12345L;
    private static final int TICKS = 200;
    private static final int INTERVAL = 100;
    /**
     * The number of ticks to run on the map Civilization Defense, less than the tick at which its game is decided.
     */
    private static final int CLOCK_TICKS = 40;
    /**
     * The number of client frames that run while the game is held.
     */
    private static final int IDLE_FRAMES = 70;
    /**
     * The number of client frames in which the ready room opens and shows its controls.
     */
    private static final int BRIEFING_FRAMES = 600;

    private static @NotNull Map<@NotNull String, @NotNull Object> createMeleeOptions() {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, "(4)Blood Bath.scm");

        return Map.of("melee", map.toString(), "computer", "zerg", "random-seed", RANDOM_SEED, "renderer", "sd");
    }

    private static @NotNull Map<@NotNull String, @NotNull Object> createMapOptions(@NotNull String map) {
        return Map.of("ums", GameTestResources.getPath(map).toString(), "skip-briefing", true, "random-seed", RANDOM_SEED, "renderer", "sd");
    }

    private static @NotNull GameSession requireGameSession(@NotNull ClientSceneScenario scenario) {
        GameSession session = scenario.getScrClient().games.requireSession().getGameSession();

        Assertions.assertNotNull(session);

        return session;
    }

    private static long computeSharedHash(@NotNull ClientSceneScenario scenario) {
        return requireGameSession(scenario).getSimulation().computeSharedTickHash();
    }

    private static long computeHash(@NotNull ClientSceneScenario scenario) {
        return requireGameSession(scenario).getSimulation().computeTickHash();
    }

    private static void advance(@NotNull ClientSceneScenario scenario, int ticks) throws IOException {
        SimulationAdvance advance = scenario.advance(ticks);

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(ticks, advance.getTicksRun());
    }

    /**
     * Runs a game without a control up to a tick, closes its startup tips with the Escape key and returns the shared state hash.
     */
    private static long playNormally(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options, int tick) throws Exception {
        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, options)) {
            ScrClient scrClient = scenario.getScrClient();

            scenario.runFrames(() -> scrClient.games.isLoaded() && scrClient.games.isConsoleShown());

            if (scrClient.dialogs.isSinglePlayerPaused()) {
                scenario.pressKey(Key.ESCAPE);
            }

            scenario.runFrames(() -> requireGameSession(scenario).getSimulation().getTick() == tick);

            return computeSharedHash(scenario);
        }
    }

    /**
     * Runs a held game in a single advance and returns the full state hash.
     */
    private static long playControlled(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options, int ticks) throws Exception {
        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
            scenario.runToHeldGame();

            advance(scenario, ticks);

            return computeHash(scenario);
        }
    }

    /**
     * Advances a game, restarts it, advances it again and returns the full state hash and the interface clock of both runs. The load of the
     * restarted game runs no loading frames.
     *
     * @param directory  the folder of the test install
     * @param options    the launch options by name
     * @param idleFrames the number of client frames between a load and the advance, or {@code -1} to request the advance before the load
     * @return the state hash and the interface clock of the first and the second run
     */
    private static @NotNull List<@NotNull Long> playTwice(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options,
                                                          int idleFrames) throws Exception {
        List<Long> states = new ArrayList<>();

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
            playGame(scenario, idleFrames, states);

            Objects.requireNonNull(scenario.getScrClient().games.requireSession().getLiveGame()).requestRestartGame();

            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, scenario.advance(Integer.MAX_VALUE).findStop());

            playGame(scenario, idleFrames, states);
        }

        return states;
    }

    private static void playGame(@NotNull ClientSceneScenario scenario, int idleFrames, @NotNull List<@NotNull Long> states) throws IOException {
        if (idleFrames >= 0) {
            scenario.runToHeldGame();
            scenario.runFrames(idleFrames);
        }

        advance(scenario, CLOCK_TICKS);

        byte[] bytes = new byte[Integer.BYTES];
        ClassicMemoryReader memory = scenario.getScrClient().games.requireSession().getView().getMemoryView();

        Assertions.assertEquals(bytes.length, memory.read(LocalInterfaceState.INTERFACE_TICK_ADDRESS, bytes, 0, bytes.length));

        states.add(computeHash(scenario));
        states.add((long) ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt());
    }

    /**
     * Compares the state hash of a single advance with that of several advances with idle client frames between them.
     */
    private static void checkSplitAdvances(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options,
                                           int ticks) throws Exception {
        long expected = playControlled(directory.resolve("once"), options, ticks);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve("split"), options)) {
            scenario.runToHeldGame();
            scenario.runFrames(IDLE_FRAMES);

            for (int part : new int[]{1, 1, ticks / 2, ticks - ticks / 2 - 2}) {
                advance(scenario, part);
                scenario.runFrames(IDLE_FRAMES);
            }

            Assertions.assertEquals(expected, computeHash(scenario), directory::toString);
        }
    }

    @Test
    void a_controlled_game_has_the_shared_state_of_a_normal_game(@TempDir @NotNull Path directory) throws Exception {
        for (Map.Entry<String, Map<String, Object>> game : Map.of("melee", createMeleeOptions(),
                                                                  "eud", createMapOptions(GameTestResources.MAP_EUD_COMPUTER)).entrySet()) {
            long expected = playNormally(directory.resolve(game.getKey()), game.getValue(), TICKS);

            try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve(game.getKey() + "-held"), game.getValue())) {
                scenario.runToHeldGame();
                advance(scenario, TICKS);

                Assertions.assertEquals(expected, computeSharedHash(scenario), game::getKey);
            }
        }
    }

    @Test
    void the_whole_state_depends_neither_on_the_host_time_nor_on_the_advances(@TempDir @NotNull Path directory) throws Exception {
        checkSplitAdvances(directory.resolve("melee"), createMeleeOptions(), TICKS);
        checkSplitAdvances(directory.resolve("eud"), createMapOptions(GameTestResources.MAP_EUD_COMPUTER), TICKS);
        // This map reads the clock of the client.
        checkSplitAdvances(directory.resolve("clock"), createMapOptions(GameTestResources.MAP_EUD_CIVILIZATION_DEFENSE), CLOCK_TICKS);
    }

    @Test
    void the_interface_clock_does_not_depend_on_the_time_of_the_first_advance_request(@TempDir @NotNull Path directory) throws Exception {
        for (String map : List.of(GameTestResources.MAP_EUD_COMPUTER, GameTestResources.MAP_EUD_CIVILIZATION_DEFENSE)) {
            Map<String, Object> options = createMapOptions(map);
            List<Long> expected = playTwice(directory.resolve("while"), options, -1);

            Assertions.assertEquals(expected, playTwice(directory.resolve("after"), options, 0), map);
            Assertions.assertEquals(expected, playTwice(directory.resolve("idle"), options, IDLE_FRAMES), map);
        }
    }

    @Test
    void a_picture_between_the_advances_does_not_change_the_whole_state(@TempDir @NotNull Path directory) throws Exception {
        Map<String, Object> options = createMapOptions(GameTestResources.MAP_EUD_COMPUTER);
        long expected = playControlled(directory.resolve("plain"), options, TICKS);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve("pictures"), options)) {
            scenario.runToHeldGame();

            for (int ticks = 0; ticks < TICKS; ticks += INTERVAL) {
                CompletableFuture<byte[]> picture = scenario.getClient().captureFrame();

                scenario.runFrames(picture::isDone);
                Assertions.assertTrue(picture.join().length > 0);

                advance(scenario, INTERVAL);
            }

            Assertions.assertEquals(expected, computeHash(scenario));
        }
    }

    @Test
    void a_game_started_from_its_briefing_has_the_same_state_as_one_without_a_briefing(@TempDir @NotNull Path directory) throws Exception {
        Map<String, Object> options = createMapOptions(GameTestResources.MAP_EUD_COMPUTER);
        long expected = playControlled(directory.resolve("skipped"), options, TICKS);
        Map<String, Object> shown = new HashMap<>(options);

        shown.remove("skip-briefing");

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve("shown"), shown)) {
            scenario.runFrames(BRIEFING_FRAMES);

            Assertions.assertInstanceOf(GlueScene.class, scenario.getScene());
            Assertions.assertNull(scenario.getStage().findSession(), "the briefing waits for the player");

            scenario.pressKey(Key.ENTER);
            scenario.runToHeldGame();
            advance(scenario, TICKS);

            Assertions.assertEquals(expected, computeHash(scenario));
        }
    }

    @Test
    void an_advance_requested_during_the_load_has_the_same_state_as_one_requested_after_it(@TempDir @NotNull Path directory) throws Exception {
        Map<String, Object> options = createMapOptions(GameTestResources.MAP_EUD_COMPUTER);
        long expected = playControlled(directory.resolve("after"), options, TICKS);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve("while"), options)) {
            Assertions.assertNull(scenario.getStage().findSession());

            advance(scenario, TICKS);

            Assertions.assertEquals(expected, computeHash(scenario));
        }
    }
}
