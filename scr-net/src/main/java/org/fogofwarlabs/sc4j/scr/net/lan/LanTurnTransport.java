package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantChannel;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandCodecs;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.*;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderChannel;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPacket;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderPeer;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.room.GameInformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/**
 * Continues a LAN lobby's turn stream through its {@link ProviderSession}.
 * <p>
 * Each receive pumps the network before taking turns for eight player slots and four observer slots. Player turns execute from slot
 * {@code 7} down to slot {@code 0}; observer turns are excluded. Session accesses hold the supplied lock shared with
 * {@link LanClient#startNetworkThread()}.
 * <p>
 * Once a second the transport logs the game's network state at {@code INFO} ({@code LAN GAME}): the turns sent and received in that second,
 * the last turn numbers both ways, per peer the expected turn, the queued turns, the time since its last packet, the keep-alive round trip
 * time, its late turns ({@link LateTurnCounts}), the turn resend requests sent for its turns and received from it in that second and, on a
 * network with channels, the channel's delay and whether it is relayed; then the last Sync command sent, the local player, the packets in
 * and out, the slots a waiting receive misses and every departure with its reason. A peer that sends nothing for more than
 * {@value #SILENCE_MILLISECONDS} milliseconds is logged ({@code LAN GAME PEER SILENT}).
 * <p>
 * The transport is its own waiting state ({@link #getWaitingState()}). The players a waiting receive misses are its awaited participants,
 * whose wait counts from the last receive that took every turn; they are overdue after {@value #WAIT_DELAY_MILLISECONDS} milliseconds.
 * The waiting dialog's {@link WaitCountdown} ({@link #getCountdownMillis()}) then starts at {@value #WAIT_COUNTDOWN_SECONDS} seconds, or two
 * less than the last countdown when the dialog closed less than two minutes ago, and counts down one each second. At zero the dialog enables
 * its Drop Players button; only its press ({@link #dropWaitingPeers()}) drops the stalled players, all at once, or leaves when fewer players
 * respond than stall or the local network is offline ({@link NetworkProvider#isLocalOffline()}). The waiting state never drops a participant
 * by itself and refuses the drop of a single participant ({@link #requestDrop}). After a leave the local participant's departure
 * ({@link #getLocalDeparture()}) ends the game.
 * <p>
 * The wait policy ({@link #setWaitPolicy}; {@link NativeWaitPolicy} never holds) may hold the countdown at its count while the dialog shows,
 * based on the network's connection states of the awaited participants ({@link NetworkProvider#getConnectionState}). The next second after a
 * hold counts down a full second after the last held receive. A hold changes only the local countdown, not the turns.
 * <p>
 * A departed participant is an engine departure ({@link #takeDepartures()}), reported at the receive that completes without it; a departed
 * player also gets its Leave Game command ({@code 0x57}, the reason's low byte) in that receive as its own turn, ahead of the turn's commands.
 * The network learns of each departure as the session reports it ({@link NetworkProvider#onPlayerDeparted}).
 * <p>
 * The first turn the started game sends sets the session's keep-alive interval to {@value #KEEP_ALIVE_INTERVAL_MILLISECONDS} milliseconds
 * instead of the lobby's {@value ProviderSession#DEFAULT_KEEP_ALIVE_INTERVAL} milliseconds.
 */
public final class LanTurnTransport implements LockstepTransport, WaitingState, TurnRateTransport {
    private static final @NotNull Logger LOGGER = Logger.of(LanTurnTransport.class);

    private static final int REPORT_MILLISECONDS = 1000;
    private static final int SILENCE_MILLISECONDS = 2000;
    /**
     * No completed turn for this long opens the waiting dialog.
     */
    private static final int WAIT_DELAY_MILLISECONDS = 2500;
    /**
     * The waiting dialog's countdown.
     */
    private static final int WAIT_COUNTDOWN_SECONDS = 45;
    /**
     * A dialog closed less than this long ago continues the countdown.
     */
    private static final int WAIT_RESUME_MILLISECONDS = 120000;
    /**
     * The seconds a resumed countdown starts below the last one.
     */
    private static final int WAIT_RESUME_REDUCTION_SECONDS = 2;
    /**
     * The time of one countdown step.
     */
    private static final int WAIT_STEP_MILLISECONDS = 1000;
    /**
     * The time a leave keeps the session answering, for the peers to complete the turns before the departure.
     */
    private static final int LEAVE_PUMP_MILLISECONDS = 500;
    /**
     * The pause between two network pumps of a leave.
     */
    private static final int LEAVE_PUMP_INTERVAL_MILLISECONDS = 5;
    /**
     * The session's keep-alive interval in a started game.
     */
    private static final int KEEP_ALIVE_INTERVAL_MILLISECONDS = 2000;
    /**
     * The length of the Keep Alive command that the report keeps as the last Sync command.
     */
    private static final int KEEP_ALIVE_COMMAND_LENGTH = 1;
    private static final long MILLISECONDS_PER_SECOND = 1000L;

    /**
     * Describes a channel for the report: its delay and whether it is relayed.
     *
     * @param channel the channel, or {@code null} for a network without channels
     * @return the description with a leading space, for example {@code " link 48 ms relayed"}, or an empty string without a channel
     */
    private static @NotNull String describeChannel(@Nullable ParticipantChannel channel) {
        if (channel == null) {
            return "";
        }

        long delay = channel.getDelayMillis();

        return " link " + (delay == ParticipantChannel.UNKNOWN_DELAY ? "-" : delay + " ms") + (channel.isRelayed() ? " relayed" : " direct");
    }


    private final @NotNull ProviderSession session;
    private final @NotNull Runnable pump;
    private final @NotNull Object lock;
    private final @Nullable LanClient client;

    /**
     * The local participant's network id at the game start, which its own departure names.
     */
    private final int localId;

    /**
     * Whether the game sent a turn: the first one sets the session's keep-alive interval.
     */
    private boolean turnSent;

    private int sentInSecond;
    private int receivedInSecond;
    private int waitsInSecond;
    private byte @Nullable [] lastSync;
    private long lastReport;
    private final @NotNull LateTurnCounts lateTurns;

    private volatile long lastExchange;
    private int lastCompleted;

    /**
     * The session clock as a 64-bit time: the unsigned differences of its 32-bit ticks added up since the transport started.
     */
    private long time;
    private int lastTick;

    /**
     * The countdown of the waiting dialog.
     */
    private final @NotNull WaitCountdown countdown;
    /**
     * The participants the last waiting receive missed, counted from the last receive that took every turn.
     */
    private final @NotNull WaitingPeers waitingPeers;
    /**
     * The turn statuses of the last waiting receive, which the drop decides on.
     */
    private final int @NotNull [] waitStatuses;
    /**
     * The policy that may hold the countdown ({@link WaitPolicy#holdsCountdown}).
     */
    private @NotNull WaitPolicy waitPolicy;
    /**
     * Whether the last waiting receive held the countdown, for the logs.
     */
    private boolean countdownHeld;

    private boolean left;
    /**
     * The local participant's departure once it left the session ({@link #getLocalDeparture()}), or {@code null} while it takes part.
     */
    private @Nullable PeerDeparture localDeparture;
    /**
     * The departures of the session's events, reported at the next receive that takes every turn.
     */
    private final @NotNull List<@NotNull PeerDeparture> pendingDepartures;
    /**
     * The departures reported by the receives since the last {@link #takeDepartures()}.
     */
    private final @NotNull List<@NotNull PeerDeparture> reportedDepartures;

    private final boolean @NotNull [] silent;

    /**
     * Creates a {@link LanTurnTransport} instance.
     *
     * @param session the session the lobby ran on
     * @param pump    reads the socket into the session and runs its update; called before each receive
     */
    public LanTurnTransport(@NotNull ProviderSession session, @NotNull Runnable pump) {
        this(session, pump, new Object(), null);
    }

    /**
     * Creates a {@link LanTurnTransport} instance whose session accesses hold a lock shared with a network thread.
     *
     * @param session the session
     * @param pump    the network pump
     * @param lock    the session lock
     * @param client  the client, for its packet counts in the report, or {@code null}
     */
    public LanTurnTransport(@NotNull ProviderSession session, @NotNull Runnable pump, @NotNull Object lock, @Nullable LanClient client) {
        this.session = session;
        this.pump    = pump;
        this.lock    = lock;
        this.client  = client;

        this.localId = session.getLocalId();

        this.turnSent = false;

        this.sentInSecond     = 0;
        this.receivedInSecond = 0;
        this.waitsInSecond    = 0;
        this.lastSync         = null;
        this.lastReport       = System.currentTimeMillis();
        this.lateTurns        = new LateTurnCounts(LanLobby.PLAYER_ID_COUNT);

        this.lastExchange  = 0;
        this.lastCompleted = session.getTime();

        this.time     = 0L;
        this.lastTick = this.lastCompleted;

        this.countdown     = new WaitCountdown(WAIT_COUNTDOWN_SECONDS, WAIT_STEP_MILLISECONDS,
                                               WAIT_RESUME_MILLISECONDS, WAIT_RESUME_REDUCTION_SECONDS);
        this.waitingPeers  = new WaitingPeers(new WaitingTimes(WAIT_DELAY_MILLISECONDS, 0L,
                                                               WAIT_DELAY_MILLISECONDS + WAIT_COUNTDOWN_SECONDS * WAIT_STEP_MILLISECONDS));
        this.waitStatuses  = new int[LobbyTable.RECORDS];
        this.waitPolicy    = new NativeWaitPolicy();
        this.countdownHeld = false;

        this.left               = false;
        this.localDeparture     = null;
        this.pendingDepartures  = new ArrayList<>();
        this.reportedDepartures = new ArrayList<>();

        this.silent = new boolean[LanLobby.PLAYER_ID_COUNT];

        // Discards the resend request counts of the lobby.
        synchronized (this.lock) {
            for (ProviderPeer peer : this.session.getPeers()) {
                peer.takeTurnResendRequestsSent();
                peer.takeTurnResendRequestsReceived();
            }
        }

        LOGGER.info("LAN GAME START: local player " + session.getLocalId() + ", own turns: next " +
                    this.session.getSelf().getChannel(ProviderPacket.TURN).getNextOutgoingSequence() +
                    ", expected " + this.session.getSelf().getChannel(ProviderPacket.TURN).getExpectedSequence());
    }

    /**
     * @return the local turns sent and not yet received back
     */
    @Override
    public int getTurnsInTransit() {
        synchronized (this.lock) {
            return this.session.getTurnsInTransit();
        }
    }

    /**
     * @return the turn rate of the session and of the network it runs on, {@link TurnRate#UNSPECIFIED} for a transport that names none
     * @implSpec The session's turns per second are the advertised game information's {@code net_turn_rate} ({@code 0} without one); the
     *         network's are the provider's caps ({@link ProviderSession#DEFAULT_TURNS_PER_SECOND}, {@link ProviderSession#DEFAULT_TURNS_IN_TRANSIT}).
     */
    @Override
    public @NotNull TurnRate getTurnRate() {
        LanClient owner = this.client;
        GameInformation game = owner == null ? null : owner.getGameInformation();

        return new TurnRate(game == null ? 0 : game.getNetworkTurnRate(),
                            ProviderSession.DEFAULT_TURNS_PER_SECOND, ProviderSession.DEFAULT_TURNS_IN_TRANSIT);
    }

    /**
     * Returns the waiting state of the all-turns barrier: the awaited and overdue participants, their connection states and the countdown.
     *
     * @return the waiting state, or {@code null} if the transport never drops a participant
     * @implSpec Returns this transport, which keeps the native countdown of the waiting dialog.
     */
    @Override
    public @NotNull WaitingState getWaitingState() {
        return this;
    }

    /**
     * @return {@code true} if the barrier awaits a participant, {@code false} otherwise
     */
    @Override
    public boolean isWaiting() {
        synchronized (this.lock) {
            return this.waitingPeers.isWaiting();
        }
    }

    /**
     * @return the awaited participants in the order they were first awaited
     * @implSpec The present players and observers whose turn the last waiting receive missed, each peer the network id.
     */
    @Override
    public @NotNull List<@NotNull LockstepPeer> getAwaitedPeers() {
        synchronized (this.lock) {
            return this.waitingPeers.getAwaitedPeers();
        }
    }

    /**
     * @return the awaited participants that are overdue, in the order they were first awaited
     * @implSpec The awaited participants of a wait of at least {@value #WAIT_DELAY_MILLISECONDS} milliseconds since the last receive that took
     *         every turn, in milliseconds of the session's clock.
     */
    @Override
    public @NotNull List<@NotNull LockstepPeer> getOverduePeers() {
        synchronized (this.lock) {
            return this.waitingPeers.getOverduePeers();
        }
    }

    /**
     * Returns the countdown of the wait: the least next time over the overdue participants. The next time of a participant is its running drop
     * request countdown, else its drop countdown, else {@code 0}.
     *
     * @return the time in milliseconds, {@code 0} or more, or {@link #NO_COUNTDOWN} while no participant is overdue
     * @implSpec The whole seconds of the waiting dialog's {@link WaitCountdown} in milliseconds: {@code 0} once a person may drop the overdue
     *         participants ({@link #dropWaitingPeers()}), {@link #NO_COUNTDOWN} while no dialog shows.
     */
    @Override
    public long getCountdownMillis() {
        synchronized (this.lock) {
            int count = this.countdown.getCount();

            return count == WaitCountdown.CLOSED ? NO_COUNTDOWN : count * MILLISECONDS_PER_SECOND;
        }
    }

    /**
     * Returns the time until a person may drop a participant ({@link #requestDrop}).
     *
     * @param peer an awaited participant
     * @return the time in milliseconds, {@code 0} while a person may drop it, or {@link #NO_COUNTDOWN} while it is not overdue or a person may not
     *         drop it
     * @implSpec The whole seconds of the waiting dialog's {@link WaitCountdown} in milliseconds for an overdue participant: {@code 0} once the
     *         countdown expired, {@link #NO_COUNTDOWN} while no dialog shows.
     */
    @Override
    public long getDropRequestCountdownMillis(@NotNull LockstepPeer peer) {
        synchronized (this.lock) {
            int count = this.countdown.getCount();

            if (count == WaitCountdown.CLOSED || !this.waitingPeers.getOverduePeers().contains(peer)) {
                return NO_COUNTDOWN;
            }

            return count * MILLISECONDS_PER_SECOND;
        }
    }

    /**
     * Returns the time until a participant is dropped automatically.
     *
     * @param peer an awaited participant
     * @return {@link #NO_COUNTDOWN}
     */
    @Override
    public long getDropCountdownMillis(@NotNull LockstepPeer peer) {
        return NO_COUNTDOWN;
    }

    /**
     * @return {@code true} if the local player left the game (a leave, or fewer players responding than stalled), {@code false} otherwise
     */
    public boolean hasLeft() {
        return this.left;
    }

    /**
     * @return the local participant's departure once the session ended for it, or {@code null} while it takes part
     * @implSpec {@link DepartureKind#LEFT} with the leave's reason after {@link #leave}, and with {@link LiveGame#DROP_REASON} after the waiting
     *         dialog's drop left because fewer players respond than stall or the local network is offline ({@link #dropWaitingPeers()}).
     */
    @Override
    public @Nullable PeerDeparture getLocalDeparture() {
        synchronized (this.lock) {
            return this.localDeparture;
        }
    }

    /**
     * @return when the game last asked for turns ({@link System#currentTimeMillis()}), {@code 0} before the first time
     */
    public long getLastExchange() {
        return this.lastExchange;
    }

    /**
     * @param peer an awaited participant
     * @return the state of the connection to the participant, {@link ConnectionState#CONNECTED} for a transport that cannot tell
     * @implSpec The network's state of the address of the session's peer with the participant's network id
     *         ({@link NetworkProvider#getConnectionState}); {@link ConnectionState#CONNECTED} without a client or without such a peer.
     */
    @Override
    public @NotNull ConnectionState getConnectionState(@NotNull LockstepPeer peer) {
        synchronized (this.lock) {
            return this.findConnectionState(peer);
        }
    }

    /**
     * @return the policy that may hold the countdowns
     */
    @Override
    public @NotNull WaitPolicy getWaitPolicy() {
        synchronized (this.lock) {
            return this.waitPolicy;
        }
    }

    /**
     * Sets the policy that may hold the countdowns, from the next update of the state on.
     *
     * @param policy the policy
     */
    @Override
    public void setWaitPolicy(@NotNull WaitPolicy policy) {
        synchronized (this.lock) {
            this.waitPolicy = policy;
        }
    }


    /**
     * Sends the local participant's next turn. The transport copies the bytes; the caller may reuse the array.
     *
     * @param turn the turn bytes
     */
    @Override
    public void sendTurn(byte @NotNull [] turn) {
        synchronized (this.lock) {
            if (!this.turnSent) {
                this.session.setKeepAliveInterval(KEEP_ALIVE_INTERVAL_MILLISECONDS);

                this.turnSent = true;
            }

            this.session.sendTurn(turn);
        }

        this.sentInSecond++;

        if (turn.length >= OutgoingTurnBuffer.SYNC_COMMAND_LENGTH &&
            (turn[0] == ReplayCommandIds.SYNC || turn[0] == ReplayCommandIds.KEEP_ALIVE)) {
            int commandLength = turn[0] == ReplayCommandIds.SYNC ? OutgoingTurnBuffer.SYNC_COMMAND_LENGTH : KEEP_ALIVE_COMMAND_LENGTH;

            this.lastSync = Arrays.copyOf(turn, commandLength);
        }
    }

    /**
     * Takes the next turn of every participant once all of them arrived. The list and its turns stay valid until the next receive.
     * <p>
     * A player who left since the last turn comes first with its Leave Game command and reason byte.
     *
     * @return the participants' turns in execution order, or {@code null} while a participant's turn is missing
     * @implSpec Runs the network pump first and starts the waiting countdown after {@value #WAIT_DELAY_MILLISECONDS} milliseconds without a turn.
     *         A receive that takes every turn reports the departures of the session's events since the last such receive ({@link #takeDepartures()}).
     */
    @Override
    public @Nullable List<@NotNull PeerTurn> receiveTurns() {
        List<PeerTurn> turns = null;

        this.lastExchange = System.currentTimeMillis();

        synchronized (this.lock) {
            this.pump.run();

            int now = this.session.getTime();

            this.processSessionEvents();

            ProviderSession.TurnBatch batch = this.session.receiveTurns(0, LobbyTable.RECORDS, PlayerTable.OBSERVER_SLOTS);

            // The departures the receive applied (events dispatched before the barrier) take effect in this turn.
            this.processSessionEvents();

            long elapsed = this.advanceTime(now);

            if (batch.isComplete()) {
                turns = new ArrayList<>();

                for (PeerDeparture departure : this.pendingDepartures) {
                    LockstepPeer peer = departure.getPeer();

                    // The departed player's Leave Game command is recorded as its own.
                    if (peer.getNumber() < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                        byte[] payload = ReplayCommandCodecs.encodeValue(ReplayCommandIds.LEAVE_GAME, departure.getReason().getCode());

                        turns.add(new PeerTurn(peer, ReplayCommandCodecs.prefixType(ReplayCommandIds.LEAVE_GAME, payload)));
                    }
                }

                this.reportedDepartures.addAll(this.pendingDepartures);
                this.pendingDepartures.clear();

                for (int slot = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1; slot >= 0; slot--) {
                    byte[] turn = batch.getTurn(slot);

                    if (turn != null) {
                        turns.add(new PeerTurn(NetworkPeerUtils.getPeer(slot), turn));
                    }
                }

                this.receivedInSecond++;
                this.lastCompleted = now;
                this.waitingPeers.clear();

                int count = this.countdown.getCount();

                if (this.countdown.close(elapsed)) {
                    LOGGER.info("LAN GAME WAIT ENDED: countdown " + count + " s");
                }
            } else {
                List<LockstepPeer> awaited = new ArrayList<>();
                long waited = Integer.toUnsignedLong(now - this.lastCompleted);
                int turn = this.session.getSelf().getChannel(ProviderPacket.TURN).getExpectedSequence();

                this.waitsInSecond++;

                for (int slot = 0; slot < LobbyTable.RECORDS; slot++) {
                    int status = batch.getStatus(slot);

                    if ((status & ProviderSession.TURN_PRESENT) != 0 && (status & ProviderSession.TURN_READY) == 0) {
                        int id = LobbyTable.getSlotId(slot);

                        awaited.add(NetworkPeerUtils.getPeer(id));
                        this.lateTurns.recordMissing(id, turn);
                    }
                }

                // The wait counts from the last receive that took every turn.
                this.waitingPeers.update(awaited, 0L, waited);

                if (waited >= this.waitingPeers.getTimes().getOverdueMillis()) {
                    this.waitForPlayers(batch, now, elapsed, waited);
                }
            }

            this.logSilence(now);
            this.report();
        }

        return turns;
    }

    /**
     * Takes the departures reported by the receives since the previous call. A departure is reported at the first receive without a turn of
     * the participant, the same turn step on every machine.
     *
     * @return the departures in the order of the receives, the participants' execution order within one receive; empty if there is none
     * @implSpec A departure is a player or observer that the session reported as left, {@link DepartureKind#DROPPED} with the drop reason
     *         {@link LiveGame#DROP_REASON} and {@link DepartureKind#LEFT} otherwise, with the session's departure reason. Within one receive the
     *         departures keep the order of the session's events.
     */
    @Override
    public @NotNull List<@NotNull PeerDeparture> takeDepartures() {
        synchronized (this.lock) {
            List<PeerDeparture> departures = List.copyOf(this.reportedDepartures);

            this.reportedDepartures.clear();

            return departures;
        }
    }

    /**
     * Leaves the session. The other participants take the local participant's departure ({@link #takeDepartures()}) after every turn sent
     * before it. A transport without departures ignores it.
     *
     * @param reason the departure reason
     * @implSpec Leaves through {@link ProviderSession#leave} with the reason's code and pumps pending work for {@value #LEAVE_PUMP_MILLISECONDS}
     *         milliseconds. A player that already left only ends the client's game state. An interrupted pump restores the interrupt flag.
     */
    @Override
    public void leave(@NotNull DepartureReason reason) {
        boolean leaving;

        synchronized (this.lock) {
            leaving = !this.left && this.session.getLocalId() != ProviderPeer.UNKNOWN_ID;

            if (leaving) {
                LOGGER.info(String.format("LAN GAME LEAVE: reason 0x%X at own turn %d",
                                          reason.getCode(),
                                          this.session.getSelf().getChannel(ProviderPacket.TURN).getNextOutgoingSequence()));
                this.session.leave(reason.getCode());

                this.markLeft(reason);
            }
        }

        long end = System.currentTimeMillis() + LEAVE_PUMP_MILLISECONDS;

        while (leaving && System.currentTimeMillis() < end) {
            synchronized (this.lock) {
                this.pump.run();
            }

            try {
                Thread.sleep(LEAVE_PUMP_INTERVAL_MILLISECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();

                break;
            }
        }

        LanClient owner = this.client;

        if (owner != null) {
            owner.endGame(this);
        }
    }

    /**
     * Requests the drop of an overdue participant; the transport drops it at its next receive.
     *
     * @param peer the participant
     * @return {@code false}
     */
    @Override
    public boolean requestDrop(@NotNull LockstepPeer peer) {
        return false;
    }

    /**
     * Drops the overdue participants a person may drop now ({@link WaitingState#canRequestDrop}). A transport without waiting state ignores
     * it.
     *
     * @implSpec Only while the countdown is at zero: leaves with {@link LiveGame#DROP_REASON} while the local network is offline
     *         ({@link NetworkProvider#isLocalOffline()}), otherwise drops the stalled players or leaves through {@link #dropStalledPlayers} at once.
     */
    @Override
    public void dropWaitingPeers() {
        synchronized (this.lock) {
            if (!this.countdown.isExpired() || this.left) {
                return;
            }

            LanClient owner = this.client;

            if (owner != null && owner.getNetwork().isLocalOffline()) {
                LOGGER.info("LAN GAME LEAVE: the local network is offline");
                this.session.leave(LiveGame.DROP_REASON.getCode());
                this.markLeft(LiveGame.DROP_REASON);

                return;
            }

            this.dropStalledPlayers(this.waitStatuses);
        }
    }


    /**
     * Logs the events the session queued while the game did not ask for turns (the network thread's call).
     */
    void logPendingEvents() {
        synchronized (this.lock) {
            this.processSessionEvents();
        }
    }

    /**
     * Runs one pass of the waiting dialog's loop.
     * <p>
     * Advances the countdown, which opens the dialog and counts down once a second unless the wait policy holds it
     * ({@link WaitPolicy#holdsCountdown}); a held countdown keeps its count and restarts its second ({@link WaitCountdown#hold}).
     * Then stores the batch's turn statuses for the drop.
     *
     * @param batch   the turns of the waiting receive
     * @param now     the session clock's tick
     * @param elapsed the 64-bit session time
     * @param waited  the milliseconds since the last receive that took every turn
     */
    private void waitForPlayers(ProviderSession.@NotNull TurnBatch batch, int now, long elapsed, long waited) {
        boolean held = false;

        if (this.countdown.isOpen()) {
            held = this.waitPolicy.holdsCountdown(this, waited);
        }

        if (held != this.countdownHeld) {
            LOGGER.info(String.format("LAN GAME WAIT %s: countdown %d s, waited %d ms",
                                      held ? "HELD" : "RELEASED", this.countdown.getCount(), waited));

            this.countdownHeld = held;
        }

        if (held) {
            this.countdown.hold(elapsed);
        } else if (this.countdown.advance(elapsed)) {
            LOGGER.info(String.format("LAN GAME WAITING FOR PLAYERS: no turn for %d ms, missing 0x%X, countdown %d s",
                                      Integer.toUnsignedLong(now - this.lastCompleted),
                                      this.getWaitingSlots(),
                                      this.countdown.getCount()));
        }

        for (int slot = 0; slot < this.waitStatuses.length; slot++) {
            this.waitStatuses[slot] = batch.getStatus(slot);
        }
    }

    /**
     * Runs the waiting dialog's drop.
     * <p>
     * The present players of the eight player slots that do not respond are stalled. When fewer respond than stall the local player leaves,
     * otherwise every stalled player and observer is dropped with reason {@link LiveGame#DROP_REASON}.
     *
     * @param statuses the turn statuses of the lobby records
     */
    private void dropStalledPlayers(int @NotNull [] statuses) {
        int present = 0;
        int stalled = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            int status = statuses[slot];

            if ((status & ProviderSession.TURN_PRESENT) != 0) {
                present++;

                if ((status & ProviderSession.TURN_RESPONSIVE) == 0) {
                    stalled++;
                }
            }
        }

        if (present - stalled < stalled) {
            LOGGER.info(String.format("LAN GAME LEAVE: %d of %d players stalled", stalled, present));
            this.session.leave(LiveGame.DROP_REASON.getCode());
            this.markLeft(LiveGame.DROP_REASON);

            return;
        }

        for (int slot = 0; slot < LobbyTable.RECORDS; slot++) {
            int status = statuses[slot];

            if ((status & ProviderSession.TURN_PRESENT) != 0 && (status & ProviderSession.TURN_RESPONSIVE) == 0) {
                int player = LobbyTable.getSlotId(slot);
                boolean dropped = this.session.dropPlayer(player, LiveGame.DROP_REASON.getCode());

                LOGGER.info(String.format("LAN GAME DROP PLAYER: player %d, %s", player, dropped ? "dropped" : "not dropped"));
            }
        }
    }

    /**
     * Finds the network's state of the connection to a participant ({@link NetworkProvider#getConnectionState}); the caller holds the lock.
     *
     * @param peer a participant, the peer its network id
     * @return the state, {@link ConnectionState#CONNECTED} without a client or without a session peer of the participant's network id
     */
    private @NotNull ConnectionState findConnectionState(@NotNull LockstepPeer peer) {
        LanClient owner = this.client;

        if (owner == null) {
            return ConnectionState.CONNECTED;
        }

        for (ProviderPeer providerPeer : this.session.getPeers()) {
            InetSocketAddress address = providerPeer.getAddress();

            if (providerPeer.getId() == peer.getNumber() && address != null) {
                return owner.getNetwork().getConnectionState(address);
            }
        }

        return ConnectionState.CONNECTED;
    }

    /**
     * Records the local participant's own leave: the game ends at its next receive ({@link #getLocalDeparture()}).
     *
     * @param reason the departure reason, its code the session's own
     */
    private void markLeft(@NotNull DepartureReason reason) {
        this.left           = true;
        this.localDeparture = new PeerDeparture(NetworkPeerUtils.getPeer(this.localId), DepartureKind.LEFT, reason);
    }

    /**
     * Advances the 64-bit session time to the session clock's tick.
     *
     * @param now the session clock's tick
     * @return the session time
     */
    private long advanceTime(int now) {
        this.time += Integer.toUnsignedLong(now - this.lastTick);
        this.lastTick = now;

        return this.time;
    }

    /**
     * @return the lobby records whose player or observer the waiting state awaits, one bit per record, for the logs
     */
    private int getWaitingSlots() {
        List<LockstepPeer> awaited = this.waitingPeers.getAwaitedPeers();
        int waiting = 0;

        for (int slot = 0; slot < LobbyTable.RECORDS; slot++) {
            if (awaited.contains(NetworkPeerUtils.getPeer(LobbyTable.getSlotId(slot)))) {
                waiting |= 1 << slot;
            }
        }

        return waiting;
    }

    /**
     * Logs a peer that sent nothing for more than {@value #SILENCE_MILLISECONDS} milliseconds, and its return.
     *
     * @param tick the session clock's tick
     */
    private void logSilence(int tick) {
        for (ProviderPeer peer : this.session.getPeers()) {
            int id = peer.getId();

            if (id == ProviderPeer.UNKNOWN_ID) {
                continue;
            }

            int silence = tick - peer.getLastReceiveTime();

            if (silence > SILENCE_MILLISECONDS && !this.silent[id]) {
                this.silent[id] = true;

                LOGGER.info(String.format("LAN GAME PEER SILENT: player %d sent nothing for %d ms (flags 0x%X, expected turn %d, local next %d)",
                                          id,
                                          silence,
                                          peer.getFlags(),
                                          peer.getChannel(ProviderPacket.TURN).getExpectedSequence(),
                                          this.session.getSelf().getChannel(ProviderPacket.TURN).getNextOutgoingSequence()));
            } else if (silence <= SILENCE_MILLISECONDS && this.silent[id]) {
                this.silent[id] = false;

                LOGGER.info("LAN GAME PEER RESUMED: player " + id);
            }
        }
    }

    private void processSessionEvents() {
        for (ProviderSession.Event event = this.session.pollEvent(); event != null; event = this.session.pollEvent()) {
            if (event.getType() == ProviderSession.EVENT_PLAYER_LEFT) {
                byte[] data = event.getData();
                int reason = data.length >= Integer.BYTES ? LittleEndianUtils.readInt32(data, 0) : 0;

                LOGGER.info(String.format("LAN GAME PLAYER LEFT: player %d, reason 0x%08X", event.getPlayerId(), reason));

                DepartureKind kind = reason == LiveGame.DROP_REASON.getCode() ? DepartureKind.DROPPED : DepartureKind.LEFT;

                this.pendingDepartures.add(new PeerDeparture(NetworkPeerUtils.getPeer(event.getPlayerId()), kind, DepartureReason.of(reason)));

                LanClient owner = this.client;
                InetSocketAddress address = event.getAddress();

                if (owner != null && address != null) {
                    owner.getNetwork().onPlayerDeparted(address);
                }
            } else {
                LOGGER.info("LAN GAME EVENT: type " + event.getType() + ", player " + event.getPlayerId());
            }
        }
    }

    private void report() {
        long now = System.currentTimeMillis();

        if (now - this.lastReport < REPORT_MILLISECONDS) {
            return;
        }

        this.lastReport = now;

        StringBuilder peers = new StringBuilder();
        int tick = LanClient.getCurrentTick();
        LanClient owner = this.client;

        for (ProviderPeer peer : this.session.getPeers()) {
            ProviderChannel turns = peer.getChannel(ProviderPacket.TURN);
            InetSocketAddress address = peer.getAddress();
            ParticipantChannel channel = owner == null || address == null ? null : owner.getNetwork().findChannel(address);

            peers.append(String.format(" [player %d flags 0x%X expected %d queued %d silent %d ms rtt %s late %d/s resends sent %d/s received %d/s%s]",
                                       peer.getId(),
                                       peer.getFlags(),
                                       turns.getExpectedSequence(),
                                       turns.getReceivedCount(),
                                       tick - peer.getLastReceiveTime(),
                                       peer.hasRoundTripTime() ? peer.getRoundTripTime() + " ms" : "-",
                                       this.lateTurns.take(peer.getId()),
                                       peer.takeTurnResendRequestsSent(), peer.takeTurnResendRequestsReceived(),
                                       describeChannel(channel)));
        }

        LOGGER.info(
                String.format(
                        "LAN GAME: local %d, sent %d/s (next %d), received %d/s (expected %d), waits %d/s missing 0x%X, sync %s, packets in %d out %d%s",
                        this.session.getLocalId(),
                        this.sentInSecond, this.session.getSelf().getChannel(ProviderPacket.TURN).getNextOutgoingSequence(),
                        this.receivedInSecond, this.session.getSelf().getChannel(ProviderPacket.TURN).getExpectedSequence(),
                        this.waitsInSecond, this.getWaitingSlots(),
                        this.lastSync == null ? "-" : HexFormat.of().formatHex(this.lastSync),
                        owner == null ? -1 : owner.getPacketsIn(), owner == null ? -1 : owner.getPacketsOut(),
                        peers
                )
        );

        this.sentInSecond     = 0;
        this.receivedInSecond = 0;
        this.waitsInSecond    = 0;
    }
}
