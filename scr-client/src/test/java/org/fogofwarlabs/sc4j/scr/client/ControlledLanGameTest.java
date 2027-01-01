package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkFailure;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureKind;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.SyncMismatch;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueNavigator;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.HostLaunch;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.JoinLaunch;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandInput;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.OutcomeBox;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.CorpusTest;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryRefusal;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryRefusalException;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanRecord;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.fogofwarlabs.sc4j.scr.net.room.*;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Plays LAN games of two headless SC:R clients over an in-memory network, with a control on both clients or on one of them, and verifies the hold
 * before the first tick, the advances, the state hashes, the waiting dialog after a hold, the writes into the memory of the held games, the events
 * of the stage, the outcome boxes, the races of a launched game and the leave of a client that closes in the lobby.
 */
@RequiresInstallation
final class ControlledLanGameTest {
    private static final @NotNull String MAP_FILE = "(4)Blood Bath.scm";
    private static final @NotNull String MAP_NAME = "Blood Bath";
    private static final @NotNull String GAME_NAME = "controlled game";
    private static final @NotNull Map<@NotNull String, @NotNull Object> OPTIONS = Map.of("renderer", "sd");

    /**
     * The most host time in milliseconds that a step of a test may take, which includes the countdown of the lobby.
     */
    private static final long STEP_LIMIT = 60_000L;
    private static final long ROUND_MILLISECONDS = 1L;
    /**
     * The least host time in milliseconds of a round whose frames take as long as their scene time.
     */
    private static final long FRAME_ROUND_MILLISECONDS = 16L;

    /**
     * A hold in milliseconds that is longer than the wait before the waiting dialog opens.
     */
    private static final long LONG_HOLD = 3_500L;
    /**
     * The time limit in milliseconds of an advance without the turns of the other player, which is shorter than that wait.
     */
    private static final long SHORT_WAIT = 1_000L;
    /**
     * The time in milliseconds in which a guest receives the leave of the host, which is shorter than {@link LanLobby#TIMEOUT}.
     */
    private static final long LEAVE_LIMIT = 2_000L;

    /**
     * The room slot that the guest joins and the last one of the map.
     */
    private static final int GUEST_SLOT = 1;
    private static final int LAST_SLOT = 3;

    private static final int FIRST_TICKS = 40;
    private static final int SECOND_TICKS = 80;
    private static final int LAST_TICKS = 120;
    private static final int UNREACHED_TICKS = 1_000;

    private static final int FIRST_TARGET = 1_000;
    private static final int SECOND_TARGET = 2_000;

    private static final int CHANGED_MINERALS = 1_000;

    private static final int MINERALS_ADDRESS = 0x57F0F0;
    private static final int FIRST_UNIT_ADDRESS = 0x628430;
    private static final int HIT_POINTS_FIELD = 0x08;
    private static final int WRITTEN_MINERALS = 4_321;
    private static final int WRITTEN_HIT_POINTS = 7 * 256;

    /**
     * Sends and receives on an endpoint of the shared network, one thread at a time: the clients keep their connections on threads of their own.
     */
    private final class SharedLink implements DatagramLink<NetworkAddress> {
        private final @NotNull DatagramEndpoint endpoint;

        private SharedLink(@NotNull DatagramEndpoint endpoint) {
            this.endpoint = endpoint;
        }

        /**
         * @return the longest datagram the link carries, in bytes
         */
        @Override
        public int getMaximumDatagramLength() {
            return this.endpoint.getMaximumDatagramLength();
        }

        /**
         * Sends one datagram: the remaining bytes of the buffer.
         *
         * @param datagram the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
         * @param target   the receiver's address
         * @throws IOException if the link is closed or the datagram cannot be sent
         */
        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull NetworkAddress target) throws IOException {
            synchronized (ControlledLanGameTest.this.network) {
                this.endpoint.send(datagram, target);
            }
        }

        /**
         * Receives the next waiting datagram into the buffer, from its position; a datagram longer than the remaining space is cut. Returns at once
         * when none is waiting.
         *
         * @param buffer the buffer that receives the datagram
         * @return the sender's address, or {@code null} if no datagram is waiting
         * @throws IOException if the link is closed
         */
        @Override
        public @Nullable NetworkAddress receive(@NotNull ByteBuffer buffer) throws IOException {
            synchronized (ControlledLanGameTest.this.network) {
                return this.endpoint.receive(buffer);
            }
        }

        /**
         * Closes the link; it receives and sends nothing afterwards.
         *
         * @throws IOException if the link cannot be closed
         */
        @Override
        public void close() throws IOException {
            synchronized (ControlledLanGameTest.this.network) {
                this.endpoint.close();
            }
        }
    }

    /**
     * Opens the game sockets of one client on the shared network, each on an endpoint of its own, and reaches the host of a listed game at once. It
     * publishes nothing.
     */
    private final class SharedNetworkProvider implements NetworkProvider {
        private @NotNull DatagramEndpoint endpoint;
        private boolean endpointUsed;
        private @Nullable ListedGame connected;

        private SharedNetworkProvider(@NotNull DatagramEndpoint endpoint) {
            this.endpoint     = endpoint;
            this.endpointUsed = false;
            this.connected    = null;
        }

        /**
         * Lists the games found on the network, except the one this client hosts.
         *
         * @return the games
         */
        @Override
        public @NotNull List<ListedGame> getGames() {
            return List.copyOf(ControlledLanGameTest.this.listedGames);
        }

        /**
         * @return the game whose host {@link #connect} made reachable, with the host's own game attributes, or {@code null} while the connection is pending, has failed or was never started
         */
        @Override
        public @Nullable ListedGame getConnectedGame() {
            return this.connected;
        }

        /**
         * @return why the connection {@link #connect} started failed ({@link ProviderSession.JoinState#REJECTED} or {@link ProviderSession.JoinState#TIMED_OUT}), or {@code null} while it is pending or reached the host
         */
        @Override
        public ProviderSession.@Nullable JoinState getConnectionFailure() {
            return null;
        }

        /**
         * @return {@code true} if the hosted game may start as far as the network goes (every pair of its players can reach each other) or this client hosts no game, {@code false} otherwise
         */
        @Override
        public boolean isReadyToStart() {
            return true;
        }

        /**
         * @return why the network cannot list, host or join games, or {@code null} while it can or is still trying (the client shows its text)
         */
        @Override
        public @Nullable LinkFailure getFailure() {
            return null;
        }

        /**
         * Sets the player's presence record, publishing it or updating it, on a network that shows presences.
         *
         * @param record the presence record
         */
        @Override
        public void setPresence(@NotNull LanRecord record) {
        }

        /**
         * Sets the hosted game's record, publishing the game or updating it.
         *
         * @param record the game record
         * @param port   the game socket's local port ({@link GameProxySocket#getLocalPort()})
         */
        @Override
        public void setGame(@NotNull LanRecord record, int port) {
        }

        /**
         * Withdraws the hosted game of the given name.
         *
         * @param name the game name
         */
        @Override
        public void withdraw(@NotNull String name) {
        }

        /**
         * Opens the socket of a hosted or joined game on this network; closing the socket ends the game's use of the network.
         *
         * @param port the local UDP port on the local network, {@link GameProxySocket#GAME_PORT} for a game
         * @return the opened socket
         * @throws IOException if the socket cannot be opened
         */
        @Override
        public @NotNull GameProxySocket openGameSocket(int port) throws IOException {
            if (this.endpointUsed) {
                synchronized (ControlledLanGameTest.this.network) {
                    this.endpoint = ControlledLanGameTest.this.network.open();
                }
            }

            this.endpointUsed = true;

            return GameProxySocket.open(new SharedLink(this.endpoint), this.endpoint.getLocalAddress().getPort());
        }

        /**
         * Starts making the host of a listed game reachable for the game socket; {@link #getConnectedGame()} returns the game once it is.
         *
         * @param game the game, as {@link #getGames()} listed it
         */
        @Override
        public void connect(@NotNull ListedGame game) {
            this.connected = game;
        }

        /**
         * Carries out the network's due work without waiting.
         */
        @Override
        public void update() {
        }

        /**
         * Closes the network: it withdraws what it published and closes its sockets.
         */
        @Override
        public void close() {
        }
    }

    /**
     * Records the network events and the ends of the shown games.
     */
    private static final class RecordingListener implements GameStageListener {
        private final @NotNull List<@NotNull Integer> desyncCounts;
        private final @NotNull List<@NotNull PeerDeparture> departures;
        private final @NotNull List<@NotNull String> endReasons;

        private RecordingListener() {
            this.desyncCounts = new ArrayList<>();
            this.departures   = new ArrayList<>();
            this.endReasons   = new ArrayList<>();
        }

        /**
         * Called for each desync that the shown network game detects ({@link NetworkEvents#onDesync}).
         *
         * @param mismatch    the participant whose sync value does not match and what was compared
         * @param tick        the tick about to run when the sync value was checked
         * @param desyncCount the number of desyncs of the game so far, this one included
         */
        @Override
        public void onDesynced(@NotNull SyncMismatch mismatch, int tick, int desyncCount) {
            this.desyncCounts.add(desyncCount);
        }

        /**
         * Called once for each other participant of the shown network game that departed ({@link NetworkEvents#onDeparture}). The departure of the local
         * participant is not reported.
         *
         * @param departure the departure
         * @param tick      the tick about to run, the same on every machine
         */
        @Override
        public void onDeparted(@NotNull PeerDeparture departure, int tick) {
            this.departures.add(departure);
        }

        /**
         * Called exactly once for each game that ended: for the first end of a shown game, or for an end passed to {@link GameStage#end} while no game
         * is shown. During the call {@link GameStage#findEnd} returns the end and {@link GameStage#getTick} the number of ticks of that game.
         * {@link GameStage#findSession} returns its session if the game is still shown.
         * <p>
         * If {@link GameStage#end} is called during a tick, this call can precede the {@link #onTick} call of that tick. For a game that was shown and
         * left while a scene opened, the call follows {@link #onLeft} when the result of the opening is known ({@link GameStage#beginOpening}).
         *
         * @param end the end
         */
        @Override
        public void onEnded(@NotNull SimulationEnd end) {
            this.endReasons.add(end.getReason());
        }
    }

    /**
     * One client with its lobby.
     */
    private static final class Machine {
        private final @NotNull String name;
        private final @NotNull NetworkAddress address;
        private final @NotNull LanClient lan;
        private final @NotNull ClientSceneScenario scenario;
        private final @NotNull RecordingListener events;
        private boolean closed;

        private Machine(@NotNull String name, @NotNull NetworkAddress address, @NotNull LanClient lan, @NotNull ClientSceneScenario scenario) {
            this.name     = name;
            this.address  = address;
            this.lan      = lan;
            this.scenario = scenario;
            this.events   = new RecordingListener();
            this.closed   = false;

            scenario.getStage().addListener(this.events);
        }

        private @NotNull LanLobby requireLobby() {
            LanLobby lobby = this.lan.getLobby();

            Assertions.assertNotNull(lobby, this.name + " is in a lobby");

            return lobby;
        }

        private @NotNull ClientSession requireSession() {
            return this.scenario.getScrClient().games.requireSession();
        }

        private int getTick() {
            return this.scenario.getStage().getTick();
        }

        private org.fogofwarlabs.sc4j.engine.game.@NotNull Game getEngineGame() {
            return this.requireSession().getGame().getEngineGame();
        }

        private boolean isWaitingDialogDue() {
            return !this.requireSession().getNetworkWaitingPlayers().isEmpty();
        }

        /**
         * Closes the client; its frames and its lobby run no more.
         */
        private void closeClient() throws Exception {
            this.closed = true;

            this.scenario.close();
        }
    }

    /**
     * Selects one unit of the local player in the interface of a client.
     */
    private static void selectOwnUnit(@NotNull ClientSession session) {
        UnitPool units = session.getGame().getUnitSystem().requireUnitPool();
        Unit unit = units.getUnit(units.getFirstOwnerIndex(session.getLocalPlayer()));
        WorldInterface world = Assertions.assertInstanceOf(WorldInterface.class, session.getPresentation().getInterfaceLink().getLocalSelection());

        Assertions.assertEquals(CommandInput.Result.COMMAND, world.getCommandInput().select(unit));
    }

    private static int readDword(@NotNull ClientSession session, int address) {
        ClassicMemoryReader memory = session.getView().getMemoryView();
        byte[] bytes = new byte[Integer.BYTES];

        Assertions.assertEquals(bytes.length, memory.read(address, bytes, 0, bytes.length));

        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    private static void writeDword(@NotNull ClientSession session, int address, int value) {
        session.writeMemory(address, ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array());
    }

    /**
     * Writes the minerals of the first player and the hit points of the first active unit.
     */
    private static void writeValues(@NotNull ClientSession session, int minerals, int hitPoints) {
        writeDword(session, MINERALS_ADDRESS, minerals);
        writeDword(session, readDword(session, FIRST_UNIT_ADDRESS) + HIT_POINTS_FIELD, hitPoints);
    }

    /**
     * Writes the minerals with a script and returns {@code written}, or the code and the address of the error.
     */
    private static @NotNull String evaluateWrite(@NotNull DevToolsClientScenario program) {
        return (String) program.evaluateValue("(() => { try { memory.write(" + MINERALS_ADDRESS + ", " + WRITTEN_MINERALS + "); return 'written'; } " +
                                              "catch (error) { return error.code + ' ' + error.address; } })()").get("value");
    }


    private final @NotNull InMemoryDatagramNetwork network;
    private final @NotNull List<@NotNull ListedGame> listedGames;
    private final @NotNull List<@NotNull Machine> machines;

    ControlledLanGameTest() {
        this.network     = new InMemoryDatagramNetwork();
        this.listedGames = new ArrayList<>();
        this.machines    = new ArrayList<>();
    }

    @AfterEach
    void tearDown() throws Exception {
        for (Machine machine : this.machines) {
            this.close(machine);
        }
    }

    @Test
    void two_controlled_clients_stop_at_the_same_tick_and_a_long_hold_opens_no_waiting_dialog(@TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", true);
        Machine guest = this.open(folder, "guest", true);

        this.startGame(folder);

        for (Machine machine : this.machines) {
            Assertions.assertEquals(GameSession.Kind.NETWORK, Objects.requireNonNull(machine.scenario.getStage().findSession()).getKind());
            Assertions.assertEquals(0, machine.getTick(), machine.name + " is held before its first tick");
        }

        SimulationAdvance alone = this.advance(host, UNREACHED_TICKS, SHORT_WAIT);

        Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, alone.findStop());
        Assertions.assertTrue(host.getTick() < FIRST_TICKS, () -> "the host waits for the guest at tick " + host.getTick());
        Assertions.assertEquals(0, guest.getTick());

        int heldTick = host.getTick();

        this.runFor(LONG_HOLD);

        Assertions.assertEquals(heldTick, host.getTick(), "the host runs no tick while it is held");
        Assertions.assertFalse(host.isWaitingDialogDue(), "a held client waits for nobody");

        SimulationAdvance afterHold = this.advance(host, UNREACHED_TICKS, SHORT_WAIT);

        Assertions.assertEquals(SimulationAdvance.Stop.TIME_LIMIT, afterHold.findStop());
        Assertions.assertTrue(host.requireSession().isWaitingForTurns());
        Assertions.assertFalse(host.isWaitingDialogDue(), "the time of the hold does not count as waiting");

        this.advanceTo(FIRST_TICKS);
        this.advanceTo(SECOND_TICKS);

        for (Machine machine : this.machines) {
            Assertions.assertEquals(List.of(), machine.events.desyncCounts, machine.name);
            Assertions.assertEquals(List.of(), machine.events.departures, machine.name);
            Assertions.assertEquals(List.of(), machine.events.endReasons, machine.name);
        }
    }

    @Test
    void two_clients_that_go_back_at_the_same_tick_stay_in_step(@TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", true);
        Machine guest = this.open(folder, "guest", true);
        Path replay = folder.resolve("remaining.rep");

        this.startGame(folder);

        List<SimulationState> first = this.saveStates();

        // The selection of this order is shown when the second states are saved.
        ClientSceneScenario.orderWorker(host.requireSession(), SECOND_TARGET, SECOND_TARGET);
        this.advanceTo(FIRST_TICKS);
        ClientSceneScenario.orderWorker(host.requireSession(), FIRST_TARGET, FIRST_TARGET);
        this.advanceTo(FIRST_TICKS + 1);
        ClientSceneScenario.orderWorker(guest.requireSession(), SECOND_TARGET, FIRST_TARGET);

        List<SimulationState> second = this.saveStates();

        this.advanceTo(SECOND_TICKS);

        long expected = host.getEngineGame().computeSharedStateHash();

        for (int count = 0; count < 2; count++) {
            ClientSceneScenario.orderWorker(guest.requireSession(), SECOND_TARGET, SECOND_TARGET);
            this.advanceTo(SECOND_TICKS + count + 1);
            this.restoreStates(second);
            this.advanceTo(SECOND_TICKS);

            Assertions.assertEquals(expected, host.getEngineGame().computeSharedStateHash(), "the orders in transit run again");
        }

        this.restoreStates(first);
        this.advanceTo(SECOND_TICKS);

        Assertions.assertNotEquals(expected, host.getEngineGame().computeSharedStateHash(), "no order runs");

        this.restoreStates(second);
        this.advanceTo(SECOND_TICKS);
        ClientSceneScenario.orderWorker(host.requireSession(), SECOND_TARGET, SECOND_TARGET);
        this.advanceTo(LAST_TICKS);

        for (Machine machine : this.machines) {
            Assertions.assertEquals(List.of(), machine.events.desyncCounts, machine.name);
            Assertions.assertEquals(List.of(), machine.events.departures, machine.name);
            Assertions.assertEquals(List.of(), machine.events.endReasons, machine.name);
        }

        long played = host.getEngineGame().computeSharedStateHash();

        Files.write(replay, host.requireSession().writeReplay());

        try (ClientSession viewer = ClientSceneScenario.startReplay(replay)) {
            while (viewer.getGame().getCurrentFrame() < host.requireSession().getGame().getCurrentFrame()) {
                Assertions.assertTrue(viewer.stepFrame(false), viewer.getStatus());
            }

            Assertions.assertEquals(played, viewer.getGame().getEngineGame().computeSharedStateHash(), "the replay plays the remaining game");
        }
    }

    @Test
    void a_client_that_goes_back_alone_causes_desyncs(@TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", true);

        this.open(folder, "guest", true);
        this.startGame(folder);
        this.advanceTo(FIRST_TICKS);

        SimulationState state = host.scenario.getControl().saveState();

        this.advanceTo(SECOND_TICKS);
        host.scenario.getControl().restoreState(state);

        for (Machine machine : this.machines) {
            machine.scenario.getControl().advance(new SimulationAdvance.Builder(UNREACHED_TICKS).setTimeLimit(LONG_HOLD).build());
        }

        this.runUntil(() -> this.machines.stream().noneMatch(machine -> machine.events.desyncCounts.isEmpty()), "both clients report a desync");

        for (Machine machine : this.machines) {
            Assertions.assertNull(machine.requireSession().getFailureBoundary(), machine.name);
        }
    }

    @Test
    void shared_state_hashes_stay_equal_after_one_player_selects_a_unit(@TempDir @NotNull Path folder) throws Exception {
        this.open(folder, "host", true);

        Machine guest = this.open(folder, "guest", true);

        this.startGame(folder);
        this.advanceTo(FIRST_TICKS);

        selectOwnUnit(guest.requireSession());

        this.advanceTo(SECOND_TICKS);

        long[] hashes = this.machines.stream().mapToLong(machine -> machine.getEngineGame().computeStateHash()).toArray();

        Assertions.assertNotEquals(hashes[0], hashes[1], "only the client of the player holds the mark of the selected unit");

        for (Machine machine : this.machines) {
            Assertions.assertEquals(List.of(), machine.events.desyncCounts, machine.name);
        }
    }

    @Test
    void a_client_without_a_control_waits_for_a_held_player_and_its_departure_is_reported_once(@TempDir @NotNull Path folder) throws Exception {
        Machine controlled = this.open(folder, "controlled", true);
        Machine free = this.open(folder, "free", false);

        this.startGame(folder);
        this.runFor(LONG_HOLD);

        int waitingTick = free.getTick();

        Assertions.assertEquals(0, controlled.getTick());
        Assertions.assertTrue(waitingTick < FIRST_TICKS, () -> "the free client waits at tick " + waitingTick);
        Assertions.assertTrue(free.isWaitingDialogDue(), "a client that is not held shows the waiting dialog");

        SimulationAdvance advance = this.advance(controlled, FIRST_TICKS, SimulationAdvance.NO_TIME_LIMIT);

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(FIRST_TICKS, controlled.getTick());
        Assertions.assertTrue(free.getTick() > waitingTick);
        Assertions.assertFalse(controlled.isWaitingDialogDue());

        this.close(free);

        SimulationAdvance afterDeparture = this.advance(controlled, SECOND_TICKS, SimulationAdvance.NO_TIME_LIMIT);

        Assertions.assertTrue(afterDeparture.getTicksRun() > 0);
        Assertions.assertEquals(1, controlled.events.departures.size());
        Assertions.assertEquals(DepartureKind.LEFT, controlled.events.departures.getFirst().getKind());
        Assertions.assertEquals(List.of(), free.events.departures, "a client reports no departure of its own player");
        Assertions.assertEquals(List.of(SimulationEnd.LEFT_REASON), free.events.endReasons);
    }

    @Test
    void host_that_closes_its_client_in_the_lobby_leaves_the_room_of_its_guest(@TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", false);
        Machine guest = this.open(folder, "guest", false);

        this.openLobby(folder);
        host.scenario.showRoom(host.lan);
        host.scenario.runFrame();
        host.closeClient();

        long limit = System.currentTimeMillis() + LEAVE_LIMIT;

        this.runLobbies(() -> guest.requireLobby().hasHostLeft() || System.currentTimeMillis() >= limit, "the guest receives the leave of the host");
        Assertions.assertTrue(guest.requireLobby().hasHostLeft(), "the host left the lobby of the guest");
    }

    /**
     * The guest was in the room before and left, so its slots keep the race of that visit and no slot waits for a race. The host then starts the
     * game as soon as the launched guest is in the room, in any slot or in the one the launch gives it, with the shortest countdown.
     */
    @ParameterizedTest
    @ValueSource(ints = {PlayerSlots.NO_SLOT, GUEST_SLOT, LAST_SLOT})
    void launched_players_start_with_their_races_on_both_clients(int guestSlot, @TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", false);
        Machine guest = this.open(folder, "guest", false);
        LocalFile map = this.openLobby(folder);

        for (int slot : new int[]{GUEST_SLOT, LAST_SLOT}) {
            host.requireLobby().swapSlots(guest.requireLobby().getLocalPlayerSlot(), slot);
            this.runLobbies(() -> guest.requireLobby().getLocalPlayerSlot() == slot, "the guest is in slot " + slot);
            guest.requireLobby().changeRace(ScrRaceIds.TERRAN);
            this.runLobbies(() -> host.requireLobby().getRecord(slot).getRace() == ScrRaceIds.TERRAN, "slot " + slot + " has the race");
        }

        guest.lan.leave();
        this.runLobbies(() -> host.requireLobby().getRecord(LAST_SLOT).getType() == LobbyTable.TYPE_OPEN, "the guest left");

        Map<String, Integer> playerSlots = guestSlot == PlayerSlots.NO_SLOT ? Map.of() : Map.of(guest.name, guestSlot);

        this.listedGames.add(new ListedGame(Objects.requireNonNull(host.lan.getGameInformation()), host.address, 0L));
        host.scenario.showLaunch(host.lan, new HostLaunch(map, false,
                                                          ScrRaceIds.PROTOSS, new int[0],
                                                          GameSpeed.FASTEST, null,
                                                          host.address.getPort(), 2, playerSlots,
                                                          host.name, false));
        guest.scenario.showLaunch(guest.lan, new JoinLaunch(host.address, NetworkClock.SYSTEM, ScrRaceIds.ZERG, guest.name, false));
        this.runRounds(() -> this.machines.stream().allMatch(machine -> machine.lan.getLobby() != null &&
                                                                        machine.lan.getLobby().getState() == ScrGameRoom.State.GAME),
                       "the launched game starts", true, FRAME_ROUND_MILLISECONDS);

        for (Machine machine : this.machines) {
            LanLobby lobby = machine.requireLobby();
            Map<String, Integer> races = new HashMap<>();

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                if (PlayerSlots.isPlayerRecord(lobby.getRecord(slot))) {
                    races.put(lobby.getRecord(slot).getName(), lobby.getRecord(slot).getRace());
                }
            }

            Assertions.assertEquals(Map.of(host.name, ScrRaceIds.PROTOSS, guest.name, ScrRaceIds.ZERG), races, machine.name);
        }
    }

    @Test
    void equal_writes_at_the_same_tick_keep_the_games_of_both_clients_equal(@TempDir @NotNull Path folder) throws Exception {
        this.open(folder, "host", true);
        this.open(folder, "guest", true);
        this.startGame(folder);

        int lastTick = 0;

        // Write before the first tick and after several ticks, each time other values.
        for (int tick : new int[]{FIRST_TICKS, SECOND_TICKS, LAST_TICKS}) {
            for (Machine machine : this.machines) {
                writeValues(machine.requireSession(), WRITTEN_MINERALS + lastTick, WRITTEN_HIT_POINTS + lastTick);
                Assertions.assertEquals(WRITTEN_MINERALS + lastTick, readDword(machine.requireSession(), MINERALS_ADDRESS), machine.name);
            }

            this.advanceTo(tick);

            lastTick = tick;
        }

        for (Machine machine : this.machines) {
            Assertions.assertEquals(List.of(), machine.events.desyncCounts, machine.name);
            Assertions.assertEquals(List.of(), machine.events.endReasons, machine.name);
        }
    }

    @Test
    void a_write_on_one_client_is_reported_as_a_desync(@TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", true);

        this.open(folder, "guest", true);
        this.startGame(folder);
        this.advanceTo(FIRST_TICKS);

        writeDword(host.requireSession(), MINERALS_ADDRESS, WRITTEN_MINERALS);

        this.advanceAll(LAST_TICKS);

        long[] hashes = this.machines.stream().mapToLong(machine -> machine.getEngineGame().computeSharedStateHash()).toArray();

        Assertions.assertNotEquals(hashes[0], hashes[1]);

        for (Machine machine : this.machines) {
            Assertions.assertFalse(machine.events.desyncCounts.isEmpty(), machine.name);
        }
    }

    @Test
    void a_client_whose_next_tick_waits_for_the_other_player_refuses_a_write(@TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", true);

        this.open(folder, "guest", true);
        this.startGame(folder);
        this.advance(host, UNREACHED_TICKS, SHORT_WAIT);

        ClassicMemoryRefusalException refusal = Assertions.assertThrows(ClassicMemoryRefusalException.class,
                                                                        () -> writeDword(host.requireSession(), MINERALS_ADDRESS, WRITTEN_MINERALS));

        Assertions.assertEquals(ClassicMemoryRefusal.GAME_NOT_WRITABLE, refusal.getRefusal());
        Assertions.assertEquals(MINERALS_ADDRESS, refusal.getAddress());

        this.advanceTo(FIRST_TICKS);

        for (Machine machine : this.machines) {
            writeValues(machine.requireSession(), WRITTEN_MINERALS, WRITTEN_HIT_POINTS);
        }

        this.advanceTo(SECOND_TICKS);

        for (Machine machine : this.machines) {
            Assertions.assertEquals(List.of(), machine.events.desyncCounts, machine.name);
        }
    }

    @Test
    @CorpusTest({ExternalInput.INSTALLATION, ExternalInput.WASMTIME})
    void scripts_write_only_while_the_game_is_held_and_no_advance_runs(@TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", true);

        this.open(folder, "guest", true);
        this.startGame(folder);
        this.advanceTo(FIRST_TICKS);

        try (DevToolsClientScenario program = this.connect(host)) {
            Assertions.assertEquals("written", evaluateWrite(program));

            // The guest is held, so the advance of the host does not end.
            SimulationAdvance advance = new SimulationAdvance.Builder(UNREACHED_TICKS).build();

            host.scenario.getControl().advance(advance);

            Assertions.assertEquals("gameNotWritable " + MINERALS_ADDRESS, evaluateWrite(program));
            Assertions.assertFalse(advance.isDone());

            host.scenario.getControl().resume();

            Assertions.assertEquals("gameNotWritable " + MINERALS_ADDRESS, evaluateWrite(program));
        }
    }

    @Test
    void each_desync_is_reported_to_both_clients(@TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", true);

        this.open(folder, "guest", true);
        this.startGame(folder);
        this.advanceTo(FIRST_TICKS);

        ClientSession session = host.requireSession();
        Player player = session.getGame().getPlayerTable().getPlayer(session.getLocalPlayer());

        Assertions.assertNotNull(player);

        player.setMinerals(player.getMinerals() + CHANGED_MINERALS);

        this.advanceAll(LAST_TICKS);

        for (Machine machine : this.machines) {
            List<Integer> counts = machine.events.desyncCounts;

            Assertions.assertTrue(counts.size() > 1, () -> machine.name + " reports " + counts);

            for (int index = 0; index < counts.size(); index++) {
                Assertions.assertEquals(index + 1, counts.get(index), machine.name);
            }

            Assertions.assertEquals(List.of(), machine.events.endReasons, machine.name);
        }
    }

    @Test
    void a_game_that_continued_after_its_victory_box_opens_only_the_box_of_a_lost_network(@TempDir @NotNull Path folder) throws Exception {
        Machine host = this.open(folder, "host", true);

        this.open(folder, "guest", true);
        this.startGame(folder);
        this.advanceTo(FIRST_TICKS);

        ScrClient client = host.scenario.getScrClient();
        OutcomeDialogs outcomes = client.games.requireOutcomes();

        client.games.requirePresenter().presentOutcome(ScrTriggerContext.OUTCOME_VICTORY_SCREEN);

        Assertions.assertTrue(outcomes.isOpen());
        Assertions.assertTrue(outcomes.press(OutcomeBox.SECOND_BUTTON));
        Assertions.assertFalse(outcomes.isOpen());

        client.games.requirePresenter().presentOutcome(ScrTriggerContext.OUTCOME_VICTORY_SCREEN);

        Assertions.assertFalse(outcomes.isOpen(), "the player already chose to continue");

        outcomes.openDisconnected();

        Assertions.assertTrue(outcomes.isOpen());
        Assertions.assertSame(outcomes, client.games.requireOutcomes(), "no box ended the game");
    }

    /**
     * Opens a client that shows its menus.
     */
    private @NotNull Machine open(@NotNull Path folder, @NotNull String name, boolean controlled) throws Exception {
        Path directory = Files.createDirectories(folder.resolve(name));
        LocalFolder maps = LocalFolder.of(Files.createDirectories(directory.resolve("maps")));
        DatagramEndpoint endpoint = this.network.open();
        LanClient lan = LanClient.open(TestWorkUtils.getScope(), name, new SharedNetworkProvider(endpoint), new MapFolders(List.of(maps), maps),
                                       TestModAccess.createAllowing(directory).getFiles());
        ClientSceneScenario scenario = controlled ? ClientSceneScenario.openControlled(directory, OPTIONS) : new ClientSceneScenario(directory, OPTIONS);
        Machine machine = new Machine(name, endpoint.getLocalAddress(), lan, scenario);

        this.machines.add(machine);
        scenario.runToMenus();

        return machine;
    }

    /**
     * Hosts a game on the first client and joins it with the others.
     *
     * @return the map of the host
     */
    private @NotNull LocalFile openLobby(@NotNull Path folder) throws Exception {
        Path mapPath = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_FILE);
        Machine host = this.machines.getFirst();

        for (Machine machine : this.machines) {
            Files.copy(mapPath, folder.resolve(machine.name).resolve("maps").resolve(MAP_FILE));
        }

        LocalFile map = LocalFile.of(folder.resolve(host.name).resolve("maps").resolve(MAP_FILE));
        ChkFile scenario = ChkFile.parseTolerant(MpqArchive.open(map).readFile(ChkFile.ARCHIVE_ENTRY));

        host.lan.host(GAME_NAME, ScrRoomClient.HostedMap.read(map, scenario, MAP_NAME), RoomGameOptions.MELEE, GameSpeed.FASTEST);

        GameInformation information = Objects.requireNonNull(host.lan.getGameInformation());

        for (Machine guest : this.machines.subList(1, this.machines.size())) {
            guest.lan.join(new ListedGame(information, host.address, 0L));
            this.runLobbies(() -> guest.lan.getState() == ScrRoomClient.State.LOBBY && guest.lan.getMapPath() != null &&
                                  guest.requireLobby().getPlayerSlot(Objects.requireNonNull(guest.lan.getSession()).getLocalId()) >= 0,
                            guest.name + " joins the lobby");
        }

        this.runLobbies(host.requireLobby()::isMapTransferComplete, "every client has the map");

        return map;
    }

    /**
     * Hosts a game on the first client, joins it with the others, starts it and runs the clients until the stage of each shows the game.
     */
    private void startGame(@NotNull Path folder) throws Exception {
        Machine host = this.machines.getFirst();

        this.openLobby(folder);
        Assertions.assertTrue(host.requireLobby().startGame());
        this.runLobbies(() -> this.machines.stream().allMatch(machine -> machine.requireLobby().getState() == ScrGameRoom.State.GAME),
                        "the lobby starts the game");

        for (Machine machine : this.machines) {
            LocalFile machineMap = Objects.requireNonNull(machine.lan.getMapPath());

            machine.lan.startNetworkThread();
            machine.scenario.startGame(GlueGameRequest.createNetwork(machineMap, machine.name, true, machine.lan, null, GameSpeed.FASTEST, false,
                                                                     GlueNavigator.Destination.MAIN_MENU));
        }

        this.runUntil(() -> this.machines.stream().allMatch(machine -> machine.scenario.getStage().findSession() != null), "both games are shown");
    }

    /**
     * Advances every client to a tick and checks that both stop there with the same state.
     */
    private void advanceTo(int tick) throws Exception {
        List<SimulationAdvance> advances = this.advanceAll(tick);
        long sharedHash = this.machines.getFirst().getEngineGame().computeSharedStateHash();

        for (int index = 0; index < advances.size(); index++) {
            Machine machine = this.machines.get(index);

            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advances.get(index).findStop(), machine.name);
            Assertions.assertEquals(tick, machine.getTick(), machine.name);
            Assertions.assertEquals(sharedHash, machine.getEngineGame().computeSharedStateHash(), machine.name);
        }
    }

    /**
     * Advances every client to a tick and returns the advances in the order of the clients after all of them ended.
     */
    private @NotNull List<@NotNull SimulationAdvance> advanceAll(int tick) throws Exception {
        List<SimulationAdvance> advances = new ArrayList<>();

        for (Machine machine : this.machines) {
            SimulationAdvance advance = new SimulationAdvance.Builder(tick - machine.getTick()).build();

            machine.scenario.getControl().advance(advance);
            advances.add(advance);
        }

        this.runUntil(() -> advances.stream().allMatch(SimulationAdvance::isDone), "all advances to tick " + tick + " end");

        return advances;
    }

    /**
     * Advances one client while the frames of all clients run.
     */
    private @NotNull SimulationAdvance advance(@NotNull Machine machine, int ticks, long timeLimit) throws Exception {
        SimulationAdvance advance = new SimulationAdvance.Builder(ticks).setTimeLimit(timeLimit).build();

        machine.scenario.getControl().advance(advance);
        this.runUntil(advance::isDone, "the advance of " + machine.name + " ends");

        return advance;
    }

    /**
     * Connects a program to the control port of a client. The frames of all clients run while the program waits.
     */
    private @NotNull DevToolsClientScenario connect(@NotNull Machine machine) throws Exception {
        String url = Objects.requireNonNull(machine.scenario.getClient().findControl()).getSocketUrl();

        return DevToolsClientScenario.connect(URI.create(url).getPort(), () -> {
            try {
                for (Machine running : this.machines) {
                    running.scenario.runFrame();
                }
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        });
    }

    private @NotNull List<@NotNull SimulationState> saveStates() {
        return this.machines.stream().map(machine -> machine.scenario.getControl().saveState()).toList();
    }

    /**
     * Goes back to the states of all clients, in the order of the clients.
     */
    private void restoreStates(@NotNull List<@NotNull SimulationState> states) {
        for (int index = 0; index < states.size(); index++) {
            Machine machine = this.machines.get(index);

            machine.scenario.getControl().restoreState(states.get(index));

            Assertions.assertEquals(states.get(index).getTick(), machine.getTick(), machine.name);
        }
    }

    private void runFor(long milliseconds) throws Exception {
        long end = System.currentTimeMillis() + milliseconds;

        this.runUntil(() -> System.currentTimeMillis() >= end, "the time passes");
    }

    /**
     * Runs the frames of all open clients until the condition holds.
     */
    private void runUntil(@NotNull BooleanSupplier condition, @NotNull String name) throws Exception {
        this.runRounds(condition, name, true, ROUND_MILLISECONDS);
    }

    /**
     * Runs the lobbies of all clients until the condition holds.
     */
    private void runLobbies(@NotNull BooleanSupplier condition, @NotNull String name) throws Exception {
        this.runRounds(condition, name, false, ROUND_MILLISECONDS);
    }

    private void runRounds(@NotNull BooleanSupplier condition, @NotNull String name, boolean frames, long roundMilliseconds) throws Exception {
        long limit = System.currentTimeMillis() + STEP_LIMIT;

        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() >= limit) {
                throw Exceptions.newIllegalStateException("The time passed before this happened: {0}", name);
            }

            for (Machine machine : this.machines) {
                if (machine.closed) {
                    continue;
                }

                if (frames) {
                    machine.scenario.runFrame();
                } else {
                    machine.lan.update();
                }
            }

            Thread.sleep(roundMilliseconds);
        }
    }

    private void close(@NotNull Machine machine) throws Exception {
        if (!machine.closed) {
            machine.closeClient();
            machine.lan.close();
        }
    }
}
