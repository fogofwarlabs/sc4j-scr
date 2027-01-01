package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPacket;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Verifies that the host of a launched LAN game moves the listed players to their slots in one room of several clients over an in-memory network:
 * in any order of joining, in a room without a spare slot, with computers and with chosen and fixed races. The game starts on every client with
 * these slots and races after the shortest start countdown, and only then, also on a slow and lossy network. A slot that a listed player cannot
 * take is a failure of the launch.
 */
final class LanLaunchSlotTest {
    private static final int CLOCK_BASE = 10_000_000;
    private static final int STEP_LIMIT = 40_000;
    private static final int SETTLE_STEPS = 3_000;
    private static final int JOIN_DELAY_LIMIT = 600;
    private static final int JOIN_DELAY_INTERVAL = 15;

    private static final int PERCENT = 100;
    private static final int LATENCY = 30;
    private static final int JITTER = 60;
    private static final int LOSS_PERCENT = 20;
    private static final int LOSS_SEEDS = 16;

    private static final long SHORTEST_COUNTDOWN_MILLISECONDS = 400L;

    private static final int PORT = 6118;
    private static final @NotNull NetworkAddress HOST_ADDRESS = NetworkAddress.parse("192.168.0.10", GameProxySocket.GAME_PORT);

    private static final @NotNull String MAP_NAME = "slots.scx";
    private static final int MAP_BYTES = 5_000;

    private static final int TILESET = 1;
    private static final int MAP_SIZE = 128;
    private static final int LOBBY_DATA_SIZE = 153;
    private static final int LOBBY_DATA_COLORS = 17;
    private static final int PLAYER_BLOCK_SIZE = 350;

    private static final int OPEN = LobbyTable.TYPE_OPEN;
    private static final int COMPUTER = MeleeGameSetup.TYPE_COMPUTER;
    private static final int NONE = PlayerTypes.NONE;

    private static final int ZERG = ScrRaceIds.ZERG;
    private static final int TERRAN = ScrRaceIds.TERRAN;
    private static final int PROTOSS = ScrRaceIds.PROTOSS;
    private static final int RANDOM = ScrRaceIds.RANDOM;
    private static final int SELECTABLE = LobbyResolution.SELECTABLE_RACE;

    private static final int NO_PLAYER = -1;

    /**
     * A packet on the way to a client.
     */
    private static final class Datagram {
        private final @NotNull NetworkAddress source;
        private final byte @NotNull [] packet;

        private final int due;

        private Datagram(@NotNull NetworkAddress source, byte @NotNull [] packet, int due) {
            this.source = source;
            this.packet = packet;

            this.due = due;
        }
    }

    /**
     * One client of the room with its launch, which it follows like the game list and the lobby screen: the host starts the game once the launch
     * allows it.
     */
    private final class Machine {
        private final @NotNull String name;
        private final @NotNull NetworkAddress address;
        private final @NotNull LanLaunch launch;

        private final @NotNull Queue<@NotNull Datagram> incoming;
        private final @NotNull ProviderSession session;

        private @Nullable LanLobby lobby;
        private int seenSlot;
        private int seenTurn;
        private boolean startRequested;
        private @Nullable String failure;

        private Machine(@NotNull String name, @NotNull NetworkAddress address, @NotNull LanLaunch launch) {
            this.name    = name;
            this.address = address;
            this.launch  = launch;

            this.incoming = new ArrayDeque<>();
            this.session  = new ProviderSession((target, packet) -> LanLaunchSlotTest.this.send(address, target, packet.getEncodedBytes()),
                                                () -> LanLaunchSlotTest.this.now);

            this.lobby          = null;
            this.seenSlot       = PlayerSlots.NO_SLOT;
            this.seenTurn       = 0;
            this.startRequested = false;
            this.failure        = null;
        }

        private @NotNull LanLobby requireLobby() {
            return Objects.requireNonNull(this.lobby, this.name);
        }

        private boolean isInGame() {
            return this.lobby != null && this.lobby.getState() == ScrGameRoom.State.GAME;
        }

        private void update() {
            for (Datagram datagram : List.copyOf(this.incoming)) {
                if (datagram.due - LanLaunchSlotTest.this.now <= 0) {
                    this.incoming.remove(datagram);
                    this.session.receive(datagram.source, datagram.packet);
                }
            }

            this.session.update();

            if (this.lobby == null && this.session.pollJoin() == ProviderSession.JoinState.JOINED) {
                this.lobby = new LanLobby(this.session, () -> LanLaunchSlotTest.this.now, null, this.name, new byte[PLAYER_BLOCK_SIZE]);

                this.lobby.setMapFolders(new MapFolders(List.of(LocalFolder.of(LanLaunchSlotTest.this.folder)), null));
            }

            if (this.lobby == null || this.isInGame()) {
                return;
            }

            this.lobby.update();

            Assertions.assertNull(this.lobby.getLobbyError(), this.name);

            if (this.lobby.getState().compareTo(ScrGameRoom.State.LOBBY) >= 0 && this.lobby.getLocalPlayerSlot() >= 0 && this.failure == null) {
                this.advanceLaunch(this.lobby);
            }
        }

        private void advanceLaunch(@NotNull LanLobby lobby) {
            if (this.startRequested) {
                return;
            }

            if (!(this.launch instanceof HostLaunch hostLaunch)) {
                int turn = this.session.getSelf().getChannel(ProviderPacket.TURN).getExpectedSequence();

                if (this.seenSlot != lobby.getLocalPlayerSlot()) {
                    this.seenSlot = lobby.getLocalPlayerSlot();
                    this.seenTurn = turn;
                }

                if (turn - this.seenTurn >= LanLaunchSlotTest.this.requestDelay) {
                    this.launch.prepare(lobby, this.seenSlot);
                }

                return;
            }

            this.failure = hostLaunch.findSlotFailure(lobby);

            if (this.failure == null && hostLaunch.prepare(lobby, lobby.getLocalPlayerSlot()) && hostLaunch.hasPlayers(lobby) &&
                lobby.areSlotsSent() && GameLobbyScreen.areRacesChosen(lobby::getRecord) && lobby.isMapTransferComplete()) {
                this.startRequested = lobby.startGame();
            }
        }
    }

    /**
     * Creates the lobby table of a map whose host takes the first open slot.
     *
     * @param types the types of the first slots; the others are unused
     * @param races the map races of these slots
     */
    private static @NotNull LanLobby.Setup createSetup(@NotNull RoomGameOptions options, int @NotNull [] types, int @NotNull [] races) {
        MeleeGameSetup.PlayerRecord[] records = new MeleeGameSetup.PlayerRecord[LobbyTable.RECORDS];
        byte[] templateTypes = new byte[LobbyTable.RECORDS];
        byte[] templateRaces = new byte[LobbyTable.RECORDS];
        byte[] templateForces = new byte[LobbyTable.RECORDS];
        byte[] selectableRaces = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        int hostSlot = 0;

        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            boolean used = index < types.length;
            int type = used ? types[index] : index < PlayerTable.PLAYABLE_PLAYER_SLOTS ? NONE : PlayerTypes.CLOSED;
            int race = used ? races[index] : 0;
            int force = used && options.isUseMapSettings() ? 1 : 0;

            records[index]        = new MeleeGameSetup.PlayerRecord(NO_PLAYER, type, race, force, "");
            templateTypes[index]  = (byte) (used ? type : NONE);
            templateRaces[index]  = (byte) race;
            templateForces[index] = (byte) force;

            if (race == SELECTABLE) {
                selectableRaces[index] = 1;
            }
        }

        while (types[hostSlot] != OPEN) {
            hostSlot++;
        }

        records[hostSlot] = new MeleeGameSetup.PlayerRecord(LobbyTable.HOST_PLAYER_ID, PlayerTypes.HUMAN, races[hostSlot],
                                                            records[hostSlot].getTeam(), "host");

        byte[] lobbyData = new byte[LOBBY_DATA_SIZE];

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            lobbyData[LOBBY_DATA_COLORS + slot] = (byte) LobbyTable.COLOR_DEFAULT;
        }

        LanLobby.Setup setup = new LanLobby.Setup(TILESET,
                                                  MAP_SIZE, MAP_SIZE,
                                                  templateTypes, templateRaces, templateTypes,
                                                  templateForces, selectableRaces,
                                                  lobbyData,
                                                  records);

        return options.isUseMapSettings() ? setup.withForceNames(new byte[][]{new byte[1], new byte[1], new byte[1], new byte[1]}) : setup;
    }


    @TempDir
    private @NotNull Path folder;

    private final @NotNull List<@NotNull Machine> machines;
    private int now;

    /**
     * The one-way delay of every datagram in milliseconds, the most milliseconds it arrives later at random, and the percent of the datagrams
     * between players of the room that are lost at random.
     */
    private int latency;
    private int jitter;
    private int lossPercent;
    private @NotNull Random random;

    /**
     * The lobby steps after which a guest requests its race in a new slot; a lobby screen that is built again misses one update.
     */
    private int requestDelay;

    LanLaunchSlotTest() {
        this.machines = new ArrayList<>();
        this.now      = CLOCK_BASE;

        this.latency     = 0;
        this.jitter      = 0;
        this.lossPercent = 0;
        this.random      = new Random(0);

        this.requestDelay = 0;
    }

    @BeforeEach
    void setUp() throws IOException {
        Files.write(this.folder.resolve(MAP_NAME), new byte[MAP_BYTES]);
    }

    /**
     * Sends a datagram, which gets lost only between players of the room: a join whose request is lost ends.
     */
    private void send(@NotNull NetworkAddress source, @NotNull NetworkAddress target, byte @NotNull [] packet) {
        boolean joining = this.machines.stream().anyMatch(machine -> machine.lobby == null &&
                                                                     (machine.address.equals(source) || machine.address.equals(target)));

        for (Machine machine : this.machines) {
            if (machine.address.equals(target) && (joining || this.random.nextInt(PERCENT) >= this.lossPercent)) {
                machine.incoming.add(new Datagram(source, packet, this.now + this.latency + this.random.nextInt(this.jitter + 1)));
            }
        }
    }

    private void step() {
        this.now++;

        for (Machine machine : List.copyOf(this.machines)) {
            machine.update();
        }
    }

    private void run(int steps) {
        for (int step = 0; step < steps; step++) {
            this.step();
        }
    }

    /**
     * Hosts a room with a launch that lists the slots of players.
     */
    private @NotNull Machine host(@NotNull RoomGameOptions options, int @NotNull [] types, int @NotNull [] races,
                                  int race, int @NotNull [] computers,
                                  int players, @NotNull Map<@NotNull String, @NotNull Integer> playerSlots) {
        LocalFile map = LocalFile.of(this.folder.resolve(MAP_NAME));
        HostLaunch launch = new HostLaunch(map, options.isUseMapSettings(),
                                           race, computers,
                                           GameSpeed.FASTEST, null,
                                           PORT, players, playerSlots,
                                           "host", true);
        Machine machine = new Machine("host", HOST_ADDRESS, launch);

        this.machines.add(machine);
        machine.session.createGame("game", "statistics", "", PlayerTable.PLAYABLE_PLAYER_SLOTS, 0, 0, 0, options.encode(), machine.name, "");

        machine.lobby = new LanLobby(machine.session, () -> this.now, createSetup(options, types, races), machine.name, new byte[PLAYER_BLOCK_SIZE]);

        machine.lobby.shareMap(map);

        return machine;
    }

    private @NotNull Machine join(@NotNull String name, int race) {
        NetworkAddress address = NetworkAddress.parse("192.168.0." + (10 + this.machines.size()), GameProxySocket.GAME_PORT);
        Machine machine = new Machine(name, address, new JoinLaunch(HOST_ADDRESS, () -> this.now, race, name, true));

        this.machines.add(machine);
        machine.session.beginJoin(HOST_ADDRESS, machine.name, "", "");

        return machine;
    }

    /**
     * Runs the room until the game starts on every client.
     */
    private void runToGame() {
        for (int step = 0; step < STEP_LIMIT && !this.machines.stream().allMatch(Machine::isInGame); step++) {
            this.step();

            for (Machine machine : this.machines) {
                Assertions.assertNull(machine.failure, machine.name);
            }
        }

        Assertions.assertTrue(this.machines.stream().allMatch(Machine::isInGame), "the game starts on every client");
    }

    /**
     * Verifies on every client that a player has a room slot and its race.
     */
    private void assertPlayer(int roomSlot, @NotNull String name, int race) {
        for (Machine machine : this.machines) {
            MeleeGameSetup.PlayerRecord record = machine.requireLobby().getRecord(roomSlot);

            Assertions.assertEquals(name, record.getName(), machine.name);
            Assertions.assertEquals(PlayerTypes.HUMAN, record.getType(), machine.name);
            Assertions.assertEquals(race, record.getRace(), machine.name + " sees the race of " + name);

            if (machine.name.equals(name)) {
                Assertions.assertEquals(roomSlot, machine.requireLobby().getLocalPlayerSlot(), name);
            }
        }
    }

    private void assertType(int roomSlot, int type) {
        for (Machine machine : this.machines) {
            Assertions.assertEquals(type, machine.requireLobby().getRecord(roomSlot).getType(), machine.name);
        }
    }


    @Test
    void players_take_the_second_and_third_slot_of_a_force_with_a_computer() {
        this.host(RoomGameOptions.USE_MAP_SETTINGS, new int[]{OPEN, OPEN, OPEN, COMPUTER}, new int[]{TERRAN, TERRAN, TERRAN, ZERG},
                  RANDOM, new int[0], 2, Map.of("host", 1, "guest", 2));
        this.join("guest", RANDOM);
        this.runToGame();

        this.assertPlayer(1, "host", TERRAN);
        this.assertPlayer(2, "guest", TERRAN);
        this.assertType(0, OPEN);
        this.assertType(3, COMPUTER);
    }

    /**
     * The number of a slot leaves out the slots that the map gives to computers.
     */
    @Test
    void number_counts_only_the_slots_of_players() {
        this.host(RoomGameOptions.USE_MAP_SETTINGS, new int[]{COMPUTER, OPEN, NONE, OPEN, OPEN}, new int[]{ZERG, TERRAN, 0, TERRAN, TERRAN},
                  RANDOM, new int[0], 2, Map.of("host", 2, "guest", 0));
        this.join("guest", RANDOM);
        this.runToGame();

        this.assertPlayer(4, "host", TERRAN);
        this.assertPlayer(1, "guest", TERRAN);
    }

    @Test
    void slots_do_not_depend_on_the_order_of_joining() {
        int[] types = {OPEN, OPEN, OPEN, OPEN};
        int[] races = {SELECTABLE, SELECTABLE, SELECTABLE, SELECTABLE};

        for (List<String> names : List.of(List.of("alice", "bob"), List.of("bob", "alice"))) {
            this.machines.clear();
            this.host(RoomGameOptions.USE_MAP_SETTINGS, types, races, PROTOSS, new int[0], 3, Map.of("host", 0, "alice", 2, "bob", 1));

            for (String name : names) {
                this.join(name, name.equals("alice") ? ZERG : TERRAN);
                this.run(SETTLE_STEPS);
            }

            this.runToGame();

            this.assertPlayer(0, "host", PROTOSS);
            this.assertPlayer(1, "bob", TERRAN);
            this.assertPlayer(2, "alice", ZERG);
        }
    }

    /**
     * A swap closes its slots to joining players, and a room without a spare slot takes every player nevertheless, at any time of joining.
     */
    @Test
    void players_exchange_their_slots_in_a_full_room() {
        for (int delay = 0; delay <= JOIN_DELAY_LIMIT; delay += JOIN_DELAY_INTERVAL) {
            this.machines.clear();
            this.host(delay % 2 == 0 ? RoomGameOptions.USE_MAP_SETTINGS : RoomGameOptions.MELEE,
                      new int[]{OPEN, OPEN, OPEN}, new int[]{SELECTABLE, SELECTABLE, SELECTABLE},
                      PROTOSS, new int[0], 3, Map.of("host", 2, "alice", 0, "bob", 1));
            this.run(delay);
            this.join("alice", ZERG);
            this.run(delay);
            this.join("bob", TERRAN);
            this.runToGame();

            this.assertPlayer(0, "alice", ZERG);
            this.assertPlayer(1, "bob", TERRAN);
            this.assertPlayer(2, "host", PROTOSS);
        }
    }

    /**
     * The move of a player to the last open slot waits for the player that is still to join, which would find every open slot closed by the swap.
     */
    @Test
    void player_joins_while_another_player_waits_for_the_last_open_slot() {
        for (int delay = 0; delay <= JOIN_DELAY_LIMIT; delay += JOIN_DELAY_INTERVAL) {
            this.machines.clear();
            this.host(RoomGameOptions.USE_MAP_SETTINGS, new int[]{OPEN, OPEN, OPEN}, new int[]{SELECTABLE, SELECTABLE, SELECTABLE},
                      PROTOSS, new int[0], 3, Map.of("host", 0, "alice", 2, "bob", 1));
            this.join("alice", ZERG);
            this.run(delay);
            this.join("bob", TERRAN);
            this.runToGame();

            this.assertPlayer(0, "host", PROTOSS);
            this.assertPlayer(1, "bob", TERRAN);
            this.assertPlayer(2, "alice", ZERG);
        }
    }

    /**
     * Every slot has a race from the start, so the host does not wait for the races of the guests.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void guests_bring_their_races_within_the_shortest_countdown_on_a_slow_and_lossy_network(int requestDelay) {
        List<Map<String, Integer>> placements = List.of(Map.of(),
                                                        Map.of("alice", 1),
                                                        Map.of("host", 1, "alice", 0),
                                                        Map.of("alice", 2, "bob", 1),
                                                        Map.of("host", 2, "alice", 0, "bob", 1));

        this.latency      = LATENCY;
        this.jitter       = JITTER;
        this.lossPercent  = LOSS_PERCENT;
        this.requestDelay = requestDelay;

        for (Map<String, Integer> playerSlots : placements) {
            for (int seed = 0; seed < LOSS_SEEDS; seed++) {
                boolean three = playerSlots.containsKey("bob");

                this.random = new Random(seed);

                this.machines.clear();

                Machine host = this.host(RoomGameOptions.MELEE, new int[]{OPEN, OPEN, OPEN}, new int[]{RANDOM, RANDOM, RANDOM},
                                         PROTOSS, new int[0], three ? 3 : 2, playerSlots);

                Assertions.assertEquals(SHORTEST_COUNTDOWN_MILLISECONDS, host.requireLobby().getStartCountdownMillis());

                this.run(seed * JOIN_DELAY_INTERVAL);
                this.join("alice", ZERG);

                if (three) {
                    this.run(seed * JOIN_DELAY_INTERVAL);
                    this.join("bob", TERRAN);
                }

                this.runToGame();

                this.assertPlayer(host.requireLobby().getLocalPlayerSlot(), "host", PROTOSS);
                this.assertPlayer(this.machines.get(1).requireLobby().getLocalPlayerSlot(), "alice", ZERG);

                if (three) {
                    this.assertPlayer(this.machines.get(2).requireLobby().getLocalPlayerSlot(), "bob", TERRAN);
                }

                for (Map.Entry<String, Integer> entry : playerSlots.entrySet()) {
                    Assertions.assertEquals(entry.getKey(), host.requireLobby().getRecord(entry.getValue()).getName(), "seed " + seed);
                }
            }
        }
    }

    @Test
    void host_and_guest_exchange_the_two_slots_of_a_map() {
        this.host(RoomGameOptions.MELEE, new int[]{OPEN, OPEN}, new int[]{SELECTABLE, SELECTABLE}, PROTOSS, new int[0], 2, Map.of("host", 1, "guest", 0));
        this.join("guest", ZERG);
        this.runToGame();

        this.assertPlayer(0, "guest", ZERG);
        this.assertPlayer(1, "host", PROTOSS);
    }

    /**
     * The slots of the melee map have races of their own, which a player can hold by chance before the host moves it.
     */
    @Test
    void players_of_a_melee_game_bring_their_races_and_computers_leave_the_listed_slots() {
        this.host(RoomGameOptions.MELEE, new int[]{OPEN, OPEN, OPEN, OPEN}, new int[]{PROTOSS, ZERG, TERRAN, TERRAN},
                  PROTOSS, new int[]{TERRAN, ZERG}, 2, Map.of("host", 3, "guest", 1));
        this.run(SETTLE_STEPS);
        this.join("guest", TERRAN);
        this.runToGame();

        this.assertPlayer(1, "guest", TERRAN);
        this.assertPlayer(3, "host", PROTOSS);

        for (Machine machine : this.machines) {
            Assertions.assertEquals(TERRAN, machine.requireLobby().getRecord(0).getRace(), machine.name);
            Assertions.assertEquals(ZERG, machine.requireLobby().getRecord(2).getRace(), machine.name);
        }

        this.assertType(0, COMPUTER);
        this.assertType(2, COMPUTER);
    }

    @Test
    void moved_players_have_the_fixed_race_of_a_slot_or_their_own() {
        this.host(RoomGameOptions.USE_MAP_SETTINGS, new int[]{OPEN, OPEN, OPEN, OPEN}, new int[]{SELECTABLE, TERRAN, SELECTABLE, ZERG},
                  PROTOSS, new int[0], 3, Map.of("host", 3, "alice", 0, "bob", 2));
        this.join("alice", ZERG);
        this.join("bob", RANDOM);
        this.runToGame();

        this.assertPlayer(0, "alice", ZERG);
        this.assertPlayer(2, "bob", RANDOM);
        this.assertPlayer(3, "host", ZERG);
    }

    @Test
    void player_without_an_entry_leaves_the_slot_of_a_listed_player() {
        Machine host = this.host(RoomGameOptions.USE_MAP_SETTINGS, new int[]{OPEN, OPEN, OPEN, OPEN}, new int[]{TERRAN, TERRAN, TERRAN, TERRAN},
                                 RANDOM, new int[0], 3, Map.of("bob", 0, "carol", 1));

        this.join("alice", RANDOM);
        this.run(SETTLE_STEPS);
        this.join("bob", RANDOM);
        this.run(SETTLE_STEPS);

        Assertions.assertFalse(host.startRequested, "three players are in the room, and a listed player is not");

        this.join("carol", RANDOM);
        this.runToGame();

        this.assertPlayer(0, "bob", TERRAN);
        this.assertPlayer(1, "carol", TERRAN);
        this.assertType(2, PlayerTypes.HUMAN);
        this.assertType(3, PlayerTypes.HUMAN);
    }

    @Test
    void player_who_leaves_its_slot_is_moved_back() {
        this.host(RoomGameOptions.USE_MAP_SETTINGS, new int[]{OPEN, OPEN, OPEN, OPEN}, new int[]{TERRAN, TERRAN, TERRAN, TERRAN},
                  RANDOM, new int[0], 3, Map.of("host", 0, "alice", 1, "bob", 2));

        Machine alice = this.join("alice", RANDOM);

        this.run(SETTLE_STEPS);
        alice.requireLobby().requestForce(1);
        this.run(SETTLE_STEPS);

        this.assertPlayer(1, "alice", TERRAN);

        this.join("bob", RANDOM);
        this.runToGame();

        this.assertPlayer(1, "alice", TERRAN);
        this.assertPlayer(2, "bob", TERRAN);
    }

    /**
     * A player can leave before it has its slot, while the host moves it and after that.
     */
    @Test
    void player_who_leaves_the_room_takes_its_slot_after_it_joins_again() {
        for (int delay = JOIN_DELAY_INTERVAL; delay <= JOIN_DELAY_LIMIT; delay += JOIN_DELAY_INTERVAL) {
            this.machines.clear();
            this.host(RoomGameOptions.USE_MAP_SETTINGS, new int[]{OPEN, OPEN, OPEN}, new int[]{SELECTABLE, SELECTABLE, SELECTABLE},
                      PROTOSS, new int[0], 3, Map.of("host", 1, "alice", 2, "bob", 0));

            Machine alice = this.join("alice", ZERG);

            this.run(delay);
            alice.session.leave(LanClient.LEAVE_REASON);
            this.machines.remove(alice);
            this.run(SETTLE_STEPS);

            this.assertType(2, OPEN);

            this.join("alice", TERRAN);
            this.run(delay);
            this.join("bob", RANDOM);
            this.runToGame();

            this.assertPlayer(0, "bob", RANDOM);
            this.assertPlayer(1, "host", PROTOSS);
            this.assertPlayer(2, "alice", TERRAN);
        }
    }

    /**
     * The host gives slots to the computers while a player joins.
     */
    @Test
    void player_joins_while_the_computers_take_their_slots() {
        for (int delay = 0; delay <= JOIN_DELAY_LIMIT; delay += JOIN_DELAY_INTERVAL) {
            this.machines.clear();
            this.host(RoomGameOptions.MELEE, new int[]{OPEN, OPEN, OPEN, OPEN}, new int[]{RANDOM, RANDOM, RANDOM, RANDOM},
                      PROTOSS, new int[]{TERRAN, ZERG}, 2, Map.of("host", 3, "guest", 0));
            this.run(delay);
            this.join("guest", TERRAN);
            this.runToGame();

            this.assertPlayer(0, "guest", TERRAN);
            this.assertPlayer(3, "host", PROTOSS);
            this.assertType(1, COMPUTER);
            this.assertType(2, COMPUTER);
        }
    }

    @Test
    void slot_that_the_map_does_not_have_fails() {
        Machine host = this.host(RoomGameOptions.USE_MAP_SETTINGS, new int[]{OPEN, COMPUTER, OPEN}, new int[]{TERRAN, TERRAN, TERRAN},
                                 RANDOM, new int[0], 2, Map.of("guest", 2));

        this.run(SETTLE_STEPS);

        Assertions.assertEquals("the map has 2 player slots; the slot of guest must be 0 through 1", host.failure);
    }

    @Test
    void slot_that_a_computer_holds_or_that_is_closed_fails() {
        for (int state : new int[]{LobbyTable.SLOT_COMPUTER, LobbyTable.SLOT_CLOSED}) {
            this.machines.clear();

            Machine host = this.host(RoomGameOptions.MELEE, new int[]{OPEN, OPEN, OPEN}, new int[]{TERRAN, TERRAN, TERRAN},
                                     RANDOM, new int[0], 2, Map.of("guest", 2));

            this.run(SETTLE_STEPS);

            Assertions.assertNull(host.failure);

            host.requireLobby().setSlotState(2, state);
            this.run(SETTLE_STEPS);

            Assertions.assertEquals(state == LobbyTable.SLOT_COMPUTER ? "slot 2 of guest holds a computer player" : "slot 2 of guest is closed",
                                    host.failure);
        }
    }
}
