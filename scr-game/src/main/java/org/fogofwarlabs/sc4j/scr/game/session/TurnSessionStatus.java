package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * Reports the status of a network game whose turn steps a {@link LiveGame} exchanges over a turn stream ({@link LiveGame#attachNetwork}). It has
 * a roster from the start of the session on ({@link #start}).
 * <p>
 * The departures are those of the transport, each reported once to the listener of the status ({@link #takeDepartures}). A local participant that
 * left the turn stream with the drop reason ({@link LiveGame#DROP_REASON}) was cut off from the others, and its departure is a
 * {@link DepartureKind#DROPPED}.
 */
final class TurnSessionStatus implements SessionStatus {
    private final @NotNull TurnExchange exchange;
    private final @NotNull LockstepTransport transport;
    private final @NotNull PeerDepartureListener listener;
    private final @NotNull IntSupplier turnsInTransit;

    private @Nullable Game game;
    private @Nullable SessionRoster roster;
    private @Nullable DepartureLog departures;

    /**
     * Creates a {@link TurnSessionStatus} instance of a session that has not started.
     *
     * @param exchange       the turn exchange over the turn stream
     * @param listener       the listener of the departures, this machine's included
     * @param turnsInTransit returns the local turns kept in transit, the input delay of the session
     */
    TurnSessionStatus(@NotNull TurnExchange exchange, @NotNull PeerDepartureListener listener, @NotNull IntSupplier turnsInTransit) {
        this.exchange       = exchange;
        this.transport      = exchange.getTransport();
        this.listener       = listener;
        this.turnsInTransit = turnsInTransit;

        this.game       = null;
        this.roster     = null;
        this.departures = null;
    }

    /**
     * @return the participants of the session in execution order, the local one included
     * @throws IllegalStateException if the session did not start
     */
    @Override
    public @NotNull SessionRoster getRoster() {
        SessionRoster current = this.roster;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The network session did not start.");
        }

        return current;
    }

    /**
     * @return the departures the session took from its transport so far, in their order, including a drop of the local participant by the others
     */
    @Override
    public @NotNull List<@NotNull PeerDeparture> getDepartures() {
        DepartureLog log = this.departures;

        return log == null ? List.of() : log.getDepartures();
    }

    /**
     * @return the transport's waiting state of the session, or {@code null} for a transport that never drops a participant
     */
    @Override
    public @Nullable WaitingState findWaitingState() {
        return this.transport.findWaitingState();
    }

    /**
     * @return what the session counted and measured so far
     * @throws IllegalStateException if the session did not start
     */
    @Override
    public @NotNull SessionStatistics getStatistics() {
        Game current = this.game;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The network session did not start.");
        }

        int tick = current.getClock().getTick();

        return new SessionStatistics(tick, tick, this.turnsInTransit.getAsInt(), InputMode.DELAY, 0, 0, 0, 0,
                                     SessionStatistics.UNKNOWN, SessionStatistics.UNKNOWN, SessionStatistics.UNKNOWN);
    }

    /**
     * @return {@code true} if every tick that ran is final and ran with its final inputs, {@code false} otherwise
     * @implSpec Returns {@code true}: a tick runs with the turns of every participant.
     */
    @Override
    public boolean isSettled() {
        return true;
    }


    /**
     * Tests whether the status took the departure of a participant.
     *
     * @param peer the participant
     * @return {@code true} if the participant departed, {@code false} otherwise
     */
    boolean hasDeparted(@NotNull LockstepPeer peer) {
        DepartureLog log = this.departures;

        return log != null && log.hasDeparted(peer);
    }


    /**
     * Starts the session of a game.
     *
     * @param game   the engine game
     * @param roster the participants in execution order
     */
    void start(@NotNull Game game, @NotNull SessionRoster roster) {
        this.game       = game;
        this.roster     = roster;
        this.departures = new DepartureLog(roster, null, this.listener);
    }

    /**
     * Takes the new departures of the turn exchange after a receive and reports them to the listener, the first departure of each participant. Does
     * nothing before the start of the session.
     *
     * @param tick the tick about to run
     * @return the new departures of the turn exchange in their order, without the one that the transport reports for the local participant alone
     */
    @NotNull List<@NotNull PeerDeparture> takeDepartures(int tick) {
        DepartureLog log = this.departures;

        if (log == null) {
            return List.of();
        }

        List<PeerDeparture> taken = new ArrayList<>();

        for (PeerDeparture departure : this.exchange.takeDepartures()) {
            if (!log.hasDeparted(departure.getPeer())) {
                taken.add(departure);
                log.report(departure, tick);
            }
        }

        PeerDeparture local = this.transport.findLocalDeparture();

        if (local == null || log.hasDeparted(local.getPeer())) {
            return taken;
        }

        if (local.getKind() != DepartureKind.DROPPED && local.getReason().getCode() == LiveGame.DROP_REASON.getCode()) {
            local = new PeerDeparture(local.getPeer(), DepartureKind.DROPPED, local.getReason());
        }

        log.report(local, tick);

        return taken;
    }

    /**
     * Drops the overdue participants on a person's request ({@link LockstepTransport#dropWaitingPeers()}).
     */
    @Override
    public void dropWaitingPeers() {
        this.transport.dropWaitingPeers();
    }

    /**
     * Leaves the session through its transport ({@link LockstepTransport#leave}).
     *
     * @param reason the departure reason, such as {@link DepartureReason#LEAVE}
     */
    @Override
    public void leave(@NotNull DepartureReason reason) {
        this.transport.leave(reason);
    }
}
