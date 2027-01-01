package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameInformation;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPacket;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.Random;

/**
 * Checks the start countdown of the LAN lobby: its length in lobby steps, and that every client of a lobby with the shortest countdown starts the
 * game at the same turn with the same seed and the same room slots.
 */
final class LanLobbyStartTest {
    private static final int SCR_JOIN_VERSION = 5;
    private static final int OTHER_JOIN_VERSION = 6;
    private static final int TOO_LARGE_JOIN_VERSION = 0x1_0000;

    /**
     * The given countdown that selects the least steps, and the steps the lobby then counts.
     */
    private static final int SHORTEST_COUNTDOWN = 0;
    private static final int SHORTEST_COUNTDOWN_STEPS = 8;
    /**
     * The remaining steps at which the saved data phase begins.
     */
    private static final int SAVED_DATA_COUNTDOWN = 4;
    /**
     * A countdown between the shortest and the one of the SC:R mod.
     */
    private static final int SHORT_COUNTDOWN = 20;

    private static final int HOST_CLIENT = 0;
    private static final int JOINER_CLIENT = 1;
    private static final int SECOND_JOINER_CLIENT = 2;
    private static final int TWO_CLIENTS = 2;
    private static final int THREE_CLIENTS = 3;
    private static final int FOUR_CLIENTS = 4;

    private static final int SEED = 0x1234_5678;
    private static final int LATENCY = 30;
    private static final int JITTER = 60;
    private static final int LOSS_PERCENT = 20;
    private static final int LOSS_SEEDS = 16;

    private static final int SAVE_GAME_ID = 77;
    private static final int RANDOM_STATE = 99;

    private static final int SETTLE_MILLISECONDS = 1000;
    private static final int START_LIMIT_MILLISECONDS = 30_000;

    private static @NotNull LanLobby requireLobby(@NotNull InMemoryLanScenario network, int client) {
        LanLobby lobby = network.lobbies[client];

        Assertions.assertNotNull(lobby, "the lobby of client " + client);

        return lobby;
    }

    /**
     * Creates a network whose clients are all in the lobby of a melee game, with one start countdown.
     *
     * @param clients        the number of clients, the host first
     * @param startCountdown the start countdown of every client
     * @return the created {@link InMemoryLanScenario} instance
     */
    private static @NotNull InMemoryLanScenario createLobby(int clients, int startCountdown) {
        InMemoryLanScenario network = new InMemoryLanScenario(clients);

        network.latency        = LATENCY;
        network.startCountdown = startCountdown;
        network.host(LanMapTransferTest.createOpenLobbySetup(clients), RoomGameOptions.MELEE.encode(), null);
        requireLobby(network, HOST_CLIENT).setSeedSource(() -> SEED);

        for (int client = JOINER_CLIENT; client < clients; client++) {
            network.join(client, null, null);
        }

        network.run(SETTLE_MILLISECONDS);

        return network;
    }

    /**
     * Runs the started lobby until every remaining client reached the game.
     */
    private static void runToGame(@NotNull InMemoryLanScenario network) {
        int elapsed = network.runUntil(START_LIMIT_MILLISECONDS,
                                       lan -> Arrays.stream(lan.lobbies).allMatch(lobby -> lobby == null || lobby.getState() == ScrGameRoom.State.GAME));

        Assertions.assertTrue(elapsed < START_LIMIT_MILLISECONDS, "every client reaches the game");
    }

    private static int getExpectedTurn(@NotNull InMemoryLanScenario network, int client) {
        return network.sessions[client].getSelf().getChannel(ProviderPacket.TURN).getExpectedSequence();
    }

    /**
     * Counts the steps of the host from the start command to the game, the steps of both included.
     *
     * @param network   the network whose host reached the game
     * @param startTurn the turn the host expected after the step of the start command
     * @return the number of steps
     */
    private static int countSteps(@NotNull InMemoryLanScenario network, int startTurn) {
        return getExpectedTurn(network, HOST_CLIENT) - startTurn + 1;
    }

    private static @NotNull String describeSlots(@NotNull LanLobby lobby) {
        StringBuilder text = new StringBuilder();

        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            MeleeGameSetup.PlayerRecord record = lobby.getRecord(index);

            text.append(index).append(": player ").append(record.getPlayerId()).append(" type ").append(record.getType())
                .append(" race ").append(record.getRace()).append(" team ").append(record.getTeam())
                .append(" name ").append(record.getName()).append('\n');
        }

        return text.toString();
    }

    /**
     * Checks that every remaining client starts the game at the host's turn with the host's seed and room slots.
     */
    private static void assertSameStart(@NotNull InMemoryLanScenario network, @NotNull String message) {
        LanLobby host = requireLobby(network, HOST_CLIENT);

        Assertions.assertEquals(SEED, host.getSeed(), message);

        for (int client = JOINER_CLIENT; client < network.lobbies.length; client++) {
            LanLobby joiner = network.lobbies[client];

            if (joiner == null) {
                continue;
            }

            Assertions.assertNull(joiner.getLobbyError(), message);
            Assertions.assertEquals(SEED, joiner.getSeed(), message + ", the seed of client " + client);
            Assertions.assertEquals(describeSlots(host), describeSlots(joiner), message + ", the slots of client " + client);
            Assertions.assertEquals(getExpectedTurn(network, HOST_CLIENT), getExpectedTurn(network, client), message + ", the turn of client " + client);
        }
    }


    @Test
    void find_join_version_should_refuse_the_scr_version_for_a_mod_with_a_countdown_or_a_simulation_extension() {
        Assertions.assertEquals(SCR_JOIN_VERSION, LanLobby.findJoinVersion(null, false, false));
        Assertions.assertEquals(OTHER_JOIN_VERSION, LanLobby.findJoinVersion(OTHER_JOIN_VERSION, true, true));

        Assertions.assertThrows(IllegalStateException.class, () -> LanLobby.findJoinVersion(null, false, true));
        Assertions.assertThrows(IllegalStateException.class, () -> LanLobby.findJoinVersion(SCR_JOIN_VERSION, false, true));
        Assertions.assertThrows(IllegalStateException.class, () -> LanLobby.findJoinVersion(null, true, false));
        Assertions.assertThrows(IllegalStateException.class, () -> LanLobby.findJoinVersion(TOO_LARGE_JOIN_VERSION, false, false));
    }

    @Test
    void negative_countdown_is_refused() {
        InMemoryLanScenario network = new InMemoryLanScenario(TWO_CLIENTS);

        network.startCountdown = -1;

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> network.host(LanMapTransferTest.createOpenLobbySetup(TWO_CLIENTS), RoomGameOptions.MELEE.encode(), null));
    }

    /**
     * Checks the countdown of the lobby that a mod without a countdown of its own creates.
     */
    @Test
    void lobby_without_an_extension_counts_120_steps() {
        InMemoryLanScenario network = new InMemoryLanScenario(1);

        network.host(LanMapTransferTest.createOpenLobbySetup(TWO_CLIENTS), RoomGameOptions.MELEE.encode(), null);

        LanLobby host = new LanLobby(network.sessions[HOST_CLIENT], () -> network.now, LanMapTransferTest.createOpenLobbySetup(TWO_CLIENTS),
                                     "host", new byte[LanLobby.PLAYER_BLOCK_SIZE]);

        network.lobbies[HOST_CLIENT] = host;
        network.run(SETTLE_MILLISECONDS);

        Assertions.assertTrue(host.startGame());

        network.runUntil(START_LIMIT_MILLISECONDS, lan -> host.getState() == ScrGameRoom.State.COUNTDOWN);

        int startTurn = getExpectedTurn(network, HOST_CLIENT);

        Assertions.assertEquals(120, host.getCountdown());
        Assertions.assertEquals(6000L, host.getStartCountdownMillis());

        runToGame(network);

        Assertions.assertEquals(120, countSteps(network, startTurn));
    }

    @ParameterizedTest
    @ValueSource(ints = {TWO_CLIENTS, PlayerTable.PLAYABLE_PLAYER_SLOTS})
    void shortest_countdown_starts_every_client_at_the_same_turn(int clients) {
        InMemoryLanScenario network = createLobby(clients, SHORTEST_COUNTDOWN);
        LanLobby host = requireLobby(network, HOST_CLIENT);

        Assertions.assertTrue(host.startGame());

        network.runUntil(START_LIMIT_MILLISECONDS, lan -> host.getState() == ScrGameRoom.State.COUNTDOWN);

        int startTurn = getExpectedTurn(network, HOST_CLIENT);

        Assertions.assertEquals(SHORTEST_COUNTDOWN_STEPS, host.getCountdown());

        runToGame(network);

        Assertions.assertEquals(SHORTEST_COUNTDOWN_STEPS, countSteps(network, startTurn));
        assertSameStart(network, clients + " clients");

        for (int client = HOST_CLIENT; client < clients; client++) {
            Assertions.assertTrue(host.getPlayerSlot(network.sessions[client].getLocalId()) >= 0, "client " + client + " plays");
        }
    }

    /**
     * Checks that the race a joiner asks for until the start command reaches it is the race of its slot on every client.
     */
    @Test
    void request_of_a_joiner_before_it_receives_the_start_applies_on_every_client() {
        InMemoryLanScenario network = createLobby(THREE_CLIENTS, SHORTEST_COUNTDOWN);
        LanLobby joiner = requireLobby(network, JOINER_CLIENT);

        Assertions.assertTrue(requireLobby(network, HOST_CLIENT).startGame());

        network.runUntil(START_LIMIT_MILLISECONDS, lan -> {
            if (joiner.getState() != ScrGameRoom.State.LOBBY) {
                return true;
            }

            joiner.changeRace(ScrRaceIds.PROTOSS);

            return false;
        });
        runToGame(network);

        assertSameStart(network, "race request");
        Assertions.assertEquals(ScrRaceIds.PROTOSS, requireLobby(network, HOST_CLIENT).getRecord(joiner.getLocalPlayerSlot()).getRace());
    }

    @Test
    void shortest_countdown_starts_a_saved_game_with_the_same_saved_slots_on_every_client() {
        byte[] savedSlots = new byte[LobbyTable.RECORDS];
        InMemoryLanScenario network = new InMemoryLanScenario(THREE_CLIENTS);

        Arrays.fill(savedSlots, (byte) LobbyTable.NO_SAVED_SLOT);
        savedSlots[HOST_CLIENT] = 0;

        network.latency        = LATENCY;
        network.startCountdown = SHORTEST_COUNTDOWN;
        network.host(LanMapTransferTest.createOpenLobbySetup(THREE_CLIENTS)
                                       .withSavedGame(new SaveGameInformation(SAVE_GAME_ID, RANDOM_STATE, 0, 0),
                                                      savedSlots, new byte[LobbyTable.RECORDS]),
                     RoomGameOptions.MELEE.encode(), null);
        requireLobby(network, HOST_CLIENT).setSeedSource(() -> SEED);

        // The first joiner played saved slot 2 and the second saved slot 1.
        network.openLobby(JOINER_CLIENT, new SaveGameInformation(SAVE_GAME_ID, RANDOM_STATE, 2, 2));
        network.waitForSlot(JOINER_CLIENT);
        network.openLobby(SECOND_JOINER_CLIENT, new SaveGameInformation(SAVE_GAME_ID, RANDOM_STATE, 1, 1));
        network.waitForSlot(SECOND_JOINER_CLIENT);
        network.run(SETTLE_MILLISECONDS);

        Assertions.assertTrue(requireLobby(network, HOST_CLIENT).startGame());

        runToGame(network);
        assertSameStart(network, "saved game");

        for (int client = HOST_CLIENT; client < THREE_CLIENTS; client++) {
            Assertions.assertEquals("SavedGamePlayers[ slot 0 id 0 slot 1 id 2 slot 2 id 1 ]",
                                    requireLobby(network, client).createSavedGamePlayers().toString(), "client " + client);
        }
    }

    /**
     * Checks that the other clients start the game alike when a joiner leaves in any step of the shortest countdown: without the joiner when it
     * leaves before the saved data phase, otherwise with its slot.
     */
    @ParameterizedTest
    @ValueSource(ints = {8, 7, 6, 5, 4, 3, 2, 1})
    void player_that_leaves_within_the_shortest_countdown_leaves_the_others_with_the_same_start(int countdown) {
        InMemoryLanScenario network = createLobby(FOUR_CLIENTS, SHORTEST_COUNTDOWN);
        LanLobby leaving = requireLobby(network, SECOND_JOINER_CLIENT);
        int player = network.sessions[SECOND_JOINER_CLIENT].getLocalId();

        Assertions.assertTrue(requireLobby(network, HOST_CLIENT).startGame());

        network.runUntil(START_LIMIT_MILLISECONDS, lan -> leaving.getState() != ScrGameRoom.State.LOBBY && leaving.getCountdown() == countdown);
        network.leave(SECOND_JOINER_CLIENT);
        runToGame(network);

        assertSameStart(network, "leave at countdown " + countdown);
        Assertions.assertEquals(countdown <= SAVED_DATA_COUNTDOWN, requireLobby(network, HOST_CLIENT).getPlayerSlot(player) >= 0);
    }

    @Test
    void shortest_countdown_starts_every_client_alike_on_a_lossy_network() {
        for (int seed = 0; seed < LOSS_SEEDS; seed++) {
            InMemoryLanScenario network = new InMemoryLanScenario(FOUR_CLIENTS);

            network.latency        = LATENCY;
            network.jitter         = JITTER;
            network.lossPercent    = LOSS_PERCENT;
            network.random         = new Random(seed);
            network.startCountdown = SHORTEST_COUNTDOWN;
            network.host(LanMapTransferTest.createOpenLobbySetup(FOUR_CLIENTS), RoomGameOptions.MELEE.encode(), null);

            LanLobby host = requireLobby(network, HOST_CLIENT);

            host.setSeedSource(() -> SEED);

            for (int client = JOINER_CLIENT; client < FOUR_CLIENTS; client++) {
                network.join(client, null, null);
            }

            // The host starts as soon as the last joiner holds its slot.
            network.runUntil(START_LIMIT_MILLISECONDS, lan -> host.areSlotsSent());

            Assertions.assertTrue(host.startGame());

            runToGame(network);
            assertSameStart(network, "loss seed " + seed);
        }
    }

    /**
     * Checks that the ready room of a Use Map Settings game that follows the shortest countdown ends on every client at the same turn.
     */
    @Test
    void ready_room_after_the_shortest_countdown_ends_on_every_client_at_the_same_turn() {
        InMemoryLanScenario network = createLobby(TWO_CLIENTS, SHORTEST_COUNTDOWN);
        int[] endTurns = new int[TWO_CLIENTS];

        Assertions.assertTrue(requireLobby(network, HOST_CLIENT).startGame());

        network.afterStep = () -> {
            for (int client = HOST_CLIENT; client < TWO_CLIENTS; client++) {
                LanLobby lobby = requireLobby(network, client);

                if (lobby.getState() == ScrGameRoom.State.GAME && endTurns[client] == 0) {
                    if (lobby.getBriefingState() == LanLobby.BRIEFING_NONE) {
                        lobby.beginBriefing();
                        lobby.readyBriefing();
                    } else if (lobby.updateBriefing()) {
                        endTurns[client] = getExpectedTurn(network, client);
                    }
                }
            }
        };
        network.runUntil(START_LIMIT_MILLISECONDS, lan -> endTurns[HOST_CLIENT] != 0 && endTurns[JOINER_CLIENT] != 0);

        Assertions.assertTrue(endTurns[HOST_CLIENT] > 0, "the ready room ends");
        Assertions.assertEquals(endTurns[HOST_CLIENT], endTurns[JOINER_CLIENT]);
    }

    /**
     * Checks that a joiner with another countdown than the host's does not take the host's seed: with a longer one the seed arrives before it
     * waits for it, with a shorter one the joiner reaches the game first.
     */
    @Test
    void clients_with_different_countdowns_do_not_start_the_same_game() {
        for (int[] countdowns : new int[][]{{SHORTEST_COUNTDOWN, SHORT_COUNTDOWN}, {SHORT_COUNTDOWN, SHORTEST_COUNTDOWN}}) {
            InMemoryLanScenario network = new InMemoryLanScenario(TWO_CLIENTS);

            network.startCountdown = countdowns[HOST_CLIENT];
            network.host(LanMapTransferTest.createOpenLobbySetup(TWO_CLIENTS), RoomGameOptions.MELEE.encode(), null);
            requireLobby(network, HOST_CLIENT).setSeedSource(() -> SEED);
            network.startCountdown = countdowns[JOINER_CLIENT];
            network.join(JOINER_CLIENT, null, null);

            Assertions.assertTrue(requireLobby(network, HOST_CLIENT).startGame());

            network.run(START_LIMIT_MILLISECONDS);

            Assertions.assertNotEquals(SEED, requireLobby(network, JOINER_CLIENT).getSeed(), Arrays.toString(countdowns));
        }
    }
}
