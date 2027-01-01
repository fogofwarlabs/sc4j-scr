package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.scr.client.control.ScrSimulationEndUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.GameMenu;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.OutcomeBox;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.GameStructureView;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Verifies the games and the end reasons on the {@link GameStage} of a controlled SC:R client, the hold before the first tick,
 * the session that stays open after a game and the way back in a held replay.
 */
@RequiresInstallation
final class ControlledGameEndTest {
    private static final @NotNull Map<@NotNull String, @NotNull Object> REPLAY_OPTIONS = Map.of("renderer", "sd");

    /**
     * The client time in milliseconds at which the first game is held.
     */
    private static final long FIRST_START_MILLISECONDS = 600_000L;

    /**
     * The classic address of the frame counter.
     */
    private static final int FRAME_COUNTER_ADDRESS = ClassicAddressSpace.GAME_DATA_ADDRESS + GameStructureView.FRAME_OFFSET;

    /**
     * The frame of a frame phase that a test leaves open, which fails the next frame of the game.
     */
    private static final int OPEN_PHASE_FRAME = 100;

    /**
     * The classic address of the trigger lists, their size and the offset of the link to the first trigger in a list.
     */
    private static final int TRIGGER_LIST_ADDRESS = 0x51A280;
    private static final int TRIGGER_LIST_SIZE = 12;
    private static final int TRIGGER_LIST_FIRST_OFFSET = 8;
    /**
     * The offset of the record in a node of a trigger list, after the links to the previous and the next node.
     */
    private static final int TRIGGER_RECORD_OFFSET = 8;
    private static final int SKIPPED_TRIGGERS = 3;

    private static final long TICK_TIME_LIMIT = 1_000L;

    private static final int ADVANCE_TICKS = 10;
    private static final int PLAYED_TICKS = 200;
    private static final int SEEK_FRAME = 50;
    private static final int IDLE_FRAMES = 100;

    private static final int FRAME_MILLISECONDS = 16;
    private static final int DEFEAT_BOX_MARGIN_FRAMES = 60;
    /**
     * The number of client frames after which a running client has closed the defeat box.
     */
    private static final int DEFEAT_BOX_FRAMES = OutcomeBox.DEFEAT_CLOSE_MILLISECONDS / FRAME_MILLISECONDS + DEFEAT_BOX_MARGIN_FRAMES;

    private static @NotNull ClientSceneScenario openMelee(@NotNull Path directory) throws Exception {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, "(4)Blood Bath.scm");
        ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory,
                                                                          Map.of("melee", map.toString(), "computer", "zerg", "renderer", "sd"));

        scenario.runToHeldGame();

        return scenario;
    }

    /**
     * Returns the classic address of the first link of a player's trigger list.
     */
    private static int getFirstTriggerAddress(int player) {
        return TRIGGER_LIST_ADDRESS + player * TRIGGER_LIST_SIZE + TRIGGER_LIST_FIRST_OFFSET;
    }

    /**
     * Finds the first player with a trigger.
     */
    private static int findTriggerPlayer(@NotNull ClassicAddressSpace space) {
        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            if (space.readDword(getFirstTriggerAddress(player)) > 0) {
                return player;
            }
        }

        return Assertions.fail("No player has a trigger.");
    }

    private static @NotNull SimulationEnd requireEnd(@NotNull ClientSceneScenario scenario) {
        SimulationEnd end = scenario.getStage().findEnd();

        Assertions.assertNotNull(end);

        return end;
    }

    private static void checkMissingFile(@NotNull ClientSceneScenario scenario, @NotNull Path file) throws IOException {
        scenario.runFrames(() -> scenario.getStage().findEnd() != null);

        SimulationEnd end = requireEnd(scenario);

        Assertions.assertEquals(SimulationEnd.ERROR_REASON, end.getReason());
        Assertions.assertEquals("The file does not exist: " + file, end.getMessage());
        Assertions.assertEquals(ScrSimulationEndUtils.LOAD_PHASE, end.getDetails().get(ScrSimulationEndUtils.PHASE_DETAIL));
    }

    private static int readFrameCounter(@NotNull ClientSession session) {
        byte[] bytes = new byte[Integer.BYTES];

        Assertions.assertEquals(bytes.length, session.getView().getMemoryView().read(FRAME_COUNTER_ADDRESS, bytes, 0, bytes.length));

        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    private static long computeHash(@NotNull ClientSceneScenario scenario) {
        GameSession session = scenario.getStage().findSession();

        Assertions.assertNotNull(session);

        return session.getSimulation().computeTickHash();
    }

    @Test
    void a_loaded_game_is_held_before_its_first_tick(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = openMelee(directory)) {
            Assertions.assertEquals(0, scenario.getStage().getTick());
            Assertions.assertEquals(FIRST_START_MILLISECONDS, scenario.getScrClient().getSceneClient().getTime());

            scenario.runFrames(IDLE_FRAMES);

            Assertions.assertEquals(0, scenario.getStage().getTick());
            Assertions.assertEquals(FIRST_START_MILLISECONDS, scenario.getScrClient().getSceneClient().getTime());
        }
    }

    @Test
    void a_minimized_client_loads_and_advances_a_game(@TempDir @NotNull Path directory) throws Exception {
        String map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER).toString();

        for (String renderer : List.of("sd", "hd")) {
            Map<String, Object> options = Map.of("ums", map, "skip-briefing", true, "renderer", renderer);

            try (ClientSceneScenario scenario = ClientSceneScenario.openControlledMinimized(directory.resolve(renderer), options)) {
                Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(ADVANCE_TICKS).findStop(), renderer);
                Assertions.assertEquals(ADVANCE_TICKS, scenario.getStage().getTick(), renderer);
            }
        }
    }

    @Test
    void a_restarted_game_is_a_new_held_game_and_closes_the_last_one(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = openMelee(directory)) {
            ClientSession first = scenario.getScrClient().games.requireSession();

            scenario.advance(ADVANCE_TICKS);
            Objects.requireNonNull(first.getLiveGame()).requestRestartGame();

            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, scenario.advance(Integer.MAX_VALUE).findStop());
            Assertions.assertEquals(SimulationEnd.LEFT_REASON, requireEnd(scenario).getReason());

            scenario.runToHeldGame();

            Assertions.assertNotSame(first, scenario.getScrClient().games.findSession());
            Assertions.assertSame(scenario.getScrClient().games.requireSession().getGameSession(), scenario.getStage().findSession());
            Assertions.assertTrue(first.isClosed());
            Assertions.assertEquals(0, scenario.getStage().getTick());
            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(ADVANCE_TICKS).findStop());
        }
    }

    @Test
    void a_decided_game_keeps_its_box_while_it_is_held_and_stays_readable_in_the_menus(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = openMelee(directory)) {
            ClientSession session = scenario.getScrClient().games.requireSession();

            scenario.advance(ADVANCE_TICKS);
            scenario.getScrClient().games.requirePresenter().presentOutcome(ScrTriggerContext.OUTCOME_DEFEAT_SCREEN);

            Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, requireEnd(scenario).getReason());
            Assertions.assertEquals(SimulationEnd.ofOutcome(PlayerOutcome.DEFEAT).getDetails(), requireEnd(scenario).getDetails());

            scenario.runFrames(DEFEAT_BOX_FRAMES);

            Assertions.assertSame(session, scenario.getScrClient().games.findSession(), "the box stays open while the client time is held");

            scenario.getControl().resume();
            scenario.runFrames(() -> !scenario.getScrClient().games.isLoaded());

            Assertions.assertFalse(session.isClosed());
            Assertions.assertEquals(Objects.requireNonNull(session.getGameSession()).getSimulation().getTick(), readFrameCounter(session));
            Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, requireEnd(scenario).getReason());

            scenario.getClient().close();

            Assertions.assertTrue(session.isClosed());
        }
    }

    @Test
    void an_open_menu_blocks_an_advance(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = openMelee(directory)) {
            scenario.advance(ADVANCE_TICKS);
            scenario.getScrClient().games.requireMenus().openPage(GameMenu.Page.GAME);

            SimulationAdvance blocked = scenario.advance(ADVANCE_TICKS);

            Assertions.assertEquals(SimulationAdvance.Stop.BLOCKED, blocked.findStop());
            Assertions.assertEquals(0, blocked.getTicksRun());

            scenario.getScrClient().games.requireMenus().closePage();

            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(ADVANCE_TICKS).findStop());
        }
    }

    @Test
    void a_missing_map_ends_with_a_load_error_that_names_the_reason(@TempDir @NotNull Path directory) throws Exception {
        Path map = directory.resolve("missing.scx");

        for (Map<String, Object> options : List.<Map<String, Object>>of(
                Map.of("ums", map.toString(), "skip-briefing", true, "renderer", "sd"),
                Map.of("ums", map.toString(), "renderer", "sd"),
                Map.of("melee", map.toString(), "computer", "zerg", "renderer", "sd"))) {
            try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
                checkMissingFile(scenario, map);
            }
        }
    }

    @Test
    void a_missing_replay_ends_with_a_load_error_that_names_the_reason(@TempDir @NotNull Path directory) throws Exception {
        Path replay = Files.copy(GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT), directory.resolve("missing.rep"));

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            Files.delete(replay);

            checkMissingFile(scenario, replay);
        }
    }

    @Test
    void a_replay_ends_as_finished_after_its_last_tick(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();

            SimulationAdvance advance = scenario.advance(Integer.MAX_VALUE);

            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
            Assertions.assertEquals(SimulationEnd.FINISHED_REASON, requireEnd(scenario).getReason());
            Assertions.assertEquals(advance.getTicksRun(), scenario.getStage().getTick());
        }
    }

    @Test
    void an_eud_failure_ends_the_game_with_its_address(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_CIVILIZATION_DEFENSE_EUD_FAILURE);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();
            scenario.advance(Integer.MAX_VALUE);

            Map<String, Object> details = requireEnd(scenario).getDetails();
            ScrTriggerContext triggers = Objects.requireNonNull(scenario.getScrClient().games.requireSession().getView().getTriggerContext());
            int address = triggers.getEudFailureAddress();

            Assertions.assertTrue(triggers.hasEudFailure());
            Assertions.assertEquals(ScrSimulationEndUtils.EUD_FAILURE_REASON, requireEnd(scenario).getReason());
            Assertions.assertEquals(Integer.toUnsignedLong(address), details.get(ScrSimulationEndUtils.ADDRESS_DETAIL));
            Assertions.assertEquals(Integer.toUnsignedLong(~address), details.get(ScrSimulationEndUtils.CODE_DETAIL));
        }
    }

    @Test
    void a_cycle_of_triggers_ends_the_game_as_stalled_and_its_memory_stays_readable(@TempDir @NotNull Path directory) throws Exception {
        String map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER).toString();
        Map<String, Object> options = Map.of("ums", map, "skip-briefing", true, "renderer", "sd");

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
            scenario.runToHeldGame();
            scenario.advance(ADVANCE_TICKS);

            ClientSession session = scenario.getScrClient().games.requireSession();
            ClassicAddressSpace space = Objects.requireNonNull(Objects.requireNonNull(session.getView().getTriggerContext()).findAddressSpace());
            int player = findTriggerPlayer(space);
            int node = space.readDword(getFirstTriggerAddress(player));

            // The triggers of the map write the links of the first nodes themselves.
            for (int link = 0; link < SKIPPED_TRIGGERS; link++) {
                node = space.readDword(node + Integer.BYTES);
            }

            space.writeDword(node + Integer.BYTES, node);

            SimulationAdvance advance = scenario.advance(new SimulationAdvance.Builder(PLAYED_TICKS).setTickTimeLimit(TICK_TIME_LIMIT).build());
            SimulationEnd end = requireEnd(scenario);

            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
            Assertions.assertEquals(SimulationEnd.STALLED_REASON, end.getReason());
            Assertions.assertEquals(TICK_TIME_LIMIT, end.getDetails().get(SimulationEnd.MILLIS_DETAIL));
            Assertions.assertEquals(player, end.getDetails().get(ScrSimulationEndUtils.PLAYER_DETAIL));
            Assertions.assertEquals(Integer.toUnsignedLong(node + TRIGGER_RECORD_OFFSET), end.getDetails().get(ScrSimulationEndUtils.ADDRESS_DETAIL));
            Assertions.assertEquals(ScrSimulationEndUtils.TICK_PHASE, end.getDetails().get(ScrSimulationEndUtils.PHASE_DETAIL));
            Assertions.assertTrue(end.getDetails().containsKey(ScrSimulationEndUtils.BOUNDARY_DETAIL));
            Assertions.assertTrue(readFrameCounter(session) >= ADVANCE_TICKS);
            Assertions.assertEquals(node, space.readDword(node + Integer.BYTES));
        }
    }

    @Test
    void a_seek_to_an_eud_failure_ends_the_game_with_its_address(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_CIVILIZATION_DEFENSE_EUD_FAILURE);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();
            scenario.getScrClient().playback.requestSeek(Integer.MAX_VALUE);
            scenario.runFrames(() -> scenario.getStage().findEnd() != null);

            Assertions.assertEquals(ScrSimulationEndUtils.EUD_FAILURE_REASON, requireEnd(scenario).getReason());
        }
    }

    @Test
    void a_tick_that_fails_in_a_seek_ends_the_game_with_its_failure(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();
            scenario.advance(ADVANCE_TICKS);

            ClientSession session = scenario.getScrClient().games.requireSession();

            session.getGame().requireExecutionScope().beginFramePhase(OPEN_PHASE_FRAME);
            scenario.getScrClient().playback.requestSeek(SEEK_FRAME);
            scenario.runFrames(() -> scenario.getStage().findEnd() != null);

            SessionFailure failure = session.findFailure();

            Assertions.assertNotNull(failure);
            Assertions.assertEquals(failure.getException().getMessage(), requireEnd(scenario).getMessage());
            Assertions.assertEquals(failure.getBoundary(), requireEnd(scenario).getDetails().get(ScrSimulationEndUtils.BOUNDARY_DETAIL));
            Assertions.assertEquals(ScrSimulationEndUtils.TICK_PHASE, requireEnd(scenario).getDetails().get(ScrSimulationEndUtils.PHASE_DETAIL));
        }
    }

    @Test
    void a_seek_back_in_a_replay_keeps_the_shown_game(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();
            scenario.advance(PLAYED_TICKS);

            GameSession shown = scenario.getStage().findSession();

            scenario.getScrClient().playback.requestSeek(SEEK_FRAME);
            scenario.runFrames(() -> scenario.getScrClient().games.requireSession().getLastCompletedFrame() == SEEK_FRAME);

            Assertions.assertNotNull(shown);
            Assertions.assertNull(scenario.getStage().findEnd());
            Assertions.assertEquals(SimulationControl.State.HELD, scenario.getControl().getState());
            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(ADVANCE_TICKS).findStop());
            Assertions.assertEquals(SEEK_FRAME + ADVANCE_TICKS, scenario.getScrClient().games.requireSession().getLastCompletedFrame());
        }
    }

    @Test
    void a_typed_seek_command_moves_a_held_replay_back(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();
            scenario.advance(SEEK_FRAME);

            long expected = computeHash(scenario);

            scenario.advance(PLAYED_TICKS);

            scenario.pressKey(Key.ENTER);
            ("/seek " + SEEK_FRAME).codePoints().forEach(codePoint -> scenario.getClient().handleInput(InputEvent.createCharacterTyped(codePoint)));
            scenario.pressKey(Key.ENTER);

            scenario.runFrames(() -> scenario.getStage().getTick() == SEEK_FRAME);

            Assertions.assertEquals(expected, computeHash(scenario));
            Assertions.assertEquals(SimulationControl.State.HELD, scenario.getControl().getState());
            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(ADVANCE_TICKS).findStop());
            Assertions.assertEquals(SEEK_FRAME + ADVANCE_TICKS, scenario.getStage().getTick());
        }
    }
}
