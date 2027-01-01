package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingState;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.fogofwarlabs.sc4j.scr.game.session.ScrSessionLoop;
import org.fogofwarlabs.sc4j.scr.net.room.EngineGameChat;
import org.fogofwarlabs.sc4j.scr.net.room.EngineRoomClient;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameChat;
import org.fogofwarlabs.sc4j.scr.net.room.ScrNetworkGameFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Runs a session game over the engine network game of its room: the live game's session status and outgoing sink, and the runtime's driver,
 * over the network session of the network game it takes from the room client ({@link #take}). Before the network session exists it runs no
 * tick, reports no departure and no waiting state, and holds a leave until it has the game. After the local leave it keeps polling the network
 * game until the other machines took the departure ({@link #update()}), then closes it.
 *
 * @param <A> the type of the network's addresses
 */
final class SessionNetwork<A> implements SimulationDriver, SessionStatus, CommandSink {
    private static final @NotNull Logger LOGGER = Logger.of(SessionNetwork.class);

    /**
     * The least input delay in ticks of a session game at the Low latency: the native turns in transit at Low, one turn step a tick.
     */
    private static final int BASE_DELAY = 2;

    /**
     * Returns the least input delay of a session game at a latency.
     *
     * @param latency the latency {@code 0} low, {@code 1} high, {@code 2} extra high
     * @return the least input delay in ticks
     */
    static int getMinimumDelay(int latency) {
        return BASE_DELAY + latency;
    }


    private final @NotNull EngineRoomClient<A> client;
    private final @NotNull NativePeerIds peerIds;

    private @Nullable NetworkGame<A> game;
    private @Nullable DepartureReason heldLeave;
    private boolean closed;

    /**
     * Creates a {@link SessionNetwork} instance without the network game ({@link #take}).
     *
     * @param client  the room client whose network game started
     * @param peerIds the native network ids of the game's participants
     */
    SessionNetwork(@NotNull EngineRoomClient<A> client, @NotNull NativePeerIds peerIds) {
        this.client  = client;
        this.peerIds = peerIds;

        this.game      = null;
        this.heldLeave = null;
        this.closed    = false;
    }

    /**
     * Sets the least input delay of this machine's delay policy to the one of a latency ({@link #getMinimumDelay}).
     *
     * @param latency the latency {@code 0} low, {@code 1} high, {@code 2} extra high
     */
    void setLatency(int latency) {
        ScrNetworkGameFactory<A> factory = this.client.getGameFactory();

        if (factory != null) {
            factory.setMinimumDelay(getMinimumDelay(latency));
        }
    }

    /**
     * Takes the room's network game over to the game thread, adds the session loop and the live game's events
     * ({@link LiveGame#getNetworkEvents()}) as its listeners and attaches the started runtime with its session loop: the next poll creates the
     * network session on the runtime's simulation. A leave held before leaves now.
     *
     * @param runtime the started runtime, in session mode
     * @param live    the runtime's live game
     * @return the game messages of the network game
     * @throws IllegalStateException if the room's game has not started or was taken already
     */
    @NotNull ScrGameChat take(@NotNull ReplayRuntime runtime, @NotNull LiveGame live) {
        ScrNetworkGameFactory<A> factory = this.client.getGameFactory();

        if (factory == null) {
            throw Exceptions.newIllegalStateException("The room client has no network game.");
        }

        ScrSessionLoop loop = new ScrSessionLoop(live, runtime, this.peerIds);
        NetworkGame<A> taken = this.client.takeNetworkGame();
        DepartureReason held = this.heldLeave;

        taken.getEvents().addDesyncListener(live.getNetworkEvents());
        taken.getEvents().addDepartureListener(loop);
        taken.getEvents().addDepartureListener(live.getNetworkEvents());
        factory.attachGame(runtime, loop, live.getSessionHashes());

        this.game = taken;

        if (held != null) {
            taken.leave(held);
        }

        return new EngineGameChat<>(taken, this.peerIds);
    }

    /**
     * @return the network session, or {@code null} before it exists
     */
    @Nullable NetworkSession findSession() {
        NetworkGame<A> current = this.game;

        return current == null ? null : current.findNetworkSession();
    }

    /**
     * @return the pacer of the network game's new ticks, or {@code null} before the network session exists
     */
    @Nullable SimulationPacer findPacer() {
        NetworkGame<A> current = this.game;

        return current == null ? null : current.findPacer();
    }

    /**
     * @return the network session
     * @throws IllegalStateException if the network session does not exist yet
     */
    private @NotNull NetworkSession requireSession() {
        NetworkSession session = this.findSession();

        if (session == null) {
            throw Exceptions.newIllegalStateException("The network session does not exist yet.");
        }

        return session;
    }

    /**
     * @return {@code true} once the network game closed, {@code false} before
     */
    boolean isClosed() {
        return this.closed;
    }

    /**
     * @return {@code true} if this machine left the network game or holds a leave until it has the game, {@code false} otherwise
     */
    boolean isLeft() {
        NetworkGame<A> current = this.game;

        return this.heldLeave != null || current != null && current.isLeft();
    }


    /**
     * Polls the network game until its network session exists, unless this machine left or the game is closed.
     *
     * @return {@code true} once the network session exists, {@code false} before
     * @throws UncheckedIOException if the network fails
     */
    boolean pollStart() {
        NetworkGame<A> current = this.game;

        if (current == null) {
            return false;
        }

        if (!current.isStarted() && !current.isLeft() && !this.closed) {
            try {
                current.poll();
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }

        return current.isStarted();
    }

    /**
     * Runs the new ticks due after some client time through the network game's pacer ({@link NetworkGame#runDueTicks}), unless the network session
     * does not exist yet ({@link #update()}) or the network game is closed: paced by the time, or unpaced as requested.
     *
     * @param elapsedMilliseconds the client time since the previous pass in milliseconds
     * @param unpaced             whether the pacer runs ticks regardless of the time
     * @param tick                runs one new tick with the client's work around it: {@code true} if it ran, {@code false} if the pass stops
     * @return the new ticks that ran
     * @throws UncheckedIOException if the network fails
     */
    int runDueTicks(long elapsedMilliseconds, boolean unpaced, @NotNull BooleanSupplier tick) {
        NetworkGame<A> current = this.game;

        if (current == null || this.closed || !current.isStarted()) {
            return 0;
        }

        SimulationPacer pacer = current.findPacer();

        if (pacer != null && pacer.isUnpaced() != unpaced) {
            pacer.setUnpaced(unpaced);
        }

        return current.runDueTicks(elapsedMilliseconds, tick);
    }

    /**
     * Carries out the network game's work between the ticks; after the local leave closes it once the other machines took the departure
     * ({@link NetworkGame#isFinished()}). A failing network is logged.
     */
    void update() {
        NetworkGame<A> current = this.game;

        if (current == null || this.closed) {
            return;
        }

        try {
            current.poll();
        } catch (IOException | UncheckedIOException exception) {
            LOGGER.warning("SESSION GAME NETWORK: " + exception.getMessage());
        }

        if (current.isFinished()) {
            this.close();
        }
    }

    /**
     * Closes the network game once: unless its departure finished, leaves it if this machine has not left yet and answers the other
     * machines until they took the departure, for {@value NetworkGame#DEPARTURE_MILLIS} ms at most.
     */
    void close() {
        NetworkGame<A> current = this.game;

        if (this.closed) {
            return;
        }

        this.closed = true;

        if (current != null) {
            try {
                if (!current.isFinished()) {
                    current.finish();
                }
            } finally {
                current.close();
            }
        }
    }

    /**
     * @return the simulation the driver runs
     * @throws IllegalStateException if the network session does not exist yet
     */
    @Override
    public @NotNull Simulation getSimulation() {
        return this.requireSession().getSimulation();
    }

    /**
     * Runs the next tick of the simulation if it may run now.
     *
     * @return {@code true} if a new tick ran, {@code false} otherwise
     * @throws UncheckedIOException if the network fails
     */
    @Override
    public boolean runTick() {
        NetworkGame<A> current = this.game;

        if (current == null || this.closed || !this.pollStart()) {
            return false;
        }

        return current.runTick();
    }

    /**
     * @return the participants of the session in execution order, the local one included
     * @throws IllegalStateException if the network session does not exist yet
     */
    @Override
    public @NotNull SessionRoster getRoster() {
        return this.requireSession().getRoster();
    }

    /**
     * @return the departures the session took from its transport so far, in their order
     */
    @Override
    public @NotNull List<@NotNull PeerDeparture> getDepartures() {
        NetworkSession session = this.findSession();

        return session == null ? List.of() : session.getDepartures();
    }

    /**
     * Returns {@code null} before the network session exists.
     *
     * @return the transport's waiting state of the session, or {@code null} for a transport that never drops a participant
     */
    @Override
    public @Nullable WaitingState findWaitingState() {
        NetworkSession session = this.findSession();

        return session == null ? null : session.findWaitingState();
    }

    /**
     * @return what the session counted and measured so far
     * @throws IllegalStateException if the network session does not exist yet
     */
    @Override
    public @NotNull SessionStatistics getStatistics() {
        return this.requireSession().getStatistics();
    }

    /**
     * Returns {@code false} before the network session exists.
     *
     * @return {@code true} if every tick that ran is final and ran with its final inputs, {@code false} otherwise
     */
    @Override
    public boolean isSettled() {
        NetworkSession session = this.findSession();

        return session != null && session.isSettled();
    }

    /**
     * Finds the measured costs of the timeline the session runs its game on, which a profile of the session reads.
     * <p>
     * Returns {@code null} before the network session exists.
     *
     * @return the costs, or {@code null} for a session without a timeline
     */
    @Override
    public @Nullable TimelineCosts findTimelineCosts() {
        NetworkSession session = this.findSession();

        return session == null ? null : session.findTimelineCosts();
    }


    /**
     * Drops the overdue participants on a person's request ({@link LockstepTransport#dropWaitingPeers()}).
     * <p>
     * Does nothing before the network session exists.
     */
    @Override
    public void dropWaitingPeers() {
        NetworkSession session = this.findSession();

        if (session != null) {
            session.dropWaitingPeers();
        }
    }

    /**
     * Leaves the session through its transport ({@link LockstepTransport#leave}).
     * <p>
     * Without the network game, holds the leave until it has the game.
     *
     * @param reason the departure reason, such as {@link DepartureReason#LEAVE}
     */
    @Override
    public void leave(@NotNull DepartureReason reason) {
        NetworkGame<A> current = this.game;

        if (current != null) {
            current.leave(reason);
        } else if (this.heldLeave == null) {
            this.heldLeave = reason;
        }
    }

    /**
     * Submits one command of a player.
     *
     * @param <C>     the command class
     * @param player  the issuing player
     * @param type    the command type
     * @param command the command
     * @throws IllegalStateException if the network session does not exist yet
     */
    @Override
    public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
        this.requireSession().getOutgoingSink().submit(player, type, command);
    }
}
