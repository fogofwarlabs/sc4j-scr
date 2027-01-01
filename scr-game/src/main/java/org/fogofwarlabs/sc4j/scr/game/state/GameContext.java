package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.FileNameUtils;
import org.fogofwarlabs.sc4j.scr.core.TerminatedStringUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.player.ChatRecipients;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.HostButtonSets;
import org.fogofwarlabs.sc4j.scr.game.presentation.HostStatusTable;
import org.fogofwarlabs.sc4j.scr.game.session.DisconnectResult;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.GameStructureView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.NativeCodeConstants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Owns the parts of the game context and the host values of one game that no other simulation system owns: the game-start snapshots, the lobby
 * the game started from, the map file, the committed {@code stat_txt} table, the pool limits, the elapsed-time base, and the host tables that
 * EUD writes reach (code constants, button sets, the visible fog level, the last error string).
 * <p>
 * The engine game registers this system under {@link #KEY}. The state hash mixes the context values the later frames read, and the state
 * snapshot holds every value of the context: the values of this machine (the chat filter, mask and recipient, the music track, the console race,
 * the saved screens, the local relation table, the force names, the machine's bytes of the game information and the visible fog level) in its local
 * section ({@link #writeLocalSnapshot}), the others in its shared part.
 */
public final class GameContext implements GameSystem, StateHashContributor, SnapshotContributor, LocalSnapshotContributor {
    /**
     * The key of the game context of an SC:R game.
     */
    public static final @NotNull SystemKey<GameContext> KEY = SystemKey.of("scr-context", GameContext.class);

    /**
     * The size of the game context, the game structure a saved game keeps.
     */
    public static final int CONTEXT_SIZE = 0x17700;
    /**
     * The size of the map file path in the game context ({@code MAX_PATH}).
     */
    public static final int MAP_PATH_SIZE = 0x104;
    /**
     * The size of a force name in the game context, with its terminating zero.
     */
    public static final int FORCE_NAME_SIZE = 0x1E;
    /**
     * The size of the map title and of the next scenario name in the game context, with the terminating zero.
     */
    public static final int SCENARIO_NAME_SIZE = 0x20;
    /**
     * The pauses every player starts with ({@link #getContextPauses()}).
     */
    public static final int INITIAL_PAUSES = 3;
    /**
     * The offset of the game information block in the game header.
     */
    public static final int GAME_INFORMATION_OFFSET = 0x14;
    /**
     * The number of screens the local player saves and recalls ({@link #getSavedScreenX}).
     */
    public static final int SAVED_SCREEN_COUNT = 3;

    /**
     * The lobby color byte that names no color ({@link #getContextLobbyColors()}).
     */
    private static final int CONTEXT_LOBBY_COLOR_NONE = 0x16;
    /**
     * The game context offset of the chat receive filter WORD ({@link #getChatReceiveFilter()}).
     */
    private static final int CHAT_RECEIVE_FILTER_OFFSET = 0xE8;
    /**
     * The game context offset of the chat send mask WORD ({@link #getChatSendMask()}).
     */
    private static final int CHAT_SEND_MASK_OFFSET = 0xEA;
    /**
     * The game context offset of the game music track WORD.
     */
    private static final int MUSIC_TRACK_OFFSET = 0xEE;
    /**
     * The game context offset of the next scenario name.
     */
    private static final int NEXT_SCENARIO_OFFSET = 0x156;
    /**
     * The game context offset of the race choices of the custom game lobby: one byte per lobby row and one more.
     */
    private static final int RACE_CHOICES_OFFSET = 0x176;
    /**
     * The game context offset of the saved screens: the signed x and y WORDs of each ({@link #getSavedScreenX}).
     */
    private static final int SAVED_SCREENS_OFFSET = 0x180;
    /**
     * The game context offset of the map file path.
     */
    private static final int MAP_PATH_OFFSET = 0xC4C;
    /**
     * The game context offset of the map title.
     */
    private static final int MAP_TITLE_OFFSET = 0xD50;
    /**
     * The game context offset of the chat recipient BYTE ({@link #getChatRecipient()}).
     */
    private static final int CHAT_RECIPIENT_OFFSET = 0x2C70;
    /**
     * The game context offset of the disconnect result byte.
     */
    private static final int DISCONNECT_RESULT_OFFSET = 0x2C71;
    /**
     * The game context offset of the dropped player flags: one byte per network player ID.
     */
    private static final int DROPPED_PLAYERS_OFFSET = 0x2C72;
    /**
     * The game context offset of the local relation table: one byte per player ({@link #getLocalRelation}).
     */
    private static final int LOCAL_RELATIONS_OFFSET = 0x2C7A;
    /**
     * The game context offset of the force names: {@link #FORCE_NAME_SIZE} bytes per force.
     */
    private static final int FORCE_NAMES_OFFSET = 0xE4CC;
    /**
     * The game context offset of the map colors: one byte per playable slot.
     */
    private static final int MAP_COLORS_OFFSET = 0x10352;
    /**
     * The ranges of the game context that differ per machine, the offset and the length of each in ascending order: the chat receive filter and
     * send mask, the music track, which follows the local player's race, the console race, the saved screens, the chat recipient, the local relation
     * table and the force names, whose default is localized. The local section of a state snapshot holds them, and the shared part holds zeros in
     * their place.
     */
    private static final int @NotNull [] @NotNull [] LOCAL_RANGES = {{CHAT_RECEIVE_FILTER_OFFSET, Short.BYTES + Short.BYTES},
                                                                     {MUSIC_TRACK_OFFSET, Short.BYTES},
                                                                     {GameStructureView.CONSOLE_RACE_OFFSET, Byte.BYTES},
                                                                     {SAVED_SCREENS_OFFSET, SAVED_SCREEN_COUNT * Integer.BYTES},
                                                                     {CHAT_RECIPIENT_OFFSET, Byte.BYTES},
                                                                     {LOCAL_RELATIONS_OFFSET, PlayerTable.PLAYER_SLOTS},
                                                                     {FORCE_NAMES_OFFSET, PlayerTable.FORCE_COUNT * FORCE_NAME_SIZE}};
    /**
     * The ranges of the game header section that differ per machine, the offset and the length of each in ascending order: the engine byte, the
     * frame count and the campaign mission, which a game start leaves as the client process has them, the present player count, the byte that
     * tells a created game from a joined one, and the game name, which holds the local human of a network game. A state snapshot holds them as it
     * holds the {@link #LOCAL_RANGES}.
     */
    private static final int @NotNull [] @NotNull [] LOCAL_HEADER_RANGES = {
            {0, ReplayHeaderBuilder.START_COMMAND_OFFSET},
            {ReplayHeaderBuilder.PLAYERS_CURRENT_OFFSET, Byte.BYTES},
            {ReplayHeaderBuilder.GAME_STATE_OFFSET, Byte.BYTES},
            {ReplayHeaderBuilder.GAME_NAME_OFFSET, ReplayHeaderBuilder.GAME_NAME_SIZE}
    };
    /**
     * The size of the game information block, up to the player records of the game header.
     */
    private static final int GAME_INFORMATION_SIZE = ReplayHeaderBuilder.PLAYERS_OFFSET - GAME_INFORMATION_OFFSET;
    /**
     * The offset of the game options in the game information block, which run to its end.
     */
    private static final int GAME_INFORMATION_OPTIONS_OFFSET = ReplayHeaderBuilder.GAME_OPTIONS_OFFSET - GAME_INFORMATION_OFFSET;
    /**
     * The ranges of the game information block that differ per machine: those of the {@link #LOCAL_HEADER_RANGES} in the block.
     */
    private static final int @NotNull [] @NotNull [] LOCAL_INFORMATION_RANGES = {
            {ReplayHeaderBuilder.PLAYERS_CURRENT_OFFSET - GAME_INFORMATION_OFFSET, Byte.BYTES},
            {ReplayHeaderBuilder.GAME_STATE_OFFSET - GAME_INFORMATION_OFFSET, Byte.BYTES},
            {ReplayHeaderBuilder.GAME_NAME_OFFSET - GAME_INFORMATION_OFFSET, ReplayHeaderBuilder.GAME_NAME_SIZE}
    };
    /**
     * The zeros the shared state snapshot holds in place of a local range, as long as the longest one; never changed.
     */
    private static final byte @NotNull [] NO_LOCAL_VALUES = new byte[PlayerTable.FORCE_COUNT * FORCE_NAME_SIZE];
    /**
     * The default fog level of visible tiles.
     */
    private static final int DEFAULT_VISIBLE_FOG_LEVEL = 0x1F;
    /**
     * The value of {@link #contextTileset} while the context tileset is the map's tileset.
     */
    private static final int MAP_TILESET = -1;
    /**
     * The value of {@link #sessionPlayers} for a game without a network session: the local player alone.
     */
    private static final int LOCAL_SESSION = 1;
    /**
     * The mask of a WORD value.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The mask of a BYTE value.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Reads the bytes of a string of a {@code stat_txt} table in the {@code rez\stat_txt.tbl} layout (the string count, the string
     * offsets and the strings) from the string's start plus a skip up to the next {@code 0} byte, as {@link #getStatTextBytes} reads the
     * committed table.
     *
     * @param table the table bytes
     * @param id    the 1-based string ID
     * @param skip  the bytes to skip from the string's start
     * @return the bytes, or {@code null} for an ID outside the count
     */
    public static byte @Nullable [] readStatTextBytes(byte @NotNull [] table, int id, int skip) {
        if (table.length < Short.BYTES) {
            return null;
        }

        int count = LittleEndianUtils.readUnsigned16(table, 0);
        int entry = id * Short.BYTES;

        if (id < 1 || id > count || entry + 1 >= table.length) {
            return null;
        }

        int start = LittleEndianUtils.readUnsigned16(table, entry) + skip;
        int end = start;

        while (end < table.length && table[end] != 0) {
            end++;
        }

        return start >= table.length ? new byte[0] : Arrays.copyOfRange(table, start, end);
    }

    /**
     * Returns the bit of a session member: the bits {@code 0} to {@code 7} for the players, the bits after them for the observers.
     *
     * @param playerId the member's network player ID
     * @return the bit, or {@code 0} for an ID of no player and no observer
     */
    private static int getSessionPlayerBit(int playerId) {
        if (playerId >= 0 && playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return 1 << playerId;
        }

        int observer = playerId - PlayerTable.FIRST_OBSERVER_SLOT;

        return observer >= 0 && observer < PlayerTable.OBSERVER_SLOTS ? 1 << PlayerTable.PLAYABLE_PLAYER_SLOTS + observer : 0;
    }

    /**
     * Tests whether a byte of the game information block differs per machine.
     *
     * @param offset the byte offset in the block
     * @return {@code true} if the byte lies in one of the {@link #LOCAL_INFORMATION_RANGES}, {@code false} otherwise
     */
    private static boolean isLocalInformation(int offset) {
        for (int[] range : LOCAL_INFORMATION_RANGES) {
            if (offset >= range[0] && offset < range[0] + range[1]) {
                return true;
            }
        }

        return false;
    }

    /**
     * Writes values into the shared part of a state snapshot, with zeros in place of their local ranges.
     *
     * @param writer the writer of the snapshot
     * @param values the values
     * @param ranges the local ranges of the values, none longer than {@link #NO_LOCAL_VALUES}
     */
    private static void writeSharedValues(@NotNull StateSnapshotWriter writer, byte @NotNull [] values, int @NotNull [] @NotNull [] ranges) {
        int offset = 0;

        writer.writeInt(values.length);

        for (int[] range : ranges) {
            writer.writeByteRange(values, offset, range[0] - offset);
            writer.writeByteRange(NO_LOCAL_VALUES, 0, range[1]);

            offset = range[0] + range[1];
        }

        writer.writeByteRange(values, offset, values.length - offset);
    }

    /**
     * Writes the local ranges of values into the local section of a state snapshot.
     *
     * @param writer the writer of the snapshot
     * @param values the values
     * @param ranges the local ranges of the values
     */
    private static void writeLocalValues(@NotNull StateSnapshotWriter writer, byte @NotNull [] values, int @NotNull [] @NotNull [] ranges) {
        for (int[] range : ranges) {
            writer.writeByteRange(values, range[0], range[1]);
        }
    }


    private final @NotNull GameMap map;
    /**
     * The game whose options follow the game information, or {@code null} before the context is attached.
     */
    private @Nullable Game game;

    /**
     * The context tileset WORD once an EUD write replaced it, {@link #MAP_TILESET} while it is the map's.
     */
    private int contextTileset;
    /**
     * The game seed DWORD, set at the game start and by the AI script {@code set_randomseed}; the simulation does not read it.
     */
    private int gameSeed;

    private byte @Nullable [] gameHeaderSection;
    /**
     * The running game's game information block, which starts as the header's copy.
     */
    private byte @Nullable [] gameInformation;
    /**
     * The game structure's player forces and force flags at the start, or {@code null} when unknown.
     */
    private byte @Nullable [] forceSnapshot;
    /**
     * The seven pool limits the game started with ({@code LMTS}), in native field order.
     */
    private int @Nullable [] limits;

    /**
     * The elapsed seconds and the frame the elapsed time counts from: the game start, or the saved game's values.
     */
    private int elapsedSecondsBase;
    private int elapsedFrameBase;

    /**
     * The lobby a network game started from, as the game start copies it into the game context: the local lobby slot and
     * the lobby types and races of players 0..7, or {@code null} for a game whose final player records are its lobby.
     */
    private byte @Nullable [] lobbyTypes;
    private byte @Nullable [] lobbyRaces;
    private int roomSlot;

    /**
     * The members of the network session ({@link #setSessionPlayers}), one bit each ({@link #getSessionPlayerBit}).
     */
    private int sessionPlayers;

    /**
     * The twelve lobby color bytes of the game context.
     */
    private final byte @NotNull [] contextLobbyColors;
    /**
     * The pauses left of players 0..7 in the game context.
     */
    private final byte @NotNull [] contextPauses;
    /**
     * The bytes of the game context that no simulation object owns: the game-start snapshots, interface state, the map
     * path and title, the legacy save blocks and unused space. The EUD emulation serves them and a saved game keeps them,
     * both from this array.
     */
    private final byte @NotNull [] contextStorage;
    /**
     * Whether {@link #contextStorage} holds the game-start snapshots (taken once, or read from a saved game).
     */
    private boolean contextSnapshotsTaken;

    private byte @Nullable [] statTextTable;

    private byte @Nullable [] mapArchivePath;
    private byte @Nullable [] mapArchiveFile;

    private final @NotNull NativeCodeConstants codeConstants;

    private final @NotNull HostButtonSets hostButtonSets;
    private final @NotNull HostStatusTable hostStatusTable;
    /**
     * The minimap color BYTE of visible tiles; EUD writes change it.
     */
    private int visibleFogLevel;
    private byte @Nullable [] lastErrorBytes;

    /**
     * Receives the bytes the shared state snapshot holds in place of the local ranges ({@link #readSnapshot}).
     */
    private final byte @NotNull [] skippedValues;

    /**
     * Creates a {@link GameContext} instance for a new game.
     *
     * @param gameData the game data tables (the code constants of the installed executable), or {@code null} for a world without game data
     * @param map      the map (the default context tileset)
     */
    public GameContext(@Nullable GameData gameData, @NotNull GameMap map) {
        this.map  = map;
        this.game = null;

        this.contextTileset = MAP_TILESET;
        this.gameSeed       = 0;

        this.gameHeaderSection = null;
        this.gameInformation   = null;
        this.forceSnapshot     = null;
        this.limits            = null;

        this.elapsedSecondsBase = 0;
        this.elapsedFrameBase   = 0;

        this.lobbyTypes = null;
        this.lobbyRaces = null;
        this.roomSlot   = 0;

        this.sessionPlayers = LOCAL_SESSION;

        this.contextLobbyColors    = new byte[PlayerTable.PLAYER_SLOTS];
        this.contextPauses         = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.contextStorage        = new byte[CONTEXT_SIZE];
        this.contextSnapshotsTaken = false;

        this.statTextTable = null;

        this.mapArchivePath = null;
        this.mapArchiveFile = null;

        Arrays.fill(this.contextLobbyColors, (byte) CONTEXT_LOBBY_COLOR_NONE);
        Arrays.fill(this.contextPauses, (byte) INITIAL_PAUSES);

        this.codeConstants = new NativeCodeConstants();

        if (gameData != null) {
            this.codeConstants.copyFrom(gameData.getCodeConstants());
        }

        this.hostButtonSets  = new HostButtonSets();
        this.hostStatusTable = new HostStatusTable();
        this.visibleFogLevel = DEFAULT_VISIBLE_FOG_LEVEL;
        this.lastErrorBytes  = null;

        this.skippedValues = new byte[NO_LOCAL_VALUES.length];

        this.storeActivePlayerCount();
    }

    /**
     * Returns the tileset WORD of the game context: the map's tileset unless an EUD write replaced it. The iscript tile frame reads it; the
     * terrain tables stay those loaded for {@link GameMap#getTileset()}.
     *
     * @return the tileset WORD
     */
    public int getContextTileset() {
        return this.contextTileset < 0 ? this.map.getTileset() : this.contextTileset;
    }

    /**
     * Sets the tileset WORD of the game context, as an EUD write of the game data does.
     *
     * @param tileset the WORD in the low sixteen bits
     */
    public void setContextTileset(int tileset) {
        this.contextTileset = tileset & WORD_MASK;
    }

    /**
     * @return {@code true} if an EUD write replaced the context tileset, {@code false} otherwise
     */
    public boolean hasContextTilesetOverride() {
        return this.contextTileset >= 0;
    }

    /**
     * @return the game seed DWORD
     */
    public int getGameSeed() {
        return this.gameSeed;
    }

    /**
     * Sets the game seed DWORD, as the game start and the AI script {@code set_randomseed} do.
     *
     * @param seed the seed
     */
    public void setGameSeed(int seed) {
        this.gameSeed = seed;
    }

    /**
     * @return the in-memory replay header section ({@code 0x279} bytes), shared and mutable, or {@code null} when it is not known
     */
    public byte @Nullable [] getGameHeaderSection() {
        return this.gameHeaderSection;
    }

    /**
     * Sets the in-memory replay header section and starts the running game's game information ({@link #getGameInformation}) from its copy.
     *
     * @param gameHeaderSection the game header bytes, retained
     */
    public void setGameHeaderSection(byte @Nullable [] gameHeaderSection) {
        this.gameHeaderSection = gameHeaderSection;
        this.gameInformation   = gameHeaderSection == null
                                 ? null
                                 : Arrays.copyOfRange(gameHeaderSection, GAME_INFORMATION_OFFSET, GAME_INFORMATION_OFFSET + GAME_INFORMATION_SIZE);
    }

    /**
     * Returns the running game's game information block: the game header from offset {@value #GAME_INFORMATION_OFFSET} up to its player records,
     * with the values that the game changed since its start.
     *
     * @return the block, shared and mutable, or {@code null} without a game header
     */
    public byte @Nullable [] getGameInformation() {
        return this.gameInformation;
    }

    /**
     * @return the game type byte of the running game's game options, or {@code 0} without a game header
     */
    public int getGameType() {
        byte[] information = this.gameInformation;

        return information == null ? 0 : information[GAME_INFORMATION_OPTIONS_OFFSET] & BYTE_MASK;
    }

    /**
     * @return the eight player forces and four force flags the game started with, or {@code null} when the start did not provide them
     */
    public byte @Nullable [] getForceSnapshot() {
        return this.forceSnapshot;
    }

    /**
     * Sets the player forces and force flags the game started with.
     *
     * @param forceSnapshot the eight player forces and four force flags, retained, or {@code null}
     */
    public void setForceSnapshot(byte @Nullable [] forceSnapshot) {
        this.forceSnapshot = forceSnapshot;
    }

    /**
     * @return a copy of the seven pool limits the game started with, in native field order, or {@code null} when unknown
     */
    public int @Nullable [] getLimits() {
        return this.limits == null ? null : this.limits.clone();
    }

    /**
     * Sets the pool limits the game started with.
     *
     * @param limits the seven pool limits in native field order, copied
     */
    public void setLimits(int @NotNull [] limits) {
        this.limits = limits.clone();
    }

    /**
     * @return the elapsed seconds at {@link #getElapsedFrameBase()}: {@code 0}, or those of the saved game the game was loaded from
     */
    public int getElapsedSecondsBase() {
        return this.elapsedSecondsBase;
    }

    /**
     * @return the frame the elapsed time counts from
     */
    public int getElapsedFrameBase() {
        return this.elapsedFrameBase;
    }

    /**
     * Sets where the elapsed time counts from, as a load restores it.
     *
     * @param elapsedSecondsBase the elapsed seconds at the frame
     * @param elapsedFrameBase   the frame
     */
    public void setElapsedBase(int elapsedSecondsBase, int elapsedFrameBase) {
        this.elapsedSecondsBase = elapsedSecondsBase;
        this.elapsedFrameBase   = elapsedFrameBase;
    }

    /**
     * @return the lobby types of players 0..7 the network game started from (a copy), or {@code null}
     */
    public byte @Nullable [] getLobbyTypes() {
        return this.lobbyTypes == null ? null : this.lobbyTypes.clone();
    }

    /**
     * @return the lobby races of players 0..7 the network game started from (a copy), or {@code null}
     */
    public byte @Nullable [] getLobbyRaces() {
        return this.lobbyRaces == null ? null : this.lobbyRaces.clone();
    }

    /**
     * @return the local machine's room slot of the network game
     */
    public int getRoomSlot() {
        return this.roomSlot;
    }

    /**
     * Sets the lobby a network game starts from, which the game start copies into the game context.
     *
     * @param roomSlot   the local machine's room slot
     * @param lobbyTypes the lobby types of players 0..7, copied
     * @param lobbyRaces the lobby races of players 0..7, copied
     */
    public void setLobby(int roomSlot, byte @NotNull [] lobbyTypes, byte @NotNull [] lobbyRaces) {
        this.roomSlot   = roomSlot;
        this.lobbyTypes = lobbyTypes.clone();
        this.lobbyRaces = lobbyRaces.clone();
    }

    /**
     * @return the twelve lobby color bytes of the game context, shared and mutable: the EUD context tail serves and stores them
     */
    public byte @NotNull [] getContextLobbyColors() {
        return this.contextLobbyColors;
    }

    /**
     * Sets the lobby color bytes the game start leaves in the game context.
     *
     * @param lobbyColors the twelve bytes, copied
     * @throws IllegalArgumentException if there are not twelve bytes
     */
    public void setContextLobbyColors(byte @NotNull [] lobbyColors) {
        if (lobbyColors.length != PlayerTable.PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("The game context must hold {0} lobby colors, not {1}.",
                                                         PlayerTable.PLAYER_SLOTS, lobbyColors.length);
        }

        System.arraycopy(lobbyColors, 0, this.contextLobbyColors, 0, PlayerTable.PLAYER_SLOTS);
    }

    /**
     * @return the pauses left of players 0..7 in the game context, shared and mutable
     */
    public byte @NotNull [] getContextPauses() {
        return this.contextPauses;
    }

    /**
     * @return the game-context bytes no simulation object owns ({@link #CONTEXT_SIZE} bytes indexed by context offset), shared and mutable
     */
    public byte @NotNull [] getContextStorage() {
        return this.contextStorage;
    }

    /**
     * @return {@code true} if the context storage holds the game-start snapshots, {@code false} otherwise
     */
    public boolean hasContextSnapshots() {
        return this.contextSnapshotsTaken;
    }

    /**
     * Returns a player's entry of the local relation table, which the context storage keeps, so the EUD emulation and the
     * saved game serve it too.
     *
     * @param player the player from {@code 0} through {@code 11}
     * @return the relation of the player to the local player, the circle color of the player's units
     */
    public int getLocalRelation(int player) {
        return this.contextStorage[LOCAL_RELATIONS_OFFSET + player] & BYTE_MASK;
    }

    /**
     * Sets a player's entry of the local relation table.
     *
     * @param player   the player from {@code 0} through {@code 11}
     * @param relation the relation of the player to the local player
     */
    public void setLocalRelation(int player, int relation) {
        this.contextStorage[LOCAL_RELATIONS_OFFSET + player] = (byte) relation;
    }

    /**
     * Returns the console race the interface reads: the race of its error, rescue and alert sounds, its music and its gas icons. The game start sets
     * it; an EUD write or a saved game changes it.
     *
     * @return the console race, {@link ScrRaceIds#TERRAN} for a BYTE that names no playable race
     */
    public int getConsoleRace() {
        int race = this.contextStorage[GameStructureView.CONSOLE_RACE_OFFSET] & BYTE_MASK;

        return race > ScrRaceIds.PROTOSS ? ScrRaceIds.TERRAN : race;
    }

    /**
     * Sets the console race BYTE.
     *
     * @param race the race
     */
    public void setConsoleRace(int race) {
        this.contextStorage[GameStructureView.CONSOLE_RACE_OFFSET] = (byte) race;
    }

    /**
     * Returns the horizontal position of a saved screen, which the game start sets to the start screen and the local player saves and recalls.
     *
     * @param slot the saved screen, below {@link #SAVED_SCREEN_COUNT}
     * @return the signed left edge in map pixels
     */
    public int getSavedScreenX(int slot) {
        return (short) LittleEndianUtils.readUnsigned16(this.contextStorage, SAVED_SCREENS_OFFSET + slot * Integer.BYTES);
    }

    /**
     * Returns the vertical position of a saved screen ({@link #getSavedScreenX}).
     *
     * @param slot the saved screen, below {@link #SAVED_SCREEN_COUNT}
     * @return the signed top edge in map pixels
     */
    public int getSavedScreenY(int slot) {
        return (short) LittleEndianUtils.readUnsigned16(this.contextStorage, SAVED_SCREENS_OFFSET + slot * Integer.BYTES + Short.BYTES);
    }

    /**
     * Saves a screen position.
     *
     * @param slot    the saved screen, below {@link #SAVED_SCREEN_COUNT}
     * @param screenX the left edge in map pixels, whose low WORD is kept
     * @param screenY the top edge in map pixels, whose low WORD is kept
     */
    public void setSavedScreen(int slot, int screenX, int screenY) {
        int offset = SAVED_SCREENS_OFFSET + slot * Integer.BYTES;

        this.writeContextWord(offset, screenX);
        this.writeContextWord(offset + Short.BYTES, screenY);
    }

    /**
     * @return the chat recipient BYTE of the local player, a slot, a force or one of the recipients of {@link ChatRecipients}
     */
    public int getChatRecipient() {
        return this.contextStorage[CHAT_RECIPIENT_OFFSET] & BYTE_MASK;
    }

    /**
     * Sets the chat recipient BYTE of the local player.
     *
     * @param recipient the recipient in the low eight bits
     */
    public void setChatRecipient(int recipient) {
        this.contextStorage[CHAT_RECIPIENT_OFFSET] = (byte) recipient;
    }

    /**
     * @return the chat send mask WORD of the local player, the starting mask of a line to a single recipient
     */
    public int getChatSendMask() {
        return LittleEndianUtils.readUnsigned16(this.contextStorage, CHAT_SEND_MASK_OFFSET);
    }

    /**
     * Sets the chat send mask WORD of the local player.
     *
     * @param mask the mask in the low sixteen bits
     */
    public void setChatSendMask(int mask) {
        this.writeContextWord(CHAT_SEND_MASK_OFFSET, mask);
    }

    /**
     * @return the chat receive filter WORD of the local player, a bit for each sender whose chat is received
     */
    public int getChatReceiveFilter() {
        return LittleEndianUtils.readUnsigned16(this.contextStorage, CHAT_RECEIVE_FILTER_OFFSET);
    }

    /**
     * Sets the chat receive filter WORD of the local player.
     *
     * @param filter the filter in the low sixteen bits
     */
    public void setChatReceiveFilter(int filter) {
        this.writeContextWord(CHAT_RECEIVE_FILTER_OFFSET, filter);
    }

    private void writeContextWord(int offset, int value) {
        this.contextStorage[offset]     = (byte) value;
        this.contextStorage[offset + 1] = (byte) (value >>> Byte.SIZE);
    }

    /**
     * Returns the {@code stat_txt} string table the EUD emulation last committed, or {@code null} while the installed table is in effect.
     * The game's {@code stat_txt} texts read the committed table.
     *
     * @return a copy of the committed table bytes (the whole buffer), or {@code null}
     */
    public byte @Nullable [] getStatTextTable() {
        return this.statTextTable == null ? null : this.statTextTable.clone();
    }

    /**
     * @return {@code true} if the EUD emulation has committed a {@code stat_txt} table, {@code false} while the installed table is in effect
     */
    public boolean hasStatTextTable() {
        return this.statTextTable != null;
    }

    /**
     * Reads the bytes of the committed {@code stat_txt} table from a string's start plus a skip up to the next {@code 0}
     * byte: a button string is read as its hotkey byte, its type byte and the text from the pointer plus two, whatever the
     * type byte is.
     *
     * @param id   the 1-based string ID
     * @param skip the bytes to skip from the string's start
     * @return the bytes, or {@code null} while the installed table is in effect or for an ID outside the count
     */
    public byte @Nullable [] getStatTextBytes(int id, int skip) {
        byte[] table = this.statTextTable;

        return table == null ? null : readStatTextBytes(table, id, skip);
    }

    /**
     * Sets the committed {@code stat_txt} table, as the EUD emulation commits its buffer.
     *
     * @param statTextTable the buffer bytes, copied
     */
    public void setStatTextTable(byte @NotNull [] statTextTable) {
        this.statTextTable = statTextTable.clone();
    }

    /**
     * @return the path bytes of the file the game was loaded from (replay file or map file), or {@code null} when the game has no source file
     */
    public byte @Nullable [] getMapArchivePath() {
        return this.mapArchivePath;
    }

    /**
     * @return the bytes of the file the game was loaded from, or {@code null} when the game has no source file
     */
    public byte @Nullable [] getMapArchiveFile() {
        return this.mapArchiveFile;
    }

    /**
     * Returns whether the game lists its source file as a Storm archive: the path the game context holds
     * ({@link #setMapArchive}) is not empty and converts to a file name ({@link FileNameUtils#readFileName}), and the file
     * was read. A path whose cut splits a character does not convert, so it names no file.
     *
     * @return {@code true} if the source file is listed, {@code false} otherwise
     */
    public boolean hasMapArchiveFile() {
        int length = TerminatedStringUtils.getTextLength(this.contextStorage, MAP_PATH_OFFSET);

        return this.mapArchiveFile != null && length > 0 &&
               FileNameUtils.readFileName(Arrays.copyOfRange(this.contextStorage, MAP_PATH_OFFSET, MAP_PATH_OFFSET + length)) != null;
    }

    /**
     * Sets the file the game was loaded from: the replay file of replay playback, the map file of a live game. The path is also stored in
     * the game context, cut to a buffer of {@link #MAP_PATH_SIZE} bytes ({@link TerminatedStringUtils#putText}: at most 259 bytes and the
     * terminating zero); the EUD emulation builds its Storm archive list from it.
     *
     * @param path the path bytes, retained
     * @param file the file bytes, retained and not changed afterwards
     */
    public void setMapArchive(byte @Nullable [] path, byte @Nullable [] file) {
        this.mapArchivePath = path;
        this.mapArchiveFile = file;

        Arrays.fill(this.contextStorage, MAP_PATH_OFFSET, MAP_PATH_OFFSET + MAP_PATH_SIZE, (byte) 0);

        if (path != null) {
            TerminatedStringUtils.putText(path, 0, path.length, this.contextStorage, MAP_PATH_OFFSET, MAP_PATH_SIZE);
        }
    }

    /**
     * Sets the map title of the game context, cut to {@link #SCENARIO_NAME_SIZE} bytes with its terminating zero.
     *
     * @param title the title bytes of the map's scenario, empty for a map without a title
     */
    public void setMapTitle(byte @NotNull [] title) {
        this.storeText(title, MAP_TITLE_OFFSET);
    }

    /**
     * Returns the name of the scenario that follows this game, which the trigger action Set Next Scenario stores in the context storage and the
     * end of the game reads there.
     *
     * @return the name bytes before the terminating zero, empty without a next scenario
     */
    public byte @NotNull [] getNextScenario() {
        int length = TerminatedStringUtils.getTextLength(this.contextStorage, NEXT_SCENARIO_OFFSET);

        return Arrays.copyOfRange(this.contextStorage, NEXT_SCENARIO_OFFSET, NEXT_SCENARIO_OFFSET + length);
    }

    /**
     * Sets the name of the scenario that follows this game, cut to {@link #SCENARIO_NAME_SIZE} bytes with its terminating zero.
     *
     * @param name the name bytes
     */
    public void setNextScenario(byte @NotNull [] name) {
        this.storeText(name, NEXT_SCENARIO_OFFSET);
    }

    /**
     * Sets a force name of the game context, cut to whole characters within {@link #FORCE_NAME_SIZE} bytes with its terminating zero.
     *
     * @param force the force from {@code 0} through {@code 3}
     * @param name  the name bytes
     */
    public void setForceName(int force, byte @NotNull [] name) {
        TerminatedStringUtils.putWholeCharacters(name, 0, name.length, this.contextStorage, FORCE_NAMES_OFFSET + force * FORCE_NAME_SIZE,
                                                 FORCE_NAME_SIZE);
    }

    /**
     * Returns the map color of a slot, which the context storage keeps, so the EUD emulation and the saved game serve it too.
     *
     * @param slot the playable slot
     * @return the color the map's {@code COLR} section gave the slot, {@code 0} where the section left its color
     */
    public int getMapColor(int slot) {
        return this.contextStorage[MAP_COLORS_OFFSET + slot] & BYTE_MASK;
    }

    /**
     * Stores the colors a {@code COLR} section of the map gives the playable slots. A slot whose color is its own or names none of the twelve
     * color rows keeps its value ({@link PlayerColorRows#isMapColor}); a section of another size changes nothing.
     *
     * @param section the {@code COLR} section
     */
    public void applyMapColors(byte @NotNull [] section) {
        if (section.length != PlayerColorRows.MAP_COLORS_SIZE) {
            return;
        }

        for (int slot = 0; slot < section.length; slot++) {
            if (PlayerColorRows.isMapColor(slot, section[slot] & BYTE_MASK)) {
                this.contextStorage[MAP_COLORS_OFFSET + slot] = section[slot];
            }
        }
    }

    /**
     * Sets the race choices of the custom game lobby the game started from ({@link MeleeGameSetup#getRaceChoices()}); the byte after them holds no
     * choice.
     *
     * @param choices the race choice of each lobby row
     * @throws IllegalArgumentException if there are not eight choices
     */
    public void setRaceChoices(byte @NotNull [] choices) {
        if (choices.length != PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("The game context must hold {0} race choices, not {1}.",
                                                         PlayerTable.PLAYABLE_PLAYER_SLOTS, choices.length);
        }

        System.arraycopy(choices, 0, this.contextStorage, RACE_CHOICES_OFFSET, choices.length);

        this.contextStorage[RACE_CHOICES_OFFSET + choices.length] = MeleeGameSetup.NO_RACE_CHOICE;
    }

    /**
     * @return the first track of the game's music, or {@code 0} before the game start chose one
     */
    public int getMusicTrack() {
        return LittleEndianUtils.readUnsigned16(this.contextStorage, MUSIC_TRACK_OFFSET);
    }

    /**
     * Sets the first track of the game's music.
     *
     * @param track the track in the low sixteen bits
     */
    public void setMusicTrack(int track) {
        this.writeContextWord(MUSIC_TRACK_OFFSET, track);
    }

    /**
     * Sets the members of the network session the game starts with and stores their number ({@link #storeActivePlayerCount}).
     *
     * @param playerIds the network player IDs of the players and observers in the session
     */
    public void setSessionPlayers(int @NotNull [] playerIds) {
        this.sessionPlayers = 0;

        for (int playerId : playerIds) {
            this.sessionPlayers |= getSessionPlayerBit(playerId);
        }

        this.storeActivePlayerCount();
    }

    /**
     * Removes a member that left the network session. The active player count follows at the next stored departure
     * ({@link #storeActivePlayerCount}).
     *
     * @param playerId the member's network player ID
     */
    public void removeSessionPlayer(int playerId) {
        this.sessionPlayers &= ~getSessionPlayerBit(playerId);
    }

    /**
     * Tests whether a player is still in the network session.
     *
     * @param playerId the network player ID
     * @return {@code true} if the player is in the session, {@code false} otherwise
     */
    public boolean isSessionPlayer(int playerId) {
        return (this.sessionPlayers & getSessionPlayerBit(playerId)) != 0;
    }

    /**
     * Stores the number of session members, observers included, as the active player count of the game context. The game start and every
     * departure of a player store it.
     */
    public void storeActivePlayerCount() {
        this.contextStorage[GameStructureView.ACTIVE_PLAYER_COUNT_OFFSET] = (byte) Integer.bitCount(this.sessionPlayers);
    }

    /**
     * Records that a player was dropped from the session.
     *
     * @param playerId the network player ID from {@code 0} through {@code 7}; another ID records nothing
     */
    public void setPlayerDropped(int playerId) {
        if (playerId >= 0 && playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            this.contextStorage[DROPPED_PLAYERS_OFFSET + playerId] = 1;
        }
    }

    /**
     * Stores how the last drop of faulty session members ended.
     *
     * @param result the result
     */
    public void setDisconnectResult(@NotNull DisconnectResult result) {
        this.contextStorage[DISCONNECT_RESULT_OFFSET] = (byte) result.getValue();
    }

    /**
     * @return the unsigned value of the last drop's result ({@link DisconnectResult#getValue()}), {@code 0} for none
     */
    public int getDisconnectResult() {
        return Byte.toUnsignedInt(this.contextStorage[DISCONNECT_RESULT_OFFSET]);
    }

    /**
     * @return the type-7 code constants, unknown until loaded from the installed executable
     */
    public @NotNull NativeCodeConstants getCodeConstants() {
        return this.codeConstants;
    }

    /**
     * @return the game's button set table as the EUD emulation's commits leave it
     */
    public @NotNull HostButtonSets getHostButtonSets() {
        return this.hostButtonSets;
    }

    /**
     * @return the status panel table of the game, which the snapshot of the classic address space holds, not the snapshot of this context
     */
    public @NotNull HostStatusTable getHostStatusTable() {
        return this.hostStatusTable;
    }

    /**
     * @return the fog level of visible tiles (default {@code 0x1F}); explored tiles get half of it
     */
    public int getVisibleFogLevel() {
        return this.visibleFogLevel;
    }

    /**
     * Sets the fog level of visible tiles, as an EUD write does.
     *
     * @param value the BYTE in the low eight bits
     */
    public void setVisibleFogLevel(int value) {
        this.visibleFogLevel = value & BYTE_MASK;
    }

    /**
     * @return a copy of the bytes of the last error string, or {@code null} while its value is unknown
     */
    public byte @Nullable [] getLastErrorBytes() {
        return this.lastErrorBytes == null ? null : this.lastErrorBytes.clone();
    }

    /**
     * Sets the bytes of the last error string.
     *
     * @param error the bytes before the terminating zero, copied
     */
    public void setLastErrorBytes(byte @NotNull [] error) {
        this.lastErrorBytes = error.clone();
    }


    /**
     * Records that the context storage holds the game-start snapshots, taken by the EUD emulation or read from a saved game.
     */
    public void markContextSnapshotsTaken() {
        this.contextSnapshotsTaken = true;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Registers this system as a part of the game's state under the name of its key.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);

        game.addStateContributor(KEY.getName(), this, StateScope.SHARED);
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the context tileset an EUD write replaced, if one did, the next scenario name, and the offset and value of each game information byte
     * that changed since the game start. The full pass then mixes the changed game information bytes of this machine and the length of the last
     * error string ({@code -1} while its value is unknown) and its bytes; the shared pass leaves these out, as the machines of a game differ in
     * the former and only the status line reads the latter.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        if (this.hasContextTilesetOverride()) {
            hash.mix(this.contextTileset);
        }

        for (byte value : this.getNextScenario()) {
            hash.mix(value & BYTE_MASK);
        }

        this.mixGameInformation(hash, false);

        if (scope != StateScope.MACHINE) {
            return;
        }

        this.mixGameInformation(hash, true);

        byte[] error = this.lastErrorBytes;

        hash.mix(error == null ? -1 : error.length);

        if (error != null) {
            for (byte value : error) {
                hash.mix(Byte.toUnsignedInt(value));
            }
        }
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link org.fogofwarlabs.sc4j.engine.game.Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * The machine state is the changed game information of this machine and the last error string ({@link #contributeStateHash}).
     *
     * @return {@code true}
     */
    @Override
    public boolean hasMachineState() {
        return true;
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the values of the context in field order: the context tileset, the game seed, the game header section, the game information, the force
     * snapshot, the pool limits, the elapsed-time base, the lobby, the session members, the lobby colors, the pauses, the context storage, the
     * committed {@code stat_txt} table, the map file, the button sets and the last error string. Writing changes no state. The local values of the
     * header section, the game information and the context storage are zeros here; they and the visible fog level are written in the local section
     * ({@link #writeLocalSnapshot}). The {@code stat_txt} table and the map file do not change once set and are written as constant arrays
     * ({@link StateSnapshotWriter#writeConstantBytes}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.contextTileset);
        writer.writeInt(this.gameSeed);

        if (writer.writePresence(this.gameHeaderSection)) {
            writeSharedValues(writer, this.gameHeaderSection, LOCAL_HEADER_RANGES);
        }

        if (writer.writePresence(this.gameInformation)) {
            writeSharedValues(writer, this.gameInformation, LOCAL_INFORMATION_RANGES);
        }

        if (writer.writePresence(this.forceSnapshot)) {
            writer.writeBytes(this.forceSnapshot);
        }

        if (writer.writePresence(this.limits)) {
            writer.writeInts(this.limits);
        }

        writer.writeInt(this.elapsedSecondsBase);
        writer.writeInt(this.elapsedFrameBase);

        if (writer.writePresence(this.lobbyTypes)) {
            writer.writeBytes(this.lobbyTypes);
        }

        if (writer.writePresence(this.lobbyRaces)) {
            writer.writeBytes(this.lobbyRaces);
        }

        writer.writeInt(this.roomSlot);
        writer.writeInt(this.sessionPlayers);

        writer.writeBytes(this.contextLobbyColors);
        writer.writeBytes(this.contextPauses);

        writeSharedValues(writer, this.contextStorage, LOCAL_RANGES);

        writer.writeBoolean(this.contextSnapshotsTaken);

        if (writer.writePresence(this.statTextTable)) {
            writer.writeConstantBytes(this.statTextTable);
        }

        if (writer.writePresence(this.mapArchivePath)) {
            writer.writeBytes(this.mapArchivePath);
        }

        if (writer.writePresence(this.mapArchiveFile)) {
            writer.writeConstantBytes(this.mapArchiveFile);
        }

        this.hostButtonSets.writeSnapshot(writer);

        if (writer.writePresence(this.lastErrorBytes)) {
            writer.writeBytes(this.lastErrorBytes);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * The game header section, the game information and the force snapshot are restored in place; the local values keep theirs. The options of the
     * game follow the game information read back ({@link Game#updateGameSettings()}).
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.contextTileset = reader.readInt();
        this.gameSeed       = reader.readInt();

        this.gameHeaderSection = this.readPresentValues(reader, this.gameHeaderSection, ReplayHeaderBuilder.HEADER_SIZE, LOCAL_HEADER_RANGES);

        this.readGameInformation(reader);

        this.forceSnapshot = ScrSnapshotUtils.readByteArray(reader, this.forceSnapshot);
        this.limits        = reader.readBoolean() ? reader.readIntArray() : null;

        this.elapsedSecondsBase = reader.readInt();
        this.elapsedFrameBase   = reader.readInt();

        this.lobbyTypes = reader.readBoolean() ? reader.readByteArray() : null;
        this.lobbyRaces = reader.readBoolean() ? reader.readByteArray() : null;
        this.roomSlot   = reader.readInt();

        this.sessionPlayers = reader.readInt();

        reader.readBytes(this.contextLobbyColors);
        reader.readBytes(this.contextPauses);

        this.readSharedValues(reader, this.contextStorage, LOCAL_RANGES);

        this.contextSnapshotsTaken = reader.readBoolean();

        this.statTextTable = reader.readBoolean() ? reader.readConstantBytes() : null;

        this.mapArchivePath = reader.readBoolean() ? reader.readByteArray() : null;
        this.mapArchiveFile = reader.readBoolean() ? reader.readConstantBytes() : null;

        this.hostButtonSets.readSnapshot(reader);

        this.lastErrorBytes = reader.readBoolean() ? reader.readByteArray() : null;
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the chat receive filter, the chat send mask, the music track, the console race, the saved screens, the chat recipient, the local
     * relation table, the force names, the local fields of the game header section, those of the game information, and the visible fog level.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writeLocalValues(writer, this.contextStorage, LOCAL_RANGES);

        if (writer.writePresence(this.gameHeaderSection)) {
            writeLocalValues(writer, this.gameHeaderSection, LOCAL_HEADER_RANGES);
        }

        if (writer.writePresence(this.gameInformation)) {
            writeLocalValues(writer, this.gameInformation, LOCAL_INFORMATION_RANGES);
        }

        writer.writeInt(this.visibleFogLevel);
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.readLocalValues(reader, this.contextStorage, LOCAL_RANGES);

        if (reader.readBoolean()) {
            this.readLocalValues(reader, this.gameHeaderSection, LOCAL_HEADER_RANGES);
        }

        if (reader.readBoolean()) {
            this.readLocalValues(reader, this.gameInformation, LOCAL_INFORMATION_RANGES);
        }

        this.visibleFogLevel = reader.readInt();
    }

    /**
     * Reads the game information into the current block; its local bytes keep their values. Changed game options become those of the game
     * ({@link Game#updateGameSettings()}).
     */
    private void readGameInformation(@NotNull StateSnapshotReader reader) throws IOException {
        byte[] current = this.gameInformation;
        byte[] options = current == null ? null : Arrays.copyOfRange(current, GAME_INFORMATION_OPTIONS_OFFSET, GAME_INFORMATION_SIZE);
        byte[] information = this.readPresentValues(reader, current, GAME_INFORMATION_SIZE, LOCAL_INFORMATION_RANGES);

        this.gameInformation = information;

        if (this.game == null || information == null) {
            return;
        }

        if (!Arrays.equals(options, Arrays.copyOfRange(information, GAME_INFORMATION_OPTIONS_OFFSET, GAME_INFORMATION_SIZE))) {
            this.game.updateGameSettings();
        }
    }

    /**
     * Reads whether the snapshot holds values and the values written by {@link #writeSharedValues}, in place if there are current ones.
     *
     * @param reader  the reader of the snapshot
     * @param current the current values, or {@code null} without any
     * @param length  the length of the values
     * @param ranges  the local ranges of the values
     * @return the values, or {@code null} if the snapshot holds none
     * @throws IOException if the snapshot ends early or holds values of another length
     */
    private byte @Nullable [] readPresentValues(@NotNull StateSnapshotReader reader, byte @Nullable [] current, int length,
                                                int @NotNull [] @NotNull [] ranges) throws IOException {
        if (!reader.readBoolean()) {
            return null;
        }

        byte[] values = current == null ? new byte[length] : current;

        this.readSharedValues(reader, values, ranges);

        return values;
    }

    /**
     * Reads values written by {@link #writeSharedValues} in place; their local ranges keep their values.
     *
     * @param reader the reader of the snapshot
     * @param values the values
     * @param ranges the local ranges of the values
     * @throws IOException if the snapshot ends early or holds values of another length
     */
    private void readSharedValues(@NotNull StateSnapshotReader reader, byte @NotNull [] values, int @NotNull [] @NotNull [] ranges) throws IOException {
        int offset = 0;

        reader.readLength(values.length);

        for (int[] range : ranges) {
            reader.readByteRange(values, offset, range[0] - offset);
            reader.readByteRange(this.skippedValues, 0, range[1]);

            offset = range[0] + range[1];
        }

        reader.readByteRange(values, offset, values.length - offset);
    }

    /**
     * Reads the local ranges of values written by {@link #writeLocalValues} in place.
     *
     * @param reader the reader of the local section
     * @param values the values, or {@code null} to skip the ranges
     * @param ranges the local ranges of the values
     * @throws IOException if the local section ends early
     */
    private void readLocalValues(@NotNull StateSnapshotReader reader, byte @Nullable [] values, int @NotNull [] @NotNull [] ranges) throws IOException {
        for (int[] range : ranges) {
            reader.readByteRange(values != null ? values : this.skippedValues, values != null ? range[0] : 0, range[1]);
        }
    }

    /**
     * Mixes the offset and value of each game information byte that differs from the game header into the hash.
     *
     * @param hash  the hash being computed
     * @param local whether the bytes of this machine are mixed instead of the shared ones
     */
    private void mixGameInformation(@NotNull StateHash hash, boolean local) {
        byte[] header = this.gameHeaderSection;
        byte[] information = this.gameInformation;

        if (header == null || information == null) {
            return;
        }

        for (int offset = 0; offset < information.length; offset++) {
            if (information[offset] != header[GAME_INFORMATION_OFFSET + offset] && isLocalInformation(offset) == local) {
                hash.mix(offset).mix(information[offset] & BYTE_MASK);
            }
        }
    }

    /**
     * Stores a scenario text in the context storage, cut to {@link #SCENARIO_NAME_SIZE} bytes with its terminating zero.
     *
     * @param text   the text bytes
     * @param offset the game context offset of the text
     */
    private void storeText(byte @NotNull [] text, int offset) {
        TerminatedStringUtils.putText(text, 0, text.length, this.contextStorage, offset, SCENARIO_NAME_SIZE);
    }
}
