package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomDirectory;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessages;
import org.fogofwarlabs.sc4j.engine.net.game.StartBarrier;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.Reachability;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDirectory;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameKind;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;

/**
 * The multiplayer client of SC:R game rooms on the engine lobby, for a network whose session rules an extension gives
 * ({@link ScrNetworkExtensionUtils#createSessionRules}): the network's game list, hosting a room ({@link LobbyHost}, published in the
 * network's room directory) and joining one ({@link LobbyGuest}), the room ({@link EngineGameRoom}), its ready room and the network thread.
 * <p>
 * Hosting or joining creates one {@link NetworkGame} over a {@link ScrGameStartSource} and a {@link ScrNetworkGameFactory}, on a view of the
 * network under this client's monitor ({@link LockedGameNetwork}). The client polls it with every update until the game thread takes it
 * ({@link #takeNetworkGame()}). The host starts the room's game ({@link EngineGameRoom#startGame()}); every machine's next poll takes the
 * resolved start and opens the transport, the messages and the start stages. The ready room is the start stage {@value #BRIEFING_STAGE}:
 * its Start reports the stage, and it ends once every participant reported it; a participant the stage awaits whose connection the network
 * reports lost is removed from the messages, which releases the stage.
 * <p>
 * The client owns the network and closes it. Engine rooms load no saved games.
 *
 * @param <A> the type of the network's addresses
 */
public final class EngineRoomClient<A> implements ScrRoomClient {
    /**
     * The start stage of the ready room.
     */
    public static final @NotNull String BRIEFING_STAGE = "briefing";
    /**
     * The departure reason of leaving the room's game before its first tick (Cancel).
     */
    public static final @NotNull DepartureReason LEAVE_REASON = DepartureReason.of(LanClient.LEAVE_REASON);

    private static final @NotNull Logger LOGGER = Logger.of(EngineRoomClient.class);

    /**
     * The pause of the network thread between two updates.
     */
    private static final int NETWORK_INTERVAL_MILLISECONDS = 5;
    /**
     * The longest wait for the network thread to end.
     */
    private static final int NETWORK_THREAD_JOIN_MILLISECONDS = 1000;
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;

    /**
     * Holds what a room client needs of a network beside its game list: the network of the lobbies and games, the room directories that
     * publish and join the rooms, the rooms of the listed games and the password of the next room.
     *
     * @param <A> the type of the network's addresses
     */
    public interface RoomNetwork<A> {
        /**
         * @return the network of the lobbies and games, which its owner polls and closes
         */
        @NotNull GameNetwork<A> getNetwork();

        /**
         * Opens a room directory of the network for one hosted room or one join.
         *
         * @return the opened directory
         */
        @NotNull RoomDirectory<A> openDirectory();

        /**
         * Finds the room of a listed game.
         *
         * @param game the listed game
         * @return the room, or {@code null} if the network no longer lists it
         */
        @Nullable FoundRoom<A> findRoom(@NotNull ListedGame game);

        /**
         * @return the password of the next hosted or joined room, empty for none
         */
        @NotNull String getPassword();
    }

    /**
     * Holds the rooms of a Beacon.Link network: the provider's network, a room directory over it and the provider's rooms at the listed
     * games' addresses.
     */
    private static final class LinkRoomNetwork implements RoomNetwork<LinkParticipant> {
        private final @NotNull BeaconLinkProvider provider;

        private LinkRoomNetwork(@NotNull BeaconLinkProvider provider) {
            this.provider = provider;
        }

        /**
         * @return the network of the lobbies and games, which its owner polls and closes
         */
        @Override
        public @NotNull GameNetwork<LinkParticipant> getNetwork() {
            return this.provider.getNetwork();
        }

        /**
         * Opens a room directory of the network for one hosted room or one join.
         *
         * @return the opened directory
         */
        @Override
        public @NotNull RoomDirectory<LinkParticipant> openDirectory() {
            return new LinkRoomDirectory(this.provider.getNetwork());
        }

        /**
         * Finds the room of a listed game.
         *
         * @param game the listed game
         * @return the room, or {@code null} if the network no longer lists it
         */
        @Override
        public @Nullable FoundRoom<LinkParticipant> findRoom(@NotNull ListedGame game) {
            for (FoundRoom<LinkParticipant> room : this.provider.getRooms()) {
                if (room.getNumber() == game.getRevision() && BeaconLinkProvider.getAddress(room.getHost()).equals(game.getAddress())) {
                    return room;
                }
            }

            return null;
        }

        /**
         * @return the password of the next hosted or joined room, empty for none
         */
        @Override
        public @NotNull String getPassword() {
            return this.provider.getPassword();
        }
    }

    /**
     * The states of the ready room.
     */
    private enum Briefing {
        /**
         * No ready room.
         */
        NONE,
        /**
         * The ready room runs.
         */
        RUNNING,
        /**
         * The local player pressed Start and waits for the others.
         */
        READY
    }

    /**
     * Creates an {@link EngineRoomClient} instance on a Beacon.Link network, which it owns and closes.
     *
     * @param playerName   the player's name
     * @param provider     the network
     * @param identity     the session identity of the run, which every member of a room shares
     * @param rules        the rules of the rooms' sessions
     * @param waitingTimes the waiting times of the rooms' games
     * @param maps         the maps the rooms' maps come from and a missing map is received into
     * @return the created {@link EngineRoomClient} instance
     */
    public static @NotNull EngineRoomClient<LinkParticipant> open(@NotNull String playerName, @NotNull BeaconLinkProvider provider,
                                                                  @NotNull SessionIdentity identity, @NotNull SessionRules rules,
                                                                  @NotNull WaitingTimes waitingTimes, @NotNull ScrLobbyMaps maps) {
        SecureRandom random = new SecureRandom();

        return new EngineRoomClient<>(playerName, provider, new LinkRoomNetwork(provider), identity, rules, waitingTimes, maps,
                                      () -> System.nanoTime() / NANOSECONDS_PER_MILLISECOND, random::nextInt);
    }

    /**
     * Counts the player slots of a new room that a member may take.
     */
    private static int countOpenPlayerSlots(@NotNull RoomState room) {
        int slots = 0;

        for (RoomSlot slot : room.getSlots()) {
            if (slot.getIndex() < PlayerTable.PLAYABLE_PLAYER_SLOTS && slot.getState() == SlotState.OPEN) {
                slots++;
            }
        }

        return slots;
    }


    private final @NotNull String playerName;
    private final @NotNull NetworkProvider provider;
    private final @NotNull RoomNetwork<A> roomNetwork;
    private final @NotNull SessionIdentity identity;
    private final @NotNull SessionRules rules;
    private final @NotNull WaitingTimes waitingTimes;

    private final @NotNull ScrLobbyMaps maps;
    private final @NotNull NetworkClock clock;
    private final @NotNull IntSupplier seedSource;

    private @Nullable NetworkGame<A> game;
    private @Nullable ScrGameStartSource<A> source;
    private @Nullable ScrNetworkGameFactory<A> factory;
    private @Nullable RoomDirectory<A> joinDirectory;
    private boolean gameTaken;
    private @Nullable EngineGameRoom endedRoom;

    private @Nullable GameInformation hostedGame;
    private @Nullable ListedGame joinedGame;
    private @Nullable Path mapPath;

    private @NotNull State state;
    private ProviderSession.@Nullable JoinState joinFailure;

    private int gameFlags;
    private int turnRate;
    private @NotNull Briefing briefing;

    private @Nullable Thread networkThread;
    private volatile boolean networkRunning;

    /**
     * Creates an {@link EngineRoomClient} instance for a player on a network, which it owns and closes.
     *
     * @param playerName   the player's name
     * @param provider     the network, which lists the games
     * @param roomNetwork  the rooms of the network
     * @param identity     the session identity of the run, which every member of a room shares
     * @param rules        the rules of the rooms' sessions
     * @param waitingTimes the waiting times of the rooms' games ({@link ScrNetworkGameFactory#getTimeouts()})
     * @param maps         the maps the rooms' maps come from and a missing map is received into
     * @param clock        the clock of the lobbies and games
     * @param seedSource   the source of a hosted game's seed
     */
    public EngineRoomClient(@NotNull String playerName, @NotNull NetworkProvider provider, @NotNull RoomNetwork<A> roomNetwork,
                            @NotNull SessionIdentity identity, @NotNull SessionRules rules, @NotNull WaitingTimes waitingTimes,
                            @NotNull ScrLobbyMaps maps, @NotNull NetworkClock clock, @NotNull IntSupplier seedSource) {
        this.playerName   = playerName;
        this.provider     = provider;
        this.roomNetwork  = roomNetwork;
        this.identity     = identity;
        this.rules        = rules;
        this.waitingTimes = waitingTimes;

        this.maps       = maps;
        this.clock      = clock;
        this.seedSource = seedSource;

        this.game          = null;
        this.source        = null;
        this.factory       = null;
        this.joinDirectory = null;
        this.gameTaken     = false;
        this.endedRoom     = null;

        this.hostedGame = null;
        this.joinedGame = null;
        this.mapPath    = null;

        this.state       = State.BROWSING;
        this.joinFailure = null;

        this.gameFlags = 0;
        this.turnRate  = DEFAULT_TURN_RATE;
        this.briefing  = Briefing.NONE;

        this.networkThread  = null;
        this.networkRunning = false;
    }

    /**
     * @return the local player's name
     */
    @Override
    public @NotNull String getPlayerName() {
        return this.playerName;
    }

    /**
     * @return the network the client lists, hosts and joins games on
     */
    @Override
    public @NotNull NetworkProvider getNetwork() {
        return this.provider;
    }

    /**
     * @return the games on the client's network
     */
    @Override
    public @NotNull List<ListedGame> getGames() {
        return this.provider.getGames();
    }

    /**
     * @return the state
     */
    @Override
    public synchronized @NotNull State getState() {
        return this.state;
    }

    /**
     * @return why the join failed ({@link ProviderSession.JoinState#REJECTED} or {@link ProviderSession.JoinState#TIMED_OUT}), or {@code null} without a failed join
     */
    @Override
    public synchronized ProviderSession.@Nullable JoinState getJoinFailure() {
        return this.joinFailure;
    }

    /**
     * @return the room of the hosted or joined game, the room that a lobby failure ended until the client leaves it ({@link #leave()}), or {@code null} outside a room
     */
    @Override
    public synchronized @Nullable EngineGameRoom getRoom() {
        ScrGameStartSource<A> current = this.source;

        return current == null ? this.endedRoom : current.getRoom();
    }

    /**
     * @return the network game of the hosted or joined room, or {@code null} outside a room or once the game thread took it
     */
    public synchronized @Nullable NetworkGame<A> getNetworkGame() {
        return this.gameTaken ? null : this.game;
    }

    /**
     * @return the source of the room's game start, or {@code null} outside a room
     */
    public synchronized @Nullable ScrGameStartSource<A> getStartSource() {
        return this.source;
    }

    /**
     * @return the maps the rooms' maps come from and a missing map is received into
     */
    public @NotNull ScrLobbyMaps getMaps() {
        return this.maps;
    }

    /**
     * @return the factory of the room's network game, which the game's runtime is attached to, or {@code null} outside a room
     */
    public synchronized @Nullable ScrNetworkGameFactory<A> getGameFactory() {
        return this.factory;
    }

    /**
     * @return {@code true} if the local player hosts the game, {@code false} otherwise
     */
    @Override
    public synchronized boolean isHost() {
        ScrGameStartSource<A> current = this.source;

        return current != null && current.getLobby().isHost();
    }

    /**
     * Sets the game flags of the next hosted game (bit {@code 0} custom hotkeys disabled, bit {@code 2} the original unit limits), which its
     * room's options carry.
     *
     * @param gameFlags the flags
     */
    @Override
    public synchronized void setGameFlags(int gameFlags) {
        this.gameFlags = gameFlags;
    }

    /**
     * Sets the network turn rate of the next hosted game. The choice is only checked; a room's session runs at the turn rate of its rules.
     *
     * @param turnRate the turns per second, one of {@link #TURN_RATES}, or {@link #DYNAMIC_TURN_RATE}
     * @throws IllegalArgumentException if the turn rate is neither one of {@link #TURN_RATES} nor {@link #DYNAMIC_TURN_RATE}
     */
    @Override
    public synchronized void setTurnRate(int turnRate) {
        if (turnRate != DYNAMIC_TURN_RATE && !TURN_RATES.contains(turnRate)) {
            throw Exceptions.newIllegalArgumentException("The turn rate {0} is not one of {1}.", turnRate, TURN_RATES);
        }

        this.turnRate = turnRate;
    }

    /**
     * Tells that a room's games run at the turn rate of the room's session rules, not at a chosen one.
     *
     * @return {@code false}
     */
    @Override
    public boolean isTurnRateChosen() {
        return false;
    }

    /**
     * Returns the latency bars of a room slot's player in this client's game.
     *
     * @param player the player id, or {@code -1} for a slot without a player
     * @return {@code 0} without a member of the id or for the local player, else {@code 1}: the room does not measure round trips
     */
    @Override
    public synchronized int getLatencyBars(int player) {
        ScrGameStartSource<A> current = this.source;
        RoomState room = current == null ? null : current.getLobby().getRoom();
        RoomMember local = current == null ? null : current.getLobby().getLocalMember();

        if (room == null || player < 0 || local != null && local.getPeer().getNumber() == player) {
            return 0;
        }

        for (RoomMember member : room.getMembers()) {
            if (member.getPeer().getNumber() == player) {
                return 1;
            }
        }

        return 0;
    }

    /**
     * @return the hosted game's information, or for a joiner the listed game's, or {@code null}
     */
    @Override
    public synchronized @Nullable GameInformation getGameInformation() {
        GameInformation hosted = this.hostedGame;
        ListedGame joined = this.joinedGame;

        if (hosted != null) {
            return hosted;
        }

        return joined == null ? null : joined.getInformation();
    }

    /**
     * @return {@code true} if the joined or hosted game uses the Use Map Settings template, whose game start opens the ready room, {@code false} otherwise
     */
    @Override
    public synchronized boolean isUseMapSettings() {
        EngineGameRoom room = this.getRoom();

        return room != null && room.getTable().getOptions().isUseMapSettings();
    }

    /**
     * Returns the game's map file: the host's chosen file, or the joiner's copy once the room's map exchange holds it.
     *
     * @return the map file, or {@code null} before the map exchange holds it
     */
    @Override
    public synchronized @Nullable Path getMapPath() {
        ScrGameStartSource<A> current = this.source;
        RoomState room = current == null ? null : current.getLobby().getRoom();
        RoomMember local = current == null ? null : current.getLobby().getLocalMember();

        if (this.mapPath != null || room == null || local == null || local.getMapState() != LobbyMapState.PRESENT) {
            return this.mapPath;
        }

        this.mapPath = this.maps.findFile(room.getMap());

        return this.mapPath;
    }

    /**
     * Sets the folder a joiner searches for the saved game an advertisement names and the kind of its files. Ignored: engine rooms load no
     * saved games.
     *
     * @param directory the multiplayer saved game folder, or {@code null} for none
     * @param kind      the kind of the client's multiplayer saved games
     */
    @Override
    public void setSaveDirectory(@Nullable Path directory, @NotNull SaveGameKind kind) {
    }

    /**
     * @return {@code null}: engine rooms load no saved games
     */
    @Override
    public @Nullable SavedGame getSavedGame() {
        return null;
    }

    /**
     * @return {@code false}: engine rooms load no saved games
     */
    @Override
    public boolean isSavedGameMissing() {
        return false;
    }

    /**
     * @return the game speed of the created or joined game, {@code 0}..{@code 6} (Fastest without one)
     */
    @Override
    public synchronized int getSpeed() {
        ScrGameStartSource<A> current = this.source;
        RoomState room = current == null ? null : current.getLobby().getRoom();
        GameInformation information = this.getGameInformation();

        if (room != null) {
            return ScrLobbyOptions.read(room.getOptions()).getSpeed();
        }

        return information == null ? GameSpeed.FASTEST : information.getGameSpeed();
    }


    /**
     * Creates the room from the map and options, opens its network game and publishes the room in the network's room directory with the
     * network's password. The room name is cut to fit a room listing ({@link ScrRoomRules#limitListedName}).
     *
     * @param gameName the room name
     * @param map      the map
     * @param options  the game options
     * @param speed    the game speed, {@code 0}..{@code 6}
     * @throws IOException if the map cannot be read
     */
    @Override
    public void host(@NotNull String gameName, @NotNull HostedMap map, @NotNull RoomGameOptions options, int speed) throws IOException {
        this.leave();

        synchronized (this) {
            this.openHostedRoom(gameName, map, options, speed);
        }
    }

    /**
     * Creates the room as {@link #host(String, HostedMap, RoomGameOptions, int)}. The port is ignored: the engine lobby and game use the
     * network's own ports.
     *
     * @param gameName the room name
     * @param map      the map
     * @param options  the game options
     * @param speed    the game speed, {@code 0}..{@code 6}
     * @param port     the game port, ignored
     * @throws IOException if the map cannot be read
     */
    @Override
    public void host(@NotNull String gameName, @NotNull HostedMap map, @NotNull RoomGameOptions options, int speed, int port) throws IOException {
        this.host(gameName, map, options, speed);
    }

    private void openHostedRoom(@NotNull String gameName, @NotNull HostedMap map, @NotNull RoomGameOptions options, int speed) throws IOException {
        String listedName = ScrRoomRules.limitListedName(gameName);
        ChkFile scenario = map.getScenario();
        ScrRoomTable table = ScrRoomTable.create(scenario, options, ScrNetworkExtensionUtils.allowsComputersInHumanSlots());
        ScrRoomRules roomRules = new ScrRoomRules(table, map.getName());
        int flags = LanClient.hasEudTriggers(scenario) ? this.gameFlags | ORIGINAL_LIMITS_FLAG | LanClient.EUD_MAP_FLAG : this.gameFlags;
        RoomState room = table.createRoom(ScrLobbyMaps.createReference(map.getPath()), new ScrLobbyOptions(options, speed, listedName, flags),
                                          this.rules);
        LockedGameNetwork<A> network = new LockedGameNetwork<>(this.roomNetwork.getNetwork(), this);
        LobbyHost<A> lobby;

        try {
            lobby = new LobbyHost<>(network, this.clock, this.identity, ScrLobbyOptions.createSetupCodec(), this.maps, roomRules, room,
                                    this.playerName, this.roomNetwork.getPassword());
        } catch (IOException | RuntimeException exception) {
            network.close();

            throw exception;
        }

        RoomDirectory<A> directory = this.roomNetwork.openDirectory();

        try {
            lobby.publish(directory, listedName);
        } catch (RuntimeException exception) {
            directory.close();
            lobby.close();
            network.close();

            throw exception;
        }

        this.openGame(lobby, network, EngineGameRoom.createHost(lobby, roomRules, this.seedSource));

        this.hostedGame = new GameInformation(listedName, this.playerName,
                                              options.getTypeId(), options.getSubTypeId(), speed, DEFAULT_TURN_RATE,
                                              1, countOpenPlayerSlots(room), 0, 0, PlayerTable.OBSERVER_SLOTS, 0,
                                              0, flags, 0, false, false, 0L,
                                              map.getName(), map.getPath().getFileName().toString(), map.getFileSize(), map.getCrc(), map.getMd5(),
                                              scenario.getTileset(), scenario.getWidth(), scenario.getHeight());
        this.mapPath    = map.getPath();
        this.state      = State.LOBBY;

        LOGGER.info("ENGINE ROOM HOST: {0} on map {1}, options {2}, flags 0x{3}", listedName, map.getName(), options, Integer.toHexString(flags));
    }

    /**
     * Refuses to host a saved game: engine rooms load no saved games.
     *
     * @param gameName the room name
     * @param saved    the saved game
     * @param port     the game port
     * @throws IOException always
     */
    @Override
    public void hostSaved(@NotNull String gameName, @NotNull SavedGame saved, int port) throws IOException {
        throw Exceptions.newIOException("An engine room loads no saved game: {0}", saved.getFile().getFileName());
    }

    /**
     * Joins the room of a listed game with the network's password; {@link #update()} then follows the join until the room opens or the join
     * fails.
     *
     * @param game the listed game
     */
    @Override
    public void join(@NotNull ListedGame game) {
        this.leave();

        synchronized (this) {
            this.openJoinedRoom(game);
        }
    }

    /**
     * Joins the room of a listed game as {@link #join(ListedGame)}. The port is ignored: the engine lobby and game use the network's own ports.
     *
     * @param game the listed game
     * @param port the local game port, ignored
     */
    @Override
    public void join(@NotNull ListedGame game, int port) {
        this.join(game);
    }

    private void openJoinedRoom(@NotNull ListedGame listed) {
        FoundRoom<A> found = this.roomNetwork.findRoom(listed);

        this.joinedGame  = listed;
        this.joinFailure = null;

        if (found == null) {
            LOGGER.info("ENGINE ROOM JOIN: the network no longer lists {0}", listed.getInformation().getName());

            this.joinFailure = ProviderSession.JoinState.REJECTED;
            this.state       = State.FAILED;

            return;
        }

        RoomDirectory<A> directory = this.roomNetwork.openDirectory();
        LockedGameNetwork<A> network = new LockedGameNetwork<>(this.roomNetwork.getNetwork(), this);
        LobbyGuest<A> lobby;

        try {
            RoomJoin<A> join = directory.join(found, this.roomNetwork.getPassword());

            lobby = new LobbyGuest<>(network, join, this.clock, this.identity, ScrLobbyOptions.createSetupCodec(), this.maps, this.playerName);
        } catch (RuntimeException exception) {
            network.close();
            directory.close();

            throw exception;
        }

        this.openGame(lobby, network, EngineGameRoom.createGuest(lobby, this.maps, ScrNetworkExtensionUtils.allowsComputersInHumanSlots()));

        this.joinDirectory = directory;
        this.state         = State.JOINING;
    }

    /**
     * Opens the network game of a room's lobby.
     */
    private void openGame(@NotNull GameLobby<A> lobby, @NotNull LockedGameNetwork<A> network, @NotNull EngineGameRoom room) {
        ScrGameStartSource<A> created = new ScrGameStartSource<>(lobby, network, room);
        ScrNetworkGameFactory<A> createdFactory = new ScrNetworkGameFactory<>(this.waitingTimes);

        this.source    = created;
        this.factory   = createdFactory;
        this.game      = new NetworkGame<>(created, this.clock, createdFactory.getGames(), createdFactory);
        this.gameTaken = false;
        this.endedRoom = null;
        this.briefing  = Briefing.NONE;
    }

    /**
     * Runs the network once: updates the network's game list, polls the room's network game until the game thread takes it, updates the room
     * and follows a join until the room opens or the join fails. A lobby that fails after the room opened and before the game start ends the
     * room ({@link #endRoom}).
     */
    @Override
    public synchronized void update() {
        this.provider.update();

        NetworkGame<A> current = this.game;
        ScrGameStartSource<A> currentSource = this.source;

        if (current == null || currentSource == null || this.gameTaken) {
            return;
        }

        try {
            current.poll();
        } catch (IOException exception) {
            LOGGER.warning("ENGINE ROOM: the network game cannot be polled: {0}", exception.getMessage());
        }

        EngineGameRoom room = currentSource.getRoom();
        GameLobby<A> lobby = currentSource.getLobby();
        LobbyFailure failure = lobby.getFailure();

        room.update();

        if (this.state == State.JOINING) {
            this.updateJoin(lobby);
        } else if (failure != null && lobby.getStart() == null) {
            this.endRoom(room, failure);
        }
    }

    /**
     * Ends a room whose lobby failed after the room opened: the network game leaves and closes, and the client keeps the room until it leaves
     * the room. The room's failure gives the native notice ({@link EngineGameRoom#getLobbyError()}, {@link EngineGameRoom#hasHostLeft()},
     * {@link EngineGameRoom#isTimedOut()}).
     */
    private void endRoom(@NotNull EngineGameRoom room, @NotNull LobbyFailure failure) {
        LOGGER.info("ENGINE ROOM ENDED: {0}", failure);

        this.closeGame();

        this.endedRoom = room;
    }

    /**
     * Follows a join: the room opens once the host's room arrived; a refused or unanswered join fails.
     */
    private void updateJoin(@NotNull GameLobby<A> lobby) {
        LobbyFailure failure = lobby.getFailure();

        if (failure != null) {
            LOGGER.info("ENGINE ROOM JOIN FAILED: {0}", failure);

            this.joinFailure = failure.getKind() == LobbyFailureKind.HOST_UNREACHABLE ? ProviderSession.JoinState.TIMED_OUT
                                                                                      : ProviderSession.JoinState.REJECTED;
            this.closeGame();
            this.state = State.FAILED;
        } else if (lobby.getRoom() != null) {
            this.state = State.LOBBY;
        }
    }

    /**
     * Opens the ready room after the room's game start: the start stage {@value #BRIEFING_STAGE} awaits every participant.
     */
    @Override
    public synchronized void beginBriefing() {
        NetworkGame<A> current = this.game;

        if (current != null && current.getStartBarrier() != null) {
            this.briefing = Briefing.RUNNING;
        }
    }

    /**
     * Presses the ready room's Start: reports the start stage {@value #BRIEFING_STAGE} and waits for the others. Only while the ready room runs.
     */
    @Override
    public synchronized void readyBriefing() {
        NetworkGame<A> current = this.game;
        StartBarrier barrier = current == null ? null : current.getStartBarrier();

        if (this.briefing != Briefing.RUNNING || barrier == null) {
            return;
        }

        barrier.report(BRIEFING_STAGE);

        this.briefing = Briefing.READY;
    }

    /**
     * Runs the network and the ready room: a participant the start stage awaits whose connection the network reports lost is removed from the
     * messages. After the local Start, the ready room ends once the stage is passed.
     *
     * @return {@code true} if every participant is ready and the game starts, {@code false} otherwise
     */
    @Override
    public synchronized boolean updateBriefing() {
        this.update();

        NetworkGame<A> current = this.game;
        StartBarrier barrier = current == null ? null : current.getStartBarrier();

        if (this.briefing == Briefing.NONE || current == null || barrier == null) {
            return false;
        }

        this.removeLostPeers(current, barrier);

        if (this.briefing != Briefing.READY || !barrier.isPassed(BRIEFING_STAGE)) {
            return false;
        }

        this.briefing = Briefing.NONE;
        LOGGER.info("ENGINE BRIEFING END: every participant ready");

        return true;
    }

    /**
     * Removes from the messages every participant the ready room awaits whose connection the network reports lost.
     */
    private void removeLostPeers(@NotNull NetworkGame<A> current, @NotNull StartBarrier barrier) {
        NetworkGameStart<A> started = current.getStart();
        PeerMessages<A> messages = current.getMessages();

        if (started == null || messages == null) {
            return;
        }

        for (LockstepPeer peer : barrier.getAwaitedPeers(BRIEFING_STAGE)) {
            for (PeerRoute<A> route : started.getRoutes()) {
                if (route.getPeer() == peer && peer != started.getLocalPeer() &&
                    current.getNetwork().getReachability().getReachability(route.getAddress()) == Reachability.UNREACHABLE) {
                    LOGGER.info("ENGINE BRIEFING DROP: participant {0} lost its connection", peer);
                    messages.removePeer(peer);
                }
            }
        }
    }

    /**
     * Keeps the network running on its own thread every {@value #NETWORK_INTERVAL_MILLISECONDS} milliseconds while the game loads and runs;
     * the thread holds this client's lock.
     */
    @Override
    public synchronized void startNetworkThread() {
        if (this.networkThread != null) {
            return;
        }

        this.networkRunning = true;

        Thread thread = new Thread(() -> {
            while (this.networkRunning) {
                try {
                    this.update();

                    Thread.sleep(NETWORK_INTERVAL_MILLISECONDS);
                } catch (InterruptedException exception) {
                    return;
                } catch (RuntimeException exception) {
                    LOGGER.warning("ENGINE ROOM NETWORK THREAD: {0}", exception);
                }
            }
        }, "engine-room-network");

        thread.setDaemon(true);
        thread.start();

        this.networkThread = thread;
    }

    /**
     * Stops the network thread of {@link #startNetworkThread()}.
     */
    public void stopNetworkThread() {
        Thread thread;

        synchronized (this) {
            thread              = this.networkThread;
            this.networkThread  = null;
            this.networkRunning = false;
        }

        if (thread != null) {
            thread.interrupt();

            try {
                thread.join(NETWORK_THREAD_JOIN_MILLISECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Hands the room's network game to the game thread: from then on the client no longer polls it, and the game thread polls and closes it.
     *
     * @return the network game
     * @throws IllegalStateException if the room's game has not started or was taken already
     */
    public synchronized @NotNull NetworkGame<A> takeNetworkGame() {
        NetworkGame<A> current = this.game;

        if (current == null || current.getStart() == null || this.gameTaken) {
            throw Exceptions.newIllegalStateException("The room's game has not started or was taken already.");
        }

        this.gameTaken = true;

        return current;
    }

    /**
     * Leaves the room and withdraws the hosted room; a network game the game thread did not take leaves with {@link #LEAVE_REASON} and
     * closes. The network stays open.
     */
    @Override
    public void leave() {
        this.stopNetworkThread();

        synchronized (this) {
            this.closeGame();

            this.hostedGame  = null;
            this.joinedGame  = null;
            this.mapPath     = null;
            this.state       = State.BROWSING;
            this.joinFailure = null;
        }
    }

    /**
     * Closes the room's network game unless the game thread took it, and the join's room directory.
     */
    private void closeGame() {
        NetworkGame<A> current = this.game;
        RoomDirectory<A> directory = this.joinDirectory;

        if (current != null && !this.gameTaken) {
            current.leave(LEAVE_REASON);
            current.close();
        }

        if (directory != null) {
            directory.close();
        }

        this.game          = null;
        this.source        = null;
        this.factory       = null;
        this.joinDirectory = null;
        this.gameTaken     = false;
        this.endedRoom     = null;
        this.briefing      = Briefing.NONE;
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the client's player name and state.
     */
    @Override
    public @NotNull String toString() {
        return String.format(Locale.ROOT, "EngineRoomClient[%s, %s]", this.playerName, this.state);
    }


    /**
     * Closes the client: leaves the room, stops the network thread and closes the network.
     *
     * @implSpec Leaves the room and closes the network; a failed leave is logged.
     */
    @Override
    public void close() {
        try {
            this.leave();
        } catch (RuntimeException exception) {
            LOGGER.warning("ENGINE ROOM LEAVE FAILED: {0}", exception.getMessage());
        }

        this.provider.close();
    }
}
