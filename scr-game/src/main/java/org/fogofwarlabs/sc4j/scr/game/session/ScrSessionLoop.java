package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.DepartureCommandType;
import org.fogofwarlabs.sc4j.engine.session.SessionInputsWrapper;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandCodecs;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandUtils;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalSelection;
import org.fogofwarlabs.sc4j.scr.game.presentation.SelectionCorrection;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Runs the inputs of a network session through a live game's native game loop: the session's commands go through the native turn step of the
 * live game ({@link LiveGame#recordTurnStep}) and run from its history through the replay session ({@link ReplaySession}), as the received turns
 * of a LAN game do.
 * <p>
 * Each run of a tick runs the session's {@link TickInputs#prepare} and the replay session's preparation. At the tick's command point the session
 * hands its commands of the tick to a collecting sink: each command is held as a command of its issuer's network player ID, the ID of the record
 * whose slot the issuer's engine player is. When the loop's turn step is due ({@link GameSpeed#isTurnStepDue()}), the held commands are recorded in
 * native order at the frame about to execute: a Leave Game command for each player that departed since the last turn step first, with the
 * reason's low byte ({@link LiveGame#DROP_REASON} for a drop), then the turns of the present players {@code 7} down to {@code 0}, a turn without
 * commands included. Then the replay session runs the loop's turn step from the history ({@link ReplaySession#submitInputs}). Commands that run
 * outside the command stream (pause, resume, latency and the other session commands) run as the live game records them, before the loop.
 * <p>
 * The departure listener of the session takes the departures of the other participants; the live game takes the local participant's departure
 * from the session's status ({@link LiveGame#attachSession}). An observer issues no command of the session and records no Leave Game command, as
 * a native observer's turns execute nowhere.
 * <p>
 * A Keep Alive command among a player's commands marks a faulty turn ({@link LiveGame#isFaultyTurn}). The players of the turn step decide
 * ({@link DisconnectResult#decide}): a faulty player is dropped at the next turn step with its Leave Game command and the drop reason, or the
 * local player leaves the session. A machine whose own player leaves or is dropped so leaves once the tick is confirmed.
 * <p>
 * The loop keeps a repeated run of a tick in line with its first run. Its state is part of the game's state snapshot
 * ({@link ReplaySession#setSessionState}): the held commands, the present and the dropped players, the number of departures recorded at a turn
 * step, the number of held actions and the live game's session state ({@link LiveGame}: its history length, pause state, pause rule, latency and
 * turns per second). The departures stay in a log by the tick the session took them, since the session tells each departure once. The live game's
 * outgoing turn is a machine input of the game ({@link OutgoingTurnBuffer#writeMachineInputs}), so a repeated run reads the turn of the first run
 * and queues into a scratch turn; a repeated run sends no turn ({@link #isRerunning()}).
 * <p>
 * The loop is the recorder of the session's simulation ({@link TickRecorder}): each confirmed tick hands the live game's commands recorded up to
 * the tick and the frames completed after it to the live game's replay ({@link LiveGame#writeReplay}) and its history
 * ({@link LiveGame#getHistory()}), so both hold confirmed commands only. A saved game that a run of a tick captured is held until the tick is
 * confirmed and then written ({@link #holdAction}), so a saved game holds the state of the tick's confirmed run.
 */
public final class ScrSessionLoop implements SessionInputsWrapper, PeerDepartureListener, TickRecorder, TickListener, SnapshotContributor {
    /**
     * The tick of no pending recording.
     */
    private static final int NO_TICK = -1;

    /**
     * The first capacity of the history ends by tick.
     */
    private static final int INITIAL_TICK_CAPACITY = 64;

    /**
     * The inputs that run the session's inputs through the native game loop.
     */
    private final class LoopInputs implements TickInputs {
        private final @NotNull TickInputs sessionInputs;

        /**
         * Creates a {@link LoopInputs} instance.
         *
         * @param sessionInputs the inputs of the session
         */
        private LoopInputs(@NotNull TickInputs sessionInputs) {
            this.sessionInputs = sessionInputs;
        }

        /**
         * Called before every run of a tick, between ticks. The inputs may complete the tick's commands here, such as with predicted ones.
         * <p>
         * Runs the session's preparation and the replay session's.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            this.sessionInputs.prepare(game, tick);

            ScrSessionLoop.this.replaySession.prepare(game, tick);
        }

        /**
         * Hands over the commands of a tick at its command point, in their order.
         * <p>
         * Holds the session's commands of the tick, records the held commands at a due turn step and runs the replay session's game loop, which
         * runs the recorded commands of a due turn step. Then notes the history's end for the tick's recording.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         */
        @Override
        public void submitInputs(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick, @NotNull CommandSink sink) {
            ScrSessionLoop loop = ScrSessionLoop.this;

            loop.commandTick = tick;
            this.sessionInputs.submitInputs(game, tick, loop.collector);

            if (loop.timing.isTurnStepDue()) {
                loop.recordTurnStep(tick);
            }

            loop.replaySession.submitInputs(game, tick, sink);
            loop.setHistoryEnd(tick, loop.liveGame.getExecutedCommandCount());

            if (loop.pendingRecordTick == tick) {
                loop.pendingRecordTick = NO_TICK;

                loop.recordHistory(tick);
            }
        }
    }

    /**
     * Holds each command of the session as a command of its issuer's network player ID: the type byte and the payload. A player's departure
     * ({@link DepartureCommandType}) is not held: the departure listener records the departed player's Leave Game command ({@link #onDeparted}).
     */
    private final class CommandCollector implements CommandSink {
        /**
         * Submits one command of a player.
         * <p>
         * Holds the command for the player's network player ID; does nothing for a departure.
         *
         * @param <C>     the command class
         * @param player  the issuing player
         * @param type    the command type
         * @param command the command
         * @throws IllegalStateException if the player's slot holds no record of a player in the network player IDs {@code 0} to {@code 7}
         */
        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            if (type == DepartureCommandType.INSTANCE) {
                return;
            }

            int playerId = ScrSessionLoop.this.liveGame.getPlayerId(player.getIndex());

            if (playerId < 0 || playerId >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                throw Exceptions.newIllegalStateException("The session's player {0} holds no player record.", player);
            }

            CommandOutput output = ScrSessionLoop.this.heldCommands[playerId];

            output.writeByte(type.getId());
            type.write(command, output);
        }
    }

    /**
     * Holds a departure of another participant with the tick the session took it at.
     */
    private static final class LoggedDeparture {
        private final @NotNull PeerDeparture departure;
        private final int tick;

        /**
         * Creates a {@link LoggedDeparture} instance.
         *
         * @param departure the departure
         * @param tick      the tick about to run when the session took the departure
         */
        private LoggedDeparture(@NotNull PeerDeparture departure, int tick) {
            this.departure = departure;
            this.tick      = tick;
        }
    }

    /**
     * Holds an action that a run of a tick asked for until the tick is confirmed, such as the write of a saved game.
     */
    private static final class HeldAction {
        private final @NotNull Runnable action;
        private final int tick;
        private final int sequence;

        /**
         * Creates a {@link HeldAction} instance.
         *
         * @param action   the action
         * @param tick     the tick whose run asked for it
         * @param sequence the number of actions held before it
         */
        private HeldAction(@NotNull Runnable action, int tick, int sequence) {
            this.action   = action;
            this.tick     = tick;
            this.sequence = sequence;
        }
    }

    /**
     * Tests whether a held turn is marked as faulty: it holds a Keep Alive command ({@link LiveGame#isFaultyTurn}).
     */
    private static boolean isMarkedTurn(byte @NotNull [] turn) {
        boolean[] marked = new boolean[1];

        ReplayCommandUtils.walk(turn, 0, turn.length, (data, offset, length) -> marked[0] |= data[offset] == ReplayCommandIds.KEEP_ALIVE);

        return marked[0];
    }

    /**
     * Tests whether a command is a selection or hotkey command.
     */
    private static boolean isSelectionCommand(int typeId) {
        return switch (typeId) {
            case ReplayCommandIds.SELECT, ReplayCommandIds.SELECT_ADD, ReplayCommandIds.SELECT_REMOVE,
                 ReplayCommandIds.SELECT_121, ReplayCommandIds.SELECT_ADD_121, ReplayCommandIds.SELECT_REMOVE_121,
                 ReplayCommandIds.HOTKEY -> true;
            default -> false;
        };
    }

    /**
     * Counts the selection and hotkey commands of a held turn.
     */
    private static int countSelectionCommands(byte @NotNull [] turn) {
        int[] count = new int[1];

        ReplayCommandUtils.walk(turn, 0, turn.length, (data, offset, length) -> {
            if (isSelectionCommand(Byte.toUnsignedInt(data[offset]))) {
                count[0]++;
            }
        });

        return count[0];
    }

    private final @NotNull LiveGame liveGame;
    private final @NotNull ReplaySession replaySession;
    private final @NotNull Game game;
    private final @NotNull Simulation simulation;
    private final @NotNull GameSpeed timing;
    private final @NotNull NativePeerIds peerIds;

    private final @NotNull CommandCollector collector;
    /**
     * The held commands of the players {@code 0} to {@code 7} by network player ID, each command its type byte and payload.
     */
    private final @NotNull CommandOutput @NotNull [] heldCommands;
    /**
     * Whether the players {@code 0} to {@code 7} by network player ID are present: in the session and not departed at a recorded turn step.
     */
    private final boolean @NotNull [] present;
    /**
     * Whether the players {@code 0} to {@code 7} by network player ID were dropped for a faulty turn: such a player departs at the next turn
     * step, and its later commands are discarded.
     */
    private final boolean @NotNull [] dropped;
    /**
     * The departures of the other participants in the order the session reported them, with the tick it took each at.
     */
    private final @NotNull List<@NotNull LoggedDeparture> departures;
    /**
     * The number of departures from the start of {@link #departures} that a turn step recorded.
     */
    private int recordedDepartures;

    /**
     * The history's length after the command point of each tick from {@link #firstEndTick} on, of the run of the tick on the current course.
     */
    private int @NotNull [] historyEnds;
    private int firstEndTick;
    private int endCount;
    /**
     * The frames completed after each tick from {@link #firstEndTick} on, of the run of the tick on the current course.
     */
    private int @NotNull [] frameEnds;
    private int frameEndCount;
    /**
     * Whether the completed frames of the last recorded tick wait for the end of its run.
     */
    private boolean framesPending;
    /**
     * The confirmed tick that the session recorded before it ran, whose history the end of its command point records, or {@link #NO_TICK}.
     */
    private int pendingRecordTick;
    /**
     * The tick whose command point runs, or ran last.
     */
    private int commandTick;

    /**
     * The actions asked for by the runs of the ticks the session did not confirm yet, in their order.
     */
    private final @NotNull List<@NotNull HeldAction> heldActions;
    /**
     * The number of actions held on the current course.
     */
    private int heldActionCount;

    /**
     * Creates a {@link ScrSessionLoop} instance over a live game's started runtime: the loop's state joins the game's state snapshot through the
     * replay session ({@link ReplaySession#setSessionState}), the live game's outgoing turn joins the game's machine inputs, and the live game
     * asks the loop whether a tick runs again.
     *
     * @param liveGame the live game, attached to the session ({@link LiveGame#attachSession}) and started
     * @param runtime  the runtime of the live game, started in session mode ({@link ReplayRuntime#setSimulationDriver}) without a regular tick
     * @param peerIds  the native network player IDs of the session's participants
     * @throws IllegalStateException if the runtime's startup is incomplete, or a regular tick ran
     */
    public ScrSessionLoop(@NotNull LiveGame liveGame, @NotNull ReplayRuntime runtime, @NotNull NativePeerIds peerIds) {
        ReplaySession session = runtime.getSession();

        if (session == null) {
            throw Exceptions.newIllegalStateException("The session loop runs over a started replay runtime.");
        }

        this.liveGame      = liveGame;
        this.replaySession = session;
        this.game          = runtime.getGame();
        this.simulation    = runtime.getSimulation();
        this.timing        = runtime.getFrameTiming();
        this.peerIds       = peerIds;

        this.collector          = new CommandCollector();
        this.heldCommands       = new CommandOutput[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.present            = new boolean[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.dropped            = new boolean[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.departures         = new ArrayList<>();
        this.recordedDepartures = 0;

        this.historyEnds       = new int[INITIAL_TICK_CAPACITY];
        this.firstEndTick      = this.simulation.getTick();
        this.endCount          = 0;
        this.frameEnds         = new int[INITIAL_TICK_CAPACITY];
        this.frameEndCount     = 0;
        this.framesPending     = false;
        this.pendingRecordTick = NO_TICK;
        this.commandTick       = NO_TICK;

        this.heldActions     = new ArrayList<>();
        this.heldActionCount = 0;

        for (int playerId = 0; playerId < this.heldCommands.length; playerId++) {
            this.heldCommands[playerId] = new CommandOutput();
        }

        for (LockstepPeer peer : peerIds.getPeers()) {
            int playerId = peerIds.getPlayerId(peer);

            if (playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                this.present[playerId] = true;
            }
        }

        this.game.getEngineGame().getMachineInputs().addSource(liveGame.getOutgoingTurn());
        this.simulation.addTickListener(this);
        session.setSessionState(this);
        liveGame.attachSessionLoop(this);
    }

    /**
     * Wraps the inputs of a session into the inputs the session's simulation runs.
     *
     * @param sessionInputs the inputs of the session
     * @return the inputs the simulation runs
     */
    @Override
    public @NotNull TickInputs wrap(@NotNull TickInputs sessionInputs) {
        return new LoopInputs(sessionInputs);
    }

    /**
     * Called when the session's transport reports a departure.
     * <p>
     * Logs the departure of another participant for the turn step of its tick; the live game takes the local participant's.
     *
     * @param departure the departure
     * @param tick      the tick about to run, the same on every machine for another participant's departure
     */
    @Override
    public void onDeparted(@NotNull PeerDeparture departure, int tick) {
        if (departure.getPeer() != this.peerIds.getLocalPeer()) {
            this.departures.add(new LoggedDeparture(departure, tick));
        }
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * After a first run, corrects the local player's selection ({@link LocalSelection#correctSelection}) when a comparison is ready
     * ({@link SelectionCorrection#isReady()}). Then notes the frames completed after the tick; those of a recorded tick that wait for its run go to
     * the replay ({@link LiveGame#recordConfirmedFrames}).
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        SelectionCorrection correction = this.game.getInterfaceLink().getSelectionCorrection();

        if (!this.simulation.isRerun() && correction.isReady()) {
            boolean commandUnsent = correction.isCommandUnsent();

            correction.complete();

            this.game.getInterfaceLink().getLocalSelection().correctSelection(this.liveGame.getLocalSlot(), commandUnsent);
        }

        int frames = this.game.getCurrentFrame();

        if (this.framesPending && tick == this.firstEndTick - 1) {
            this.framesPending = false;

            this.liveGame.recordConfirmedFrames(frames);

            return;
        }

        int index = tick - this.firstEndTick;

        if (index < 0) {
            return;
        }

        if (index >= this.frameEnds.length) {
            this.frameEnds = Arrays.copyOf(this.frameEnds, Math.max(index + 1, this.frameEnds.length * 2));
        }

        this.frameEnds[index] = frames;

        this.frameEndCount = index + 1;
    }

    /**
     * Called once per recorded tick, before the tick's commands.
     * <p>
     * Hands the live game's commands recorded up to the tick and the frames completed after it to its replay
     * ({@link LiveGame#recordConfirmedCommands}, {@link LiveGame#recordConfirmedFrames}) and runs the actions the tick's run held.
     *
     * @param tick     the tick
     * @param tickHash supplies the shared state hash before the tick's commands ({@link Simulation#computeSharedTickHash()})
     */
    @Override
    public void recordTick(int tick, @NotNull LongSupplier tickHash) {
        if (tick < this.simulation.getTick()) {
            this.recordHistory(tick);
        } else {
            this.pendingRecordTick = tick;
        }
    }

    /**
     * Tests whether the recorder reads the state hash of a tick when the tick is recorded ({@link #recordTick}).
     *
     * @param tick the tick
     * @return {@code false}
     */
    @Override
    public boolean isHashTick(int tick) {
        return false;
    }

    /**
     * Submits one command of a player.
     * <p>
     * Does nothing.
     *
     * @param <C>     the command class
     * @param player  the issuing player
     * @param type    the command type
     * @param command the command
     */
    @Override
    public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
    }

    /**
     * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
     * change once the game's systems are attached.
     * <p>
     * Answers as the live game's pause rule does ({@link PauseRule#canSnapshot()}).
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        return this.liveGame.getPauseRule().canSnapshot();
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that
     * answers {@code false} is written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Answers as the live game's pause rule does ({@link PauseRule#canCaptureConcurrently()}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        return this.liveGame.getPauseRule().canCaptureConcurrently();
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the held commands of each network player ID, the present players, the dropped players, the number of recorded departures, the
     * number of held actions and the live game's session state ({@link LiveGame#writeSessionSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (CommandOutput commands : this.heldCommands) {
            writer.writeBytes(commands.toByteArray());
        }

        writer.writeBooleans(this.present);
        writer.writeBooleans(this.dropped);
        writer.writeInt(this.recordedDepartures);
        writer.writeInt(this.heldActionCount);

        this.liveGame.writeSessionSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Drops the actions held after the snapshot.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (CommandOutput commands : this.heldCommands) {
            commands.clear();
            commands.writeBytes(reader.readByteArray());
        }

        reader.readBooleans(this.present);
        reader.readBooleans(this.dropped);

        int recorded = reader.readInt();

        if (recorded < 0 || recorded > this.departures.size()) {
            throw Exceptions.newIOException("The snapshot names {0} recorded departures of {1}.", recorded, this.departures.size());
        }

        this.recordedDepartures = recorded;
        this.heldActionCount    = reader.readInt();

        this.heldActions.removeIf(held -> held.sequence >= this.heldActionCount);
        this.liveGame.readSessionSnapshot(reader);
    }

    /**
     * Tests whether a tick runs again: the tick that runs now ran before on the current course ({@link Simulation#isRerun()}). The live game
     * sends no turn then.
     *
     * @return {@code true} inside a repeated run of a tick, {@code false} inside a first run and between ticks
     */
    boolean isRerunning() {
        return this.simulation.isRerun() && this.game.getEngineGame().getLocalActions().isRunning();
    }

    /**
     * Notes a command of the local player that the live game queued ({@link LiveGame#submit}) for the correction of the selection
     * ({@link SelectionCorrection#onCommand}). The command of a repeated tick is not sent.
     *
     * @param typeId the command type byte
     */
    void onCommandQueued(int typeId) {
        if (isSelectionCommand(typeId)) {
            this.game.getInterfaceLink().getSelectionCorrection().onCommand(!this.isRerunning());
        }
    }

    /**
     * Notes a turn of the local player that the live game sent for the correction of the selection ({@link SelectionCorrection#onTurnSent}).
     *
     * @param turn the turn bytes
     */
    void onTurnSent(byte @NotNull [] turn) {
        this.game.getInterfaceLink().getSelectionCorrection().onTurnSent(countSelectionCommands(turn));
    }

    /**
     * Holds an action that the run of the tick whose command point runs asked for, such as the write of a captured saved game, until the session
     * confirms the tick; a confirmed tick that runs again from an earlier snapshot holds none, since its first confirmed run ran it.
     *
     * @param action the action
     */
    void holdAction(@NotNull Runnable action) {
        if (this.commandTick >= this.firstEndTick) {
            this.heldActions.add(new HeldAction(action, this.commandTick, this.heldActionCount++));
        }
    }

    /**
     * Records the departures of the logged ticks up to a tick, the players dropped at the previous turn step and the held commands as the turns
     * of a turn step, in native order, at the frame about to execute, and clears the commands: every present player sends a turn, also one
     * without commands. The local player's selection commands count as executed ({@link SelectionCorrection#onExecution}). Then drops the players
     * whose turn was faulty ({@link #dropFaultyPlayers}).
     */
    private void recordTurnStep(int tick) {
        List<PeerTurn> turns = new ArrayList<>();
        List<Integer> faulty = new ArrayList<>();

        this.recordDepartures(tick, turns);

        for (int playerId = 0; playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS; playerId++) {
            if (this.dropped[playerId] && this.present[playerId]) {
                this.recordPlayerDeparture(playerId, LiveGame.DROP_REASON, turns);
            }
        }

        for (int playerId = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1; playerId >= 0; playerId--) {
            CommandOutput commands = this.heldCommands[playerId];

            if (!this.dropped[playerId] && (this.present[playerId] || commands.getLength() > 0)) {
                byte[] turn = commands.toByteArray();

                turns.add(new PeerTurn(NetworkPeerUtils.getPeer(playerId), turn));

                if (this.present[playerId] && isMarkedTurn(turn)) {
                    faulty.add(playerId);
                }

                if (playerId == this.peerIds.getLocalPlayerId()) {
                    this.game.getInterfaceLink().getSelectionCorrection().onExecution(countSelectionCommands(turn));
                }
            }

            commands.clear();
        }

        this.liveGame.recordTurnStep(turns, this.game.getCurrentFrame());

        if (!faulty.isEmpty()) {
            this.dropFaultyPlayers(faulty);
        }
    }

    /**
     * Records the logged departures up to a tick as turns with the departed players' Leave Game commands. The members leave the session of the
     * game context, which keeps the result of a drop of exactly half of the players.
     */
    private void recordDepartures(int tick, @NotNull List<@NotNull PeerTurn> turns) {
        GameContext context = this.game.getGameContext();
        int players = this.countPresentPlayers();
        int stalled = 0;

        while (this.recordedDepartures < this.departures.size() && this.departures.get(this.recordedDepartures).tick <= tick) {
            PeerDeparture departure = this.departures.get(this.recordedDepartures++).departure;
            int playerId = this.peerIds.getPlayerId(departure.getPeer());
            boolean stalling = departure.getKind() == DepartureKind.DROPPED;

            if (playerId >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                context.removeSessionPlayer(playerId);
            } else if (this.present[playerId]) {
                this.recordPlayerDeparture(playerId, stalling ? LiveGame.DROP_REASON : departure.getReason(), turns);

                if (stalling) {
                    stalled++;
                }
            }
        }

        if (stalled > 0 && DisconnectResult.decide(players, stalled) == DisconnectResult.HALF_DROPPED) {
            context.setDisconnectResult(DisconnectResult.HALF_DROPPED);
        }
    }

    /**
     * Records the departure of a present player as a turn with its Leave Game command.
     */
    private void recordPlayerDeparture(int playerId, @NotNull DepartureReason reason, @NotNull List<@NotNull PeerTurn> turns) {
        byte[] payload = ReplayCommandCodecs.encodeValue(ReplayCommandIds.LEAVE_GAME, reason.getCode());

        turns.add(new PeerTurn(NetworkPeerUtils.getPeer(playerId), ReplayCommandCodecs.prefixType(ReplayCommandIds.LEAVE_GAME, payload)));

        this.present[playerId] = false;
        this.game.getGameContext().removeSessionPlayer(playerId);
    }

    /**
     * Drops the players whose turn of the recorded turn step was faulty: they depart at the next turn step, or the local player leaves the session
     * while fewer of the present players are not faulty than are. The game context keeps the result.
     */
    private void dropFaultyPlayers(@NotNull List<@NotNull Integer> faulty) {
        DisconnectResult result = DisconnectResult.decide(this.countPresentPlayers(), faulty.size());

        if (result != null) {
            this.game.getGameContext().setDisconnectResult(result);
        }

        if (result != DisconnectResult.DISCONNECTED) {
            for (int playerId : faulty) {
                this.dropped[playerId] = true;
            }
        }

        if (result == DisconnectResult.DISCONNECTED || faulty.contains(this.peerIds.getLocalPlayerId())) {
            this.holdAction(this.liveGame::dropFromSession);
        }
    }

    private int countPresentPlayers() {
        int count = 0;

        for (boolean player : this.present) {
            count += player ? 1 : 0;
        }

        return count;
    }

    /**
     * Notes the history's length after the command point of a tick; a recorded tick that runs again keeps its recording.
     */
    private void setHistoryEnd(int tick, int historyEnd) {
        int index = tick - this.firstEndTick;

        if (index < 0) {
            return;
        }

        if (index >= this.historyEnds.length) {
            this.historyEnds = Arrays.copyOf(this.historyEnds, Math.max(index + 1, this.historyEnds.length * 2));
        }

        this.historyEnds[index] = historyEnd;

        this.endCount = Math.max(this.endCount, index + 1);
    }

    /**
     * Hands the live game's commands recorded up to a confirmed tick and the frames completed after it to its replay, or notes that the frames
     * wait for the end of the tick's run, runs the actions held up to the tick, and forgets the history and frame ends up to the tick.
     *
     * @throws IllegalStateException if the tick has no history end
     */
    private void recordHistory(int tick) {
        int index = tick - this.firstEndTick;

        if (index < 0 || index >= this.endCount) {
            throw Exceptions.newIllegalStateException("Tick {0} has no history end to record.", tick);
        }

        this.liveGame.recordConfirmedCommands(this.historyEnds[index]);

        if (index < this.frameEndCount) {
            this.liveGame.recordConfirmedFrames(this.frameEnds[index]);
        } else {
            this.framesPending = true;
        }

        while (!this.heldActions.isEmpty() && this.heldActions.getFirst().tick <= tick) {
            this.heldActions.removeFirst().action.run();
        }

        int kept = this.endCount - index - 1;
        int keptFrameEnds = Math.max(this.frameEndCount - index - 1, 0);

        System.arraycopy(this.historyEnds, index + 1, this.historyEnds, 0, kept);
        System.arraycopy(this.frameEnds, index + 1, this.frameEnds, 0, keptFrameEnds);

        this.firstEndTick  = tick + 1;
        this.endCount      = kept;
        this.frameEndCount = keptFrameEnds;
    }
}
