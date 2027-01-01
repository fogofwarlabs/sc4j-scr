package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameInformation;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.IntSupplier;

/**
 * Holds an SC:R game room on the engine lobby ({@link LobbyHost} or {@link LobbyGuest}) behind {@link ScrGameRoom}. The room's twelve slots
 * are the records of its lobby table ({@link ScrRoomTable}); a record names a member by its participant number. The room turns the lobby
 * screen's calls into room changes, which the host's {@link ScrRoomRules} check and resolve: a force request into {@link RoomChange#team},
 * a move to the observers into {@link RoomChange#observe()}, race and color requests into {@link RoomChange#faction} and
 * {@link RoomChange#color}, and the host's slot state changes and swaps into {@link RoomChange#slotState} and {@link RoomChange#swapSlots}.
 * <p>
 * The room's owner polls the lobby ({@link GameLobby#poll()}) and then updates the room ({@link #update()}). A room guest reads the room's
 * lobby table from the map once it has it. A member that joins or leaves adds a notice, a chat line of the lobby a chat line of the room; a
 * kick, a refused join, a map a guest cannot receive, a lost host and an unreachable peer become the lobby error, the host's leave and the
 * timeout.
 * <p>
 * The lobby's start begins the start countdown of the native lobby ({@link State#COUNTDOWN}): the room reaches {@link State#GAME}
 * {@value #COUNTDOWN_MILLISECONDS} ms on the room's clock after the first update that took the start.
 */
public final class EngineGameRoom implements ScrGameRoom {
    /**
     * The time of the start countdown: the countdown steps of the SC:R mod's native lobby at its least step interval.
     */
    public static final long COUNTDOWN_MILLISECONDS = (long) LanLobby.START_COUNTDOWN * LanLobby.STEP_INTERVAL;

    private static final @NotNull Logger LOGGER = Logger.of(EngineGameRoom.class);

    /**
     * Adds a notice of each member that joins or leaves a lobby, and the chat lines of the lobby, to a room.
     *
     * @param <A> the type of the network's addresses
     */
    private static final class RoomListener<A> implements LobbyListener<A> {
        private final @NotNull EngineGameRoom room;

        private RoomListener(@NotNull EngineGameRoom room) {
            this.room = room;
        }

        /**
         * Called when a member left the room, or was removed from it.
         *
         * @param room   the room without the member
         * @param member the member as it was in the room before
         */
        @Override
        public void onMemberLeft(@NotNull RoomState room, @NotNull RoomMember member) {
            this.room.addNotice(Notice.Kind.LEFT, member);
        }

        /**
         * Called when a member joined the room.
         *
         * @param room   the room with the member
         * @param member the member
         */
        @Override
        public void onMemberJoined(@NotNull RoomState room, @NotNull RoomMember member) {
            this.room.addNotice(Notice.Kind.JOINED, member);
        }

        /**
         * Called when this machine received a chat line of the room, its own included.
         *
         * @param line the chat line
         */
        @Override
        public void onChatLine(@NotNull RoomChatLine line) {
            this.room.chats.add(new Chat(line.getPeer().getNumber(), line.getText()));
        }
    }

    /**
     * Creates an {@link EngineGameRoom} instance of a hosted room.
     *
     * @param lobby      the host's lobby, opened with the rules of the lobby table ({@link ScrRoomRules})
     * @param clock      the clock of the start countdown
     * @param table      the lobby table of the room's map and game options
     * @param seedSource the source of the game seed at the start
     * @return the created {@link EngineGameRoom} instance
     */
    public static @NotNull EngineGameRoom createHost(@NotNull LobbyHost<?> lobby, @NotNull NetworkClock clock,
                                                     @NotNull ScrRoomTable table, @NotNull IntSupplier seedSource) {
        return create(lobby, clock, lobby, null, false, seedSource, table);
    }

    /**
     * Creates an {@link EngineGameRoom} instance of a joined room.
     *
     * @param lobby                 the guest's lobby
     * @param clock                 the clock of the start countdown
     * @param maps                  the maps of this machine, which read the room's map once it is here
     * @param computersInHumanSlots {@code true} if the host may give computers the slots a Use Map Settings map leaves to humans, {@code false} otherwise
     * @return the created {@link EngineGameRoom} instance
     */
    public static @NotNull EngineGameRoom createGuest(@NotNull LobbyGuest<?> lobby, @NotNull NetworkClock clock,
                                                      @NotNull ScrLobbyMaps maps, boolean computersInHumanSlots) {
        return create(lobby, clock, null, maps, computersInHumanSlots, () -> 0, ScrRoomTable.createUnknown(RoomGameOptions.MELEE));
    }

    /**
     * Creates a room and adds its listener to the lobby.
     */
    private static <A> @NotNull EngineGameRoom create(@NotNull GameLobby<A> lobby, @NotNull NetworkClock clock,
                                                      @Nullable LobbyHost<?> host, @Nullable ScrLobbyMaps maps,
                                                      boolean computersInHumanSlots, @NotNull IntSupplier seedSource,
                                                      @NotNull ScrRoomTable table) {
        EngineGameRoom room = new EngineGameRoom(lobby, clock, host, maps, computersInHumanSlots, seedSource, table);

        lobby.addListener(new RoomListener<>(room));

        return room;
    }


    /**
     * Gives the lobby error of a refused join.
     */
    private static @NotNull LobbyError getRefusalError(@Nullable JoinRefusal refusal) {
        if (refusal == null) {
            return LobbyError.UNJOINABLE;
        }

        return switch (refusal) {
            case ROOM_FULL -> LobbyError.SLOT_CLOSED;
            case GAME_STARTED, WRONG_PASSWORD -> LobbyError.UNJOINABLE;
            default -> LobbyError.VERSION_MISMATCH;
        };
    }

    /**
     * Finds a member of a room by its participant number.
     */
    private static @Nullable RoomMember findMember(@NotNull RoomState room, int number) {
        for (RoomMember member : room.getMembers()) {
            if (member.getPeer().getNumber() == number) {
                return member;
            }
        }

        return null;
    }


    private final @NotNull GameLobby<?> lobby;
    private final @NotNull NetworkClock clock;
    private final @Nullable LobbyHost<?> host;
    private final @Nullable ScrLobbyMaps maps;
    private final boolean computersInHumanSlots;
    private @NotNull IntSupplier seedSource;

    private @NotNull ScrRoomTable table;
    private boolean roomReceived;
    private @NotNull LobbyTable lobbyTable;

    private final @NotNull Deque<@NotNull Chat> chats;
    private final @NotNull Deque<@NotNull Notice> notices;

    private boolean countdownStarted;
    private long countdownStartMillis;
    private boolean countdownComplete;

    private boolean timedOut;
    private boolean left;
    private boolean hostLeft;
    private @Nullable LobbyError lobbyError;

    private EngineGameRoom(@NotNull GameLobby<?> lobby, @NotNull NetworkClock clock,
                           @Nullable LobbyHost<?> host, @Nullable ScrLobbyMaps maps,
                           boolean computersInHumanSlots, @NotNull IntSupplier seedSource,
                           @NotNull ScrRoomTable table) {
        RoomState current = lobby.findRoom();

        this.lobby                 = lobby;
        this.clock                 = clock;
        this.host                  = host;
        this.maps                  = maps;
        this.computersInHumanSlots = computersInHumanSlots;
        this.seedSource            = seedSource;

        this.table        = table;
        this.roomReceived = false;
        this.lobbyTable   = current == null ? LobbyTable.createEmpty() : table.createTable(current);

        this.chats   = new ArrayDeque<>();
        this.notices = new ArrayDeque<>();

        this.countdownStarted     = false;
        this.countdownStartMillis = 0L;
        this.countdownComplete    = false;

        this.timedOut   = false;
        this.left       = false;
        this.hostLeft   = false;
        this.lobbyError = null;
    }

    /**
     * @return the room's lobby, the host's or the guest's
     */
    public @NotNull GameLobby<?> getLobby() {
        return this.lobby;
    }

    /**
     * @return the lobby table of the room's map and game options; of no map while a guest does not have the map
     */
    public @NotNull ScrRoomTable getTable() {
        return this.table;
    }

    /**
     * @param index the record index, {@code 0..11} ({@code 8..11} are the observer slots {@code 0x80..0x83})
     * @return the room slot's record, which names a member by its participant number
     */
    @Override
    public @NotNull MeleeGameSetup.PlayerRecord getRecord(int index) {
        return this.lobbyTable.getRecord(index);
    }

    /**
     * @param player the player id, the member's participant number
     * @return the record index of the slot the player holds, {@code -1} when it holds none
     */
    @Override
    public int getPlayerSlot(int player) {
        for (int index = 0; index < LobbyTable.RECORDS; index++) {
            MeleeGameSetup.PlayerRecord record = this.lobbyTable.getRecord(index);
            int type = record.getType();

            if ((type == PlayerTypes.HUMAN || type == LobbyTable.TYPE_OBSERVER) && record.getPlayerId() == player) {
                return index;
            }
        }

        return -1;
    }

    /**
     * @return the record index of the slot the local player holds, {@code -1} when it holds none
     */
    @Override
    public int getLocalPlayerSlot() {
        RoomMember member = this.lobby.findLocalMember();

        return member == null ? -1 : this.getPlayerSlot(member.getPeer().getNumber());
    }

    /**
     * @param playerId the player id, the member's participant number
     * @return {@code true} if the player is this machine's player, {@code false} otherwise
     */
    @Override
    public boolean isLocalPlayer(int playerId) {
        RoomMember member = this.lobby.findLocalMember();

        return member != null && member.getPeer().getNumber() == playerId;
    }

    /**
     * @return the room state: {@link State#COUNTDOWN} from the game start until the start countdown ran out, {@link State#GAME} after it, {@link State#JOINING} until the room arrived, else {@link State#LOBBY}
     */
    @Override
    public @NotNull State getState() {
        if (this.lobby.findStart() != null) {
            return this.countdownComplete ? State.GAME : State.COUNTDOWN;
        }

        return this.lobby.findRoom() == null ? State.JOINING : State.LOBBY;
    }

    /**
     * @return the time of the start countdown in milliseconds, without the time the network adds
     * @implSpec Returns {@value #COUNTDOWN_MILLISECONDS}.
     */
    @Override
    public long getStartCountdownMillis() {
        return COUNTDOWN_MILLISECONDS;
    }

    /**
     * @return {@code true} if the room timed out, {@code false} otherwise
     */
    @Override
    public boolean isTimedOut() {
        return this.timedOut;
    }

    /**
     * @return {@code true} if the room's timeout made the local player leave the game, {@code false} otherwise
     */
    @Override
    public boolean hasLeft() {
        return this.left;
    }

    /**
     * @return {@code true} if the host left or was dropped, {@code false} otherwise
     */
    @Override
    public boolean hasHostLeft() {
        return this.hostLeft;
    }

    /**
     * @return the lobby error that ended the room for this client, or {@code null} while none occurred
     */
    @Override
    public @Nullable LobbyError getLobbyError() {
        return this.lobbyError;
    }

    /**
     * @return the game options of the room
     */
    @Override
    public @NotNull RoomGameOptions getOptions() {
        return this.table.getOptions();
    }

    /**
     * @return {@code null}: a room on the engine lobby plays new games only
     */
    @Override
    public @Nullable SaveGameInformation getSavedGame() {
        return null;
    }

    /**
     * @param force the force, {@code 0..3}
     * @return the force name the map gives, empty when the map names none or nothing arrived (the caller then uses {@code strFORCE1..4})
     */
    @Override
    public @NotNull String getForceName(int force) {
        return this.table.getForceName(force);
    }

    /**
     * Returns a player's map download percent: the member's map progress.
     *
     * @param player the player id, the member's participant number
     * @return the player's map download percent, {@code -1} if none arrived
     */
    @Override
    public int getDownloadPercent(int player) {
        RoomState current = this.lobby.findRoom();
        RoomMember member = current == null ? null : findMember(current, player);

        if (member == null || member.getMapState() == LobbyMapState.UNKNOWN) {
            return -1;
        }

        return member.getMapState() == LobbyMapState.PRESENT ? RoomMember.COMPLETE_MAP_PROGRESS : member.getMapProgress();
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return the slot's color; {@link LobbyTable#COLOR_DEFAULT} when none was chosen
     */
    @Override
    public int getColor(int slot) {
        return this.lobbyTable.getColor(slot);
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map fixes the slot's color, {@code false} otherwise
     */
    @Override
    public boolean isColorLocked(int slot) {
        return this.lobbyTable.isColorLocked(slot);
    }

    /**
     * Checks whether a slot may take a color ({@link LobbyTable#isColorAvailable}).
     *
     * @param color the color, {@code 0..}{@link LobbyTable#COLOR_DEFAULT}
     * @param slot  the slot, {@code 0..7}
     * @return {@code true} if the slot may take the color, {@code false} otherwise
     */
    @Override
    public boolean isColorAvailable(int color, int slot) {
        return this.lobbyTable.isColorAvailable(color, slot);
    }

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map lets the slot's player choose the race, {@code false} otherwise
     */
    @Override
    public boolean isRaceSelectable(int slot) {
        return this.lobbyTable.isRaceSelectable(slot);
    }

    /**
     * @param index the record index
     * @return {@code true} if the map and the game type give the slot to a player, whoever holds it now, {@code false} otherwise
     */
    @Override
    public boolean isPlayerSlot(int index) {
        return this.lobbyTable.isPlayerSlot(index);
    }

    /**
     * Checks whether the host may set a player slot to a computer by the game type and the map ({@link LobbyTable#isComputerSlotAllowed}).
     *
     * @param index the record index
     * @return {@code true} if the slot may hold a computer, {@code false} otherwise
     */
    @Override
    public boolean isComputerSlotAllowed(int index) {
        return this.lobbyTable.isComputerSlotAllowed(this.getOptions(), index);
    }

    /**
     * Checks whether the host has sent every change of the room slots to the other players. The game can start before a pending change is sent,
     * and a player that did not receive its slot cannot start the game.
     *
     * @return {@code true} if no change of the room slots is pending, {@code false} otherwise
     * @implSpec Always {@code true}: the engine's room sends the changes and the start in the order in which the host makes them.
     */
    @Override
    public boolean areSlotsSent() {
        return true;
    }

    /**
     * Checks whether the host waits for a swap ({@link #swapSlots}), which changes the room slots only when it is executed, or holds a room slot
     * back from joining players because of a join, a move or a swap.
     *
     * @return {@code true} if a swap or a change of a room slot is pending, {@code false} otherwise
     * @implSpec Always {@code false}: the engine's room applies a change at once.
     */
    @Override
    public boolean hasPendingSlots() {
        return false;
    }

    /**
     * Checks the host's map transfer for the room's start.
     *
     * @return {@code true} if every member has the map, {@code false} otherwise
     */
    @Override
    public boolean isMapTransferComplete() {
        RoomState current = this.lobby.findRoom();

        if (current == null) {
            return false;
        }

        for (RoomMember member : current.getMembers()) {
            if (member.getMapState() != LobbyMapState.PRESENT) {
                return false;
            }
        }

        return true;
    }


    /**
     * Sets the source of the seed of the game that this room starts as host.
     *
     * @param seedSource the source, called once at the start of the game
     */
    @Override
    public void setSeedSource(@NotNull IntSupplier seedSource) {
        this.seedSource = seedSource;
    }

    /**
     * Asks for another race for a slot; the host checks and applies the request. Zerg, Terran and Protoss name their faction, Random and the
     * selectable race none.
     *
     * @param slot the slot {@code 0..7}, or {@link LanLobby#OWN_SLOT}
     * @param race the race byte
     */
    @Override
    public void changeRace(int slot, int race) {
        RoomSlot target = this.findSlot(slot == LanLobby.OWN_SLOT ? this.getLocalPlayerSlot() : slot);
        Faction faction = ScrRoomTable.findFaction(race);

        if (target != null && (faction != null || race == ScrRaceIds.RANDOM || race == LobbyResolution.SELECTABLE_RACE)) {
            this.request(RoomChange.faction(target, faction));
        }
    }

    /**
     * Asks for another color for a slot; the host checks and applies the request.
     *
     * @param slot  the slot {@code 0..7}, or {@link LanLobby#OWN_SLOT}
     * @param color the color, {@code 0..}{@link LobbyTable#COLOR_DEFAULT}
     */
    @Override
    public void changeColor(int slot, int color) {
        RoomSlot target = this.findSlot(slot == LanLobby.OWN_SLOT ? this.getLocalPlayerSlot() : slot);

        if (target != null) {
            this.request(RoomChange.color(target, color));
        }
    }

    /**
     * Asks to move the local player into a force or team.
     *
     * @param force the force or team, {@code 1..4}
     */
    @Override
    public void requestForce(int force) {
        RoomSlot own = this.findSlot(this.getLocalPlayerSlot());

        if (own != null) {
            this.request(RoomChange.team(own, Team.of(force)));
        }
    }

    /**
     * Asks to move the local player to the observers; only from a player slot.
     */
    @Override
    public void requestObserver() {
        int own = this.getLocalPlayerSlot();

        if (own >= 0 && own < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            this.request(RoomChange.observe());
        }
    }

    /**
     * Sets a slot open, closed or to a computer as the host; a player in the slot is kicked first. Nothing for the host's own slot or a slot
     * already in that state.
     *
     * @param index the record index
     * @param state {@link LobbyTable#SLOT_COMPUTER}, {@link LobbyTable#SLOT_OPEN} or {@link LobbyTable#SLOT_CLOSED}
     * @return {@code true} if the host applied the change, {@code false} otherwise
     */
    @Override
    public boolean setSlotState(int index, int state) {
        RoomSlot slot = this.findSlot(index);

        if (this.host == null || slot == null || index == this.getLocalPlayerSlot() || state < LobbyTable.SLOT_COMPUTER ||
            state > LobbyTable.SLOT_CLOSED || index >= PlayerTable.PLAYABLE_PLAYER_SLOTS && state == LobbyTable.SLOT_COMPUTER ||
            this.lobbyTable.getRecord(index).getType() == LobbyTable.getSlotType(index, state)) {
            return false;
        }

        if (slot.findMember() != null) {
            this.boot(index, false);
        }

        RoomSlot freed = this.findSlot(index);
        SlotState changed = switch (state) {
            case LobbyTable.SLOT_COMPUTER -> SlotState.COMPUTER;
            case LobbyTable.SLOT_OPEN -> SlotState.OPEN;
            default -> SlotState.CLOSED;
        };

        return freed != null && this.request(RoomChange.slotState(freed, changed));
    }

    /**
     * Removes the member of a slot from the room as the host; not the host's own slot. The engine lobby keeps no ban list: a banned member is
     * removed like a booted one.
     *
     * @param index the record index
     * @param ban   whether the player is banned
     * @return {@code true} if a member was removed, {@code false} otherwise
     */
    @Override
    public boolean boot(int index, boolean ban) {
        LobbyHost<?> lobbyHost = this.host;
        RoomSlot slot = this.findSlot(index);
        LockstepPeer peer = slot == null ? null : slot.findMember();

        if (lobbyHost == null || peer == null || index == this.getLocalPlayerSlot()) {
            return false;
        }

        try {
            boolean removed = lobbyHost.kick(peer);

            this.updateRoom();

            return removed;
        } catch (IOException exception) {
            LOGGER.warning("ENGINE ROOM: the member {0} cannot be removed: {1}", peer.getNumber(), exception.getMessage());

            return false;
        }
    }

    /**
     * Swaps two slots as the host.
     *
     * @param from the first record index
     * @param to   the second record index
     */
    @Override
    public void swapSlots(int from, int to) {
        RoomSlot first = this.findSlot(from);
        RoomSlot second = this.findSlot(to);

        if (this.host != null && first != null && second != null && from != to) {
            this.request(RoomChange.swapSlots(first, second));
        }
    }

    /**
     * Starts the game as the host when the room is ready ({@link LobbyHost#isReadyToStart()}): every member has the map, holds a slot and
     * reaches the others; the seed comes from the room's seed source. A start that fails is logged and the room stays open.
     *
     * @return {@code true} if the game started, {@code false} otherwise
     */
    @Override
    public boolean startGame() {
        LobbyHost<?> lobbyHost = this.host;

        if (lobbyHost == null || this.getState() != State.LOBBY || !lobbyHost.isReadyToStart()) {
            return false;
        }

        try {
            lobbyHost.start(this.seedSource.getAsInt());

            return true;
        } catch (IOException | RuntimeException exception) {
            LOGGER.exception(LogLevel.WARNING, exception, "ENGINE ROOM: the game cannot start");

            return false;
        }
    }


    /**
     * Sends a chat line to every player; a text of more than {@value #CHAT_LIMIT} bytes with its NUL is not sent.
     *
     * @param text the text
     * @return {@code true} if the text fits and was sent, {@code false} otherwise
     */
    @Override
    public boolean sendChat(@NotNull String text) {
        if (text.getBytes(StandardCharsets.UTF_8).length + 1 > CHAT_LIMIT) {
            return false;
        }

        try {
            this.lobby.sendChat(text);

            return true;
        } catch (IOException exception) {
            LOGGER.warning("ENGINE ROOM: the chat line cannot be sent: {0}", exception.getMessage());

            return false;
        }
    }

    /**
     * Returns the next received chat line.
     *
     * @return the next received chat line, or {@code null}
     */
    @Override
    public @Nullable Chat pollChat() {
        return this.chats.poll();
    }

    /**
     * Returns the next room notice.
     *
     * @return the next room notice, or {@code null}
     */
    @Override
    public @Nullable Notice pollNotice() {
        return this.notices.poll();
    }


    /**
     * Ends the room for this client with a lobby error that does not come from the lobby's failure, such as a failure of the room's network:
     * {@link #getLobbyError()} returns it from then on, and a later failure of the lobby does not replace it.
     *
     * @param error the lobby error
     */
    public void end(@NotNull LobbyError error) {
        this.lobbyError = error;
    }

    /**
     * Updates the room after its owner polled the lobby: reads the lobby's room, the lobby table of a guest once the map is here, the lobby's
     * failure and a map the guest cannot receive, and runs the start countdown.
     */
    public void update() {
        this.updateRoom();
        this.readFailure();
        this.readMapFailure();
        this.countDown();
    }

    /**
     * Runs the start countdown: it begins at the first update that takes the lobby's start and ends {@value #COUNTDOWN_MILLISECONDS} ms later.
     */
    private void countDown() {
        if (this.lobby.findStart() == null || this.countdownComplete) {
            return;
        }

        long now = this.clock.getMillis();

        if (!this.countdownStarted) {
            this.countdownStarted     = true;
            this.countdownStartMillis = now;
        }

        this.countdownComplete = now - this.countdownStartMillis >= COUNTDOWN_MILLISECONDS;
    }

    /**
     * Reads the lobby's room: the guest's lobby table and the records.
     */
    private void updateRoom() {
        RoomState current = this.lobby.findRoom();

        if (current == null) {
            return;
        }

        if (this.host == null) {
            this.readTable(current);
        }

        this.roomReceived = true;
        this.lobbyTable   = this.table.createTable(current);
    }

    /**
     * Reads a guest's lobby table: of the room's game options while the map is not here, of the map once it is.
     */
    private void readTable(@NotNull RoomState current) {
        ScrLobbyMaps lobbyMaps = this.maps;
        RoomMember local = this.lobby.findLocalMember();
        RoomGameOptions options = ScrLobbyOptions.read(current.getOptions()).getGameOptions();

        if (!this.roomReceived) {
            this.table = ScrRoomTable.createUnknown(options);
        }

        if (this.table.isMapKnown() || lobbyMaps == null || local == null || local.getMapState() != LobbyMapState.PRESENT) {
            return;
        }

        try {
            ChkFile map = ChkFile.parseTolerant(lobbyMaps.readScenarioData(current.getMap()));

            this.table = ScrRoomTable.create(map, options, this.computersInHumanSlots);
        } catch (IOException exception) {
            LOGGER.warning("ENGINE ROOM: the map {0} cannot be read: {1}", current.getMap().getName(), exception.getMessage());
        }
    }

    /**
     * Adds a notice of a member that joined or left; none of the local member.
     */
    private void addNotice(@NotNull Notice.Kind kind, @NotNull RoomMember member) {
        if (!this.isLocalPlayer(member.getPeer().getNumber())) {
            this.notices.add(new Notice(kind, member.getName()));
        }
    }

    /**
     * Takes the lobby's failure, unless the room ended with a lobby error: a kick boots, a refused join gives its lobby error, a lost
     * connection is the host's leave and an unreachable peer the room's timeout and leave.
     */
    private void readFailure() {
        LobbyFailure failure = this.lobby.findFailure();

        if (failure == null || this.lobbyError != null) {
            return;
        }

        switch (failure.getKind()) {
            case KICKED -> this.lobbyError = LobbyError.BOOTED;
            case REFUSED -> this.lobbyError = getRefusalError(failure.findRefusal());
            case CONNECTION_LOST -> this.hostLeft = true;
            case HOST_UNREACHABLE, MEMBER_UNREACHABLE -> {
                this.timedOut = true;
                this.left     = true;
            }
        }
    }

    /**
     * Ends a guest's room with {@link LobbyError#FILE_ERROR} once its member misses the room's map before the start: the host cannot send the
     * map or the received map cannot be kept.
     */
    private void readMapFailure() {
        RoomMember local = this.lobby.findLocalMember();

        if (this.host == null && this.lobbyError == null && this.lobby.findStart() == null && local != null &&
            local.getMapState() == LobbyMapState.MISSING) {
            LOGGER.warning("ENGINE ROOM: the map of the room cannot be received; the room ends");

            this.lobbyError = LobbyError.FILE_ERROR;
        }
    }

    /**
     * Requests a change of the room.
     *
     * @return {@code true} if the host applied the change or the guest sent it, {@code false} otherwise
     */
    private boolean request(@NotNull RoomChange change) {
        try {
            boolean requested = this.lobby.request(change);

            this.updateRoom();

            return requested;
        } catch (IOException exception) {
            LOGGER.warning("ENGINE ROOM: the change {0} cannot be requested: {1}", change, exception.getMessage());

            return false;
        }
    }

    /**
     * Finds a slot of the room.
     *
     * @param index the record index
     * @return the slot, or {@code null} when the room has none of the index
     */
    private @Nullable RoomSlot findSlot(int index) {
        RoomState current = this.lobby.findRoom();

        return current == null || index < 0 ? null : current.findSlot(index);
    }


    /**
     * Closes the room's lobby.
     */
    public void close() {
        this.lobby.close();
    }
}
