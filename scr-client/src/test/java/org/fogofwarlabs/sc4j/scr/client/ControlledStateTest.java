package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerEvents;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Verifies that a held single-player game goes back to a saved state with its commands, its view, its interface modes and its interface clock, and
 * that the replay written afterwards plays the remaining game.
 */
@RequiresInstallation
final class ControlledStateTest {
    private static final long RANDOM_SEED = 12345L;
    private static final int SAVE_TICK = 120;
    private static final int TICKS = 100;
    /**
     * The save tick and the number of ticks after it on the map Civilization Defense, together less than the tick at which its game is decided.
     */
    private static final int CLOCK_SAVE_TICK = 15;
    private static final int CLOCK_TICKS = 20;
    private static final int IDLE_FRAMES = 70;

    private static final int FIRST_TARGET = 1_000;
    private static final int SECOND_TARGET = 2_000;

    /**
     * The ticks in which a pressed hotkey runs its command and the console shows the result.
     */
    private static final int KEY_TICKS = 3;
    private static final int CONTROL_GROUP = 1;
    private static final int MINERALS = 1_000;
    private static final int TRANSMISSION_MILLISECONDS = 2_000;
    private static final int SMOOTH_SCROLL = 1;

    private static @NotNull Map<@NotNull String, @NotNull Object> createMeleeOptions() {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, "(4)Blood Bath.scm");

        return Map.of("melee", map.toString(), "race", "terran", "computer", "zerg", "random-seed", RANDOM_SEED, "renderer", "sd");
    }

    private static @NotNull Map<@NotNull String, @NotNull Object> createMapOptions(@NotNull String map) {
        return Map.of("ums", GameTestResources.getPath(map).toString(), "skip-briefing", true, "random-seed", RANDOM_SEED, "renderer", "sd");
    }

    private static @NotNull ClientSession requireSession(@NotNull ClientSceneScenario scenario) {
        return scenario.getScrClient().games.requireSession();
    }

    private static @NotNull GameSession requireGameSession(@NotNull ClientSceneScenario scenario) {
        return Objects.requireNonNull(requireSession(scenario).getGameSession());
    }

    private static @NotNull Unit findWorker(@NotNull ClientSceneScenario scenario) {
        ClientSession session = requireSession(scenario);
        UnitPool units = session.getGame().getUnitSystem().requireUnitPool();

        for (int index = units.getFirstCreatedIndex(true); index != 0; index = units.getNextCreatedIndex(index)) {
            Unit unit = units.getUnit(index);

            if (unit.getOwnerIndex() == session.getLocalPlayer() && unit.getUnitId() == ScrUnitIds.TERRAN_SCV) {
                return unit;
            }
        }

        return Assertions.fail("The local player has no worker.");
    }

    /**
     * Presses and releases a key and runs the ticks in which its command button acts.
     */
    private static void pressButton(@NotNull ClientSceneScenario scenario, @NotNull Key key) throws IOException {
        scenario.pressKey(key);
        advance(scenario, KEY_TICKS);
    }

    /**
     * Runs ticks and returns the camera position and whether a transmission shows after each.
     */
    private static @NotNull List<@NotNull String> advanceScene(@NotNull ClientSceneScenario scenario, int ticks) throws IOException {
        List<String> scenes = new ArrayList<>();

        for (int tick = 0; tick < ticks; tick++) {
            advance(scenario, 1);
            scenes.add(requireSession(scenario).getCamera().getX() + " " + scenario.getScrClient().games.requirePresenter().isTransmissionShown());
        }

        return scenes;
    }

    /**
     * Runs ticks and returns the full and the shared state hash after each.
     */
    private static @NotNull List<@NotNull Long> advance(@NotNull ClientSceneScenario scenario, int ticks) throws IOException {
        List<Long> hashes = new ArrayList<>();

        for (int tick = 0; tick < ticks; tick++) {
            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(1).findStop());

            hashes.add(requireGameSession(scenario).getSimulation().computeTickHash());
            hashes.add(requireGameSession(scenario).getSimulation().computeSharedTickHash());
        }

        return hashes;
    }

    /**
     * Goes back to a state twice and compares the state hashes of the ticks after it.
     */
    private static void checkRestoredTicks(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options,
                                           int saveTick, int ticks) throws Exception {
        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
            scenario.runToHeldGame();
            advance(scenario, saveTick);

            try (SimulationState state = scenario.getControl().saveState()) {
                long savedHash = requireGameSession(scenario).getSimulation().computeTickHash();
                long savedTime = requireSession(scenario).getInterfaceTime();
                float savedX = requireSession(scenario).getCamera().getX();
                List<Long> expected = advance(scenario, ticks);

                for (int count = 0; count < 2; count++) {
                    requireSession(scenario).getCamera().pan(ticks, ticks);
                    scenario.getControl().restoreState(state);

                    Assertions.assertEquals(saveTick, scenario.getStage().getTick());
                    Assertions.assertEquals(savedHash, requireGameSession(scenario).getSimulation().computeTickHash());
                    Assertions.assertEquals(savedTime, requireSession(scenario).getInterfaceTime());
                    Assertions.assertEquals(savedX, requireSession(scenario).getCamera().getX());

                    scenario.runFrames(IDLE_FRAMES);

                    Assertions.assertEquals(expected, advance(scenario, ticks), directory::toString);
                }
            }
        }
    }

    @Test
    void a_game_runs_the_same_ticks_after_it_went_back(@TempDir @NotNull Path directory) throws Exception {
        checkRestoredTicks(directory.resolve("melee"), createMeleeOptions(), SAVE_TICK, TICKS);
        checkRestoredTicks(directory.resolve("eud"), createMapOptions(GameTestResources.MAP_EUD_COMPUTER), SAVE_TICK, TICKS);
        // This map reads the clock of the client.
        checkRestoredTicks(directory.resolve("clock"), createMapOptions(GameTestResources.MAP_EUD_CIVILIZATION_DEFENSE), CLOCK_SAVE_TICK,
                           CLOCK_TICKS);
    }

    @Test
    void the_interface_goes_back_to_the_modes_of_the_state(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, createMeleeOptions())) {
            scenario.runToHeldGame();
            advance(scenario, KEY_TICKS);

            WorldInterface world = scenario.getScrClient().games.requireWorldInterface();
            ConsoleModel console = scenario.getScrClient().games.requireConsoleModel();
            ClientSession session = requireSession(scenario);

            Objects.requireNonNull(session.getGame().getPlayerTable().getPlayer(session.getLocalPlayer())).setMinerals(MINERALS);

            world.selectUnits(List.of(findWorker(scenario)));
            advance(scenario, KEY_TICKS);

            int ownCard = console.getCommandCard().getDisplayedSet();

            pressButton(scenario, Key.B);

            int menu = console.getCommandCard().getDisplayedSet();

            Assertions.assertNotEquals(ownCard, menu, "the build menu shows");

            try (SimulationState opened = scenario.getControl().saveState()) {
                pressButton(scenario, Key.ESCAPE);

                Assertions.assertEquals(ownCard, console.getCommandCard().getDisplayedSet());

                scenario.getControl().restoreState(opened);

                // The key finds the button of the restored menu without a frame between them.
                pressButton(scenario, Key.S);

                Assertions.assertEquals(ScrUnitIds.TERRAN_SUPPLY_DEPOT, console.getMode().getPlacementType());

                try (SimulationState placing = scenario.getControl().saveState()) {
                    scenario.getControl().restoreState(opened);

                    Assertions.assertEquals(-1, console.getMode().getPlacementType());

                    advance(scenario, 1);

                    Assertions.assertEquals(menu, console.getCommandCard().getDisplayedSet());

                    scenario.getControl().restoreState(placing);

                    Assertions.assertEquals(ScrUnitIds.TERRAN_SUPPLY_DEPOT, console.getMode().getPlacementType());
                }
            }
        }
    }

    @Test
    void a_recall_after_going_back_is_no_second_recall(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, createMeleeOptions())) {
            scenario.runToHeldGame();
            advance(scenario, KEY_TICKS);

            ClientSession session = requireSession(scenario);
            WorldInterface world = scenario.getScrClient().games.requireWorldInterface();

            world.selectUnits(List.of(findWorker(scenario)));
            world.handleControlGroupKey(CONTROL_GROUP, true, false, false, session.getInterfaceTime());
            advance(scenario, KEY_TICKS);
            session.getCamera().pan(-FIRST_TARGET, FIRST_TARGET);

            float savedX = session.getCamera().getX();

            try (SimulationState state = scenario.getControl().saveState()) {
                world.handleControlGroupKey(CONTROL_GROUP, false, false, false, session.getInterfaceTime());
                scenario.getControl().restoreState(state);
                world.handleControlGroupKey(CONTROL_GROUP, false, false, false, session.getInterfaceTime());

                Assertions.assertEquals(savedX, session.getCamera().getX());

                world.handleControlGroupKey(CONTROL_GROUP, false, false, false, session.getInterfaceTime());

                Assertions.assertNotEquals(savedX, session.getCamera().getX(), "the second recall centers the view");
            }
        }
    }

    @Test
    void a_transmission_and_a_scroll_go_on_from_the_state(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, createMeleeOptions())) {
            scenario.runToHeldGame();
            advance(scenario, KEY_TICKS);

            GamePresenter presenter = scenario.getScrClient().games.requirePresenter();

            presenter.showTransmission(ScrUnitIds.TERRAN_SCV, TriggerEvents.NO_POSITION, TriggerEvents.NO_POSITION, TRANSMISSION_MILLISECONDS);
            presenter.presentTriggerEvent(TriggerEvents.CENTER_VIEW, 0, 0, SMOOTH_SCROLL, 0);
            advance(scenario, KEY_TICKS);

            Assertions.assertTrue(presenter.isTransmissionShown());

            try (SimulationState state = scenario.getControl().saveState()) {
                List<String> expected = advanceScene(scenario, TICKS);

                Assertions.assertFalse(presenter.isTransmissionShown());
                Assertions.assertNotEquals(expected.get(0), expected.get(1), "the scroll goes on after the save");

                for (int count = 0; count < 2; count++) {
                    presenter.presentTriggerEvent(TriggerEvents.CENTER_VIEW, SECOND_TARGET, 0, SMOOTH_SCROLL, 0);
                    scenario.getControl().restoreState(state);

                    Assertions.assertTrue(presenter.isTransmissionShown());
                    Assertions.assertEquals(expected, advanceScene(scenario, TICKS));
                }
            }
        }
    }

    @Test
    void the_replay_contains_the_commands_before_the_state_and_after_going_back(@TempDir @NotNull Path directory) throws Exception {
        Path replay = directory.resolve("remaining.rep");
        List<Long> expected = new ArrayList<>();

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve("client"), createMeleeOptions())) {
            scenario.runToHeldGame();
            advance(scenario, SAVE_TICK);

            // The first order is in transit in the saved state.
            ClientSceneScenario.orderWorker(requireSession(scenario), FIRST_TARGET, FIRST_TARGET);

            try (SimulationState state = scenario.getControl().saveState()) {
                List<Long> first = advance(scenario, TICKS);

                ClientSceneScenario.orderWorker(requireSession(scenario), SECOND_TARGET, FIRST_TARGET);
                advance(scenario, TICKS);
                scenario.getControl().restoreState(state);

                Assertions.assertEquals(first, advance(scenario, TICKS), "the order in transit runs again");

                ClientSceneScenario.orderWorker(requireSession(scenario), SECOND_TARGET, SECOND_TARGET);

                for (int tick = 0; tick < TICKS; tick++) {
                    advance(scenario, 1);
                    expected.add(requireGameSession(scenario).getSimulation().computeSharedTickHash());
                }

                Files.write(replay, requireSession(scenario).writeReplay());
            }
        }

        List<Long> played = new ArrayList<>();

        try (ClientSession viewer = ClientSceneScenario.startReplay(replay)) {
            while (viewer.stepFrame(false)) {
                if (viewer.getGame().getCurrentFrame() > SAVE_TICK + TICKS) {
                    played.add(viewer.getGame().getEngineGame().computeSharedStateHash());
                }
            }

            Assertions.assertEquals(SAVE_TICK + 2 * TICKS, viewer.getReplay().getHeader().getFrames());
        }

        Assertions.assertEquals(expected, played);
    }
}
