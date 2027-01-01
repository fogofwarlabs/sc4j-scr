package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkFailure;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.session.*;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanRecord;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPacket;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPeer;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.fogofwarlabs.sc4j.scr.net.room.ListedGame;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Verifies the in-game turn stream of {@link LanTurnTransport} over {@link ProviderSession}s connected in memory: the waiting dialog, its
 * countdown, dropping and leaving, the wait rule holds and the game's keep-alive interval.
 */
final class LanTurnTransportTest {
    private static final @NotNull NetworkAddress HOST = NetworkAddress.parse("192.168.0.88", GameProxySocket.GAME_PORT);
    private static final @NotNull NetworkAddress JOINER = NetworkAddress.parse("192.168.0.2", GameProxySocket.GAME_PORT);
    private static final @NotNull NetworkAddress SECOND_JOINER = NetworkAddress.parse("192.168.0.3", GameProxySocket.GAME_PORT);

    private static final int CLOCK_BASE = 10_000_000;
    private static final int HOST_PLAYER = 0;
    private static final int JOINER_PLAYER = 1;
    private static final int SECOND_JOINER_PLAYER = 2;
    private static final int MAXIMUM_PLAYERS = 3;
    private static final int JOIN_STEPS = 20;

    /**
     * The silence before the waiting dialog opens.
     */
    private static final int WAIT_DELAY_MILLISECONDS = 2500;
    /**
     * The waiting dialog's countdown without a network extension that gives one.
     */
    private static final int WAIT_COUNTDOWN_SECONDS = 45;
    /**
     * A dialog that opens at most this long after the previous one closed continues its countdown.
     */
    private static final int WAIT_RESUME_MILLISECONDS = 120_000;
    /**
     * A countdown given to the transport.
     */
    private static final int SHORT_COUNTDOWN_SECONDS = 5;
    /**
     * The countdown of the waiting state once the peer is overdue: the dialog's countdown.
     */
    private static final long WAIT_COUNTDOWN_MILLISECONDS = 45_000L;
    private static final long MILLISECONDS_PER_SECOND = 1000L;
    /**
     * A little more than the countdown's second.
     */
    private static final int COUNTDOWN_STEP_MILLISECONDS = 1001;
    /**
     * The clock of a game's waiting dialog values.
     */
    private static final int GAME_CLOCK = 500_000;

    private static final int INITIAL_TURNS = 3;
    private static final int FRAME_MILLISECONDS = 42;
    private static final int LEAVE_FRAMES = 10;

    /**
     * The keep-alive interval of a started game.
     */
    private static final int GAME_KEEP_ALIVE_INTERVAL = 2000;
    /**
     * The lobby keep-alive intervals each phase of the keep-alive check runs.
     */
    private static final int KEEP_ALIVE_PERIODS = 3;

    /**
     * The seconds the test wait rule holds the countdown, and the wait after which it holds no longer.
     */
    private static final int HELD_SECONDS = 10;
    private static final int HOLD_CAP_MILLISECONDS = 90_000;

    private static final int NO_COUNTDOWN = -1;
    private static final int FLAG_DEPARTED = 8;

    private static final byte LEAVE_GAME = 0x57;
    /**
     * The reason byte of a leaving player's Leave Game command.
     */
    private static final byte LEAVE_REASON = 3;
    /**
     * The reason byte of a dropped player's Leave Game command.
     */
    private static final byte DROPPED_REASON = 6;

    private static final class Datagram {
        private final @NotNull NetworkAddress source;
        private final @NotNull ProviderPacket packet;

        private Datagram(@NotNull NetworkAddress source, @NotNull ProviderPacket packet) {
            this.source = source;
            this.packet = packet;
        }
    }

    /**
     * The waiting dialog's values of a game, on a clock the test sets.
     */
    private static final class MemoryWaitDialogValues implements WaitDialogValues {
        private int count;
        private int closeStamp;

        private int clock;

        /**
         * Creates a {@link MemoryWaitDialogValues} instance whose last countdown reached 0.
         */
        private MemoryWaitDialogValues() {
            this.count      = 0;
            this.closeStamp = 0;

            this.clock = 0;
        }

        /**
         * @return the seconds of the running or last countdown, an unsigned DWORD
         */
        @Override
        public int getCount() {
            return this.count;
        }

        /**
         * Sets the seconds of the countdown.
         *
         * @param seconds the seconds
         */
        @Override
        public void setCount(int seconds) {
            this.count = seconds;
        }

        /**
         * @return the stamp of the last close on the clock of {@link #readClock}
         */
        @Override
        public int getCloseStamp() {
            return this.closeStamp;
        }

        /**
         * Sets the stamp of the last close.
         *
         * @param stamp the stamp on the clock of {@link #readClock}
         */
        @Override
        public void setCloseStamp(int stamp) {
            this.closeStamp = stamp;
        }

        /**
         * Reads the millisecond clock of the close stamp.
         *
         * @param now the time of the transport's clock, for values without a clock of their own
         * @return the low 32 bits of the clock
         */
        @Override
        public int readClock(long now) {
            return this.clock;
        }
    }

    /**
     * A network whose local machine is offline or not and whose connections to the participants are in one state, without games or sockets.
     */
    private static final class OfflineNetwork implements NetworkProvider {
        private boolean offline;
        private @NotNull ConnectionState connectionState;

        private OfflineNetwork() {
            this.offline         = false;
            this.connectionState = ConnectionState.CONNECTED;
        }

        /**
         * Lists the games found on the network, except the one this client hosts.
         *
         * @return the games
         */
        @Override
        public @NotNull List<ListedGame> getGames() {
            return List.of();
        }

        /**
         * @return the game whose host {@link #connect} made reachable, with the host's own game attributes, or {@code null} while the connection is pending, has failed or was never started
         */
        @Override
        public @Nullable ListedGame getConnectedGame() {
            return null;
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
         * @return {@code true} if the local machine has lost the network (no other machine of the network answers it), {@code false} while it reaches one or for a network that cannot tell
         */
        @Override
        public boolean isLocalOffline() {
            return this.offline;
        }

        /**
         * Tells the state of the connection to a participant of the started game, which the waiting-for-players dialog may show for an awaited
         * player.
         *
         * @param address the participant's address, as the provider session knows its peers
         * @return the state, {@link ConnectionState#CONNECTED} for a network that cannot tell
         */
        @Override
        public @NotNull ConnectionState getConnectionState(@NotNull NetworkAddress address) {
            return this.connectionState;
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
            throw Exceptions.newIOException("The test network has no game socket.");
        }

        /**
         * Starts making the host of a listed game reachable for the game socket; {@link #getConnectedGame()} returns the game once it is.
         *
         * @param game the game, as {@link #getGames()} listed it
         */
        @Override
        public void connect(@NotNull ListedGame game) {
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
     * Calculates the countdown of a waiting state in whole seconds, as the waiting dialog shows it.
     *
     * @param waiting the waiting state
     * @return the countdown in seconds, or {@code -1} without a countdown
     */
    private static int getCountdownSeconds(@NotNull WaitingState waiting) {
        long countdownMillis = waiting.getCountdownMillis();

        return countdownMillis < 0L ? NO_COUNTDOWN : (int) (countdownMillis / MILLISECONDS_PER_SECOND);
    }

    /**
     * Checks whether the network opens the connection to an awaited participant again.
     *
     * @param waiting the waiting state
     * @return {@code true} if an awaited participant's connection is {@link ConnectionState#CONNECTING}, {@code false} otherwise
     */
    private static @NotNull LanClient openClient(@NotNull NetworkProvider network, @NotNull Path folder) {
        return LanClient.open(TestWorkUtils.getScope(), "host", network, MapFolders.of(List.of(), LanMapTransfer.DOWNLOAD_FOLDER),
                              TestModAccess.createAllowing(folder).getFiles());
    }

    private static boolean isConnecting(@NotNull WaitingState waiting) {
        for (LockstepPeer peer : waiting.getAwaitedPeers()) {
            if (waiting.getConnectionState(peer) == ConnectionState.CONNECTING) {
                return true;
            }
        }

        return false;
    }

    private static void assertPingIntervals(@NotNull List<@NotNull Integer> pings, int interval) {
        Assertions.assertTrue(pings.size() > 1, "pings: " + pings);

        for (int index = 1; index < pings.size(); index++) {
            Assertions.assertEquals(interval, pings.get(index) - pings.get(index - 1), "pings: " + pings);
        }
    }

    private int now;

    /**
     * The datagrams waiting at each machine's address.
     */
    private final @NotNull Map<@NotNull NetworkAddress, @NotNull ArrayDeque<Datagram>> inboxes;
    /**
     * The machines whose datagrams are lost.
     */
    private final @NotNull Set<@NotNull NetworkAddress> silent;

    private final @NotNull List<@NotNull Integer> hostPings;
    private final @NotNull List<@NotNull Integer> joinerPings;

    private final @NotNull ProviderSession host;
    private final @NotNull ProviderSession joiner;
    private final @NotNull ProviderSession secondJoiner;

    LanTurnTransportTest() {
        this.now = CLOCK_BASE;

        this.inboxes = new HashMap<>();
        this.silent  = new HashSet<>();

        this.hostPings   = new ArrayList<>();
        this.joinerPings = new ArrayList<>();

        this.host         = this.createSession(HOST, this.hostPings);
        this.joiner       = this.createSession(JOINER, this.joinerPings);
        this.secondJoiner = this.createSession(SECOND_JOINER, new ArrayList<>());
    }

    private @NotNull ProviderSession createSession(@NotNull NetworkAddress source, @NotNull List<@NotNull Integer> pings) {
        this.inboxes.put(source, new ArrayDeque<>());

        return new ProviderSession((address, packet) -> {
            ArrayDeque<Datagram> inbox = this.inboxes.get(address);

            if (!this.silent.contains(source) && inbox != null) {
                this.recordPing(pings, packet);
                inbox.add(new Datagram(source, packet));
            }
        }, () -> this.now);
    }

    private void recordPing(@NotNull List<@NotNull Integer> pings, @NotNull ProviderPacket packet) {
        if (packet.getType() == ProviderPacket.CONTROL && packet.getSubtype() == ProviderSession.SUBTYPE_PING) {
            pings.add(this.now);
        }
    }

    private void deliver() {
        Map<NetworkAddress, ProviderSession> sessions = Map.of(HOST, this.host, JOINER, this.joiner, SECOND_JOINER, this.secondJoiner);

        while (this.inboxes.values().stream().anyMatch(inbox -> !inbox.isEmpty())) {
            for (Map.Entry<NetworkAddress, ProviderSession> session : sessions.entrySet()) {
                ArrayDeque<Datagram> inbox = this.inboxes.get(session.getKey());

                for (Datagram datagram = inbox.poll(); datagram != null; datagram = inbox.poll()) {
                    session.getValue().receive(datagram.source, datagram.packet.getEncodedBytes());
                }
            }
        }

        this.host.update();
        this.joiner.update();
        this.joiner.pollJoin();
        this.secondJoiner.update();
        this.secondJoiner.pollJoin();
    }

    private void joinClients() {
        this.host.createGame("game", "statistics", "", MAXIMUM_PLAYERS, 0, 0, 0, new byte[]{1}, "host", "");
        this.joiner.beginJoin(HOST, "joiner", "", "");

        this.runJoinSteps();
    }

    private void joinSecondClient() {
        this.secondJoiner.beginJoin(HOST, "second", "", "");

        this.runJoinSteps();
    }

    private void runJoinSteps() {
        for (int step = 0; step < JOIN_STEPS; step++) {
            this.now++;
            this.deliver();
        }
    }

    /**
     * Creates the host's transport and receives the first turn of the host and the joiner.
     */
    private @NotNull LanTurnTransport receiveFirstTurns() {
        LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver);

        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        this.joiner.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        this.deliver();

        Assertions.assertNotNull(transport.receiveTurns());

        return transport;
    }

    /**
     * Lets the joiners go silent after one complete turn and runs the host's waiting dialog down to zero.
     *
     * @param transport the host's transport
     * @param joiners   the joining sessions, each of which sends one turn before it goes silent
     */
    private void waitForSilentJoiners(@NotNull LanTurnTransport transport, @NotNull List<@NotNull ProviderSession> joiners) {
        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        for (ProviderSession session : joiners) {
            session.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        }

        this.deliver();

        Assertions.assertNotNull(transport.receiveTurns());

        this.silent.add(JOINER);
        this.silent.add(SECOND_JOINER);
        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        this.now += WAIT_DELAY_MILLISECONDS;

        Assertions.assertNull(transport.receiveTurns());

        for (int second = WAIT_COUNTDOWN_SECONDS - 1; second >= 0; second--) {
            this.now += COUNTDOWN_STEP_MILLISECONDS;

            Assertions.assertNull(transport.receiveTurns());
        }

        Assertions.assertEquals(0, getCountdownSeconds(transport));
    }

    private int countWaitingDatagrams() {
        return this.inboxes.values().stream().mapToInt(ArrayDeque::size).sum();
    }

    /**
     * Checks that the host is still in its session and completes its next turn without another player.
     *
     * @param transport the host's transport, the departures of the others taken
     */
    private void assertHostPlaysAlone(@NotNull LanTurnTransport transport) {
        Assertions.assertEquals(HOST_PLAYER, this.host.getLocalId());
        Assertions.assertFalse(transport.hasLeft());
        Assertions.assertNull(transport.findLocalDeparture());

        transport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        List<PeerTurn> turns = transport.receiveTurns();

        Assertions.assertNotNull(turns);
        Assertions.assertEquals(List.of(HOST_PLAYER), turns.stream().map(turn -> turn.getPeer().getNumber()).toList());
        Assertions.assertEquals(NO_COUNTDOWN, getCountdownSeconds(transport));
    }

    /**
     * Checks the count at which the host's waiting dialog opens while the joiner's turn is late, then sends the turn, which closes the dialog.
     *
     * @param transport the host's transport
     * @param lateness  the milliseconds the joiner's turn is late
     * @param expected  the expected count in seconds
     */
    private void assertWaitOpensAt(@NotNull LanTurnTransport transport, int lateness, int expected) {
        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        this.now += lateness;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(expected, getCountdownSeconds(transport));

        this.joiner.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        Assertions.assertNotNull(transport.receiveTurns());
        Assertions.assertEquals(NO_COUNTDOWN, getCountdownSeconds(transport));
    }

    @Test
    void cleared_wait_opens_the_dialog_after_the_full_delay_with_the_full_countdown() {
        this.joinClients();

        LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver);

        this.waitForSilentJoiners(transport, List.of(this.joiner));
        transport.clear();

        Assertions.assertFalse(transport.isWaiting());
        Assertions.assertEquals(NO_COUNTDOWN, getCountdownSeconds(transport));

        // Each clear starts the delay again.
        this.now += WAIT_DELAY_MILLISECONDS;
        transport.clear();
        this.now += WAIT_DELAY_MILLISECONDS - 1;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(NO_COUNTDOWN, getCountdownSeconds(transport));

        this.now += 1;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS, getCountdownSeconds(transport));
    }

    @Test
    void silent_peer_is_waited_for_then_dropped_and_leaves_the_game() {
        this.joinClients();

        Assertions.assertEquals(ProviderSession.JoinState.JOINED, this.joiner.getJoinState());

        LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver);

        // Both players' turns arrive: the turn completes with the players from slot 7 down.
        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        this.joiner.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        this.deliver();

        List<PeerTurn> turns = transport.receiveTurns();

        Assertions.assertNotNull(turns);
        Assertions.assertEquals(List.of(JOINER_PLAYER, HOST_PLAYER), turns.stream().map(turn -> turn.getPeer().getNumber()).toList());
        Assertions.assertEquals(NO_COUNTDOWN, getCountdownSeconds(transport));

        // Without a client the game names no turns per second; the network's values are the provider's caps.
        Assertions.assertEquals(0, transport.getTurnRate().getTurnsPerSecond());
        Assertions.assertEquals(ProviderSession.DEFAULT_TURNS_PER_SECOND, transport.getTurnRate().getNetworkTurnsPerSecond());
        Assertions.assertEquals(ProviderSession.DEFAULT_TURNS_IN_TRANSIT, transport.getTurnRate().getNetworkTurnsInTransit());

        // The joiner goes silent: no dialog before 2500 milliseconds, then 45 seconds counting down once a second.
        this.silent.add(JOINER);

        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        this.now += WAIT_DELAY_MILLISECONDS - 1;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(NO_COUNTDOWN, getCountdownSeconds(transport));

        this.now += 1;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS, getCountdownSeconds(transport));

        for (int second = WAIT_COUNTDOWN_SECONDS - 1; second >= 1; second--) {
            this.now += COUNTDOWN_STEP_MILLISECONDS;

            Assertions.assertNull(transport.receiveTurns());
            Assertions.assertEquals(second, getCountdownSeconds(transport));
        }

        // At zero the joiner (present, not responding) can be dropped at its expected turn.
        this.now += COUNTDOWN_STEP_MILLISECONDS;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(0, getCountdownSeconds(transport));

        // The dialog's Drop Players button, enabled at zero.
        transport.dropWaitingPeers();

        ProviderPeer dropped = this.host.getPeers().getFirst();

        Assertions.assertEquals(FLAG_DEPARTED, dropped.getFlags() & FLAG_DEPARTED);

        // Its departure is reached: the turn completes without it and starts with its Leave Game command (reason 6).
        turns = transport.receiveTurns();

        Assertions.assertNotNull(turns);
        Assertions.assertEquals(2, turns.size());
        Assertions.assertEquals(JOINER_PLAYER, turns.getFirst().getPeer().getNumber());
        Assertions.assertArrayEquals(new byte[]{LEAVE_GAME, DROPPED_REASON}, turns.getFirst().getTurn());
        Assertions.assertEquals(HOST_PLAYER, turns.get(1).getPeer().getNumber());
        Assertions.assertEquals(NO_COUNTDOWN, getCountdownSeconds(transport));
        Assertions.assertFalse(transport.hasLeft());
        Assertions.assertNull(transport.findLocalDeparture(), "a press of the responding majority keeps the local player in the game");
    }

    /**
     * Checks that the client with the shorter countdown drops the silent player for a client whose countdown still runs, at the same turn.
     */
    @Test
    void shorter_countdown_of_one_client_drops_the_silent_player_for_all_clients() {
        this.joinClients();
        this.joinSecondClient();

        LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver, new Object(), null, SHORT_COUNTDOWN_SECONDS);
        LanTurnTransport otherTransport = new LanTurnTransport(this.secondJoiner, this::deliver);

        for (ProviderSession session : List.of(this.host, this.joiner, this.secondJoiner)) {
            session.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        }

        this.deliver();

        Assertions.assertNotNull(transport.receiveTurns());
        Assertions.assertNotNull(otherTransport.receiveTurns());

        this.silent.add(JOINER);
        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        this.secondJoiner.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        this.now += WAIT_DELAY_MILLISECONDS;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertNull(otherTransport.receiveTurns());
        Assertions.assertEquals(SHORT_COUNTDOWN_SECONDS, getCountdownSeconds(transport));
        Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS, getCountdownSeconds(otherTransport));

        for (int second = SHORT_COUNTDOWN_SECONDS - 1; second >= 0; second--) {
            // A press before the end of the countdown drops nobody.
            transport.dropWaitingPeers();

            this.now += COUNTDOWN_STEP_MILLISECONDS;

            Assertions.assertNull(transport.receiveTurns());
            Assertions.assertNull(otherTransport.receiveTurns());
            Assertions.assertEquals(second, getCountdownSeconds(transport));
        }

        Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS - SHORT_COUNTDOWN_SECONDS, getCountdownSeconds(otherTransport));

        transport.dropWaitingPeers();

        List<PeerTurn> turns = transport.receiveTurns();
        List<PeerTurn> otherTurns = otherTransport.receiveTurns();

        Assertions.assertNotNull(turns);
        Assertions.assertNotNull(otherTurns);
        Assertions.assertArrayEquals(new byte[]{LEAVE_GAME, DROPPED_REASON}, turns.getFirst().getTurn());
        Assertions.assertArrayEquals(new byte[]{LEAVE_GAME, DROPPED_REASON}, otherTurns.getFirst().getTurn());

        for (LanTurnTransport current : List.of(transport, otherTransport)) {
            List<PeerDeparture> departures = current.takeDepartures();

            Assertions.assertEquals(1, departures.size());
            Assertions.assertSame(NetworkPeerUtils.getPeer(JOINER_PLAYER), departures.getFirst().getPeer());
            Assertions.assertEquals(DepartureKind.DROPPED, departures.getFirst().getKind());
            Assertions.assertFalse(current.hasLeft());
        }
    }

    /**
     * Checks that each dialog opened within the resume time starts two seconds below the last count of the previous one, at least at zero, and
     * that a later one starts at the full count.
     */
    @Test
    void repeated_waits_continue_a_short_countdown_down_to_zero() {
        this.joinClients();

        LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver, new Object(), null, SHORT_COUNTDOWN_SECONDS);

        for (int expected : new int[]{SHORT_COUNTDOWN_SECONDS, 3, 1, 0, 0}) {
            this.assertWaitOpensAt(transport, WAIT_DELAY_MILLISECONDS, expected);
        }

        this.assertWaitOpensAt(transport, WAIT_RESUME_MILLISECONDS, 0);
        this.assertWaitOpensAt(transport, WAIT_RESUME_MILLISECONDS + 1, SHORT_COUNTDOWN_SECONDS);
    }

    @Test
    void drop_press_of_a_responding_minority_drops_the_others_locally_and_the_game_goes_on() {
        this.joinClients();
        this.joinSecondClient();

        Assertions.assertEquals(ProviderSession.JoinState.JOINED, this.secondJoiner.getJoinState());

        LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver);

        this.waitForSilentJoiners(transport, List.of(this.joiner, this.secondJoiner));

        int waiting = this.countWaitingDatagrams();

        // One of three players responds: the press disconnects it from the two others.
        transport.dropWaitingPeers();

        Assertions.assertEquals(waiting, this.countWaitingDatagrams(), "the drop sends nothing");
        Assertions.assertEquals(DisconnectResult.DISCONNECTED, transport.takeDisconnectResult());

        for (ProviderPeer peer : this.host.getPeers()) {
            Assertions.assertEquals(FLAG_DEPARTED, peer.getFlags() & FLAG_DEPARTED);
            Assertions.assertEquals(LiveGame.DROP_REASON.getCode(), peer.getDepartureReason());
        }

        List<PeerTurn> turns = transport.receiveTurns();

        Assertions.assertNotNull(turns);
        Assertions.assertEquals(Set.of(HOST_PLAYER, JOINER_PLAYER, SECOND_JOINER_PLAYER),
                                new HashSet<>(turns.stream().map(turn -> turn.getPeer().getNumber()).toList()));

        for (PeerTurn turn : turns) {
            if (turn.getPeer().getNumber() != HOST_PLAYER) {
                Assertions.assertArrayEquals(new byte[]{LEAVE_GAME, DROPPED_REASON}, turn.getTurn());
            }
        }

        this.assertHostPlaysAlone(transport);
    }

    @Test
    void drop_press_while_the_local_network_is_offline_leaves_the_game(@TempDir @NotNull Path folder) {
        this.joinClients();

        OfflineNetwork network = new OfflineNetwork();

        try (LanClient client = openClient(network, folder)) {
            LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver, client, client);

            this.waitForSilentJoiners(transport, List.of(this.joiner));

            // Offline, the responding half of a two-player game leaves instead of dropping the other player.
            network.offline = true;

            transport.dropWaitingPeers();

            PeerDeparture departure = transport.findLocalDeparture();

            Assertions.assertNotNull(departure);
            Assertions.assertEquals(DepartureKind.LEFT, departure.getKind());
            Assertions.assertEquals(LiveGame.DROP_REASON.getCode(), departure.getReason().getCode());
            Assertions.assertEquals(0, this.host.getPeers().getFirst().getFlags() & FLAG_DEPARTED, "the other player is not dropped");
        }
    }

    @Test
    void faulty_player_of_a_step_is_dropped_by_the_other_half() {
        this.joinClients();

        LanTurnTransport transport = this.receiveFirstTurns();

        transport.dropFaultyPlayers(List.of(NetworkPeerUtils.getPeer(JOINER_PLAYER)));

        Assertions.assertEquals(DisconnectResult.HALF_DROPPED, transport.takeDisconnectResult());
        Assertions.assertNull(transport.takeDisconnectResult());
        Assertions.assertFalse(transport.hasLeft());

        transport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        List<PeerTurn> turns = transport.receiveTurns();

        Assertions.assertNotNull(turns);
        Assertions.assertArrayEquals(new byte[]{LEAVE_GAME, DROPPED_REASON}, turns.getFirst().getTurn());
    }

    @Test
    void faulty_majority_of_a_step_drops_the_others_locally_and_the_game_goes_on() {
        this.joinClients();

        LanTurnTransport transport = this.receiveFirstTurns();

        transport.dropFaultyPlayers(List.of(NetworkPeerUtils.getPeer(JOINER_PLAYER), NetworkPeerUtils.getPeer(HOST_PLAYER)));

        Assertions.assertEquals(DisconnectResult.DISCONNECTED, transport.takeDisconnectResult());
        Assertions.assertEquals(FLAG_DEPARTED, this.host.getPeers().getFirst().getFlags() & FLAG_DEPARTED);

        transport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        List<PeerTurn> turns = transport.receiveTurns();

        Assertions.assertNotNull(turns);
        Assertions.assertArrayEquals(new byte[]{LEAVE_GAME, DROPPED_REASON}, turns.getFirst().getTurn());

        // A faulty turn of the player alone drops no one else.
        transport.dropFaultyPlayers(List.of(NetworkPeerUtils.getPeer(HOST_PLAYER)));

        Assertions.assertEquals(DisconnectResult.DISCONNECTED, transport.takeDisconnectResult());

        this.assertHostPlaysAlone(transport);
    }

    @Test
    void native_wait_policy_counts_down_while_an_awaited_player_connects(@TempDir @NotNull Path folder) {
        this.joinClients();

        OfflineNetwork network = new OfflineNetwork();

        try (LanClient client = openClient(network, folder)) {
            LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver, client, client);

            network.connectionState = ConnectionState.CONNECTING;
            transport.setWaitPolicy(new NativeWaitPolicy());

            this.waitForSilentJoiners(transport, List.of(this.joiner));

            Assertions.assertEquals(ConnectionState.CONNECTING, transport.getConnectionState(NetworkPeerUtils.getPeer(JOINER_PLAYER)));
        }
    }

    @Test
    void wait_policy_holds_the_countdown_while_an_awaited_player_connects_up_to_its_cap(@TempDir @NotNull Path folder) {
        this.joinClients();

        OfflineNetwork network = new OfflineNetwork();

        try (LanClient client = openClient(network, folder)) {
            LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver, client, client);

            network.connectionState = ConnectionState.CONNECTING;
            transport.setWaitPolicy((waiting, waitedMillis) -> waitedMillis < HOLD_CAP_MILLISECONDS && isConnecting(waiting));

            this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
            this.joiner.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
            this.deliver();

            Assertions.assertNotNull(transport.receiveTurns());

            this.silent.add(JOINER);
            this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

            this.now += WAIT_DELAY_MILLISECONDS;

            Assertions.assertNull(transport.receiveTurns());
            Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS, getCountdownSeconds(transport), "the dialog opens with its full count");

            for (int second = 0; second < HELD_SECONDS; second++) {
                this.now += COUNTDOWN_STEP_MILLISECONDS;

                Assertions.assertNull(transport.receiveTurns());
            }

            Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS, getCountdownSeconds(transport), "the count holds while the player connects");

            // Without a reopen in progress the count goes on, its next second a full second after the last held receive.
            network.connectionState = ConnectionState.DISCONNECTED;
            this.now += 1;

            Assertions.assertNull(transport.receiveTurns());
            Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS, getCountdownSeconds(transport), "the released count does not drop at once");

            this.now += COUNTDOWN_STEP_MILLISECONDS - 1;

            Assertions.assertNull(transport.receiveTurns());
            Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS - 1, getCountdownSeconds(transport));

            // Past the policy's cap the count goes on although the player connects again.
            network.connectionState = ConnectionState.CONNECTING;
            this.now += HOLD_CAP_MILLISECONDS;

            Assertions.assertNull(transport.receiveTurns());
            Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS - 2, getCountdownSeconds(transport));
            Assertions.assertEquals(List.of(), transport.takeDepartures(), "a hold drops nobody");
        }
    }

    /**
     * Checks that a defeat departure produces a Leave Game command without making the other player wait.
     */
    @Test
    void leaving_player_is_taken_as_left_without_waiting() {
        this.joinClients();

        LanTurnTransport hostTransport = new LanTurnTransport(this.host, this::deliver);
        LanTurnTransport joinerTransport = new LanTurnTransport(this.joiner, this::deliver);

        for (int turn = 0; turn < INITIAL_TURNS; turn++) {
            hostTransport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
            joinerTransport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        }

        List<PeerTurn> turns = hostTransport.receiveTurns();

        Assertions.assertNotNull(turns);
        Assertions.assertNotNull(joinerTransport.receiveTurns());

        joinerTransport.leave(LiveGame.LEAVE_REASON);

        Assertions.assertTrue(joinerTransport.hasLeft());

        PeerDeparture departure = joinerTransport.findLocalDeparture();

        Assertions.assertNotNull(departure);
        Assertions.assertEquals(DepartureKind.LEFT, departure.getKind());
        Assertions.assertEquals(LiveGame.LEAVE_REASON, departure.getReason());
        Assertions.assertSame(NetworkPeerUtils.getPeer(JOINER_PLAYER), departure.getPeer());

        boolean left = false;

        for (int frame = 0; frame < LEAVE_FRAMES && !left; frame++) {
            this.now += FRAME_MILLISECONDS;

            hostTransport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
            turns = hostTransport.receiveTurns();

            Assertions.assertNotNull(turns, "the host never waits for the leaving player");

            left = turns.getFirst().getPeer().getNumber() == JOINER_PLAYER && turns.getFirst().getTurn()[0] == LEAVE_GAME;

            if (left) {
                Assertions.assertArrayEquals(new byte[]{LEAVE_GAME, LEAVE_REASON}, turns.getFirst().getTurn());
            }
        }

        Assertions.assertTrue(left);
        Assertions.assertEquals(NO_COUNTDOWN, getCountdownSeconds(hostTransport));
    }

    @Test
    void silent_peer_is_awaited_by_the_waiting_state_and_its_drop_is_a_departure() {
        this.joinClients();

        LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver);
        WaitingState waiting = transport.findWaitingState();
        LockstepPeer joinerPeer = NetworkPeerUtils.getPeer(JOINER_PLAYER);

        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        this.joiner.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        this.deliver();

        Assertions.assertNotNull(transport.receiveTurns());
        Assertions.assertFalse(waiting.isWaiting());

        // The silent joiner is awaited from the last complete receive and overdue after 2500 milliseconds.
        this.silent.add(JOINER);

        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        this.now += WAIT_DELAY_MILLISECONDS - 1;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(List.of(joinerPeer), waiting.getAwaitedPeers());
        Assertions.assertEquals(List.of(), waiting.getOverduePeers());

        this.now += 1;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(List.of(joinerPeer), waiting.getOverduePeers());
        Assertions.assertEquals(WAIT_COUNTDOWN_MILLISECONDS, waiting.getCountdownMillis());
        Assertions.assertEquals(WAIT_COUNTDOWN_SECONDS, getCountdownSeconds(transport));
        Assertions.assertFalse(waiting.canRequestDrop(joinerPeer), "no drop while the countdown runs");

        for (int second = WAIT_COUNTDOWN_SECONDS - 1; second >= 0; second--) {
            this.now += COUNTDOWN_STEP_MILLISECONDS;

            Assertions.assertNull(transport.receiveTurns());
            Assertions.assertEquals(getCountdownSeconds(transport) == 0, waiting.canRequestDrop(joinerPeer),
                                    "a person may drop exactly once the countdown reaches 0");
        }

        Assertions.assertTrue(waiting.canRequestDrop(joinerPeer));

        // The waiting state never drops by itself nor one peer on request: only the dialog's button does, and the departure comes with the
        // receive without the peer.
        Assertions.assertEquals(0, getCountdownSeconds(transport));
        Assertions.assertFalse(waiting.requestDrop(joinerPeer));
        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(List.of(), transport.takeDepartures());

        transport.dropWaitingPeers();

        Assertions.assertNotNull(transport.receiveTurns());
        Assertions.assertFalse(waiting.isWaiting());
        Assertions.assertEquals(List.of(), waiting.getAwaitedPeers());

        List<PeerDeparture> departures = transport.takeDepartures();

        Assertions.assertEquals(1, departures.size());
        Assertions.assertSame(joinerPeer, departures.getFirst().getPeer());
        Assertions.assertEquals(DepartureKind.DROPPED, departures.getFirst().getKind());
        Assertions.assertEquals(LiveGame.DROP_REASON.getCode(), departures.getFirst().getReason().getCode());
        Assertions.assertEquals(List.of(), transport.takeDepartures());
    }

    @Test
    void waiting_dialog_should_count_in_the_values_of_the_game() {
        this.joinClients();

        LanTurnTransport transport = new LanTurnTransport(this.host, this::deliver);
        LockstepPeer joinerPeer = NetworkPeerUtils.getPeer(JOINER_PLAYER);
        MemoryWaitDialogValues values = new MemoryWaitDialogValues();

        transport.setWaitDialogValues(values);
        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        this.joiner.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        this.deliver();

        Assertions.assertNotNull(transport.receiveTurns());

        // The dialog closed just now with the count 0, so the next one starts at 0 and enables the drop at once.
        values.clock      = GAME_CLOCK;
        values.closeStamp = GAME_CLOCK;

        this.silent.add(JOINER);
        this.host.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

        this.now += WAIT_DELAY_MILLISECONDS;

        Assertions.assertNull(transport.receiveTurns());
        Assertions.assertEquals(0, getCountdownSeconds(transport));
        Assertions.assertTrue(transport.findWaitingState().canRequestDrop(joinerPeer));

        values.clock += WAIT_DELAY_MILLISECONDS;

        transport.dropWaitingPeers();

        Assertions.assertNotNull(transport.receiveTurns());
        Assertions.assertEquals(GAME_CLOCK + WAIT_DELAY_MILLISECONDS, values.closeStamp);
    }

    /**
     * Checks that both players ping every {@code 5} seconds in the lobby and every {@code 2} seconds once the game's turn stream starts.
     */
    @Test
    void game_start_shortens_the_keep_alive_interval() {
        this.joinClients();

        this.hostPings.clear();
        this.joinerPings.clear();

        int lobbyEnd = this.now + KEEP_ALIVE_PERIODS * ProviderSession.DEFAULT_KEEP_ALIVE_INTERVAL;

        while (this.now != lobbyEnd) {
            this.now++;
            this.deliver();
        }

        assertPingIntervals(this.hostPings, ProviderSession.DEFAULT_KEEP_ALIVE_INTERVAL);
        assertPingIntervals(this.joinerPings, ProviderSession.DEFAULT_KEEP_ALIVE_INTERVAL);

        LanTurnTransport hostTransport = new LanTurnTransport(this.host, this::deliver);
        LanTurnTransport joinerTransport = new LanTurnTransport(this.joiner, this::deliver);

        this.hostPings.clear();
        this.joinerPings.clear();

        for (int turn = 0; turn < INITIAL_TURNS; turn++) {
            hostTransport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
            joinerTransport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
        }

        int gameStart = this.now;
        int gameEnd = gameStart + KEEP_ALIVE_PERIODS * ProviderSession.DEFAULT_KEEP_ALIVE_INTERVAL;

        while (this.now != gameEnd) {
            this.now++;
            this.deliver();

            if ((this.now - gameStart) % FRAME_MILLISECONDS == 0) {
                hostTransport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});
                joinerTransport.sendTurn(new byte[]{ReplayCommandIds.KEEP_ALIVE});

                Assertions.assertNotNull(hostTransport.receiveTurns());
                Assertions.assertNotNull(joinerTransport.receiveTurns());
            }
        }

        assertPingIntervals(this.hostPings, GAME_KEEP_ALIVE_INTERVAL);
        assertPingIntervals(this.joinerPings, GAME_KEEP_ALIVE_INTERVAL);
    }
}
