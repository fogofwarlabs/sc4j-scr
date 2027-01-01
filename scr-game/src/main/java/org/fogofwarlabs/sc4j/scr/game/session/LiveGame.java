package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSource;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.core.TerminatedStringUtils;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.*;
import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.PresentationSink;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandExecutor;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayInitialization;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.game.session.setup.SavedGamePlayers;
import org.fogofwarlabs.sc4j.scr.game.state.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.IntSupplier;
import java.util.stream.IntStream;

/**
 * Owns a live game's outgoing turns, executed-command history and recorded replay.
 * <p>
 * Live play, the saved replay and playback use the common replay runtime and one command path. A single-player
 * command queued at the current frame executes and is recorded in the following frame.
 * <p>
 * In the saved states of the simulation the snapshot of the attached session includes the values that the turn steps change
 * ({@link #attachReplaySession}), and this part the recorded commands and the turns on their way ({@link #saveValues()}). After a restore the
 * written replay contains the commands up to the saved state and those of the ticks after it. A session game has no saved states.
 */
public final class LiveGame implements ScrModCommandSubmitter, ScrPauseRequester, StatePart {
    /**
     * The frame count stored in the running header; the saved header receives the real count.
     */
    public static final long RUNNING_FRAMES = 0x7FFFFFFFL;

    /**
     * The network player ID of the local human in the header and in command blocks.
     */
    public static final int HUMAN_PLAYER_ID = 0;

    /**
     * The initial pause count for every player.
     */
    public static final int INITIAL_PAUSES = GameContext.INITIAL_PAUSES;

    /**
     * The fixed text-byte region after the sender byte in a recorded chat command.
     */
    public static final int CHAT_TEXT_BYTES = ReplayFile.CHAT_MESSAGE_SIZE;

    /**
     * The single-player loopback turns kept in transit.
     */
    public static final int LATENCY_TURNS = 1;

    /**
     * The highest latency setting (extra high).
     */
    public static final int MAXIMUM_LATENCY = 2;

    /**
     * Game flags bit {@code 5}: the Dynamic Turn Rate, which adjusts the turns per second and the latency from the turn stalls.
     */
    public static final int DYNAMIC_TURN_RATE_FLAG = 0x20;

    /**
     * The maximum bytes in a single-player outgoing turn.
     */
    public static final int MAXIMUM_TURN_BYTES = 0x1F0;

    /**
     * {@link #submitText} result: the text was discarded; it was no cheat, or cheats are not allowed.
     */
    public static final int TEXT_DISCARDED = 0;

    /**
     * {@link #submitText} result: the text was a cheat and the Cheat command was queued.
     */
    public static final int TEXT_CHEAT = 1;

    /**
     * {@link #submitText} result: the text was a cheat that leaves the flags unchanged ({@code radio free zerg}).
     */
    public static final int TEXT_CHEAT_UNCHANGED = 2;

    /**
     * The departure reason when leaving a running network game, code {@code 3}.
     */
    public static final @NotNull DepartureReason LEAVE_REASON = DepartureReason.of(3);

    /**
     * The departure reason of a dropped participant, code {@code 0x40000006}, whose low byte {@code 6} the Leave Game command of a drop carries.
     */
    public static final @NotNull DepartureReason DROP_REASON = DepartureReason.of(0x40000006);

    /**
     * The log labels of a game over a network turn stream and of a session game.
     */
    static final @NotNull String LAN_LOG_LABEL = "LAN GAME";
    static final @NotNull String SESSION_LOG_LABEL = "SESSION GAME";

    /**
     * The Sync mismatches logged one by one before the log thins out to one in {@link #MISMATCH_LOG_INTERVAL}.
     */
    private static final int MISMATCH_LOG_FIRST = 16;
    private static final int MISMATCH_LOG_INTERVAL = 24;

    /**
     * The Sync mismatches whose local record is described with its hash inputs ({@link SyncRing#describe}).
     */
    private static final int MISMATCH_DETAIL_FIRST = 2;

    /**
     * The Latency command's silent bit (the Network Health start's {@code 55 80}).
     */
    private static final int SILENT_LATENCY = 0x80;

    /**
     * The Dynamic Turn Rate command's bytes after the type byte: the sub-command, the turns per second and the latency.
     */
    private static final int DYNAMIC_TURN_RATE_PAYLOAD = 3;

    /**
     * The minimum provider turns in transit.
     */
    private static final int NETWORK_MINIMUM_LATENCY_TURNS = 2;

    /**
     * The maximum provider turns in transit.
     */
    private static final int NETWORK_MAXIMUM_LATENCY_TURNS = 8;

    /**
     * The game and provider turns per second of a session game, the LAN start value.
     */
    private static final int SESSION_TURNS_PER_SECOND = 24;
    /**
     * The {@link TurnRate} of a session game: the LAN start values, with the minimum provider turns in transit.
     */
    private static final @NotNull TurnRate SESSION_TURN_RATE = new TurnRate(SESSION_TURNS_PER_SECOND, SESSION_TURNS_PER_SECOND,
                                                                            NETWORK_MINIMUM_LATENCY_TURNS);

    /**
     * The most players the waiting-for-players dialog lists.
     */
    private static final int WAITING_LIST_LIMIT = 8;
    /**
     * The milliseconds of one second of the waiting-for-players countdown.
     */
    private static final int MILLISECONDS_PER_SECOND = 1000;

    /**
     * The number of this machine's state hashes of a session game kept for the desync dump, each with the hash of every part of its state.
     */
    private static final int SESSION_HASH_HISTORY_CAPACITY = 32;

    private static final int HEADER_ENGINE_STARCRAFT = 0;
    private static final int HEADER_ENGINE_BROOD_WAR = 1;
    /**
     * The game information byte at header {@code 0x3b}: {@code 1} for a game created here, {@code 0} for a joined game.
     */
    private static final int HEADER_CREATED_GAME_STATE = 1;
    private static final int HEADER_JOINED_GAME_STATE = 0;
    private static final int HEADER_SAVED_FLAG = 1;
    private static final int HEADER_COMPUTER_COUNT = 0;

    /**
     * The command type bytes of a turn.
     */
    private static final int COMMAND_TYPE_COUNT = 1 << Byte.SIZE;

    private static final @NotNull Logger LOGGER = Logger.of(LiveGame.class);

    /**
     * Receives the Save Game and Load Game commands that a turn executes ({@link #setSavedGameHandler}).
     */
    public interface SavedGameHandler {
        /**
         * Captures the running game as a saved game on every machine executing the Save Game command, at the command's execution; the
         * returned write stores it. The live game runs the write once the tick that executed the command is confirmed.
         *
         * @param time the command's time DWORD, {@code time(0)} of the issuing machine
         * @param name the command's name bytes without terminator, as received: the file name without extension
         * @return the write of the captured saved game
         */
        @NotNull Runnable saveGame(int time, byte @NotNull [] name);

        /**
         * Ends the running single-player game and starts the saved game.
         *
         * @param time the command's time DWORD
         * @param name the command's name bytes without terminator, as received: the file name without extension
         */
        void loadGame(int time, byte @NotNull [] name);
    }

    /**
     * Provides the view of this game that its Dynamic Turn Rate rules adjust.
     */
    private final class TurnRateSession implements DynamicTurnRate.Session {
        /**
         * @return the game's turns per second
         */
        @Override
        public int getTurnRate() {
            return LiveGame.this.resolveTurnRate();
        }

        /**
         * @return the game's latency setting, {@code 0} Low through {@code 2} Extra High
         */
        @Override
        public int getLatency() {
            return LiveGame.this.latency;
        }

        /**
         * @return {@code true} if the local player is the present player with the lowest network player ID below {@code 8}, {@code false} otherwise
         */
        @Override
        public boolean isLowestPresentPlayer() {
            return LiveGame.this.lowestPresentPlayer;
        }

        /**
         * Queues a command into the local outgoing turn.
         *
         * @param command the command bytes, type byte first
         */
        @Override
        public void queueCommand(byte @NotNull [] command) {
            LiveGame.this.outgoingTurn.queue(command);
        }
    }

    /**
     * Sends the extra turns of a network game through its turn exchange.
     */
    private static final class ExchangeTurnSender implements OutgoingTurnBuffer.TurnSender {
        private final @NotNull TurnExchange exchange;

        /**
         * Creates a {@link ExchangeTurnSender} instance.
         *
         * @param exchange the turn exchange over the network turn stream
         */
        private ExchangeTurnSender(@NotNull TurnExchange exchange) {
            this.exchange = exchange;
        }

        /**
         * @return the local turns sent and not yet received back
         */
        @Override
        public int getTurnsInTransit() {
            return this.exchange.getTurnsInTransit();
        }

        /**
         * Sends the local player's next turn.
         *
         * @param turn the turn bytes
         */
        @Override
        public void sendTurn(byte @NotNull [] turn) {
            this.exchange.sendTurn(turn);
        }
    }

    /**
     * Includes the values that the turn steps of a single-player game or of a network turn stream change outside the game in the snapshot of the
     * attached session.
     */
    private final class TurnSession implements SnapshotContributor {
        /**
         * Tests whether this part can write its state into a snapshot.
         *
         * @return {@code true} if the pause rule can ({@link PauseRule#canSnapshot()}), {@code false} otherwise
         */
        @Override
        public boolean canSnapshot() {
            return LiveGame.this.pauseRule.canSnapshot();
        }

        /**
         * Writes this part of the simulation state.
         * <p>
         * Writes the values of the turn steps ({@link LiveGame#writeTurnValues}), the outcome, the start of the network turns, the
         * single-player turns in transit and the Sync records.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            LiveGame live = LiveGame.this;
            SyncRing ring = live.syncRing;

            live.writeTurnValues(writer);

            writer.writeInt(live.localOutcome);

            writer.writeBoolean(live.networkStarted);
            writer.writeInt(live.startupTurnCommandCount);

            live.loopbackTurns.writeSnapshot(writer);

            if (writer.writePresence(ring)) {
                ring.writeSnapshot(writer);
            }
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            LiveGame live = LiveGame.this;
            SyncRing ring = live.syncRing;

            live.readTurnValues(reader);

            live.localOutcome = reader.readInt();

            live.networkStarted          = reader.readBoolean();
            live.startupTurnCommandCount = reader.readInt();

            live.loopbackTurns.readSnapshot(reader);

            if (reader.readPresence(ring, "Sync records")) {
                ring.readSnapshot(reader);
            }
        }
    }

    /**
     * Sends the turns of a session game: hands a turn sent early to the session's outgoing sink at once, so no turn stays in transit.
     */
    private final class SessionTurnSender implements OutgoingTurnBuffer.TurnSender {
        /**
         * @return the local turns sent and not yet received back
         */
        @Override
        public int getTurnsInTransit() {
            return 0;
        }

        /**
         * Sends the local player's next turn, unless a tick runs again: a tick that runs again queues into a scratch turn, which is not sent.
         *
         * @param turn the turn bytes
         */
        @Override
        public void sendTurn(byte @NotNull [] turn) {
            if (!LiveGame.this.isRerunning()) {
                LiveGame.this.submitSessionTurn(turn);
            }
        }
    }

    /**
     * Carries one command of a session game's outgoing turn to the session's outgoing sink: its type byte as the id and its payload bytes as
     * they are. The session decodes the sent commands with the command types of the game, so a carried command never executes.
     */
    private static final class TurnCommandType implements CommandType<byte @NotNull []> {
        private final int id;

        /**
         * Creates a {@link TurnCommandType} instance.
         *
         * @param id the command type byte
         */
        private TurnCommandType(int id) {
            this.id = id;
        }

        /**
         * @return the id of the type in the mod's command stream, {@code 0} or more
         */
        @Override
        public int getId() {
            return this.id;
        }

        /**
         * Reads a command from its encoded payload.
         *
         * @param input the payload of one command, positioned at its first byte
         * @return the command
         * @throws IOException if the payload is not a well-formed command of this type
         */
        @Override
        public byte @NotNull [] read(@NotNull CommandInput input) throws IOException {
            return input.readBytes(input.getRemaining());
        }

        /**
         * Writes the encoded payload of a command.
         *
         * @param command the command
         * @param output  the output the payload is appended to
         */
        @Override
        public void write(byte @NotNull [] command, @NotNull CommandOutput output) {
            output.writeBytes(command);
        }

        /**
         * Applies a command of a player to the game.
         *
         * @param game    the game
         * @param player  the issuing player
         * @param command the command
         * @throws UnsupportedOperationException always: the game's own command types execute the sent commands
         */
        @Override
        public void execute(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, org.fogofwarlabs.sc4j.engine.player.@NotNull Player player,
                            byte @NotNull [] command) {
            throw Exceptions.newUnsupportedOperationException("The outgoing turn command 0x{0} executes through the game's command types.",
                                                              HexFormat.of().withUpperCase().toHexDigits((byte) this.id));
        }
    }

    /**
     * Reads the latency setting a Latency command sets: its byte without the silent bit, at most {@link #MAXIMUM_LATENCY}.
     *
     * @param value the command's unsigned latency byte
     * @return the latency setting: {@code 0} Low, {@code 1} High or {@code 2} Extra High
     */
    public static int readLatency(int value) {
        return Math.min(value & ~SILENT_LATENCY, MAXIMUM_LATENCY);
    }

    /**
     * Tests whether a player's turn is faulty: a turn holds exactly one turn marker, a Sync or a Keep Alive command, among the commands that
     * execute ({@link ReplayCommandUtils#walk}).
     *
     * @param turn the player's turn
     * @return {@code true} if the turn holds no marker or more than one, {@code false} otherwise
     */
    static boolean isFaultyTurn(byte @NotNull [] turn) {
        int[] markers = new int[1];

        ReplayCommandUtils.walk(turn, 0, turn.length, (data, offset, length) -> {
            int typeId = Byte.toUnsignedInt(data[offset]);

            if (typeId == OutgoingTurnBuffer.SYNC_COMMAND || typeId == OutgoingTurnBuffer.KEEP_ALIVE_COMMAND) {
                markers[0]++;
            }
        });

        return markers[0] != 1;
    }

    private static byte @NotNull [] encodeSavedGameCommand(int typeId, int time, byte @NotNull [] name) {
        byte[] text = TerminatedStringUtils.cutText(name, ReplayFile.SAVED_GAME_NAME_SIZE);
        // The name ends with its terminator, the last byte of the command.
        byte[] command = new byte[1 + Integer.BYTES + text.length + 1];

        command[0] = (byte) typeId;
        LittleEndianUtils.writeInt32(command, 1, time);

        System.arraycopy(text, 0, command, 1 + Integer.BYTES, text.length);

        return command;
    }

    /**
     * Creates the pause rule of a game's session: the first rule the simulation extensions create for the game's setup
     * ({@link ScrSimulationExtension#createPauseRule}), otherwise the native rule over the game context's pause counts.
     *
     * @param game the game's state
     * @return the created rule
     */
    private static @NotNull PauseRule createPauseRule(@NotNull Game game) {
        PauseRule created = ScrSimulationExtensionUtils.createPauseRule(game.getSetup());

        return created != null ? created : new NativePauseRule(game.getGameContext().getContextPauses());
    }

    private static <T> void replaceAll(@NotNull List<T> target, @NotNull List<T> values) {
        target.clear();
        target.addAll(values);
    }


    private final @NotNull MeleeGameSetup setup;
    private final int seed;
    private final int @NotNull [] colors;
    private final MeleeGameSetup.@NotNull PlayerRecord @NotNull [] records;
    /**
     * The player bytes of a network game's start command ({@link SavedGamePlayers#getStartSlots()}).
     */
    private final byte @NotNull [] startSlots;
    /**
     * The slot of the record each player holds, rebuilt from the eight player records of the game start.
     */
    private final @NotNull PlayerSlots playerSlots;

    /**
     * The slot each room slot's commands act on.
     */
    private final int @NotNull [] commandSlots;
    private final int localPlayer;
    private final int localSlot;
    private final int localPlayerId;

    private final @NotNull OutgoingTurnBuffer outgoingTurn;
    /**
     * The single-player game's sent turns on their way back to the local player.
     */
    private final @NotNull LoopbackTurns loopbackTurns;

    /**
     * Guards the recorded commands and chat lines: the game thread appends them, and a replay write may copy them from another
     * thread ({@link #writeReplay}).
     */
    private final @NotNull Object replayLock;
    private final @NotNull List<ReplayCommand> history;
    /**
     * The commands a written replay holds: the history itself, or in a session game the history of the confirmed ticks
     * ({@link #recordConfirmedCommands}).
     */
    private @NotNull List<ReplayCommand> recordedCommands;
    /**
     * The completed frames of the last confirmed tick in a session game, which bound the frame count of a written replay; unbounded outside
     * a session game.
     */
    private long confirmedFrames;
    private final @NotNull List<ReplayCommand> chatRecords;
    /**
     * The saves of the game while it ran ({@link #recordSavePoint}), in order.
     */
    private final @NotNull List<ReplaySavePoint> savePoints;
    private final @NotNull ReplayFile replay;

    private int localOutcome;

    private @Nullable Game game;
    /**
     * The game's speed configuration, whose turn-wait budget decides whether a frame exchanges a turn.
     */
    private @Nullable GameSpeed timing;
    /**
     * The session that runs this game's recorded commands ({@link #attachReplaySession}), or {@code null} before it is attached.
     */
    private @Nullable ReplaySession replaySession;

    /**
     * The rule of the Pause and Resume commands: a native rule until the session start takes the game's rule ({@link #startSession}).
     */
    private @NotNull PauseRule pauseRule;
    private final @NotNull LivePauseState pauseState;
    /**
     * Whether a Pause command's pause is in effect, which the rule may end at a turn step ({@link PauseRule#shouldResume}).
     */
    private boolean commandPaused;

    private @Nullable SavedGameHandler savedGameHandler;

    /**
     * The listeners of the desyncs and the departures of a network game, first the one that logs its desyncs.
     */
    private final @NotNull NetworkEvents networkEvents;
    /**
     * The status of the network session of a network game, or {@code null} outside one.
     */
    private @Nullable SessionStatus networkStatus;
    /**
     * The network player IDs of the participants of a network game, or {@code null} outside one.
     */
    private @Nullable NativePeerIds peerIds;
    /**
     * The local participant's leave of a network game ({@link #leaveNetwork()}), or {@code null} while it takes part.
     */
    private @Nullable PeerDeparture localLeave;
    /**
     * The local participant's departure that ended a network game, its leave or its drop, or {@code null} while it takes part.
     */
    private @Nullable PeerDeparture localDeparture;

    /**
     * The values of the waiting dialog in the game's local interface, or {@code null} before the session start.
     */
    private @Nullable WaitDialogValues waitDialogValues;
    /**
     * Whether the last {@link #publishWaitCountdown()} published a countdown.
     */
    private boolean waitCountdownPublished;

    /**
     * The turn exchange of a network game over its turn stream ({@link #attachNetwork}), or {@code null} outside one.
     */
    private @Nullable TurnExchange turnExchange;
    /**
     * The status of a network game over a turn stream ({@link #attachNetwork}), or {@code null} outside one.
     */
    private @Nullable TurnSessionStatus turnStatus;

    /**
     * The sink of the local commands a session game's turn steps send, or {@code null} outside a session game.
     */
    private @Nullable CommandSink sessionOutgoing;
    /**
     * The loop that runs a session game's ticks ({@link #attachSessionLoop}), or {@code null} outside a session game.
     */
    private @Nullable ScrSessionLoop sessionLoop;
    /**
     * Whether the local player leaves the session at the next exchange ({@link #dropFromSession()}).
     */
    private boolean droppedFromSession;
    /**
     * This machine's state hashes of a session game's network session for the desync dump ({@link #getSessionHashes()}).
     */
    private final @NotNull StateHashHistory sessionHashes;
    /**
     * The carriers of a session game's outgoing commands by type byte, each created at its first use.
     */
    private final @Nullable TurnCommandType @NotNull [] turnCommandTypes;

    private int turnsInTransit;
    private int baseTurnsInTransit;
    private int latency;

    /**
     * The network game's turns per second, which the Turn Rate and Dynamic Turn Rate commands change.
     */
    private int turnRate;
    /**
     * The game flags of the network game ({@link #DYNAMIC_TURN_RATE_FLAG}).
     */
    private int gameFlags;
    /**
     * The Dynamic Turn Rate rules of the network game, from its session start; {@code null} before and outside a network game.
     */
    private @Nullable DynamicTurnRate dynamicTurnRate;
    /**
     * Whether the local player was the present player with the lowest network player ID below {@code 8} at the last completed turn step.
     */
    private boolean lowestPresentPlayer;

    private boolean networkStarted;
    /**
     * The number of commands the startup turn recorded, the first commands of the history.
     */
    private int startupTurnCommandCount;

    private @Nullable SyncRing syncRing;
    private @Nullable Game syncGame;
    private @Nullable IntSupplier cameraRow;
    /**
     * Checks the received Sync commands against the local records and reports each mismatch to {@link #networkEvents}.
     */
    private final @NotNull DesyncMonitor syncMonitor;

    /**
     * Writes the desync dump at the first Sync mismatch or session desync.
     */
    private final @NotNull DesyncReport desyncReport;

    private boolean localCheatsAllowed;

    /**
     * Creates a {@link LiveGame} instance, resolving the game setup with the seed.
     *
     * @param setup the game setup
     * @param seed  the game seed
     * @throws IOException if the header cannot be decoded
     */
    public LiveGame(@NotNull MeleeGameSetup setup, int seed) throws IOException {
        this(setup, seed, HUMAN_PLAYER_ID);
    }

    /**
     * Creates a {@link LiveGame} instance for a network player of the resolved game setup.
     *
     * @param setup         the game setup
     * @param seed          the game seed
     * @param localPlayerId the local player's network player ID in the resolved records, or an observer's network player ID in the observer records ({@link MeleeGameSetup#getObserverSlot})
     * @throws IOException if the header cannot be decoded
     */
    public LiveGame(@NotNull MeleeGameSetup setup, int seed, int localPlayerId) throws IOException {
        this(setup, seed, localPlayerId, null);
    }

    /**
     * Creates a {@link LiveGame} instance, optionally restoring human network player IDs and names from saved slots.
     *
     * @param setup         the game setup
     * @param seed          the game seed
     * @param localPlayerId the local player's network player ID in the resolved records, or an observer's ID ({@link MeleeGameSetup#getObserverSlot})
     * @param players       the new game's players of the saved slots, or {@code null} to keep the resolved IDs
     * @throws IOException           if the header cannot be decoded
     * @throws IllegalStateException if neither a resolved record nor an observer record holds {@code localPlayerId}
     */
    public LiveGame(@NotNull MeleeGameSetup setup, int seed, int localPlayerId, @Nullable SavedGamePlayers players) throws IOException {
        this.setup   = setup;
        this.seed    = seed;
        this.colors  = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.records = setup.resolve(seed, this.colors);

        this.startSlots = players == null ? SavedGamePlayers.createEmptyStartSlots() : players.getStartSlots();

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            if (players == null || this.records[slot].getType() != MeleeGameSetup.TYPE_HUMAN) {
                continue;
            }

            MeleeGameSetup.PlayerRecord resolved = this.records[slot];

            this.records[slot] = players.getPlayerId(slot) == SavedGamePlayers.ABSENT
                                 ? new MeleeGameSetup.PlayerRecord(-1, 0, 0, 0, "")
                                 : new MeleeGameSetup.PlayerRecord(players.getPlayerId(slot), resolved.getType(), resolved.getRace(),
                                                                   resolved.getTeam(), players.getName(slot));
        }

        this.playerSlots = new PlayerSlots();

        this.playerSlots.update(this.records, PlayerTable.PLAYABLE_PLAYER_SLOTS);

        int local = this.findSlot(localPlayerId);
        int observer = local < 0 ? setup.getObserverSlot(localPlayerId) : PlayerSlots.NO_SLOT;

        if (local < 0 && observer < 0) {
            throw Exceptions.newIllegalStateException("The resolved lobby lost the human player.");
        }

        this.commandSlots  = setup.getResolvedCommandSlots();
        this.localPlayer   = local < 0 ? observer : this.commandSlots[local];
        this.localSlot     = local < 0 ? observer : local;
        this.localPlayerId = localPlayerId;

        this.outgoingTurn  = new OutgoingTurnBuffer(MAXIMUM_TURN_BYTES);
        this.loopbackTurns = new LoopbackTurns(this.outgoingTurn);

        this.outgoingTurn.setTurnSender(this.loopbackTurns, LATENCY_TURNS);

        if (this.isLocalObserver()) {
            this.outgoingTurn.useObserverTurns();
        }

        this.replayLock       = new Object();
        this.history          = new ArrayList<>();
        this.recordedCommands = this.history;
        this.confirmedFrames  = Long.MAX_VALUE;
        this.chatRecords      = new ArrayList<>();
        this.savePoints       = new ArrayList<>();
        this.replay           = ReplayFile.create(this.buildHeader(RUNNING_FRAMES, true), this.history, setup.getMapData(),
                                                  this.getLimits(), ReplayWriter.encodeVersionBlock(GameRulesVersion.CURRENT_BUILD, 0),
                                                  ReplayWriter.CURRENT_FIX_FLAGS);

        SavedGameStart savedGameStart = setup.getSavedGameStart();

        if (savedGameStart != null) {
            this.replay.markSavedGameStart(savedGameStart);
        }

        // The name table keeps the records' name bytes (computer nation names, non-ASCII players).
        this.replay.setPlayerNames(this.readNameBytes());
        this.replay.setSpeedOverrideIndex(setup.getSpeedOverrideIndex());
        this.replay.setCustomColors(PlayerColorRows.encodeCustomColors(setup.getResolvedCustomColors()));

        int[] teamSlotRaces = this.getTeamSlotRaces();

        if (teamSlotRaces != null) {
            this.replay.setTeamSlotRaces(teamSlotRaces);
        }

        MpqArchive mapArchive = setup.getMapArchive();

        if (mapArchive != null) {
            this.replay.setMapArchive(mapArchive);
        }

        this.localOutcome = 0;

        this.game          = null;
        this.timing        = null;
        this.replaySession = null;

        this.pauseRule     = new NativePauseRule(new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]);
        this.pauseState    = new LivePauseState();
        this.commandPaused = false;

        this.savedGameHandler = null;

        this.networkEvents  = new NetworkEvents();
        this.networkStatus  = null;
        this.peerIds        = null;
        this.localLeave     = null;
        this.localDeparture = null;

        this.waitDialogValues       = null;
        this.waitCountdownPublished = false;

        this.turnExchange = null;
        this.turnStatus   = null;

        this.sessionOutgoing    = null;
        this.sessionLoop        = null;
        this.droppedFromSession = false;
        this.sessionHashes      = new StateHashHistory(SESSION_HASH_HISTORY_CAPACITY);
        this.turnCommandTypes   = new TurnCommandType[COMMAND_TYPE_COUNT];

        this.turnsInTransit     = 0;
        this.baseTurnsInTransit = 0;
        this.latency            = 0;

        this.turnRate            = 0;
        this.gameFlags           = 0;
        this.dynamicTurnRate     = null;
        this.lowestPresentPlayer = false;

        this.networkStarted          = false;
        this.startupTurnCommandCount = 0;

        this.syncRing    = null;
        this.syncGame    = null;
        this.cameraRow   = null;
        this.syncMonitor = new DesyncMonitor(this::checkSyncTurn, this.networkEvents);

        this.desyncReport = new DesyncReport(this.records, this.commandSlots, this.localPlayerId, this.localPlayer, this.getLocalName());

        this.localCheatsAllowed = false;

        this.updatePauseState();
    }

    /**
     * @return a team game's room slot races for its bases, or {@code null} outside team games
     */
    public int @Nullable [] getTeamSlotRaces() {
        return this.setup.getTemplate().hasTeams() ? this.setup.getResolvedSlotRaces() : null;
    }

    /**
     * @return the in-memory replay whose command list receives the executed commands
     */
    public @NotNull ReplayFile getReplay() {
        return this.replay;
    }

    /**
     * @return the game seed
     */
    public int getSeed() {
        return this.seed;
    }

    /**
     * @return the local player's network player ID in the resolved records
     */
    public int getLocalPlayerId() {
        return this.localPlayerId;
    }

    /**
     * @return the command slot of the local human, or the observer slot of an observer
     */
    public int getLocalPlayer() {
        return this.localPlayer;
    }

    /**
     * @return the local human's record and selection slot, or the observer slot of an observer; a human's command slot may instead be its team leader's
     */
    public int getLocalSlot() {
        return this.localSlot;
    }

    /**
     * @return {@code true} if the local player is an observer, whose local slot is an observer slot ({@link PlayerTable#isObserverSlot}), {@code false} otherwise
     */
    public boolean isLocalObserver() {
        return PlayerTable.isObserverSlot(this.localSlot);
    }

    /**
     * @return the game setup
     */
    public @NotNull MeleeGameSetup getSetup() {
        return this.setup;
    }

    /**
     * Returns the recorded commands in execution order: in a session game those of the ticks its session confirmed
     * ({@link #recordConfirmedCommands}), otherwise every executed one. The list only grows.
     *
     * @return the recorded commands of the confirmed ticks
     */
    public @NotNull List<ReplayCommand> getHistory() {
        return this.recordedCommands;
    }

    /**
     * @return the number of executed recorded commands, those of a session game's ticks that its session did not confirm yet included
     */
    int getExecutedCommandCount() {
        return this.history.size();
    }

    /**
     * @return the outcome screen shown to the local player: {@code 0} running, {@code 2} defeat, {@code 3} victory or draw
     */
    public int getLocalOutcome() {
        return this.localOutcome;
    }

    /**
     * @param slot the player slot {@code 0}..{@code 7}
     * @return the network player ID of the human in the slot, or {@code -1}
     */
    public int getPlayerId(int slot) {
        MeleeGameSetup.PlayerRecord record = this.records[slot];

        return record.getType() == MeleeGameSetup.TYPE_HUMAN ? record.getPlayerId() : -1;
    }

    /**
     * @return the outgoing turn buffer also served by EUD emulation
     */
    public @NotNull OutgoingTurnBuffer getOutgoingTurn() {
        return this.outgoingTurn;
    }

    /**
     * @return {@code true} if the local cheat toggle permits typed cheats in this network game, {@code false} otherwise
     */
    public boolean isLocalCheatsAllowed() {
        return this.localCheatsAllowed;
    }

    /**
     * Sets the client's {@code /cheat} toggle; it only takes effect in a network game without another human.
     *
     * @param allowed whether typed cheat codes are cheats in this network game
     */
    public void setLocalCheatsAllowed(boolean allowed) {
        this.localCheatsAllowed = allowed;
    }

    /**
     * @return {@code true} if a human other than the local player takes part: the start header counts more human players than the local one ({@link ReplayInitialization#countHumanPlayers}), {@code false} otherwise
     */
    public boolean hasOtherHuman() {
        int localHumans = this.isLocalObserver() ? 0 : 1;

        return ReplayInitialization.countHumanPlayers(this.replay.getHeader()) > localHumans;
    }

    /**
     * @return the network game's turns per second: the room's, then as the Turn Rate and Dynamic Turn Rate commands set it; {@code 0} outside a network game
     */
    public int getTurnRate() {
        return this.isNetworkGame() ? this.resolveTurnRate() : 0;
    }

    /**
     * @return the game flags of the network game
     */
    public int getGameFlags() {
        return this.gameFlags;
    }

    /**
     * Sets the game flags of the network game (the host's, which its advertisement carries) before its session starts; with
     * {@link #DYNAMIC_TURN_RATE_FLAG} the session adjusts the turns per second and the latency.
     *
     * @param gameFlags the flags
     */
    public void setGameFlags(int gameFlags) {
        this.gameFlags = gameFlags;
    }

    /**
     * @return {@code true} if the Dynamic Turn Rate's scan runs, {@code false} otherwise
     */
    public boolean isTurnRateScanning() {
        DynamicTurnRate rules = this.dynamicTurnRate;

        return rules != null && rules.isScanning();
    }

    /**
     * @return the latency setting, {@code 0} Low through {@code 2} Extra High: the local turns kept in transit beyond the provider's base count
     */
    public int getLatency() {
        return this.latency;
    }

    /**
     * @return {@code true} if a Pause command or single-player trigger paused the game, {@code false} otherwise
     */
    public boolean isPaused() {
        Game game = this.game;
        ScrTriggerContext triggers = game == null ? null : game.getTriggerContext();

        return triggers != null && triggers.getPhaseGate() != 0;
    }

    /**
     * Tests whether a player's Pause command would pause the game, as the game's pause rule decides ({@link PauseRule#mayPause}) on the rule's
     * view updated from the game first; with the native rule always in single player, or a human network player with pauses left. The test
     * changes nothing but the view.
     *
     * @param slot the player slot
     * @return {@code true} if the player may pause, {@code false} otherwise
     */
    public boolean canPause(int slot) {
        this.updatePauseState();

        return this.pauseRule.mayPause(this.pauseState, slot);
    }

    /**
     * Returns a player's remaining pause count of the game's pause rule ({@link PauseRule#getPausesLeft}) after the rule's view was
     * updated from the game.
     *
     * @param slot the player slot
     * @return the player's remaining pause count, or {@link PauseNotice#UNCOUNTED} for a pause rule without a count
     */
    public int getPausesLeft(int slot) {
        this.updatePauseState();

        return this.pauseRule.getPausesLeft(slot);
    }

    /**
     * Returns the rule of the Pause and Resume commands from the session start: the rule of the simulation extensions
     * ({@link ScrSimulationExtension#createPauseRule}), otherwise the native rule.
     *
     * @return the rule of the Pause and Resume commands
     */
    public @NotNull PauseRule getPauseRule() {
        return this.pauseRule;
    }

    /**
     * Sets the receiver of the executed Save Game and Load Game commands.
     *
     * @param savedGameHandler the receiver, or {@code null} to execute neither
     */
    public void setSavedGameHandler(@Nullable SavedGameHandler savedGameHandler) {
        this.savedGameHandler = savedGameHandler;
    }

    /**
     * Tests whether the local player has the lowest network player ID of the humans; outside a network game it always has.
     *
     * @return {@code true} if the local player is the first player, {@code false} otherwise
     */
    public boolean isLocalPlayerFirst() {
        if (!this.isNetworkGame()) {
            return true;
        }

        for (MeleeGameSetup.PlayerRecord record : this.records) {
            if (record.getType() == MeleeGameSetup.TYPE_HUMAN && record.getPlayerId() < this.localPlayerId) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns the waiting-for-players countdown in seconds: the countdown of the waiting state of the network session
     * ({@link WaitingState#getCountdownMillis()}) in whole seconds, rounded up.
     *
     * @return the countdown in seconds, or {@link WaitCountdown#CLOSED} if no turns are overdue or the local participant left the network session
     */
    public int getWaitCountdown() {
        WaitingState waiting = this.localDeparture != null ? null : this.findWaitingState();

        if (waiting == null) {
            return WaitCountdown.CLOSED;
        }

        long countdownMillis = waiting.getCountdownMillis();

        return countdownMillis < 0L ? WaitCountdown.CLOSED : (int) Math.ceilDiv(countdownMillis, MILLISECONDS_PER_SECOND);
    }

    /**
     * Publishes the waiting-for-players countdown ({@link #getWaitCountdown()}) of a waiting state that counts by itself in the values of the game's
     * local interface, and stamps the end of the wait there. Does nothing for a {@link WaitDialogTransport}, which counts in these values, and
     * before the session start.
     */
    public void publishWaitCountdown() {
        WaitDialogValues values = this.waitDialogValues;
        TurnExchange exchange = this.turnExchange;

        if (values == null || exchange != null && exchange.getTransport() instanceof WaitDialogTransport) {
            return;
        }

        int countdown = this.getWaitCountdown();
        boolean waiting = countdown != WaitCountdown.CLOSED;

        if (waiting) {
            values.setCount(countdown);
        } else if (this.waitCountdownPublished) {
            values.setCloseStamp(values.readClock(0L));
        }

        this.waitCountdownPublished = waiting;
    }

    /**
     * Returns whether the waiting-for-players dialog's Drop Players may drop a player: whether a person may drop an overdue participant of the
     * waiting state of the network session ({@link WaitingState#canRequestDrop}). The native waiting dialog's transport allows it exactly when its
     * countdown reaches {@code 0}; a waiting state with times per participant may allow it while the countdown still runs.
     *
     * @return {@code true} if a person may drop an overdue participant, {@code false} otherwise or if the local participant left the network session
     */
    public boolean canDropWaitingPlayers() {
        WaitingState waiting = this.localDeparture != null ? null : this.findWaitingState();

        if (waiting == null) {
            return false;
        }

        for (LockstepPeer peer : waiting.getOverduePeers()) {
            if (waiting.canRequestDrop(peer)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Lists the names of the players the waiting-for-players dialog shows ({@link #getWaitingPlayers}); the shuffle reseeds and advances the
     * game's C runtime generator while the dialog is shown.
     *
     * @param runtimeRandom the game's C runtime generator
     * @return the names of the awaited players, empty while the dialog is not shown
     */
    public @NotNull List<String> getWaitingPlayerNames(@NotNull RuntimeRandom runtimeRandom) {
        List<WaitingPlayer> players = this.getWaitingPlayers(runtimeRandom);
        List<String> names = new ArrayList<>(players.size());

        for (WaitingPlayer player : players) {
            names.add(player.getName());
        }

        return names;
    }

    /**
     * Lists the players the waiting-for-players dialog shows. The dialog is shown only while the countdown runs
     * ({@link #getWaitCountdown()} is not negative); only then is the list built, and its shuffle reseeds and advances the
     * game's C runtime generator. The list holds the player records ({@link PlayerSlots#isPlayerRecord}) with a network player ID {@code 0..7} whose
     * turns the network session awaits ({@link WaitingState#getAwaitedPeers()}), at most {@value #WAITING_LIST_LIMIT}, in the order
     * the game seed shuffles them ({@link ShuffleUtils#shuffle}), each with its name and the state of the connection to it
     * ({@link WaitingState#getConnectionState}).
     *
     * @param runtimeRandom the game's C runtime generator
     * @return the awaited players, empty while the dialog is not shown
     */
    public @NotNull List<@NotNull WaitingPlayer> getWaitingPlayers(@NotNull RuntimeRandom runtimeRandom) {
        WaitingState waiting = this.findWaitingState();
        NativePeerIds ids = this.peerIds;

        if (waiting == null || ids == null || this.getWaitCountdown() < 0) {
            return List.of();
        }

        List<LockstepPeer> awaited = waiting.getAwaitedPeers();
        List<WaitingPlayer> players = new ArrayList<>();

        for (MeleeGameSetup.PlayerRecord record : this.records) {
            int playerId = record.getPlayerId();
            LockstepPeer peer = playerId >= 0 && playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS ? ids.findPeer(playerId) : null;

            if (players.size() < WAITING_LIST_LIMIT && PlayerSlots.isPlayerRecord(record) && peer != null && awaited.contains(peer)) {
                players.add(new WaitingPlayer(record.getName(), waiting.getConnectionState(peer)));
            }
        }

        return ShuffleUtils.shuffle(players, this.seed, runtimeRandom);
    }

    /**
     * @return the waiting state of the network session, or {@code null} outside a network game or while the session has none
     */
    private @Nullable WaitingState findWaitingState() {
        SessionStatus status = this.networkStatus;

        return status == null ? null : status.findWaitingState();
    }

    /**
     * @return {@code true} if the game runs over a network turn stream or a network session, {@code false} otherwise
     */
    public boolean isNetworkGame() {
        return this.networkStatus != null;
    }

    /**
     * Finds the status of the network session: over a turn stream ({@link #attachNetwork}) that of the live game, which has a roster from
     * {@link #startSession} on, otherwise the attached one ({@link #attachSession}).
     *
     * @return the status, or {@code null} outside a network game
     */
    public @Nullable SessionStatus findNetworkStatus() {
        return this.networkStatus;
    }

    /**
     * @return the listeners that are called for every desync and once for the departure of each participant of a network game, this machine's included
     */
    public @NotNull NetworkEvents getNetworkEvents() {
        return this.networkEvents;
    }

    /**
     * @return the network turn stream ({@link #attachNetwork}) as a profile source, or {@code null} without one that describes itself
     */
    public @Nullable ProfileSource findTransportProfileSource() {
        TurnExchange exchange = this.turnExchange;

        return exchange != null && exchange.getTransport() instanceof ProfileSource source ? source : null;
    }

    /**
     * @return the local participant's departure from the network session, which ended the game ({@link GameEnd#LEFT_NETWORK}), or {@code null} while it takes part or outside a network game
     */
    public @Nullable PeerDeparture getLocalDeparture() {
        return this.localDeparture;
    }

    /**
     * Sets the game and drawing-row supplier used to create the frame Sync records of a network game, whose records
     * alternate the unit and resource kinds and take drawing values.
     *
     * @param game      the game state this game runs in
     * @param cameraRow the camera's top tile row for the first drawn record row
     */
    public void setSyncSource(@NotNull Game game, @NotNull IntSupplier cameraRow) {
        this.syncGame  = game;
        this.cameraRow = cameraRow;
        this.syncRing  = new SyncRing(game.getInterfaceLink().getLocalPlayerIds(), this.isNetworkGame());
    }

    /**
     * @return the writer of the game's desync dump, which writes nothing until it has a target ({@link DesyncReport#setTarget})
     */
    public @NotNull DesyncReport getDesyncReport() {
        return this.desyncReport;
    }

    /**
     * @return the history of this machine's state hashes of a session game's network session, which the desync dump writes
     */
    public @NotNull StateHashHistory getSessionHashes() {
        return this.sessionHashes;
    }

    /**
     * Returns the number of commands a network game's startup turn recorded: the first commands of the history, which run as the startup turn
     * step ({@link ReplaySession#setStartupTurnCommandCount}).
     *
     * @return the startup turn command count, {@code 0} before the startup turn and without one
     */
    public int getStartupTurnCommandCount() {
        return this.startupTurnCommandCount;
    }

    /**
     * @return the classic or extended resource-limit preset selected by the game setup
     */
    private int @NotNull [] getLimits() {
        return this.setup.isClassicLimits() ? ReplayWriter.CLASSIC_LIMITS : ReplayWriter.CURRENT_LIMITS;
    }


    /**
     * Finds the slot of the record a network player ID's player holds ({@link PlayerSlots#getSlot}).
     *
     * @param playerId the network player ID
     * @return the slot {@code 0}..{@code 7} the player holds, or {@link PlayerSlots#NO_SLOT} (an observer or no player)
     */
    public int findSlot(int playerId) {
        return this.playerSlots.getSlot(playerId);
    }

    /**
     * Finds the slot a network player's chat lines take: the slot the player holds ({@link #findSlot}), or the observer slot of an observer
     * ({@link MeleeGameSetup#getObserverSlot}).
     *
     * @param playerId the network player ID
     * @return the slot {@code 0}..{@code 7}, the observer slot from {@link PlayerTable#FIRST_OBSERVER_SLOT}, or {@link PlayerSlots#NO_SLOT} for no
     *         player
     */
    public int findChatSlot(int playerId) {
        int slot = this.findSlot(playerId);

        return slot < 0 ? this.setup.getObserverSlot(playerId) : slot;
    }

    /**
     * Finds the slot a network player's commands act on: its own slot or its team leader's slot.
     *
     * @param playerId the network player ID
     * @return the command slot, or {@code -1} for an observer or no player
     */
    private int findCommandSlot(int playerId) {
        if (!this.isNetworkGame()) {
            return this.localPlayer;
        }

        int slot = this.findSlot(playerId);

        return slot < 0 ? -1 : this.commandSlots[slot];
    }

    /**
     * Records a chat line for the saved replay, keeping it apart from the executed command history.
     *
     * @param senderSlot   the sender's slot
     * @param text         the text bytes up to the terminator
     * @param currentFrame the frame the replay records
     */
    public void recordChat(int senderSlot, byte @NotNull [] text, long currentFrame) {
        byte[] payload = new byte[1 + CHAT_TEXT_BYTES];

        payload[0] = (byte) senderSlot;
        TerminatedStringUtils.putText(text, 0, text.length, payload, 1, CHAT_TEXT_BYTES);

        synchronized (this.replayLock) {
            this.chatRecords.add(new ReplayCommand(currentFrame, this.localPlayerId, ReplayCommandIds.CHAT, payload));
        }
    }

    /**
     * Queues a local command into the outgoing turn ({@link OutgoingTurnBuffer#queue}); a command that does not fit sends the turn early. A
     * command the replay excludes (pause, resume, keep-alive, save/load, latency and the other excluded types) is handled outside the command
     * stream and not queued.
     *
     * @param typeId  the command type byte
     * @param payload the command bytes after the type byte
     * @return {@code true} if queued, {@code false} for an excluded command or one that does not fit while too many turns are in transit
     */
    public boolean submit(int typeId, byte @NotNull [] payload) {
        if (!ReplayWriter.isRecorded(typeId, payload.length)) {
            return false;
        }

        byte[] command = new byte[1 + payload.length];

        command[0] = (byte) typeId;
        System.arraycopy(payload, 0, command, 1, payload.length);

        boolean queued = this.outgoingTurn.queue(command);
        ScrSessionLoop loop = this.sessionLoop;

        if (queued && loop != null) {
            loop.onCommandQueued(typeId);
        }

        return queued;
    }

    /**
     * Queues a mod command of the local player into the outgoing turn ({@link ReplayCommandIds#MOD_COMMAND}): when it runs, the game's
     * simulation plugins receive the data ({@link ScrSimulationPlugin#onModCommand}). The turn holds a limited number of bytes, so a command is
     * refused while the commands queued for the turn leave no room for it; it can be submitted again for a later turn.
     *
     * @param data the command data, at most {@link ReplayModCommand#MAXIMUM_DATA_LENGTH} bytes; the submitter keeps a copy
     * @return {@code true} if queued, {@code false} if the outgoing turn has no room for it
     * @throws IllegalArgumentException if the data is longer than {@link ReplayModCommand#MAXIMUM_DATA_LENGTH} bytes
     */
    @Override
    public boolean submitModCommand(byte @NotNull [] data) {
        byte[] payload = ReplayCommandCodecs.encode(ReplayCommandCodecs.MOD_COMMAND, new ReplayModCommand(data.clone()));

        if (!this.outgoingTurn.hasRoom(1 + payload.length)) {
            return false;
        }

        return this.submit(ReplayCommandIds.MOD_COMMAND, payload);
    }

    /**
     * Supplies the game's player slots that resolve the issuers of its commands, outgoing turn buffer, provider turn limits,
     * timing, room state and initial pause counts, this game as the game's mod command submitter unless the local player observes, and this
     * game as the game's pause requester and a network game's observer names to the message lines; a single-player game also starts its Sync
     * records from this game. The game takes its pause rule here: the first one the simulation
     * extensions create ({@link ScrSimulationExtension#createPauseRule}), otherwise the native rule over the game context's pause counts
     * ({@link NativePauseRule}). The status of a network game over a turn stream ({@link #attachNetwork}) takes its participants here, and the
     * waiting dialog of a {@link WaitDialogTransport} counts in the values of the game's local interface from here on. A session game
     * ({@link #attachSession}) runs the multiplayer timing at {@value #SESSION_TURNS_PER_SECOND} turns per second with the minimum provider turns in
     * transit, without the Dynamic Turn Rate rules.
     *
     * @param game   the game's state
     * @param timing the game's speed configuration, whose turn-wait budget schedules the turn exchanges
     */
    public void startSession(@NotNull Game game, @NotNull GameSpeed timing) {
        TurnExchange exchange = this.turnExchange;
        TurnRate turnRate = TurnRate.UNSPECIFIED;

        if (exchange == null && this.isNetworkGame()) {
            turnRate = SESSION_TURN_RATE;
        } else if (exchange != null && exchange.getTransport() instanceof TurnRateTransport rated) {
            turnRate = rated.getTurnRate();
        }

        int latencyTurns = LATENCY_TURNS;

        if (this.isNetworkGame()) {
            int providerTurns = turnRate.getNetworkTurnsInTransit();
            int capped = Integer.compareUnsigned(providerTurns, NETWORK_MAXIMUM_LATENCY_TURNS) < 0 ? providerTurns : NETWORK_MAXIMUM_LATENCY_TURNS;

            latencyTurns = Integer.compareUnsigned(capped, NETWORK_MINIMUM_LATENCY_TURNS) > 0 ? capped : NETWORK_MINIMUM_LATENCY_TURNS;
        }

        game.setPlayerSlots(this.playerSlots);
        game.getInterfaceLink().setOutgoingTurn(this.outgoingTurn);
        game.getInterfaceLink().setSessionTurnLimits(latencyTurns, MAXIMUM_TURN_BYTES);
        game.getInterfaceLink().setModCommandSubmitter(this.isLocalObserver() ? null : this);
        game.getInterfaceLink().setPauseRequester(this);
        game.getGameContext().setContextLobbyColors(this.setup.getResolvedLobbyColors());

        byte[] raceChoices = this.setup.getRaceChoices();

        if (raceChoices != null) {
            game.getGameContext().setRaceChoices(raceChoices);
        }

        if (this.setup.isNetwork()) {
            game.getGameContext().setSessionPlayers(this.findSessionPlayerIds());
            game.getInterfaceLink().getMessageLines().setObserverNames(this.readObserverNameBytes());
        }

        int[] lobbyTypes = this.setup.getLobbyTypes();
        int[] lobbyRaces = this.setup.getResolvedSlotRaces();

        if (lobbyTypes != null && lobbyRaces != null) {
            byte[] types = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];
            byte[] races = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                types[slot] = (byte) lobbyTypes[slot];
                races[slot] = (byte) lobbyRaces[slot];
            }

            game.getGameContext().setLobby(Math.max(this.setup.getRoomSlot(this.localPlayerId), 0), types, races);
        }

        this.game   = game;
        this.timing = timing;

        this.pauseRule = createPauseRule(game);

        // A single-player game makes its Sync records from the game state without drawing values.
        if (!this.isNetworkGame()) {
            this.syncRing = new SyncRing(game.getInterfaceLink().getLocalPlayerIds(), false);
            this.syncGame = game;
        }

        this.updatePauseState();

        if (this.isNetworkGame()) {
            WaitDialogValues values = new InterfaceWaitDialogValues(game.getInterfaceLink());

            this.waitDialogValues = values;

            game.getInterfaceLink().getLocalInterface().startStallStamp(values.readClock(0L));

            if (exchange != null && exchange.getTransport() instanceof WaitDialogTransport dialogTransport) {
                dialogTransport.setWaitDialogValues(values);
            }
        }

        TurnSessionStatus status = this.turnStatus;

        if (status != null) {
            status.start(game.getEngineGame(), this.createTurnRoster(game.getEngineGame()));
        }

        timing.startSession(this.isNetworkGame() ? 1 : 0, turnRate.getTurnsPerSecond(), turnRate.getNetworkTurnsPerSecond());

        if (exchange != null) {
            DynamicTurnRate rules = new DynamicTurnRate(new TurnRateSession(), System::nanoTime, (this.gameFlags & DYNAMIC_TURN_RATE_FLAG) != 0,
                                                        latencyTurns);

            this.dynamicTurnRate = rules;

            rules.start();
        }
    }

    /**
     * Finds the members of the network session at the game start: the human players and the observers.
     *
     * @return their network player IDs
     */
    private int @NotNull [] findSessionPlayerIds() {
        IntStream.Builder ids = IntStream.builder();

        for (MeleeGameSetup.PlayerRecord record : this.records) {
            if (record.getType() == PlayerTypes.HUMAN) {
                ids.add(record.getPlayerId());
            }
        }

        for (int observerId : this.setup.getObserverIds()) {
            ids.add(observerId);
        }

        return ids.build().toArray();
    }

    /**
     * Queues a Latency command that every machine executes in the same turn.
     *
     * @param latency the latency setting: {@code 0} Low, {@code 1} High or {@code 2} Extra High
     * @return {@code true} if queued, {@code false} otherwise (outside a network game)
     */
    public boolean requestLatency(int latency) {
        if (!this.isNetworkGame()) {
            return false;
        }

        this.outgoingTurn.queue(new byte[]{(byte) ReplayCommandIds.LATENCY, (byte) Math.clamp(latency, 0, MAXIMUM_LATENCY)});

        return true;
    }

    /**
     * Executes the received latency setting, updates turns in transit and adds the notice of a non-silent command to the game's latency notices
     * ({@link InterfaceLink#getLatencyNotices()}), which the presentation path presents once per tick, also for a tick that runs again.
     *
     * @param payload  the command bytes after the type byte
     * @param playerId the sender's network player ID
     */
    private void executeLatency(byte @NotNull [] payload, int playerId) {
        if (payload.length == 0) {
            return;
        }

        int value = Byte.toUnsignedInt(payload[0]);

        this.latency        = readLatency(value);
        this.turnsInTransit = this.baseTurnsInTransit + this.latency;

        Game state = this.game;

        if ((value & SILENT_LATENCY) == 0 && state != null) {
            state.getInterfaceLink().getLatencyNotices().add(new LatencyNotice(this.findCommandSlot(playerId), this.latency));
        }
    }

    /**
     * Executes a received Turn Rate command ({@link #changeTurnRate}).
     *
     * @param payload the command bytes after the type byte: the turns per second
     */
    private void executeTurnRate(byte @NotNull [] payload) {
        if (payload.length > 0) {
            this.changeTurnRate(Byte.toUnsignedInt(payload[0]));
        }
    }

    /**
     * Executes a received Dynamic Turn Rate command: a scan start ({@link DynamicTurnRate#onScanStart}), or a scan result, which ends the
     * scan, sets the turns per second ({@link #changeTurnRate}) and sets the latency silently.
     *
     * @param payload  the command bytes after the type byte: the sub-command ({@code 0} scan start), the turns per second and the latency
     * @param playerId the sender's network player ID
     */
    private void executeDynamicTurnRate(byte @NotNull [] payload, int playerId) {
        DynamicTurnRate rules = this.dynamicTurnRate;

        if (payload.length < DYNAMIC_TURN_RATE_PAYLOAD) {
            return;
        }

        if (payload[0] == 0) {
            if (rules != null) {
                rules.onScanStart();
            }

            return;
        }

        if (rules != null) {
            rules.onScanResult();
        }

        this.changeTurnRate(Byte.toUnsignedInt(payload[1]));
        this.executeLatency(new byte[]{(byte) (payload[2] | SILENT_LATENCY)}, playerId);
    }

    /**
     * Sets the network game's turns per second when they differ, noting the change to the Dynamic Turn Rate rules, and refills the timing's
     * timeouts from them.
     *
     * @param turnRate the turns per second
     */
    private void changeTurnRate(int turnRate) {
        DynamicTurnRate rules = this.dynamicTurnRate;
        GameSpeed timing = this.timing;

        if (turnRate != this.resolveTurnRate()) {
            this.turnRate = turnRate;

            if (rules != null) {
                rules.onTurnRateChanged();
            }
        }

        if (timing != null) {
            timing.setTurnRate(turnRate);
        }
    }

    /**
     * Returns the turns per second the game holds: the timing's once it runs a multiplayer session, before that the transport's.
     *
     * @return the turns per second
     */
    private int resolveTurnRate() {
        GameSpeed timing = this.timing;

        return timing == null || timing.getMultiplayerSession() == 0 ? this.turnRate : timing.getTurnRate();
    }

    /**
     * Queues a Pause command while the game is running.
     * <p>
     * The command executes in the turn and is not recorded.
     */
    @Override
    public void requestPause() {
        if (!this.isPaused()) {
            this.outgoingTurn.queue(new byte[]{(byte) ReplayCommandIds.PAUSE});
        }
    }

    /**
     * Queues a Resume command while the game is paused.
     */
    @Override
    public void requestResume() {
        if (this.isPaused()) {
            this.outgoingTurn.queue(new byte[]{(byte) ReplayCommandIds.RESUME});
        }
    }

    /**
     * Queues a Restart Game command; it ends a single-player game for a restart ({@link GameEnd#RESTART}) when it executes in the turn and is
     * not recorded. A network game ignores it.
     */
    public void requestRestartGame() {
        this.outgoingTurn.queue(new byte[]{(byte) ReplayCommandIds.RESTART_GAME});
    }

    /**
     * Queues a Save Game command when the local player is the first player ({@link #isLocalPlayerFirst()}), with the time and the name bytes
     * cut to the command's name buffer. Nothing is queued while the started game cannot be saved ({@link Game#isSaveAllowed()}).
     *
     * @param time the issuing machine's time DWORD
     * @param name the name bytes without terminator: the file name without extension
     */
    public void requestSaveGame(int time, byte @NotNull [] name) {
        Game running = this.game;

        if (this.isLocalPlayerFirst() && (running == null || running.isSaveAllowed())) {
            this.outgoingTurn.queue(encodeSavedGameCommand(ReplayCommandIds.SAVE_GAME, time, name));
        }
    }

    /**
     * Queues a Load Game command with the listed file time and the name bytes cut to the command's name buffer.
     *
     * @param time the time DWORD of the listed file
     * @param name the name bytes without terminator: the file name without extension
     */
    public void requestLoadGame(int time, byte @NotNull [] name) {
        this.outgoingTurn.queue(encodeSavedGameCommand(ReplayCommandIds.LOAD_GAME, time, name));
    }

    /**
     * Executes an unrecorded Save Game command, in a network game only the first human player's, or a Load Game command outside a network
     * game; the handler receives the name bytes as the command holds them. The handler captures a saved game at once, and its write runs at
     * once, or in a session game once the tick is confirmed ({@link ScrSessionLoop#holdAction}): every run of the tick captures again, so
     * the write stores the capture of the tick's confirmed run. A tick that runs again loads no game, as its first run did.
     *
     * @param typeId   the command type byte
     * @param payload  the command bytes after the type byte
     * @param playerId the sender's network player ID
     */
    private void executeSavedGameCommand(int typeId, byte @NotNull [] payload, int playerId) {
        SavedGameHandler handler = this.savedGameHandler;

        if (handler == null || payload.length < Integer.BYTES + 1) {
            return;
        }

        int time = LittleEndianUtils.readInt32(payload, 0);
        byte[] name = Arrays.copyOfRange(payload, Integer.BYTES, payload.length - 1);

        if (typeId == ReplayCommandIds.SAVE_GAME) {
            if (this.isNetworkGame() && playerId != this.findFirstHumanPlayerId()) {
                return;
            }

            Runnable write = handler.saveGame(time, name);
            ScrSessionLoop loop = this.sessionLoop;

            if (loop != null) {
                loop.holdAction(write);
            } else {
                write.run();
            }
        } else if (!this.isNetworkGame() && !this.isRerunning()) {
            handler.loadGame(time, name);
        }
    }

    /**
     * @return the lowest network player ID of the humans, or {@code -1} without a human
     */
    private int findFirstHumanPlayerId() {
        int first = -1;

        for (MeleeGameSetup.PlayerRecord record : this.records) {
            if (record.getType() == MeleeGameSetup.TYPE_HUMAN && (first < 0 || record.getPlayerId() < first)) {
                first = record.getPlayerId();
            }
        }

        return first;
    }

    /**
     * Executes an unrecorded Pause or Resume command as the game's pause rule decides and adds its message notice to the game's pause notices
     * ({@link InterfaceLink#getPauseNotices()}): a Pause command pauses a running game when the rule allows it
     * ({@link PauseRule#mayPause}) and calls the rule ({@link PauseRule#onPaused}); a Resume command resumes a paused game when the rule allows it
     * ({@link PauseRule#mayResume}) and calls the rule ({@link PauseRule#onResumed}).
     *
     * @param typeId the command type byte
     * @param slot   the command slot of the sender
     */
    private void executePause(int typeId, int slot) {
        Game game = this.game;
        ScrTriggerContext triggers = game == null ? null : game.getTriggerContext();

        if (game == null || triggers == null) {
            return;
        }

        this.updatePauseState();

        if (typeId == ReplayCommandIds.PAUSE) {
            if (this.isPaused() || !this.pauseRule.mayPause(this.pauseState, slot) || !triggers.pauseGame()) {
                return;
            }

            this.commandPaused = true;
            this.pauseState.setPausingSlot(slot);
            this.pauseRule.onPaused(this.pauseState, slot);
            game.getInterfaceLink().getPauseNotices().add(new PauseNotice(slot, true, this.findPausesLeft(slot)));

            return;
        }

        if (!this.pauseRule.mayResume(this.pauseState, slot) || !triggers.resumeGame()) {
            return;
        }

        this.onResumed(game, slot, false);
    }

    /**
     * Calls the pause rule for the resumed game ({@link PauseRule#onResumed}), ends the command pause, shows the palette
     * ({@link ColorTables#showPalette}) and adds the resume's notice to the game's pause notices.
     *
     * @param game      the game's state
     * @param slot      the command slot of the player whose Resume command resumed the game, {@code -1} for an observer or a resume by the rule
     * @param automatic whether the rule resumed the game
     */
    private void onResumed(@NotNull Game game, int slot, boolean automatic) {
        this.pauseRule.onResumed(this.pauseState, slot);

        this.commandPaused = false;
        this.pauseState.setPausingSlot(PauseState.NO_SLOT);
        game.getInterfaceLink().getColorTables().showPalette();
        game.getInterfaceLink().getPauseNotices().add(new PauseNotice(slot, false, automatic, this.findPausesLeft(slot)));
    }

    /**
     * Counts an executed turn step for the pause rule and, while a Pause command's pause is in effect, resumes the game when the rule requires
     * it ({@link PauseRule#shouldResume}), after the step's commands.
     */
    private void onTurnStepExecuted() {
        this.pauseState.countTurnStep();

        if (!this.commandPaused) {
            return;
        }

        Game game = this.game;
        ScrTriggerContext triggers = game == null ? null : game.getTriggerContext();

        // A pause that ended otherwise (the Unpause Game trigger action) is not the command's.
        if (game == null || triggers == null || !this.isPaused()) {
            this.commandPaused = false;
            this.pauseState.setPausingSlot(PauseState.NO_SLOT);

            return;
        }

        this.updatePauseState();

        if (this.pauseRule.shouldResume(this.pauseState) && triggers.resumeGame()) {
            this.onResumed(game, -1, true);
        }
    }

    /**
     * @param slot the command slot of a player, {@code -1} for an observer or a resume by the rule
     * @return the pauses the player has left ({@link PauseRule#getPausesLeft}), or {@link PauseNotice#UNCOUNTED} without a player slot
     */
    private int findPausesLeft(int slot) {
        return slot < 0 ? PauseNotice.UNCOUNTED : this.pauseRule.getPausesLeft(slot);
    }

    /**
     * Updates the pause rule's view from the game: the network state, the human records, the humans still in the game (the human records before
     * the session start), the current frame and the turns per second.
     */
    private void updatePauseState() {
        Game running = this.game;
        int humanSlots = 0;
        int presentHumanSlots = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            boolean human = this.records[slot].getType() == MeleeGameSetup.TYPE_HUMAN;
            Player player = running == null ? null : running.getPlayerTable().getPlayer(slot);

            if (human) {
                humanSlots |= 1 << slot;
            }

            if (player == null ? human : player.getType() == PlayerTypes.HUMAN) {
                presentHumanSlots |= 1 << slot;
            }
        }

        this.pauseState.setGame(this.isNetworkGame(), humanSlots);
        this.pauseState.update(presentHumanSlots, running == null ? 0 : running.getCurrentFrame(), this.getTurnRate());
    }

    /**
     * Executes an unrecorded Restart Game command ({@link ReplayCommandExecutor#restartGame}); nothing happens before the game started.
     */
    private void executeRestartGame() {
        Game game = this.game;

        if (game != null && game.getTriggerContext() != null) {
            ReplayCommandExecutor.restartGame(game);
        }
    }

    /**
     * Handles typed text as a cheat when allowed, queues changed flags and discards other single-player text.
     * <p>
     * A single-player game checks every line: the check reseeds the game's C runtime generator with the given time
     * ({@link CheatCodesUtils#apply(String, int, RuntimeRandom, int)}) before the cheat option is read, whether the line
     * matches or not. A network game checks a line only when the client's switch allows it, without the game's generator
     * ({@link CheatCodesUtils#apply(String, int)}).
     *
     * @param text          the typed line
     * @param currentFlags  the executed cheat flags
     * @param cheatsEnabled whether the game header enables cheats
     * @param runtimeRandom the game's C runtime generator
     * @param unixTime      the current Unix time in seconds, truncated to an {@code int}
     * @return {@link #TEXT_CHEAT}, {@link #TEXT_CHEAT_UNCHANGED} or {@link #TEXT_DISCARDED}
     */
    public int submitText(@NotNull String text, int currentFlags, boolean cheatsEnabled, @NotNull RuntimeRandom runtimeRandom, int unixTime) {
        if (this.isNetworkGame() && (!this.localCheatsAllowed || this.hasOtherHuman())) {
            return TEXT_DISCARDED;
        }

        long flags = this.isNetworkGame() ? CheatCodesUtils.apply(text, currentFlags)
                                          : CheatCodesUtils.apply(text, currentFlags, runtimeRandom, unixTime);

        if (!cheatsEnabled || flags == CheatCodesUtils.NOT_A_CHEAT) {
            return TEXT_DISCARDED;
        }

        if ((int) flags == currentFlags) {
            return TEXT_CHEAT_UNCHANGED;
        }

        this.submit(ReplayCommandIds.CHEAT, ReplayCommandCodecs.encodeValue(ReplayCommandIds.CHEAT, (int) flags));

        return TEXT_CHEAT;
    }

    /**
     * Attaches a network turn stream and configures the local turns kept in transit; the outgoing turn sends its extra turns over it. The
     * desyncs, which the game logs, and the departures are reported to {@link #getNetworkEvents()}.
     *
     * @param transport      the turn stream
     * @param turnsInTransit the local turns kept in transit
     */
    public void attachNetwork(@NotNull LockstepTransport transport, int turnsInTransit) {
        TurnExchange exchange = new TurnExchange(transport, this.outgoingTurn::send);
        TurnSessionStatus status = new TurnSessionStatus(exchange, this.networkEvents, () -> this.turnsInTransit);

        this.networkStatus = status;
        this.peerIds       = this.createTurnPeerIds();

        this.turnExchange = exchange;
        this.turnStatus   = status;

        this.turnsInTransit     = turnsInTransit + this.latency;
        this.baseTurnsInTransit = turnsInTransit;

        this.turnRate = transport instanceof TurnRateTransport rated ? rated.getTurnRate().getTurnsPerSecond() : 0;

        this.outgoingTurn.setTurnSender(new ExchangeTurnSender(exchange), turnsInTransit);

        this.networkEvents.addDesyncListener(this::logSyncMismatch);
    }

    /**
     * Attaches a network session that runs the game's ticks: the game counts as a network game, whose session start runs the multiplayer timing
     * ({@link #startSession}), and each turn step's outgoing turn goes to the session's outgoing sink ({@link #exchangeTurn}). The session's
     * commands come back through the session's inputs, which record each turn step ({@link #recordTurnStep}). The waiting-for-players dialog,
     * Drop Players and Leave go through the session's status. The session reports its desyncs, which the game logs, and its departures to
     * {@link #getNetworkEvents()}. A written replay holds the commands of the confirmed ticks, which the session's loop passes on
     * ({@link #recordConfirmedCommands}).
     *
     * @param status   the status of the network session
     * @param outgoing the sink of the local participant's commands, which the session stamps and sends
     * @param peerIds  the network player IDs of the session's participants, the local one this game's local player ID
     * @throws IllegalArgumentException if the local participant's ID is not this game's local player ID
     * @throws IllegalStateException    if a network turn stream or a session is attached already
     */
    public void attachSession(@NotNull SessionStatus status, @NotNull CommandSink outgoing, @NotNull NativePeerIds peerIds) {
        if (peerIds.getLocalPlayerId() != this.localPlayerId) {
            throw Exceptions.newIllegalArgumentException("The local participant has network id {0}, not the local player id {1}.",
                                                         peerIds.getLocalPlayerId(), this.localPlayerId);
        }

        if (this.isNetworkGame()) {
            throw Exceptions.newIllegalStateException("The game is attached to a network already.");
        }

        this.networkStatus = status;
        this.peerIds       = peerIds;

        this.sessionOutgoing = outgoing;

        synchronized (this.replayLock) {
            this.recordedCommands = new ArrayList<>();
            this.confirmedFrames  = 0L;
        }

        this.turnsInTransit     = NETWORK_MINIMUM_LATENCY_TURNS + this.latency;
        this.baseTurnsInTransit = NETWORK_MINIMUM_LATENCY_TURNS;

        this.turnRate = SESSION_TURNS_PER_SECOND;

        this.outgoingTurn.setTurnSender(new SessionTurnSender(), NETWORK_MINIMUM_LATENCY_TURNS);

        this.networkEvents.addDesyncListener(this::logSessionDesync);
    }

    /**
     * Creates the network player IDs of the participants of a network game over a turn stream: the players and the observers of the game start,
     * each with the peer of its ID ({@link NetworkPeerUtils#getPeer}).
     */
    private @NotNull NativePeerIds createTurnPeerIds() {
        Map<LockstepPeer, Integer> ids = new HashMap<>();

        for (int playerId : this.findTurnPlayerIds()) {
            ids.put(NetworkPeerUtils.getPeer(playerId), playerId);
        }

        return new NativePeerIds(ids, NetworkPeerUtils.getPeer(this.localPlayerId));
    }

    /**
     * Creates the roster of a network game over a turn stream in the order the turns run. The participant of an observer has no player.
     */
    private @NotNull SessionRoster createTurnRoster(org.fogofwarlabs.sc4j.engine.game.@NotNull Game engineGame) {
        List<Participant> participants = new ArrayList<>();

        for (int playerId : this.findTurnPlayerIds()) {
            int slot = this.findSlot(playerId);

            participants.add(new Participant(NetworkPeerUtils.getPeer(playerId), slot < 0 ? null : engineGame.getPlayer(slot)));
        }

        return new SessionRoster(participants, NetworkPeerUtils.getPeer(this.localPlayerId));
    }

    /**
     * Finds the network player IDs of the players and the observers of a network game over a turn stream, in the order the turns run: the IDs of
     * the player range from the highest down, then those of the observer range. An observer who moved from a player slot has an ID of the player
     * range.
     */
    private @NotNull List<@NotNull Integer> findTurnPlayerIds() {
        List<Integer> playerIds = new ArrayList<>();

        for (int playerId = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1; playerId >= 0; playerId--) {
            if (this.findChatSlot(playerId) >= 0) {
                playerIds.add(playerId);
            }
        }

        for (int observer = 0; observer < PlayerTable.OBSERVER_SLOTS; observer++) {
            int playerId = PlayerTable.FIRST_OBSERVER_SLOT + observer;

            if (this.findChatSlot(playerId) >= 0) {
                playerIds.add(playerId);
            }
        }

        return playerIds;
    }

    /**
     * Attaches the loop that runs the session game's ticks and reports whether a tick runs again ({@link ScrSessionLoop#isRerunning()}).
     *
     * @param loop the session's loop
     */
    void attachSessionLoop(@NotNull ScrSessionLoop loop) {
        this.sessionLoop = loop;
    }

    /**
     * Hands the history of the confirmed ticks to the written replay: the commands from the last handed one up to an end.
     *
     * @param historyEnd the history's length after the last confirmed tick
     */
    void recordConfirmedCommands(int historyEnd) {
        synchronized (this.replayLock) {
            this.recordedCommands.addAll(this.history.subList(this.recordedCommands.size(), historyEnd));
        }
    }

    /**
     * Notes the completed frames of the last confirmed tick, which bound the frame count of a written replay ({@link #writeReplay}).
     *
     * @param frames the completed frames after the tick
     */
    void recordConfirmedFrames(long frames) {
        synchronized (this.replayLock) {
            this.confirmedFrames = frames;
        }
    }

    /**
     * Writes the session game's state that its turn steps change outside the game: the lengths of the history and of the save points and the values
     * of the turn steps ({@link #writeTurnValues}).
     *
     * @param writer the writer of the snapshot
     */
    void writeSessionSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.history.size());
        writer.writeInt(this.savePoints.size());

        this.writeTurnValues(writer);
    }

    /**
     * Writes the values that the turn steps change outside the game: the command pause, the pause view, the pause rule's state
     * ({@link PauseRule#writeSnapshot}), the turns in transit, the latency, the turns per second and whether the local player is the lowest
     * present player.
     */
    private void writeTurnValues(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.commandPaused);
        this.pauseState.writeSnapshot(writer);
        this.pauseRule.writeSnapshot(writer);

        writer.writeInt(this.turnsInTransit);
        writer.writeInt(this.latency);
        writer.writeInt(this.turnRate);
        writer.writeBoolean(this.lowestPresentPlayer);
    }

    /**
     * Reads the session game's state back ({@link #writeSessionSnapshot}): the history and the save points drop those recorded after the snapshot.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, the pause rule refuses its state, or the snapshot holds more commands or save points than
     *                     recorded
     */
    void readSessionSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int historyLength = reader.readInt();

        if (historyLength < 0 || historyLength > this.history.size()) {
            throw Exceptions.newIOException("The snapshot holds {0} commands of a history of {1}.", historyLength, this.history.size());
        }

        int savePointCount = reader.readInt();

        if (savePointCount < 0 || savePointCount > this.savePoints.size()) {
            throw Exceptions.newIOException("The snapshot holds {0} save points of {1}.", savePointCount, this.savePoints.size());
        }

        synchronized (this.replayLock) {
            this.history.subList(historyLength, this.history.size()).clear();
            this.savePoints.subList(savePointCount, this.savePoints.size()).clear();
        }

        this.readTurnValues(reader);
    }

    /**
     * Reads the values of the turn steps back ({@link #writeTurnValues}).
     */
    private void readTurnValues(@NotNull StateSnapshotReader reader) throws IOException {
        this.commandPaused = reader.readBoolean();
        this.pauseState.readSnapshot(reader);
        this.pauseRule.readSnapshot(reader);

        this.turnsInTransit      = reader.readInt();
        this.latency             = reader.readInt();
        this.turnRate            = reader.readInt();
        this.lowestPresentPlayer = reader.readBoolean();
    }

    /**
     * @return {@code true} while a session game's tick runs again, {@code false} otherwise
     */
    private boolean isRerunning() {
        ScrSessionLoop loop = this.sessionLoop;

        return loop != null && loop.isRerunning();
    }

    /**
     * Presses the waiting-for-players dialog's Drop Players button ({@link SessionStatus#dropWaitingPeers()}).
     */
    public void dropWaitingPlayers() {
        SessionStatus status = this.networkStatus;

        if (status != null) {
            status.dropWaitingPeers();

            this.storeDisconnectResult();
        }
    }

    /**
     * Ends the wait of a network game for the other participants ({@link WaitingState#clear()}): a participant is awaited anew from the next
     * exchange that misses its turn. The client calls it while something holds the game, so the time of the hold does not count as waiting.
     */
    public void endWait() {
        WaitingState waiting = this.findWaitingState();

        if (waiting != null) {
            waiting.clear();
        }
    }

    /**
     * Leaves the network session once with reason {@link #LEAVE_REASON}; the game ends at its next exchange ({@link #exchangeTurn}).
     */
    public void leaveNetwork() {
        this.leaveSession(LEAVE_REASON);
    }

    /**
     * Leaves the network session with a reason, once.
     */
    private void leaveSession(@NotNull DepartureReason reason) {
        SessionStatus status = this.networkStatus;
        NativePeerIds ids = this.peerIds;

        if (status != null && ids != null && this.localLeave == null) {
            this.localLeave = new PeerDeparture(ids.getLocalPeer(), DepartureKind.LEFT, reason);

            status.leave(reason);
        }
    }

    /**
     * Makes the local player leave the session with {@link #DROP_REASON} at the next exchange, after a confirmed turn step that dropped it for a
     * faulty turn or in which fewer players took part than were faulty.
     */
    void dropFromSession() {
        this.droppedFromSession = true;
    }

    /**
     * Stores the result of the last drop of a transport that drops players ({@link PlayerDropTransport}) in the game context.
     */
    private void storeDisconnectResult() {
        Game state = this.game;
        TurnExchange exchange = this.turnExchange;

        if (state == null || exchange == null || !(exchange.getTransport() instanceof PlayerDropTransport dropping)) {
            return;
        }

        DisconnectResult result = dropping.takeDisconnectResult();

        if (result != null) {
            state.getGameContext().setDisconnectResult(result);
        }
    }

    private void updateSync() {
        SyncRing ring = this.syncRing;
        Game game = this.syncGame;

        if (ring != null && game != null) {
            ring.sampleDrawing();
            ring.update(game);
        }
    }

    /**
     * Lets the frame's drawing take the Sync drawing values when it is the first drawing after a turn step
     * ({@link SyncRing#updateDrawing}).
     */
    private void updateSyncDrawing() {
        SyncRing ring = this.syncRing;
        Game game = this.syncGame;
        IntSupplier row = this.cameraRow;

        if (ring != null && game != null && row != null) {
            ring.updateDrawing(game, row.getAsInt());
        }
    }

    /**
     * Attaches the session that runs this game's recorded commands: it makes the Sync record after the commands of each
     * step ({@link #onCommandsExecuted()}) and runs the startup turn's commands ({@link #getStartupTurnCommandCount()}) as the
     * startup turn step; the network is attached before. The session's next command places the saves of the game ({@link #recordSavePoint}).
     * The snapshot of the session includes the values that the turn steps change, those of a session game through its loop
     * ({@link ScrSessionLoop}).
     *
     * @param session the session of this game's runtime
     */
    public void attachReplaySession(@NotNull ReplaySession session) {
        this.replaySession = session;

        session.setCommandsExecutedListener(this::onCommandsExecuted);
        session.setStartupTurnCommandCount(this::getStartupTurnCommandCount);

        if (this.sessionOutgoing == null) {
            session.setSessionState(new TurnSession());
        }
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the recorded commands, chat messages and save points, the turns in transit of a network game, the outgoing turn and the Dynamic Turn
     * Rate. In a network game every machine saves and restores at the same frame. The restore does not change the number of Sync mismatches.
     *
     * @return the saved values, which cannot be restored after a player left the network game
     * @throws IllegalStateException if the game is a session game
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        if (this.sessionOutgoing != null) {
            throw Exceptions.newIllegalStateException("A session game cannot save a state.");
        }

        TurnExchange exchange = this.turnExchange;
        DynamicTurnRate rules = this.dynamicTurnRate;

        List<ReplayCommand> savedHistory = List.copyOf(this.history);
        List<ReplayCommand> savedChat = List.copyOf(this.chatRecords);
        List<ReplaySavePoint> savedPoints = List.copyOf(this.savePoints);

        StatePart.SavedValues turns = exchange == null ? null : exchange.saveTurns(OutgoingTurnBuffer.MAXIMUM_TURNS_IN_TRANSIT);
        StatePart.SavedValues outgoing = this.outgoingTurn.saveValues();
        StatePart.SavedValues turnRate = rules == null ? null : rules.saveValues();

        return new StatePart.SavedValues() {
            /**
             * Checks whether the values can be restored. Called before the game and the parts are changed.
             *
             * @throws IllegalStateException if a player left the network game
             */
            @Override
            public void checkRestore() {
                if (turns != null) {
                    turns.checkRestore();
                }
            }

            /**
             * Restores the values. Called after the game was restored and before the listeners are called.
             * <p>
             * The turns are restored before the outgoing turn, from which they can send turns.
             */
            @Override
            public void restore() {
                LiveGame live = LiveGame.this;

                synchronized (live.replayLock) {
                    replaceAll(live.history, savedHistory);
                    replaceAll(live.chatRecords, savedChat);
                    replaceAll(live.savePoints, savedPoints);
                }

                if (turns != null) {
                    turns.restore();
                }

                outgoing.restore();

                if (turnRate != null) {
                    turnRate.restore();
                }
            }
        };
    }

    /**
     * Records a save of the running game, which a written replay holds ({@link #writeReplay}): the frame and, among the frame's recorded
     * commands, the index of the first one the attached session has not run yet ({@link ReplaySession#getNextCommandIndex()}), {@code 0}
     * without an attached session.
     *
     * @param frame      the frame counter of the frame about to execute
     * @param saveGameId the Save Game command's time DWORD
     */
    public void recordSavePoint(int frame, int saveGameId) {
        ReplaySession session = this.replaySession;

        synchronized (this.replayLock) {
            int next = session == null ? 0 : Math.min(session.getNextCommandIndex(), this.history.size());
            int first = next;

            while (first > 0 && this.history.get(first - 1).getFrame() == frame) {
                first--;
            }

            this.savePoints.add(new ReplaySavePoint(frame, next - first, saveGameId));
        }
    }

    /**
     * Makes the sampled Sync record after commands execute and before the frame runs; ignores unsampled frames.
     */
    public void onCommandsExecuted() {
        SyncRing ring = this.syncRing;
        Game game = this.syncGame;

        if (ring != null && game != null && ring.isSampled()) {
            ring.update(game);
        }
    }

    /**
     * Runs a network frame's turn exchange ({@link TurnExchange}: replenishes the outgoing turns in transit, receives every
     * player's turn and replenishes them again) and records each sender in transport order.
     *
     * @param currentFrame the frame about to execute
     * @param exchange     the turn exchange over the attached turn stream
     * @param status       the status over the attached turn stream
     * @return {@code true} if the frame may run, {@code false} otherwise (while a player's turn is missing)
     */
    private boolean exchangeNetworkTurn(long currentFrame, @NotNull TurnExchange exchange, @NotNull TurnSessionStatus status) {
        if (!this.networkStarted && !this.startNetworkTurns(currentFrame, exchange, status)) {
            return false;
        }

        SyncRing ring = this.syncRing;
        List<PeerTurn> turns = exchange.exchange(this.turnsInTransit);

        this.takeDepartures(status, currentFrame);

        if (this.takeLocalDeparture(status, LAN_LOG_LABEL)) {
            return false;
        }

        if (turns == null) {
            this.onTurnMissing();

            return false;
        }

        this.onTurnsReceived(turns);

        // The frame's record is made after its commands executed (onCommandsExecuted); its drawing values are those of the
        // first drawing after the previous turn step (updateSyncDrawing).
        if (ring != null && this.syncGame != null) {
            ring.sampleDrawing();
        }

        this.recordNetworkTurns(turns, currentFrame, exchange.getTransport(), status);
        this.onTurnStepExecuted();

        return true;
    }

    /**
     * Runs the initial turn exchange without advancing a game frame, retaining Sync records before and after commands. The
     * commands it records are the startup turn's ({@link #getStartupTurnCommandCount()}).
     *
     * @param currentFrame the frame about to execute
     * @param exchange     the turn exchange over the attached turn stream
     * @param status       the status over the attached turn stream
     * @return {@code true} if the startup turn ran, {@code false} otherwise (while a player's turn is missing)
     */
    private boolean startNetworkTurns(long currentFrame, @NotNull TurnExchange exchange, @NotNull TurnSessionStatus status) {
        SyncRing ring = this.syncRing;
        int firstCommand = this.history.size();

        // A start step that has to wait must not make record 1 again. The game start queues the Sync command of record 1.
        if (ring != null && ring.getUpdates() == 0) {
            this.updateSync();
            this.outgoingTurn.startSync(ring);
        }

        List<PeerTurn> turns = exchange.exchange(this.turnsInTransit);

        this.takeDepartures(status, currentFrame);

        if (this.takeLocalDeparture(status, LAN_LOG_LABEL)) {
            return false;
        }

        if (turns == null) {
            this.onTurnMissing();

            return false;
        }

        this.onTurnsReceived(turns);

        this.recordNetworkTurns(turns, currentFrame, exchange.getTransport(), status);
        this.onTurnStepExecuted();

        if (ring != null && ring.getUpdates() == 1) {
            this.updateSync();
        }

        this.networkStarted          = true;
        this.startupTurnCommandCount = this.history.size() - firstCommand;

        return true;
    }

    /**
     * Takes the new departures of a receive ({@link TurnSessionStatus#takeDepartures}). The departed members leave the session of the game context
     * before their Leave Game commands run.
     *
     * @param status       the status over the attached turn stream
     * @param currentFrame the frame about to execute
     */
    private void takeDepartures(@NotNull TurnSessionStatus status, long currentFrame) {
        Game state = this.game;

        for (PeerDeparture departure : status.takeDepartures((int) currentFrame)) {
            if (state != null) {
                state.getGameContext().removeSessionPlayer(departure.getPeer().getNumber());
            }
        }
    }

    /**
     * Records the received turns of a network turn step. Once every turn is recorded the transport drops the players whose turn was faulty
     * ({@link #isFaultyTurn}).
     *
     * @param turns        the step's turns in execution order
     * @param currentFrame the frame about to execute
     * @param network      the attached turn stream
     * @param status       the status over the attached turn stream
     */
    private void recordNetworkTurns(@NotNull List<@NotNull PeerTurn> turns, long currentFrame,
                                    @NotNull LockstepTransport network, @NotNull TurnSessionStatus status) {
        List<LockstepPeer> faulty = new ArrayList<>();

        for (PeerTurn turn : turns) {
            this.syncMonitor.check(turn, (int) currentFrame);
            this.record(turn.getTurn(), turn.getPeer().getNumber(), currentFrame);

            // The turn of a departed player holds its Leave Game command alone.
            if (!status.hasDeparted(turn.getPeer()) && isFaultyTurn(turn.getTurn())) {
                faulty.add(turn.getPeer());
            }
        }

        if (!faulty.isEmpty() && network instanceof PlayerDropTransport dropping) {
            dropping.dropFaultyPlayers(faulty);

            this.storeDisconnectResult();
        }
    }

    /**
     * Ends the game once the local participant left the network session or was dropped from it ({@link GameEnd#LEFT_NETWORK}).
     *
     * @param status the status of the network session
     * @param label  the log label of the game's network
     * @return {@code true} if the game ended, {@code false} while the local participant takes part
     */
    private boolean takeLocalDeparture(@NotNull SessionStatus status, @NotNull String label) {
        PeerDeparture departure = this.findLocalDeparture(status);

        if (departure == null) {
            return false;
        }

        this.endByLocalDeparture(departure, label);

        return true;
    }

    /**
     * Ends the game with the local participant's departure from the network session ({@link GameEnd#LEFT_NETWORK}) and keeps the departure.
     *
     * @param departure the local participant's departure
     * @param label     the log label of the game's network
     */
    private void endByLocalDeparture(@NotNull PeerDeparture departure, @NotNull String label) {
        if (this.localDeparture == null) {
            LOGGER.info("{0} LEFT NETWORK: {1}", label, departure);
        }

        this.localDeparture = departure;

        Game state = this.game;

        if (state != null) {
            state.end(GameEnd.LEFT_NETWORK);
        }
    }

    /**
     * Finds the local participant's departure from the network session: its own leave ({@link #leaveNetwork()}), or its departure among those of
     * the session, such as its drop by the others.
     *
     * @param status the status of the network session
     * @return the departure, or {@code null} while the local participant takes part
     */
    private @Nullable PeerDeparture findLocalDeparture(@NotNull SessionStatus status) {
        NativePeerIds ids = this.peerIds;

        if (this.localLeave != null || ids == null) {
            return this.localLeave;
        }

        for (PeerDeparture departure : status.getDepartures()) {
            if (departure.getPeer() == ids.getLocalPeer()) {
                return departure;
            }
        }

        return null;
    }

    /**
     * Runs a session game's exchange before a game loop: ends the game once the local participant left the session, and at a turn step sends the
     * outgoing turn to the session's outgoing sink ({@link #submitSessionTurn}). The session decides whether the loop runs, so the exchange
     * never waits.
     *
     * @param status the session's status
     * @return {@code true} if the loop may run, {@code false} once the local participant left the session
     */
    private boolean exchangeSessionTurn(@NotNull SessionStatus status) {
        GameSpeed timing = this.timing;
        Game state = this.game;

        if (this.droppedFromSession) {
            this.leaveSession(DROP_REASON);
        }

        PeerDeparture departure = this.findLocalDeparture(status);

        // A participant the others dropped was among the fewer responding ones.
        if (departure != null && departure.getKind() == DepartureKind.DROPPED && state != null) {
            state.getGameContext().setDisconnectResult(DisconnectResult.DISCONNECTED);
        }

        if (this.takeLocalDeparture(status, SESSION_LOG_LABEL)) {
            return false;
        }

        if (timing == null || timing.isTurnStepDue()) {
            this.submitSessionTurn(this.outgoingTurn.send());
        }

        return true;
    }

    /**
     * Submits a sent turn of a session game to the session's outgoing sink, walked by the command lengths ({@link ReplayCommandUtils#walk}): each
     * command as the local player's with its type byte and payload; the Sync and Keep Alive commands are not submitted. A faulty turn
     * ({@link #isFaultyTurn}) submits one Keep Alive command after its commands, which marks it for the session's loop. A command that has no
     * dispatcher case or does not fit the turn ends the turn. An observer submits nothing.
     *
     * @param turn the sent turn
     */
    private void submitSessionTurn(byte @NotNull [] turn) {
        CommandSink outgoing = this.sessionOutgoing;
        Game state = this.game;

        if (outgoing == null || state == null || this.isLocalObserver()) {
            return;
        }

        ScrSessionLoop loop = this.sessionLoop;

        if (loop != null) {
            loop.onTurnSent(turn);
        }

        org.fogofwarlabs.sc4j.engine.player.Player player = state.getEngineGame().getPlayer(this.localSlot);

        ReplayCommandUtils.walk(turn, 0, turn.length, (data, offset, length) -> {
            int typeId = Byte.toUnsignedInt(data[offset]);

            if (typeId != OutgoingTurnBuffer.SYNC_COMMAND && typeId != ReplayCommandIds.KEEP_ALIVE) {
                outgoing.submit(player, this.findTurnCommandType(typeId), Arrays.copyOfRange(data, offset + 1, offset + length));
            }
        });

        if (isFaultyTurn(turn)) {
            outgoing.submit(player, this.findTurnCommandType(ReplayCommandIds.KEEP_ALIVE), new byte[0]);
        }
    }

    /**
     * @param typeId the command type byte
     * @return the carrier of the outgoing commands of the type, created at its first use
     */
    private @NotNull TurnCommandType findTurnCommandType(int typeId) {
        TurnCommandType type = this.turnCommandTypes[typeId];

        if (type == null) {
            type = new TurnCommandType(typeId);

            this.turnCommandTypes[typeId] = type;
        }

        return type;
    }

    /**
     * Records a turn step of a session game: notes the present senders for the Dynamic Turn Rate rules, records each turn's commands in turn
     * order with the sender's network player ID, the peer's number ({@link ReplayCommandUtils#walk}; the Sync and Keep Alive commands are not
     * recorded), at the frame about to execute, and counts the step for the pause rule. The commands of a recorded type go to the history,
     * which the replay session runs; the others run here, as a received turn's do.
     *
     * @param turns        the step's turns in execution order, one of every present player, each peer the sender's network player ID
     * @param currentFrame the frame about to execute
     * @throws UnsupportedOperationException if a turn holds a command this session executes outside the command stream
     */
    public void recordTurnStep(@NotNull List<@NotNull PeerTurn> turns, long currentFrame) {
        this.onTurnsReceived(turns);

        for (PeerTurn turn : turns) {
            this.record(turn.getTurn(), turn.getPeer().getNumber(), currentFrame);
        }

        this.onTurnStepExecuted();
    }

    /**
     * Notes a turn step that misses a turn for the Dynamic Turn Rate rules ({@link DynamicTurnRate#onTurnMissing}).
     */
    private void onTurnMissing() {
        DynamicTurnRate rules = this.dynamicTurnRate;

        if (rules != null) {
            rules.onTurnMissing();
        }
    }

    /**
     * Notes whether the local player is the present player with the lowest network player ID below {@code 8} among the senders of a completed
     * turn step, and notes the step for the Dynamic Turn Rate rules ({@link DynamicTurnRate#onTurnReceived}), before the step's commands run.
     *
     * @param turns the step's turns
     */
    private void onTurnsReceived(@NotNull List<PeerTurn> turns) {
        DynamicTurnRate rules = this.dynamicTurnRate;
        int lowest = PlayerTable.PLAYABLE_PLAYER_SLOTS;

        for (PeerTurn turn : turns) {
            int playerId = turn.getPeer().getNumber();

            if (playerId >= 0 && playerId < lowest) {
                lowest = playerId;
            }
        }

        this.lowestPresentPlayer = lowest == this.localPlayerId;

        if (rules != null) {
            rules.onTurnReceived();
        }
    }

    /**
     * Checks a player's Sync command against the local record it names: the sync check of {@link #syncMonitor}, which reports a mismatch
     * without dropping the sender. An observer's turns are not checked, since its records take its own slot masks
     * ({@link SyncChecksumUtils#calculateSlotMasks}).
     *
     * @param received the player's received turn, the peer its network player ID
     * @return the mismatch of the Sync command ({@link SyncRing#findMismatch}), or {@code null} if the turn matches, has no leading Sync command or comes from no record or an observer
     */
    private @Nullable SyncMismatch checkSyncTurn(@NotNull PeerTurn received) {
        SyncRing ring = this.syncRing;
        byte[] turn = received.getTurn();

        if (ring == null || ring.getUpdates() == 0 || this.isLocalObserver() || turn.length < OutgoingTurnBuffer.SYNC_COMMAND_LENGTH ||
            turn[0] != OutgoingTurnBuffer.SYNC_COMMAND) {
            return null;
        }

        int recordSlot = this.findSlot(received.getPeer().getNumber());

        if (recordSlot < 0) {
            return null;
        }

        return ring.findMismatch(received.getPeer(), turn, this.commandSlots[recordSlot]);
    }

    /**
     * Logs a Sync mismatch: one by one up to {@link #MISMATCH_LOG_FIRST}, then one in {@link #MISMATCH_LOG_INTERVAL}, and the local record's hash
     * inputs for the first {@link #MISMATCH_DETAIL_FIRST}. The first mismatch also writes the desync dump ({@link DesyncReport#writeSyncMismatch}).
     *
     * @param mismatch   the mismatch, whose received payload is the sent Sync command
     * @param frame      the frame about to execute
     * @param mismatches the mismatches so far, this one included
     */
    private void logSyncMismatch(@NotNull SyncMismatch mismatch, int frame, int mismatches) {
        SyncRing ring = this.syncRing;
        byte[] turn = mismatch.getReceivedPayload();
        int playerId = mismatch.getPeer().getNumber();
        int senderSlot = this.commandSlots[this.findSlot(playerId)];
        String failure = ring == null ? null : ring.check(turn, senderSlot);

        // A mismatch comes from the failed checks of the ring.
        if (ring == null || failure == null) {
            return;
        }

        if (mismatches <= MISMATCH_LOG_FIRST || mismatches % MISMATCH_LOG_INTERVAL == 0) {
            LOGGER.warning(String.format("LAN GAME SYNC MISMATCH: frame %d, player %d (slot %d) sent %s, local %s; %d mismatches",
                                         frame, playerId, senderSlot,
                                         HexFormat.of().formatHex(turn, 0, OutgoingTurnBuffer.SYNC_COMMAND_LENGTH), failure,
                                         mismatches));
        }

        if (mismatches <= MISMATCH_DETAIL_FIRST) {
            LOGGER.warning("LAN GAME SYNC MISMATCH DETAIL: frame " + frame + ", local " + ring.describe(turn));
        }

        if (mismatches == 1) {
            Game state = this.syncGame;

            if (state != null) {
                this.desyncReport.writeSyncMismatch(ring, state, mismatch, frame, senderSlot, failure);
            }
        }
    }

    /**
     * Logs a desync that the network session of a session game detected: one by one up to {@link #MISMATCH_LOG_FIRST}, then one in
     * {@link #MISMATCH_LOG_INTERVAL}. The first desync writes the desync dump of the current state and this machine's kept state hashes
     * ({@link #getDesyncReport()}, {@link #getSessionHashes()}).
     *
     * @param mismatch      the detected mismatch
     * @param currentTick   the tick about to run
     * @param mismatchCount the session's desyncs so far, this one included
     */
    private void logSessionDesync(@NotNull SyncMismatch mismatch, int currentTick, int mismatchCount) {
        NativePeerIds ids = this.peerIds;
        int playerId = ids == null ? -1 : ids.getPlayerId(mismatch.getPeer());

        if (mismatchCount <= MISMATCH_LOG_FIRST || mismatchCount % MISMATCH_LOG_INTERVAL == 0) {
            LOGGER.warning(String.format("SESSION GAME DESYNC: tick %d, player %d, %s; %d mismatches", currentTick, playerId,
                                         mismatch.getDescription(), mismatchCount));
        }

        if (mismatchCount == 1) {
            Game state = this.game;

            if (state != null) {
                this.desyncReport.writeSessionDesync(state, this.sessionHashes, mismatch, currentTick, playerId);
            }
        }
    }

    /**
     * @return the local player's name: its record's, or an observer's name
     */
    private @NotNull String getLocalName() {
        return this.isLocalObserver() ? this.setup.getObserverName(this.localSlot) : this.records[this.localSlot].getName();
    }

    /**
     * Receives the turn in transit, sends the queued turn and appends received commands before the frame advances; a
     * single-player game keeps {@link #LATENCY_TURNS} plus the latency setting in transit ({@link LoopbackTurns}). Once
     * the session started, only a frame whose game loop runs a turn step ({@link GameSpeed#isTurnStepDue()}) exchanges a
     * turn; any other frame runs without one. The drawing before the frame first takes the Sync drawing values when it is
     * the first after a turn step. The first exchange of a single-player game makes the Sync records of the game start
     * (record 1, whose Sync command it queues, and the startup turn step's record 2). A session game ({@link #attachSession}) sends the outgoing
     * turn of a turn step to the session's outgoing sink and never waits; the session's inputs record its turn steps ({@link #recordTurnStep}).
     * <p>
     * The frame does not run in a network game while a player's turn is missing, or once the local participant left the network session, which
     * ends the game with {@link GameEnd#LEFT_NETWORK}.
     *
     * @param currentFrame the frame about to execute
     * @return {@code true} if the frame may run, {@code false} otherwise
     * @throws UnsupportedOperationException if a received turn holds a command this session executes outside the command stream
     */
    public boolean exchangeTurn(long currentFrame) {
        GameSpeed timing = this.timing;

        this.updateSyncDrawing();

        // A game the local participant left runs no further frame.
        if (this.localDeparture != null) {
            return false;
        }

        SessionStatus status = this.networkStatus;
        TurnExchange exchange = this.turnExchange;
        TurnSessionStatus streamStatus = this.turnStatus;

        if (status != null && exchange == null) {
            return this.exchangeSessionTurn(status);
        }

        if (timing != null && !timing.isTurnStepDue()) {
            return true;
        }

        if (exchange != null && streamStatus != null) {
            return this.exchangeNetworkTurn(currentFrame, exchange, streamStatus);
        }

        SyncRing ring = this.syncRing;
        Game state = this.syncGame;

        // The game start queues the Sync command of record 1, and the startup turn step makes record 2.
        if (ring != null && state != null && ring.getUpdates() == 0) {
            this.updateSync();
            this.outgoingTurn.startSync(ring);
            this.updateSync();
        }

        boolean turnReceived = this.loopbackTurns.getTurnsInTransit() > 0;
        byte[] received = this.loopbackTurns.exchangeTurn(LATENCY_TURNS + this.latency);

        // The turn step's record is made after its commands executed (onCommandsExecuted); without that call the records
        // stay those of the game start.
        if (ring != null && state != null && !ring.isSampled()) {
            ring.sampleDrawing();
        }

        this.record(received, HUMAN_PLAYER_ID, currentFrame);

        // The only player of the game is then the stalled one, and no other player is there to drop.
        if (turnReceived && this.game != null && isFaultyTurn(received)) {
            this.game.getGameContext().setDisconnectResult(DisconnectResult.DISCONNECTED);
        }

        this.onTurnStepExecuted();

        return true;
    }

    /**
     * Records one player's received turn, walked by the command lengths ({@link ReplayCommandUtils#walk}): each command of
     * a recorded type goes to the history with the player's network player ID; the Sync and Keep Alive commands are not recorded. A command
     * that has no dispatcher case or does not fit the turn ends the turn: it and the commands after it are dropped.
     *
     * @param received     the player's received turn
     * @param playerId     the player's network player ID
     * @param currentFrame the frame about to execute
     * @throws UnsupportedOperationException if this session executes a walked command outside the command stream
     */
    private void record(byte @NotNull [] received, int playerId, long currentFrame) {
        ReplayCommandUtils.walk(received, 0, received.length,
                                (turn, offset, length) -> this.recordCommand(turn, offset, length, playerId, currentFrame));
    }

    /**
     * Records one walked command of a player's received turn.
     *
     * @param turn         the player's received turn
     * @param offset       the offset of the command's type byte
     * @param length       the command length, type byte included
     * @param playerId     the player's network player ID
     * @param currentFrame the frame about to execute
     * @throws UnsupportedOperationException if this session executes the command outside the command stream
     */
    private void recordCommand(byte @NotNull [] turn, int offset, int length, int playerId, long currentFrame) {
        int typeId = Byte.toUnsignedInt(turn[offset]);
        byte[] payload = Arrays.copyOfRange(turn, offset + 1, offset + length);

        if (ReplayWriter.isRecorded(typeId, payload.length)) {
            synchronized (this.replayLock) {
                this.history.add(new ReplayCommand(currentFrame, playerId, typeId, payload));
            }
        } else if (typeId == ReplayCommandIds.PAUSE || typeId == ReplayCommandIds.RESUME) {
            this.executePause(typeId, this.findCommandSlot(playerId));
        } else if (typeId == ReplayCommandIds.RESTART_GAME) {
            this.executeRestartGame();
        } else if (typeId == ReplayCommandIds.SAVE_GAME || typeId == ReplayCommandIds.LOAD_GAME) {
            this.executeSavedGameCommand(typeId, payload, playerId);
        } else if (typeId == ReplayCommandIds.LATENCY) {
            this.executeLatency(payload, playerId);
        } else if (typeId == ReplayCommandIds.TURN_RATE) {
            this.executeTurnRate(payload);
        } else if (typeId == ReplayCommandIds.DYNAMIC_TURN_RATE) {
            this.executeDynamicTurnRate(payload, playerId);
        } else if (typeId != OutgoingTurnBuffer.SYNC_COMMAND && typeId != ReplayCommandIds.KEEP_ALIVE) {
            throw Exceptions.newUnsupportedOperationException(
                    "The received turn executes command 0x{0}, which this session handles outside the command stream.",
                    HexFormat.of().withUpperCase().toHexDigits((byte) typeId)
            );
        }
    }

    /**
     * Retains the first outcome screen made due by the completed live frame ({@link #retainOutcome}).
     *
     * @param game the game after the frame
     * @return the retained outcome: {@code 0} none, {@code 2} defeat screen, {@code 3} victory screen
     */
    public int updateOutcome(@NotNull Game game) {
        ScrTriggerContext triggers = game.getTriggerContext();

        return this.retainOutcome(triggers == null ? 0 : triggers.getOutcomeDisplay());
    }

    /**
     * Retains the first outcome screen presented to the local player, such as the outcome of a confirmed tick that the presentation sink takes
     * ({@link PresentationSink#presentOutcome}); a later one changes nothing.
     *
     * @param outcome the presented outcome: {@code 0} none, {@code 2} defeat screen, {@code 3} victory screen
     * @return the retained outcome
     */
    public int retainOutcome(int outcome) {
        if (this.localOutcome == 0 && outcome != 0) {
            this.localOutcome = outcome;
        }

        return this.localOutcome;
    }

    /**
     * Finds the result of the game for the local player ({@link LocalResult#decide}), whose slot ({@link #getLocalPlayer()}) stays the same when
     * the map changes the local player IDs of the interface.
     * <p>
     * The result of the last drop ({@link GameContext#getDisconnectResult()}) does not count in a multiplayer game that has a single human player
     * or uses the map settings.
     *
     * @param game the game
     * @return the local result
     */
    public @NotNull LocalResult findLocalResult(@NotNull Game game) {
        Player player = this.localPlayer < PlayerTable.PLAYABLE_PLAYER_SLOTS ? game.getPlayerTable().getPlayer(this.localPlayer) : null;
        int victoryState = player == null ? Player.VICTORY_STATE_NONE : player.getVictoryState();
        int disconnectResult = this.isDropCounted(game) ? game.getGameContext().getDisconnectResult() : 0;

        return LocalResult.decide(victoryState, this.isLocalObserver(), disconnectResult);
    }

    /**
     * Tests whether the result of a drop counts for the local result: always outside a multiplayer game, and in one with several human players
     * that does not use the map settings.
     */
    private boolean isDropCounted(@NotNull Game game) {
        ScrTriggerContext triggers = game.getTriggerContext();

        if (triggers == null || triggers.getMultiplayerSession() == 0) {
            return true;
        }

        int humans = 0;

        for (int playerId = 0; playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS; playerId++) {
            if (this.playerSlots.getSlot(playerId) != PlayerSlots.NO_SLOT) {
                humans++;
            }
        }

        return humans != 1 && !this.setup.isUseMapSettings();
    }

    /**
     * Writes the played game as a replay with chat records merged in frame order: the executed commands, in a session game those of the
     * confirmed ticks ({@link #recordConfirmedCommands}) with the frames up to the last confirmed tick ({@link #recordConfirmedFrames}). The
     * commands and chat lines are copied under the lock their appends take; another thread may write the replay while the game runs. A game
     * with a speed override ({@link MeleeGameSetup#getSpeedOverrideIndex}) keeps it in the replay's {@code XSPD} section, and a team game its
     * room slot races in the {@code XTSR} section ({@link #getTeamSlotRaces}), which its playback takes. The {@code XSAV} section holds the saved
     * game file a game loaded from a saved game starts from ({@link ReplayWriter#setSavedGame}) and the saves through the written frames
     * ({@link #recordSavePoint}, {@link ReplayWriter#setSavePoints}), which its playback starts from and saves at. The replay sections of the
     * started game ({@link Game#setReplaySection}) follow as mod sections ({@link ReplayWriter#addModSection}).
     *
     * @param frames      the number of completed frames; a session game writes at most those of its last confirmed tick
     * @param unixSeconds the save time for the {@code GCFG} block
     * @return the replay file bytes
     * @throws IllegalStateException if the sections may take more than a replay file holds
     */
    public byte @NotNull [] writeReplay(long frames, long unixSeconds) {
        byte[][] names = this.readNameBytes();
        List<ReplayCommand> recorded;
        List<ReplaySavePoint> saves = new ArrayList<>();
        long recordedFrames;

        synchronized (this.replayLock) {
            int chat = 0;

            recordedFrames = Math.min(frames, this.confirmedFrames);

            recorded = new ArrayList<>(this.recordedCommands.size() + this.chatRecords.size());

            for (ReplayCommand command : this.recordedCommands) {
                while (chat < this.chatRecords.size() && this.chatRecords.get(chat).getFrame() < command.getFrame()) {
                    recorded.add(this.chatRecords.get(chat++));
                }

                recorded.add(command);
            }

            recorded.addAll(this.chatRecords.subList(chat, this.chatRecords.size()));

            for (ReplaySavePoint point : this.savePoints) {
                if (point.getFrame() <= recordedFrames) {
                    saves.add(point);
                }
            }
        }

        ReplayWriter writer = new ReplayWriter(this.buildHeader(recordedFrames, false), ReplayWriter.encodeCommands(recorded),
                                               this.setup.getMapData(), ReplayWriter.encodeNames(names), new byte[ReplayWriter.SKIN_SIZE],
                                               this.getLimits(), ReplayWriter.CURRENT_FIX_FLAGS,
                                               PlayerColorRows.encodeCustomColors(this.setup.getResolvedCustomColors()),
                                               ReplayWriter.encodeVersionBlock(GameRulesVersion.CURRENT_BUILD, unixSeconds),
                                               this.setup.getSpeedOverrideIndex());
        int[] teamSlotRaces = this.getTeamSlotRaces();
        Game running = this.game;

        if (teamSlotRaces != null) {
            writer.setTeamSlotRaces(teamSlotRaces);
        }

        if (this.setup.getSavedGameStart() instanceof SaveGameFile start) {
            writer.setSavedGame(start.toByteArray());
        }

        writer.setSavePoints(saves);

        if (running != null) {
            for (Map.Entry<String, byte[]> section : running.getReplaySections().entrySet()) {
                writer.addModSection(section.getKey(), section.getValue());
            }
        }

        return writer.write();
    }

    /**
     * Reads the game's name table: the records' name bytes in slot order. Outside a game loaded from a saved game, a human's
     * entry holds its network name cut to the entry on whole characters ({@link TerminatedStringUtils#cutWholeCharacters}), as
     * the room names the slot of a network player; the other records keep their name bytes.
     *
     * @return the name bytes of every player slot
     */
    private byte @NotNull [] @NotNull [] readNameBytes() {
        byte[][] names = new byte[PlayerTable.PLAYER_SLOTS][];
        boolean lobbyNames = this.setup.getSavedHeader() == null;

        for (int slot = 0; slot < PlayerTable.PLAYER_SLOTS; slot++) {
            MeleeGameSetup.PlayerRecord record = this.records[slot];

            names[slot] = lobbyNames && record.getType() == PlayerTypes.HUMAN
                          ? TerminatedStringUtils.cutWholeCharacters(record.getNameBytes(), ReplayWriter.NAME_RECORD_SIZE)
                          : record.getNameBytes();
        }

        return names;
    }

    /**
     * Reads the observers' names of a network game in observer slot order, each cut to a name table entry on whole characters
     * ({@link TerminatedStringUtils#cutWholeCharacters}).
     *
     * @return the name bytes of every observer slot
     */
    private byte @NotNull [] @NotNull [] readObserverNameBytes() {
        byte[][] names = new byte[PlayerTable.OBSERVER_SLOTS][];

        for (int observer = 0; observer < PlayerTable.OBSERVER_SLOTS; observer++) {
            byte[] name = this.setup.getObserverName(PlayerTable.FIRST_OBSERVER_SLOT + observer).getBytes(StandardCharsets.UTF_8);

            names[observer] = TerminatedStringUtils.cutWholeCharacters(name, ReplayWriter.NAME_RECORD_SIZE);
        }

        return names;
    }

    /**
     * Builds the header of the resolved game setup, or updates the frame count, the seed and the saved flag of a retained saved-game header. A
     * network game's header holds its start command ({@link ReplayHeaderBuilder#setStartCommand}). The records'
     * names are the single-byte conversion of a written replay's header, except that the header of the game's start holds
     * the game's player table, where a computer's record keeps its nation name's bytes
     * ({@link ReplayHeaderBuilder#setPlayerTableName}) and a human's record its UTF-8 network name cut on whole characters
     * ({@link ReplayHeaderBuilder#setPlayerTableNetworkName}). Every record names its own slot; the game start gives a team
     * game's humans their team leader's slot. The counters hold the game information's present player count and created
     * flag ({@link MeleeGameSetup#getPlayersCurrent}, {@link MeleeGameSetup#isJoinedGame}), and the melee unit flags those of
     * the map in every game type ({@link MeleeGameSetup#getMeleeUnitPlayers}).
     *
     * @param frames      the frame count the header stores
     * @param playerTable whether the header holds the game's player table (the header of the game's start)
     * @return the header bytes
     */
    private byte @NotNull [] buildHeader(long frames, boolean playerTable) {
        byte[] savedHeader = this.setup.getSavedHeader();

        if (savedHeader != null) {
            ByteBuffer fields = ByteBuffer.wrap(savedHeader).order(ByteOrder.LITTLE_ENDIAN);

            fields.putInt(ReplayHeaderBuilder.FRAMES_OFFSET, (int) frames);
            fields.putInt(ReplayHeaderBuilder.SEED_OFFSET, this.seed);
            fields.put(ReplayHeaderBuilder.SAVED_FLAG_OFFSET, (byte) HEADER_SAVED_FLAG);

            if (this.setup.isNetwork()) {
                fields.put(ReplayHeaderBuilder.START_COMMAND_OFFSET, (byte) ReplayCommandIds.SAVED_DATA);
                fields.put(ReplayHeaderBuilder.START_SLOTS_OFFSET, this.startSlots);
            }

            return savedHeader;
        }

        int gameState = this.setup.isJoinedGame() ? HEADER_JOINED_GAME_STATE : HEADER_CREATED_GAME_STATE;

        // The host name field holds a network game's name or a single-player game's human, the game name field a network
        // game's human; each text field is written once.
        String gameName = this.setup.getNetworkGameName();
        ReplayHeaderBuilder header = new ReplayHeaderBuilder()
                .setEngine(this.setup.isExpansion() ? HEADER_ENGINE_BROOD_WAR : HEADER_ENGINE_STARCRAFT)
                .setFrames(frames)
                .setCampaignMission(this.setup.getCampaignMission())
                .setSeed(this.seed)
                .setHostName(gameName != null ? gameName : this.setup.getHumanName())
                .setMapSize(this.setup.getMap().getWidth(), this.setup.getMap().getHeight())
                .setCounts(this.setup.getPlayersCurrent(), this.setup.getStartSlots().size(), this.setup.getSpeed(), gameState)
                .setGameType(this.setup.getGameType(), this.setup.getSubType())
                .setTileset(this.setup.getMap().getTileset(), HEADER_SAVED_FLAG, HEADER_COMPUTER_COUNT)
                .setNames(gameName != null ? this.setup.getHumanName() : "", this.setup.getScenarioName())
                .setGameOptions(this.setup.getTemplate().encode())
                .setColors(this.colors)
                .setMeleeUnitPlayers(this.setup.getMeleeUnitPlayers());

        if (gameName != null) {
            header.setTurnRate(this.setup.getNetworkTurnRate());
        }

        if (this.setup.isNetwork()) {
            header.setStartCommand(ReplayCommandIds.SAVED_DATA, this.startSlots);
        }

        for (int slot = 0; slot < PlayerTable.PLAYER_SLOTS; slot++) {
            MeleeGameSetup.PlayerRecord record = this.records[slot];

            header.setPlayer(slot, slot, record.getPlayerId(), record.getType(), record.getRace(), record.getTeam(), record.getName());

            if (playerTable && record.getType() == PlayerTypes.COMPUTER) {
                header.setPlayerTableName(slot, record.getNameBytes());
            } else if (playerTable && record.getType() == PlayerTypes.HUMAN) {
                header.setPlayerTableNetworkName(slot, record.getNameBytes());
            }
        }

        return header.build();
    }
}
