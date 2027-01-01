package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.client.audio.PlayingSound;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.MonotonicHostTickClock;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSection;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSource;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.*;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientSoundPlayback;
import org.fogofwarlabs.sc4j.scr.client.audio.Music;
import org.fogofwarlabs.sc4j.scr.client.audio.ScrSoundPlayer;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.FileBrowserScreen;
import org.fogofwarlabs.sc4j.scr.client.ui.PlayerColorMode;
import org.fogofwarlabs.sc4j.scr.client.ui.PlayerColorUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.command.InterfaceSelection;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ScrDisplayPanels;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ForceNamesUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.text.GluText;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrSoundFiles;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.LocalPlayerIds;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.replay.*;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameSession;
import org.fogofwarlabs.sc4j.scr.game.session.*;
import org.fogofwarlabs.sc4j.scr.game.session.setup.CampaignMissions;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.session.setup.SavedGamePlayers;
import org.fogofwarlabs.sc4j.scr.game.sprite.SelectionImages;
import org.fogofwarlabs.sc4j.scr.game.state.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryRefusal;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryRefusalException;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.NativeCodeConstants;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitCreationContext;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.fogofwarlabs.sc4j.scr.net.room.EngineRoomClient;
import org.fogofwarlabs.sc4j.scr.net.room.SavedGame;
import org.fogofwarlabs.sc4j.scr.net.room.ScrNetworkGameFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * Runs one game of the client over the common replay runtime: a replay, a single-player melee game, a campaign mission, a saved game or a network
 * game. It owns the game's assets, the runtime, the camera and a map inspection selection that reads the map's records; map records never stand
 * in for the units of the started game.
 */
public final class ClientSession implements AutoCloseable {
    /**
     * The locales with their own unit voice dub.
     */
    private static final @NotNull Set<String> DUBBED_LOCALES = Set.of("enUS", "deDE", "esES", "frFR", "itIT");
    /**
     * The locale of the original unit voices.
     */
    private static final @NotNull String ORIGINAL_VOICE_LOCALE = "enUS";

    /**
     * The network text table the localized computer nation names are read from.
     */
    private static final @NotNull String NETWORK_TEXT_FILE = "network.json";
    /**
     * The network text key prefix of a computer nation name, followed by the race and the name index.
     */
    private static final @NotNull String NATION_NAME_KEY_PREFIX = "strNATION_";
    /**
     * The separator between the race and the name index of a computer nation name key.
     */
    private static final @NotNull String NATION_NAME_KEY_SEPARATOR = "_";

    /**
     * The runtime phase reported before the runtime exists.
     */
    private static final @NotNull String CONSTRUCTION_PHASE = "construction";

    /**
     * The script, movement and local animation invocation budget.
     */
    private static final int INSTRUCTION_LIMIT = 100000;

    /**
     * The milliseconds of a second, for the {@code time(0)} values of the commands and replays.
     */
    private static final long MILLISECONDS_PER_SECOND = 1000L;
    /**
     * The nanoseconds of a millisecond, for the monotonic interface clock of a session that is not given one.
     */
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;

    /**
     * The speed configuration mode byte of a playing replay.
     */
    private static final int PLAYING_TIMING_MODE = 0;
    /**
     * The speed configuration mode byte of a paused replay.
     */
    private static final int PAUSED_TIMING_MODE = 1;
    /**
     * The speed configuration factor a replay starts with.
     */
    private static final int START_TIMING_FACTOR = 1;

    /**
     * The unsigned 16-bit shared vision mask bits.
     */
    private static final int SHARED_VISION_MASK = 0xFFFF;

    private static final @NotNull Logger LOGGER = Logger.of(ClientSession.class);

    /**
     * The name of the session's work scope.
     */
    private static final @NotNull String WORK_SCOPE_NAME = "session";

    /**
     * Runs the game loops of the started game as the ticks of its engine game session ({@link #getGameSession()}) over the runtime's
     * simulation ({@link ClientSession#runFrame()}). A replay keeps its driver when it restarts over a new simulation.
     */
    private final class LoopDriver implements SimulationDriver {
        private @NotNull Simulation simulation;

        /**
         * Creates a {@link LoopDriver} instance over the runtime's simulation.
         *
         * @param simulation the simulation of the runtime's game
         */
        private LoopDriver(@NotNull Simulation simulation) {
            this.simulation = simulation;
        }

        /**
         * @return the simulation the driver runs
         */
        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }

        /**
         * Returns the number of ticks the game ran. It does not change while the driver goes back and runs earlier ticks again.
         *
         * @return the number of ticks
         * @implSpec Returns the number of ticks of a session game's network session once it exists, otherwise that of the simulation.
         */
        @Override
        public int getPresentTick() {
            NetworkSession network = ClientSession.this.findNetworkSession();

            return network == null ? this.simulation.getTick() : network.getPresentTick();
        }

        /**
         * Sets the simulation that the driver runs.
         *
         * @param simulation the simulation of the restarted game
         */
        private void setSimulation(@NotNull Simulation simulation) {
            this.simulation = simulation;
        }

        /**
         * Sets the compute lane of the driver's data-parallel work, such as the captures of its timeline. The game session that holds the
         * driver sets the lane of its work scope and clears it when it closes.
         * <p>
         * The runtime's replay player, if any, writes the captures of its timeline through the lane ({@link ReplayPlayer#setCompute}).
         *
         * @param compute the compute lane, or {@code null} to run that work on the calling thread
         */
        @Override
        public void setCompute(@Nullable ComputeLane compute) {
            ReplayPlayer player = ClientSession.this.getReplayPlayer();

            if (player != null) {
                player.setCompute(compute);
            }
        }


        /**
         * Runs the next tick of the simulation if it may run now.
         *
         * @return {@code true} if a new tick ran, {@code false} otherwise
         */
        @Override
        public boolean runTick() {
            return ClientSession.this.runFrame();
        }

        /**
         * Saves the state of the running game between two ticks.
         * <p>
         * In a LAN game every machine saves its state at the same tick and later restores it at the same tick.
         *
         * @return the created {@link SimulationState} instance
         * @throws IllegalStateException if the game cannot save a state now
         * @implSpec A replay and a session game save no state.
         */
        @Override
        public @NotNull SimulationState saveState() {
            if (ClientSession.this.liveGame == null) {
                throw Exceptions.newIllegalStateException("A replay cannot save a state.");
            }

            if (ClientSession.this.sessionNetwork != null) {
                throw Exceptions.newIllegalStateException("A network game with rollback cannot save a state.");
            }

            return this.simulation.saveState();
        }
    }

    /**
     * Follows the game loops and restores of the simulation of the runtime's replay player ({@link ClientSession#followGame}).
     */
    private final class LoopFollower implements TickListener {
        /**
         * Creates a {@link LoopFollower} instance.
         */
        private LoopFollower() {
        }

        /**
         * Called after a tick ran, for the first time or again after a restore.
         * <p>
         * Notes the game loop that ran ({@link ClientSession#onTick}).
         *
         * @param game the game in its state after the tick
         * @param tick the tick, {@code 0} for the first
         */
        @Override
        public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            ClientSession.this.onTick(game, tick);
        }

        /**
         * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
         * <p>
         * Drops what the session derived from the game loops after the restored tick and calls the resync listener
         * ({@link ClientSession#onRestore}).
         *
         * @param game the game in its restored state
         * @param tick the tick that runs next
         */
        @Override
        public void onRestore(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            ClientSession.this.onRestore();
        }
    }


    /**
     * Creates a {@link ClientSession} instance for a replay and its embedded map from a local game installation.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param replayPath    the local replay file
     * @return the created {@link ClientSession} instance
     * @throws IOException if the assets, replay, or embedded map cannot be loaded
     */
    public static @NotNull ClientSession load(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory, @NotNull LocalFile replayPath) throws IOException {
        return load(work, gameDirectory, replayPath, null);
    }

    /**
     * Creates a {@link ClientSession} instance for a replay and its embedded map in a game locale.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param replayPath    the local replay file
     * @param locale        the requested locale such as {@code koKR}, or {@code null} for the installed locale ({@link GameLocaleUtils#select})
     * @return the created {@link ClientSession} instance
     * @throws IOException if the assets, replay, or embedded map cannot be loaded
     */
    public static @NotNull ClientSession load(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory, @NotNull LocalFile replayPath,
                                              @Nullable String locale) throws IOException {
        ScrInstallation installation = ScrInstallation.open(gameDirectory, work.getCompute());

        try {
            ClientSession session = load(work, gameDirectory, installation, replayPath, locale);

            session.ownsInstallation = true;

            return session;
        } catch (IOException | RuntimeException | Error exception) {
            installation.close();

            throw exception;
        }
    }

    /**
     * Creates a {@link ClientSession} instance on a borrowed installation.
     * The session does not close it; each game copies the data tables it writes.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param replayPath    the local replay file
     * @param locale        the requested locale such as {@code koKR}, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance
     * @throws IOException if the replay or its embedded map cannot be loaded
     */
    public static @NotNull ClientSession load(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory, @NotNull ScrInstallation installation,
                                              @NotNull LocalFile replayPath,
                                              @Nullable String locale) throws IOException {
        ReplayFile replay = ReplayFile.parse(replayPath.readAllBytes());
        ClientSession session = new ClientSession(work, installation, replay, replayPath);

        try {
            session.applyLocale(locale, gameDirectory);

            int mission = replay.getHeader().getCampaignMission();

            if (mission != 0) {
                String directory = CampaignMissions.load(installation.getResources()).getDirectory(mission);

                session.mapFiles.setCampaignDirectory(directory.isEmpty() ? null : directory);
            }
        } catch (IOException | RuntimeException | Error exception) {
            session.close();

            throw exception;
        }

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance for a single-player melee game through the common replay runtime.
     * The caller sizes the viewport and calls {@link #startReplay()}; executed commands can be saved as a replay.
     * The seed initializes lobby resolution and the replay header. This session owns the installation it opens.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param mapPath       the map file, used as the session path
     * @param setup         the lobby
     * @param gameSeed      the startup game seed and replay-header DWORD bits, or {@code null} for a seed from the clock
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the installation or embedded map assets cannot be loaded
     */
    public static @NotNull ClientSession startMelee(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                    @NotNull LocalFile mapPath, @NotNull MeleeGameSetup setup,
                                                    @Nullable Integer gameSeed, @Nullable String locale) throws IOException {
        ScrInstallation installation = ScrInstallation.open(gameDirectory, work.getCompute());

        try {
            ClientSession session = startMelee(work, gameDirectory, installation, mapPath, setup, gameSeed, locale);

            session.ownsInstallation = true;

            return session;
        } catch (IOException | RuntimeException | Error exception) {
            installation.close();

            throw exception;
        }
    }

    /**
     * Creates a {@link ClientSession} instance for a single-player melee game on a borrowed installation.
     * The seed initializes lobby resolution and the replay header; the session does not close the borrowed installation.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param mapPath       the map file, used as the session path
     * @param setup         the lobby
     * @param gameSeed      the startup game seed and replay-header DWORD bits, or {@code null} for a seed from the clock
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if installed assets or the embedded map cannot be loaded
     */
    public static @NotNull ClientSession startMelee(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                    @NotNull ScrInstallation installation, @NotNull LocalFile mapPath, @NotNull MeleeGameSetup setup,
                                                    @Nullable Integer gameSeed, @Nullable String locale) throws IOException {
        ClientSession session = startLive(work, gameDirectory, installation, mapPath, setup, gameSeed, locale);

        if (FileBrowserScreen.isMapFile(mapPath)) {
            session.mapFiles.setArchive(mapPath, setup.isMapCompatibility(), setup.getMapArchive());
        }

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance for a campaign mission.
     * The seed initializes lobby resolution and the replay header. This session owns the installation it opens.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param mission       the mission index, launch name or directory ({@link CampaignMissions#resolve})
     * @param humanName     the human player's name
     * @param speed         the game speed from {@code 0} through {@link GameSpeed#FASTEST}
     * @param gameSeed      the startup game seed and replay-header DWORD bits, or {@code null} for a seed from the clock
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the mission is unknown or its assets cannot be loaded
     */
    public static @NotNull ClientSession startCampaign(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                       @NotNull String mission, @NotNull String humanName, int speed,
                                                       @Nullable Integer gameSeed, @Nullable String locale) throws IOException {
        ScrInstallation installation = ScrInstallation.open(gameDirectory, work.getCompute());

        try {
            ClientSession session = startCampaign(work, gameDirectory, installation, mission, humanName, speed, gameSeed, locale);

            session.ownsInstallation = true;

            return session;
        } catch (IOException | RuntimeException | Error exception) {
            installation.close();

            throw exception;
        }
    }

    /**
     * Creates a {@link ClientSession} instance for a campaign mission on a borrowed installation.
     * The seed initializes lobby resolution and the replay header; the session does not close the borrowed installation.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param mission       the mission index, launch name or directory ({@link CampaignMissions#resolve})
     * @param humanName     the human player's name
     * @param speed         the game speed from {@code 0} through {@link GameSpeed#FASTEST}
     * @param gameSeed      the startup game seed and replay-header DWORD bits, or {@code null} for a seed from the clock
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the mission is unknown or its scenario cannot be loaded
     */
    public static @NotNull ClientSession startCampaign(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                       @NotNull ScrInstallation installation,
                                                       @NotNull String mission, @NotNull String humanName, int speed,
                                                       @Nullable Integer gameSeed, @Nullable String locale) throws IOException {
        ScrResourceProvider resources = installation.getResources();
        CampaignMissions missions = CampaignMissions.load(resources);
        int index = missions.resolve(mission);

        if (index < 0) {
            throw Exceptions.newIOException("Unknown campaign mission \"{0}\".", mission);
        }

        byte[] scenario = missions.readScenario(resources, index, resources.selectLocale(locale, gameDirectory));
        MeleeGameSetup setup = MeleeGameSetup.createCampaign(scenario, humanName, index, speed, missions.isExpansion(index));
        ClientSession session = startLive(work, gameDirectory, installation, null, setup, gameSeed, locale);

        session.mapFiles.setCampaignDirectory(missions.getDirectory(index));

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance for a saved single-player game on a borrowed installation.
     * The caller sizes the viewport and calls {@link #startReplay()}, which restores the saved parts before the first frame.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param file          the saved game file
     * @param files         the files of the mod, among which the map of the saved game is found
     * @param locale        the requested locale such as {@code koKR}, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the file is not a supported saved game or holds a network game
     */
    public static @NotNull ClientSession startSavedGame(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                        @NotNull ScrInstallation installation, @NotNull LocalFile file, @NotNull ModFiles files,
                                                        @Nullable String locale) throws IOException {
        SaveGameFile saved = SaveGameFile.parse(file.readAllBytes());
        SaveGameSession savedSession = SaveGameSession.read(saved);
        MeleeGameSetup setup = savedSession.getSetup();

        if (setup.isNetwork()) {
            throw Exceptions.newIOException("The saved game {0} is a network game, which loads from a multiplayer lobby.", file.getName());
        }

        nameComputers(setup, installation.getResources(), gameDirectory, locale);

        LocalFile mapFile = SavedGame.findMapFile(setup, files);
        ClientSession session = startRestored(work, gameDirectory, installation, file, mapFile, saved, savedSession.createLiveGame(), locale);

        if (setup.getCampaignMission() > 0) {
            CampaignMissions missions = CampaignMissions.load(installation.getResources());

            session.mapFiles.setCampaignDirectory(missions.getDirectory(setup.getCampaignMission()));
        }

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance from the local saved game and the lobby's player assignments.
     * Turns use the supplied transport, and startup restores the saved parts before the first frame.
     *
     * @param work           the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory  the game installation directory
     * @param installation   the client's installation
     * @param file           the local player's own saved game file
     * @param mapFile        the map file the saved game names ({@link SavedGame#findMapFile}), or {@code null} if it names none
     * @param players        the new game's players of the saved slots
     * @param gameName       the full name of the lobby's game, whose speed override the game takes
     * @param turnRate       the turns per second of the lobby's game information
     * @param localPlayerId  the local player's network player ID in the new game
     * @param transport      the turn stream, continuing the lobby's
     * @param turnsInTransit the own turns kept in transit
     * @param locale         the requested locale, or {@code null}
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the file is not a network saved game of this client
     */
    public static @NotNull ClientSession startNetworkSavedGame(@NotNull WorkScope work,
                                                               @NotNull LocalFolder gameDirectory, @NotNull ScrInstallation installation,
                                                               @NotNull LocalFile file, @Nullable LocalFile mapFile,
                                                               @NotNull SavedGamePlayers players,
                                                               @NotNull String gameName, int turnRate,
                                                               int localPlayerId,
                                                               @NotNull LockstepTransport transport,
                                                               int turnsInTransit,
                                                               @Nullable String locale) throws IOException {
        SaveGameFile saved = SaveGameFile.parse(file.readAllBytes());
        SaveGameSession savedSession = SaveGameSession.read(saved);
        MeleeGameSetup setup = savedSession.getSetup();

        if (!setup.isNetwork()) {
            throw Exceptions.newIOException("The saved game {0} is not a network game.", file.getName());
        }

        nameComputers(setup, installation.getResources(), gameDirectory, locale);
        setup.setNetworkGameInformation(gameName, turnRate);

        LiveGame liveGame = savedSession.createLiveGame(players, localPlayerId);

        liveGame.attachNetwork(transport, turnsInTransit);
        LOGGER.info("LAN SAVED GAME RESOLVED: " + file.getName() + ", local slot " + liveGame.getLocalPlayer() + ", " + players);

        return startRestored(work, gameDirectory, installation, file, mapFile, saved, liveGame, locale);
    }

    /**
     * Creates a {@link ClientSession} instance for a saved game: the map file, the parts to restore once the runtime started, and the file's
     * folder as the save folder.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param file          the saved game file, used as the session path without a map file
     * @param mapFile       the map file the saved game names, used as the session path, or {@code null} if it names none
     * @param saved         the parsed saved game, restored once the runtime started
     * @param liveGame      the live game created from the saved game
     * @param locale        the requested locale, or {@code null} for the installed locale
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the live game's replay has no embedded map or it cannot be parsed
     */
    private static @NotNull ClientSession startRestored(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                        @NotNull ScrInstallation installation,
                                                        @NotNull LocalFile file, @Nullable LocalFile mapFile, @NotNull SaveGameFile saved,
                                                        @NotNull LiveGame liveGame,
                                                        @Nullable String locale) throws IOException {
        MeleeGameSetup setup = liveGame.getSetup();
        ClientSession session = startLive(work, gameDirectory, installation, mapFile == null ? file : mapFile, liveGame, locale);

        if (mapFile != null && FileBrowserScreen.isMapFile(mapFile)) {
            session.mapFiles.setArchive(mapFile, setup.isMapCompatibility(), null);
        }

        session.saves.setSavedGame(saved, file.findFolder());

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance from the lobby table ({@link MeleeGameSetup#createNetwork}); the seed is supplied by the host, the
     * local player plays its own room slot, and every frame exchanges turns over the transport ({@link LiveGame#attachNetwork}). As for a melee game,
     * the caller sizes the camera viewport and calls {@link #startReplay()}.
     *
     * @param work           the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory  the game installation directory
     * @param installation   the client's installation
     * @param mapPath        the local copy of the game's map
     * @param setup          the network setup
     * @param seed           the game seed
     * @param localPlayerId  the local player's network player ID
     * @param transport      the turn stream, continuing the lobby's
     * @param turnsInTransit the own turns kept in transit
     * @param locale         the requested locale, or {@code null}
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the header cannot be decoded
     */
    public static @NotNull ClientSession startNetwork(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                      @NotNull ScrInstallation installation,
                                                      @NotNull LocalFile mapPath, @NotNull MeleeGameSetup setup, int seed,
                                                      int localPlayerId,
                                                      @NotNull LockstepTransport transport,
                                                      int turnsInTransit,
                                                      @Nullable String locale) throws IOException {
        nameComputers(setup, installation.getResources(), gameDirectory, locale);

        LiveGame liveGame = new LiveGame(setup, seed, localPlayerId);

        liveGame.attachNetwork(transport, turnsInTransit);

        StringBuilder records = new StringBuilder();
        ReplayHeader header = liveGame.getReplay().getHeader();

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && slot < header.getPlayers().size(); slot++) {
            ReplayHeader.ReplayPlayer player = header.getPlayers().get(slot);

            if (player.getType() != PlayerTypes.NONE) {
                records.append(String.format(" [slot %d id %d type %d race %d team %d]",
                                             slot, player.getId(), player.getType(), player.getRace(), player.getTeam()));
            }
        }

        LOGGER.info("LAN GAME RESOLVED: local slot " + liveGame.getLocalPlayer() + ", colours " + Arrays.toString(header.getColors()) + records);

        ClientSession session = startLive(work, gameDirectory, installation, mapPath, liveGame, locale);

        session.mapFiles.setArchive(mapPath, setup.isMapCompatibility(), setup.getMapArchive());

        return session;
    }

    /**
     * Creates a {@link ClientSession} instance of an engine room's started network game: the live game runs on the network session of the
     * room's network game ({@link LiveGame#attachSession}), whose game messages carry the chat. The start of the runtime ({@link #startReplay()})
     * takes the network game over from the room client and attaches the runtime ({@link ScrNetworkGameFactory#attachGame}); the next poll
     * creates the network session. As for a melee game, the caller sizes the camera viewport and calls {@link #startReplay()}.
     *
     * @param work          the scope the session's work scope is opened in, such as the client's scope
     * @param gameDirectory the game installation directory
     * @param installation  the client's installation
     * @param mapPath       the local copy of the game's map
     * @param setup         the network setup of the room's resolution
     * @param seed          the game seed of the room's resolution
     * @param client        the room client whose network game started
     * @param peerIds       the native network ids of the game's participants
     * @param locale        the requested locale, or {@code null}
     * @param <A>           the type of the network's addresses
     * @return the created {@link ClientSession} instance, not yet started
     * @throws IOException if the header cannot be decoded
     */
    public static <A> @NotNull ClientSession startSession(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                          @NotNull ScrInstallation installation,
                                                          @NotNull LocalFile mapPath, @NotNull MeleeGameSetup setup, int seed,
                                                          @NotNull EngineRoomClient<A> client, @NotNull NativePeerIds peerIds,
                                                          @Nullable String locale) throws IOException {
        nameComputers(setup, installation.getResources(), gameDirectory, locale);

        LiveGame liveGame = new LiveGame(setup, seed, peerIds.getLocalPlayerId());
        SessionNetwork<A> network = new SessionNetwork<>(client, peerIds);

        liveGame.attachSession(network, network, peerIds);
        network.setLatency(liveGame.getLatency());
        LOGGER.info("SESSION GAME RESOLVED: local slot " + liveGame.getLocalPlayer() + ", local peer " + peerIds.getLocalPeer() + ", " +
                    peerIds.getPeers().size() + " participants");

        ClientSession session = startLive(work, gameDirectory, installation, mapPath, liveGame, locale);

        session.mapFiles.setArchive(mapPath, setup.isMapCompatibility(), setup.getMapArchive());

        session.sessionNetwork = network;
        session.sessionLatency = liveGame.getLatency();

        session.chat.attach(client);

        return session;
    }

    private static @NotNull ClientSession startLive(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                    @NotNull ScrInstallation installation,
                                                    @Nullable LocalFile sessionPath, @NotNull MeleeGameSetup setup,
                                                    @Nullable Integer gameSeed, @Nullable String locale) throws IOException {
        nameComputers(setup, installation.getResources(), gameDirectory, locale);

        return startLive(work, gameDirectory, installation, sessionPath, new LiveGame(setup, gameSeed != null ? gameSeed : readUnixTime()), locale);
    }

    private static @NotNull ClientSession startLive(@NotNull WorkScope work, @NotNull LocalFolder gameDirectory,
                                                    @NotNull ScrInstallation installation,
                                                    @Nullable LocalFile sessionPath, @NotNull LiveGame liveGame,
                                                    @Nullable String locale) throws IOException {
        ClientSession session = new ClientSession(work, installation, liveGame.getReplay(), sessionPath);

        try {
            session.applyLocale(locale, gameDirectory);
        } catch (RuntimeException | Error exception) {
            session.close();

            throw exception;
        }

        session.liveGame = liveGame;
        liveGame.setSavedGameHandler(session.saves.createCommandHandler());

        return session;
    }

    /**
     * Gives computer players localized nation names from the session's network text table.
     *
     * @param setup         the lobby whose computer players are named
     * @param resources     the resource provider of the client's installation
     * @param gameDirectory the game installation directory
     * @param locale        the requested locale, or {@code null} for the installed locale
     */
    private static void nameComputers(@NotNull MeleeGameSetup setup,
                                      @NotNull ScrResourceProvider resources, @NotNull LocalFolder gameDirectory,
                                      @Nullable String locale) {
        try {
            GluText network = GluText.load(resources, resources.selectLocale(locale, gameDirectory), NETWORK_TEXT_FILE);

            setup.setNationNames((race, index) -> {
                String name = network.get(NATION_NAME_KEY_PREFIX + race + NATION_NAME_KEY_SEPARATOR + index);

                return name.isEmpty() ? null : name;
            });
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("NATION NAMES UNAVAILABLE: " + exception.getMessage());
        }
    }

    /**
     * Reads the host clock in whole seconds, as {@code time(0)} returns it for the game seed, the cheat input's C runtime reseed
     * and the saved game commands.
     *
     * @return the current Unix time in seconds, truncated to an {@code int}
     */
    static int readUnixTime() {
        return (int) (System.currentTimeMillis() / MILLISECONDS_PER_SECOND);
    }

    /**
     * Starts the selection panels of the local interface over, as at a start: no interface selection copy, a portrait refresh and no cached
     * status panel hit points.
     *
     * @param localInterface the local interface
     */
    private static void resetSelectionPanels(@NotNull LocalInterfaceState localInterface) {
        localInterface.setInterfaceSelection(new int[InterfaceSelection.CAPACITY], LocalSelection.EMPTY_SLOT);
        localInterface.setPortraitRefresh(1);
        localInterface.setStatusPanelCache(new int[LocalInterfaceState.STATUS_PANEL_CACHE_DWORDS]);
    }

    /**
     * Returns the colour a player is shown in under a player colour mode ({@link PlayerColorUtils#getShownColor}): the colour a chat line names its
     * sender in and the HD team colour of the player's units.
     *
     * @param target    the game state
     * @param palette   the packed {@code 0xRRGGBBAA} colour of each palette index of the tileset
     * @param colorMode the player colour mode ({@link PlayerColorMode#getMode})
     * @param slot      the player slot
     * @return the packed {@code 0xRRGGBBAA} colour, or {@code 0} if unavailable
     */
    private static int getShownColor(@NotNull Game target, @NotNull IntUnaryOperator palette, int colorMode, int slot) {
        PlayerColorRows rows = slot >= 0 && slot < PlayerTable.PLAYER_SLOTS ? target.getPlayerTable().getPlayerColorRows() : null;

        if (rows == null) {
            return 0;
        }

        UnitCreationContext creation = target.getUnitSystem().getUnitCreationContext();
        int localPlayer = creation != null ? creation.getLocalPlayer() : -1;

        return PlayerColorUtils.getShownColor(target.getPlayerTable(), rows, palette, colorMode, target.getLocalVision().isReplayOrObserver(),
                                              localPlayer, slot);
    }

    private final @NotNull ScrInstallation installation;
    private final @NotNull GameData gameData;
    /**
     * Whether the session opened its installation itself (headless runs) and closes it.
     */
    private boolean ownsInstallation;

    /**
     * The work scope of the session, opened in the scope the session was created in and closed with the session: the scope of the engine game
     * session's work and of the live game's desync dumps.
     */
    private final @NotNull WorkScope work;

    private final @NotNull ReplayFile replay;
    private final @Nullable LocalFile replayPath;
    private final @NotNull ChkFile mapFile;
    private final @NotNull List<ChkUnit> placements;
    private final @NotNull List<GameLoader.InitializationRequest> initializationRequests;

    private @NotNull Game state;
    private @NotNull ScrGameView view;
    private @NotNull ScrPresentation presentation;
    private final @NotNull ClientCamera camera;

    private boolean closed;
    private @Nullable ReplayRuntime runtime;
    /**
     * The engine game session of the started game over the runtime's replay player ({@link #getGameSession()}), or {@code null} before the start.
     */
    private @Nullable GameSession gameSession;
    /**
     * The driver of the game session, or {@code null} before the start. It stays the same instance when the replay restarts.
     */
    private @Nullable LoopDriver loopDriver;

    /**
     * The host uptime clock of the client platform, which the host timing of each start reads ({@link #setHostTickClock}).
     */
    private @NotNull HostTickClock hostTickClock;
    /**
     * The clock of the game's interface in milliseconds, which the interface tick, the stall stamp and the message lines read
     * ({@link #setInterfaceClock}).
     */
    private @NotNull LongSupplier interfaceClock;
    /**
     * The difference between the interface time of the game and the interface clock ({@link #getInterfaceTime()}).
     */
    private long interfaceTimeOffset;
    /**
     * The codecs of the sound files of the client platform, which the sound playback of the next start decodes with ({@link #setSoundCodecs}).
     */
    private @NotNull SoundCodecs soundCodecs;

    private @Nullable HostTickSource hostTiming;

    /**
     * The failure that stopped the game, or {@code null} while none stopped it.
     */
    private @Nullable SessionFailure failure;

    private boolean playbackRequested;
    private @Nullable LiveGame liveGame;
    private boolean interactiveReplay;
    /**
     * The options' speed setting that the interactive viewer starts a replay at.
     */
    private int replaySpeedSetting;
    /**
     * The replay viewer's playback that every runtime of the session takes ({@link #setReplayPlaybackControl}), or {@code null} for none.
     */
    private ReplayCommandExecutor.@Nullable PlaybackControl playbackControl;

    private @NotNull MusicRotation musicRotation;
    /**
     * The cheat flags of the previous game of the client process, of which each start of the session keeps {@link GameCheats#KEPT_FLAGS}.
     */
    private int previousCheatFlags;
    private @NotNull LastReplayHeader lastReplayHeader;
    /**
     * The client's player colour mode, which the chat names and the HD team colours follow.
     */
    private @NotNull PlayerColorMode playerColorMode;

    private int screenWidth;
    private int screenHeight;

    private boolean replayPaused;
    private int pausedMode;
    private boolean waitingForTurns;

    /**
     * Whether the simulation ran a game loop that the session did not follow yet ({@link #onTick}, {@link #followLoop}).
     */
    private boolean loopPending;
    /**
     * Whether a seek of the replay ran when the session last looked ({@link #followSeekEnd}).
     */
    private boolean seekRunning;

    /**
     * The client side that presents the output of the game's ticks ({@link #setPresentationSink}), or {@code null} for none.
     */
    private @Nullable PresentationSink presentationSink;
    /**
     * The cursor modes of the local interface ({@link #setLocalInterfaceMode}), {@link LocalInterfaceMode#NONE} for none.
     */
    private @NotNull LocalInterfaceMode localInterfaceMode;
    /**
     * The listener of the game's changes that were not presented ({@link #setResyncListener}), or {@code null} for none.
     */
    private @Nullable Runnable resyncListener;

    /**
     * The tick effect journal of the started game's simulation, which the session plays after each loop ({@link #followLoop}), or {@code null}
     * before the game started.
     */
    private @Nullable TickEffects tickEffects;
    /**
     * The player of the game's sounds, which the session mutes for the loops it presents without sound ({@link #setLoopsAudible}), or
     * {@code null} before the game started.
     */
    private @Nullable ScrSoundPlayer soundPlayer;

    /**
     * Test harness: called with the frame about to exchange its turn ({@link #setTurnListener}), or {@code null}.
     */
    private @Nullable LongConsumer turnListener;

    private @NotNull String locale;
    private @NotNull SoundPathResolver.AudioSet audioSet;
    /**
     * Original Unit Voice Overs: the game's sounds come from {@code enUS} ({@link #setOriginalUnitVoices}).
     */
    private boolean originalUnitVoices;
    private boolean soundEffectsEnabled;
    private boolean gameSubtitles;

    /**
     * The client audio the session plays on ({@link #setAudio}); without it the session plays no sound.
     */
    private @Nullable ClientAudio audio;
    private @Nullable ClientSoundPlayback soundPlayback;
    /**
     * The installed sound files the session's sounds play from, under the sound locale and the audio set.
     */
    private final @NotNull ScrSoundFiles soundFiles;

    /**
     * The profile section that the sound work of every frame is measured in ({@link #setSoundSection}), or {@code null}.
     */
    private @Nullable ProfileSection soundSection;

    private MessageLines.@Nullable TextLayout messageLayout;
    private @Nullable TextTables textTables;

    private @Nullable NativeCodeConstants codeConstants;

    private final @NotNull SessionMapFiles mapFiles;
    private final @NotNull SessionSaves saves;
    private final @NotNull SessionChat chat;
    private final @NotNull PlacementSelection placementSelection;

    private int gameFlags;
    /**
     * The engine network game of a session game ({@link #startSession}), or {@code null} for every other game.
     */
    private @Nullable SessionNetwork<?> sessionNetwork;
    /**
     * The Latency menu's choice of a session game, which only this machine's input delay follows.
     */
    private int sessionLatency;


    /**
     * Creates a {@link ClientSession} instance for the replay and embedded map.
     *
     * @param work         the scope the session's work scope is opened in, such as the client's scope
     * @param installation the shared installation
     * @param replay       the replay or live game command stream
     * @param replayPath   the session path: the replay, map or saved game file, or {@code null} for a campaign mission
     * @throws IOException if the replay has no embedded map or it cannot be parsed
     */
    private ClientSession(@NotNull WorkScope work, @NotNull ScrInstallation installation, @NotNull ReplayFile replay, @Nullable LocalFile replayPath) throws IOException {
        byte[] mapData = replay.getMapData();

        if (mapData == null || mapData.length == 0) {
            throw Exceptions.newIOException("The replay does not contain map data.");
        }

        this.installation     = installation;
        this.gameData         = installation.getGameData();
        this.ownsInstallation = false;

        this.replay                 = replay;
        this.replayPath             = replayPath;
        this.mapFile                = ChkFile.parseTolerant(mapData);
        this.placements             = List.copyOf(this.mapFile.getUnits());
        this.initializationRequests = GameLoader.createInitializationLedger(replay.getHeader().getSettings(), this.mapFile);

        this.state        = ReplayLoaderUtils.createReplayInspectionState(replay, this.mapFile, this.gameData);
        this.view         = new ScrGameView(this.state, installation.getResources());
        this.presentation = new ScrPresentation(this.state);
        this.camera       = new ClientCamera(this.state.getMap().getPixelWidth(), this.state.getMap().getPixelHeight());

        this.state.getInterfaceLink().loadColors(installation.getResources(), this.mapFile.getTileset());

        this.closed      = false;
        this.runtime     = null;
        this.gameSession = null;
        this.loopDriver  = null;

        this.hostTickClock       = new MonotonicHostTickClock();
        this.interfaceClock      = () -> System.nanoTime() / NANOSECONDS_PER_MILLISECOND;
        this.interfaceTimeOffset = 0L;
        this.soundCodecs         = SoundCodecs.WAVE;

        this.hostTiming = null;

        this.failure = null;

        this.playbackRequested  = false;
        this.liveGame           = null;
        this.interactiveReplay  = false;
        this.replaySpeedSetting = GameSpeed.PRISTINE_SPEED;
        this.playbackControl    = null;

        this.musicRotation      = new MusicRotation();
        this.previousCheatFlags = 0;
        this.lastReplayHeader   = new LastReplayHeader();
        this.playerColorMode    = new PlayerColorMode();

        this.screenWidth  = StartScreenUtils.DEFAULT_SCREEN_WIDTH;
        this.screenHeight = StartScreenUtils.DEFAULT_SCREEN_HEIGHT;

        this.replayPaused    = false;
        this.pausedMode      = PLAYING_TIMING_MODE;
        this.waitingForTurns = false;

        this.loopPending = false;
        this.seekRunning = false;

        this.presentationSink   = null;
        this.localInterfaceMode = LocalInterfaceMode.NONE;
        this.resyncListener     = null;

        this.tickEffects = null;
        this.soundPlayer = null;

        this.turnListener = null;

        this.locale              = GameLocaleUtils.FALLBACK;
        this.audioSet            = SoundPathResolver.AudioSet.REMASTERED;
        this.originalUnitVoices  = false;
        this.soundEffectsEnabled = true;
        this.gameSubtitles       = true;

        this.audio         = null;
        this.soundPlayback = null;
        this.soundFiles    = new ScrSoundFiles(this.installation.getResources());

        this.soundSection = null;

        this.messageLayout = null;
        this.textTables    = null;

        this.codeConstants = null;

        this.mapFiles           = new SessionMapFiles(this.installation.getResources().createSoundPaths(this.locale, this.audioSet));
        this.saves              = new SessionSaves(this, this.installation);
        this.chat               = new SessionChat(this);
        this.placementSelection = new PlacementSelection(this);

        this.gameFlags      = 0;
        this.sessionNetwork = null;
        this.sessionLatency = 0;

        // Opens the session's work scope after every step that can fail.
        this.work = work.openChild(WORK_SCOPE_NAME);
    }

    /**
     * @return the resource provider of the installation; an installation the session opened closes with it, while a borrowed one remains open
     */
    public @NotNull ScrResourceProvider getResources() {
        return this.installation.getResources();
    }

    /**
     * @return the installed sound files the session's sounds play from, under the sound locale ({@link #getSoundLocale()}) and the audio set
     */
    public @NotNull ScrSoundFiles getSoundFiles() {
        return this.soundFiles;
    }

    /**
     * @return the shared game data, valid until this session is closed
     */
    public @NotNull GameData getGameData() {
        return this.gameData;
    }

    /**
     * @return the session locale driving interface text and speech, for example {@code koKR}
     */
    public @NotNull String getLocale() {
        return this.locale;
    }

    /**
     * @return the selected audio set
     */
    public @NotNull SoundPathResolver.AudioSet getAudioSet() {
        return this.audioSet;
    }

    /**
     * Sets the sound set independently of the graphics mode.
     * Changing the setting invalidates the uploaded sounds; the next plays load from the new set.
     *
     * @param audioSet the audio set
     */
    public void setAudioSet(@NotNull SoundPathResolver.AudioSet audioSet) {
        if (audioSet == this.audioSet) {
            return;
        }

        this.audioSet = audioSet;
        this.mapFiles.setPaths(this.installation.getResources().createSoundPaths(this.locale, audioSet));
        this.soundFiles.setPaths(this.installation.getResources().createSoundPaths(this.getSoundLocale(), audioSet));

        if (this.soundPlayback != null) {
            this.soundPlayback.invalidate();
        }
    }

    /**
     * Sets whether locales without their own dub use the original English unit voices. Changing the setting invalidates uploaded sounds.
     *
     * @param originalUnitVoices whether the unit voices are the original English ones
     */
    public void setOriginalUnitVoices(boolean originalUnitVoices) {
        if (originalUnitVoices == this.originalUnitVoices) {
            return;
        }

        this.originalUnitVoices = originalUnitVoices;
        this.soundFiles.setPaths(this.installation.getResources().createSoundPaths(this.getSoundLocale(), this.audioSet));

        if (this.soundPlayback != null) {
            this.soundPlayback.invalidate();
        }
    }

    /**
     * @return the locale the game's sounds are looked up under ({@link #setOriginalUnitVoices})
     */
    private @NotNull String getSoundLocale() {
        return this.originalUnitVoices && !DUBBED_LOCALES.contains(this.locale) ? ORIGINAL_VOICE_LOCALE : this.locale;
    }

    /**
     * Sets whether game, interface and map sound effects start.
     *
     * @param enabled whether sound effects start
     */
    public void setSoundEffectsEnabled(boolean enabled) {
        this.soundEffectsEnabled = enabled;

        if (this.soundPlayback != null) {
            this.soundPlayback.setEnabled(enabled);
        }
    }

    /**
     * Sets whether trigger text without the always-display flag is shown, including transmission text. Applies to the running game immediately.
     *
     * @param gameSubtitles whether trigger text without the always-display flag shows
     */
    public void setGameSubtitles(boolean gameSubtitles) {
        this.gameSubtitles = gameSubtitles;

        this.state.getInterfaceLink().getMessageLines().setSubtitles(gameSubtitles);
    }

    /**
     * @param soundId the sfxdata index
     * @return the sound length in milliseconds from its decoded WAV data, or {@code 0} if unavailable
     */
    public int getSoundLength(int soundId) {
        return this.soundPlayback == null ? 0 : this.soundPlayback.getLength(this.gameData.getSoundTypes(), soundId);
    }

    /**
     * Sets the local message text layout for every state this session creates before the first frame.
     *
     * @param messageLayout the layout, or {@code null} when no display exists (headless runs)
     */
    public void setMessageLayout(MessageLines.@Nullable TextLayout messageLayout) {
        this.messageLayout = messageLayout;

        if (messageLayout != null) {
            this.state.getInterfaceLink().getMessageLines().setLayout(messageLayout);
        }
    }

    /**
     * Sets the client's localized text tables ({@link ClientContext#getTextTables}), loaded once for the client run; they are installed into every
     * game state this session creates, before the first frame.
     *
     * @param textTables the tables, or {@code null} without a client (the message lines then stay unknown after a localized write)
     */
    public void setTextTables(@Nullable TextTables textTables) {
        this.textTables = textTables;

        if (textTables != null) {
            textTables.install(this.state.getInterfaceLink().getMessageLines());
        }
    }

    /**
     * @return the text tables of the client's locale, or {@code null} without a client
     */
    @Nullable TextTables findTextTables() {
        return this.textTables;
    }


    /**
     * @return the parsed replay
     */
    public @NotNull ReplayFile getReplay() {
        return this.replay;
    }

    /**
     * @return the replay file, the map or saved game file of a live game, or {@code null} for a campaign mission
     */
    public @Nullable LocalFile getReplayPath() {
        return this.replayPath;
    }

    /**
     * Returns immutable scenario initialization inputs in THG2-before-UNIT order.
     * These records do not establish constructor outcomes, allocations or RNG state.
     *
     * @return the initialization input ledger
     */
    public @NotNull List<GameLoader.InitializationRequest> getInitializationRequests() {
        return this.initializationRequests;
    }

    /**
     * @return immutable CHK UNIT inputs, including records which may not create a unit in this game mode
     */
    public @NotNull List<ChkUnit> getPlacements() {
        return this.placements;
    }

    /**
     * Returns a map string of the game's scenario as trigger text and sound events reference it: through the live string section of the
     * presentation's game ({@link MessageLines#getMapString}), which includes its registered strings, or else the scenario's {@code STR } or
     * {@code STRx} section.
     *
     * @param index the one-based string index ({@code 0} is no string)
     * @return the decoded string, or an empty string for {@code 0} or an index outside the table
     */
    public @NotNull String getMapString(int index) {
        if (index <= 0) {
            return "";
        }

        String resolved = this.presentation.getInterfaceLink().getMessageLines().getMapString(index);

        if (resolved != null) {
            return resolved;
        }

        List<String> strings = this.mapFile.getStrings();

        return index <= strings.size() ? strings.get(index - 1) : "";
    }

    /**
     * Returns the scenario's force name for the requested force.
     *
     * @param force the force index from {@code 0} through {@code 3}
     * @return the force name, or {@code null} when no name is recorded
     */
    public @Nullable String getForceName(int force) {
        return ForceNamesUtils.getMapForceName(this.mapFile, force + 1);
    }

    /**
     * @param force a force from {@code 1} through {@code 4}
     * @return the force's name ({@link ForceNamesUtils}): {@code strTEAMn} in a team game, else the map's {@code FORC} string or {@code strFORCEn}
     */
    public @NotNull String getForceDisplayName(int force) {
        return ForceNamesUtils.resolveForceName(key -> {
            TextTables tables = this.textTables;

            return tables == null ? "" : tables.getNetwork().get(key);
        }, this.isTeamGame(), this.getForceName(force - 1), force);
    }

    /**
     * @return the authoritative runtime world when constructed, otherwise the map inspection state
     */
    public @NotNull Game getGame() {
        return this.state;
    }

    /**
     * @return the running game as the engine runs it
     */
    org.fogofwarlabs.sc4j.engine.game.@NotNull Game getEngineGame() {
        return this.state.getEngineGame();
    }

    /**
     * @return the read-only view of {@link #getGame()} the client reads, one per game state, replaced when the session's game state changes
     */
    public @NotNull ScrGameView getView() {
        return this.view;
    }

    /**
     * Writes bytes into the classic StarCraft memory layout of the game ({@link Game#writeMemory}). Call it on the thread that runs the game, between
     * two ticks.
     * <p>
     * A network game with a tick-stamped session ({@link InputExchange#TICK_STAMPED}) refuses the write, because the session can restore an earlier
     * state. Any other network game refuses it while its next tick waits for a player's turn ({@link #isWaitingForTurns()}): the values that the
     * machines compare were then taken from the state before the write.
     *
     * @param address the classic address of the first byte
     * @param bytes   the bytes; an empty array writes nothing
     * @throws ClassicMemoryRefusalException if the game cannot be written now, a write cannot change one of the bytes or the game refuses a value
     * @throws UnsupportedOperationException if SC4J cannot provide the memory of the game, or cannot apply the stored bytes
     * @throws NullPointerException          if the game was built without game data
     */
    public void writeMemory(int address, byte @NotNull [] bytes) {
        NetworkSession network = this.findNetworkSession();

        if (network != null && network.getRules().getInputExchange() == InputExchange.TICK_STAMPED) {
            throw new ClassicMemoryRefusalException(ClassicMemoryRefusal.GAME_NOT_WRITABLE, address,
                                                    "A network game that can restore an earlier state cannot be written.");
        }

        if (this.waitingForTurns) {
            throw new ClassicMemoryRefusalException(ClassicMemoryRefusal.GAME_NOT_WRITABLE, address,
                                                    "The next tick has begun and waits for the other players. Write after this tick.");
        }

        this.state.writeMemory(address, bytes);
    }

    /**
     * @return the SC:R presentation state of {@link #getView()}'s game that the client writes, one per game state, replaced with the view
     */
    public @NotNull ScrPresentation getPresentation() {
        return this.presentation;
    }

    /**
     * @return the files of this session's map file
     */
    @NotNull SessionMapFiles getMapFiles() {
        return this.mapFiles;
    }

    /**
     * @return the saved games of this session's game
     */
    public @NotNull SessionSaves getSaves() {
        return this.saves;
    }

    /**
     * @return the chat of this session's network game
     */
    public @NotNull SessionChat getChat() {
        return this.chat;
    }

    /**
     * @return the map placement the developer inspects
     */
    @NotNull PlacementSelection getPlacementSelection() {
        return this.placementSelection;
    }

    /**
     * Resolves a recorded replay command issuer to the player record of the session's game.
     *
     * @param recordedIssuer the recorded issuer byte
     * @return the resolution
     * @throws IllegalArgumentException if the issuer is outside the unsigned byte range
     */
    public @NotNull ReplayCommandIssuer resolveCommandIssuer(int recordedIssuer) {
        return ReplayCommandIssuer.resolve(this.state, recordedIssuer);
    }

    /**
     * @return the client inspection camera
     */
    public @NotNull ClientCamera getCamera() {
        return this.camera;
    }


    /**
     * @return the startup phase, playback progress or stopping reason
     */
    public @NotNull String getStatus() {
        if (this.closed) {
            return "Session closed.";
        }

        if (this.failure != null) {
            return this.failure.getStatus();
        }

        if (this.runtime != null) {
            ReplaySession replaySession = this.runtime.getSession();

            if (replaySession != null && replaySession.isFinished()) {
                return "Replay finished; completed frame " + this.getLastCompletedFrame() + ".";
            }

            if (replaySession != null && replaySession.getEnd() == GameEnd.EUD_FAILURE) {
                return "Game ended by an EUD failure; completed frame " + this.getLastCompletedFrame() + ".";
            }

            if (replaySession != null && replaySession.getEnd() == GameEnd.RESTART) {
                return "Game ended by a Restart Game command; completed frame " + this.getLastCompletedFrame() + ".";
            }

            return "Replay " + this.runtime.getPhase() + "; completed frame " + this.getLastCompletedFrame() + ".";
        }

        return "Map input inspection only; verified world initialization is required before replay execution.";
    }

    /**
     * Checks whether a failure stopped the playback: {@link #getStatus()} holds it until a restart ({@link #reset()}) or a seek back that ends
     * it ({@link #canSeekBackPastFailure()}).
     *
     * @return {@code true} if a failure stopped the playback, {@code false} otherwise
     */
    public boolean hasPlaybackFailure() {
        return this.failure != null;
    }

    /**
     * Checks whether a seek back ({@link #requestSeek}) ends the failure that stopped the playback: a game loop that failed in the simulation's
     * tick runner of a replay player that seeks back ({@link ReplayRuntime#canSeekBackPastFailure()}). The seek back restores a snapshot taken
     * before the failed loop, which ends the failure.
     *
     * @return {@code true} if a seek back ends the playback failure, {@code false} otherwise
     */
    public boolean canSeekBackPastFailure() {
        return !this.closed && this.failure != null && this.runtime != null && this.runtime.canSeekBackPastFailure();
    }

    /**
     * @return the runtime phase, or {@code construction} before the runtime exists
     */
    public @NotNull String getRuntimePhase() {
        return this.runtime == null ? CONSTRUCTION_PHASE : this.runtime.getPhase();
    }

    /**
     * @return the exception type, message and throwing method of the stopping failure, or {@code null} without failure
     */
    public @Nullable String getFailureBoundary() {
        return this.failure != null ? this.failure.getBoundary() : null;
    }

    /**
     * Finds the failure that stopped the game.
     *
     * @return the failure, or {@code null} if no failure stopped the game
     */
    public @Nullable SessionFailure findFailure() {
        return this.failure;
    }

    /**
     * @return {@code true} if replay startup was requested, {@code false} otherwise
     */
    public boolean isPlaybackRequested() {
        return this.playbackRequested;
    }

    /**
     * @return {@code true} if playback consumed its final frame without failure, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.failure == null && this.runtime != null && this.runtime.getSession() != null && this.runtime.getSession().isFinished();
    }

    /**
     * @return {@code true} if the session is closed, {@code false} otherwise
     */
    public boolean isClosed() {
        return this.closed;
    }

    /**
     * @return {@code true} if the game ended before its last frame ({@link ReplaySession#isEnded()}), {@code false} otherwise
     */
    public boolean isEnded() {
        return this.runtime != null && this.runtime.getSession() != null && this.runtime.getSession().isEnded();
    }

    /**
     * @return why the game ended before its last frame ({@link ReplaySession#getEnd()}), or {@code null} while it runs or without a session
     */
    public @Nullable GameEnd getEnd() {
        return this.runtime == null || this.runtime.getSession() == null ? null : this.runtime.getSession().getEnd();
    }

    /**
     * @return the local participant's departure that ended the game ({@link GameEnd#LEFT_NETWORK}), or {@code null} while it takes part or outside a network game
     */
    public @Nullable PeerDeparture getLocalDeparture() {
        return this.liveGame == null ? null : this.liveGame.getLocalDeparture();
    }

    /**
     * @return the last successfully completed frame, or {@code -1} before successful startup
     */
    public long getLastCompletedFrame() {
        return this.runtime == null || this.runtime.getSession() == null ? -1 : this.runtime.getSession().getLastCompletedFrame();
    }

    /**
     * @return {@code true} if the established replay can attempt another frame, {@code false} otherwise
     */
    public boolean canStep() {
        return !this.closed && this.failure == null && this.runtime != null &&
               this.runtime.getSession() != null && !this.runtime.getSession().isFinished() && !this.runtime.getSession().isEnded();
    }

    /**
     * @return {@code true} if the runtime duration table exists, {@code false} otherwise
     */
    public boolean hasFrameTiming() {
        return this.runtime != null;
    }

    /**
     * @return the speed configuration of the running replay or game, whose setting and factor the replay viewer shows
     * @throws IllegalStateException if replay construction has not completed
     */
    public @NotNull GameSpeed getFrameTiming() {
        if (this.runtime == null) {
            throw Exceptions.newIllegalStateException("Replay timing is unavailable before construction.");
        }

        return this.runtime.getFrameTiming();
    }

    /**
     * Returns the current host milliseconds per frame from the runtime duration table.
     * A live game uses its live frame duration ({@link ReplayFrameRunner#getLiveDuration()}); replay playback uses the viewer's speed, also for a
     * replay with a speed override, which only the simulation's timing takes.
     *
     * @return the frame duration in milliseconds
     * @throws IllegalStateException if replay construction has not completed
     */
    public int getFrameDuration() {
        GameSpeed timing = this.getFrameTiming();

        if (this.liveGame != null) {
            return this.state.requireReplayFrameRunner().getLiveDuration();
        }

        return timing.getTableDuration(timing.getSpeedIndex());
    }

    /**
     * @return {@code true} if a live game's speed override throttles drawing ({@link GameSpeed#isDrawThrottled()}), {@code false} otherwise
     */
    public boolean isDrawThrottled() {
        return this.liveGame != null && this.runtime != null && this.runtime.getFrameTiming().isDrawThrottled();
    }

    /**
     * @return the live frame schedule of the running game ({@link ReplayFrameRunner#getLivePacing()})
     * @throws UnsupportedOperationException if the game's frame runner is not established
     */
    public @NotNull LivePacing getLivePacing() {
        return this.state.requireReplayFrameRunner().getLivePacing();
    }

    /**
     * Sets the replay pause state while preserving the current speed and multiplier.
     * Pausing saves the mode; resuming restores mode {@code 0} only when the saved mode was {@code 0}.
     * A changed state rebuilds the duration table and discards its prior writes.
     *
     * @param paused whether the replay is paused
     */
    public void setReplayPaused(boolean paused) {
        if (this.runtime == null || this.liveGame != null || paused == this.replayPaused) {
            return;
        }

        this.replayPaused = paused;

        GameSpeed timing = this.runtime.getFrameTiming();
        ReplayPlayer player = this.runtime.getPlayer();

        if (player != null) {
            player.setPaused(paused);
        }

        if (paused) {
            this.pausedMode = timing.getMode();
            this.configureTiming(timing, timing.getSpeedIndex(), timing.getFactor(), PAUSED_TIMING_MODE);
        } else if (this.pausedMode == PLAYING_TIMING_MODE) {
            this.configureTiming(timing, timing.getSpeedIndex(), timing.getFactor(), PLAYING_TIMING_MODE);
        }
    }

    /**
     * Rebuilds the speed configuration of the shown replay ({@link GameSpeed#configure}) and refreshes the display of the local interface.
     *
     * @param timing  the speed configuration
     * @param setting the speed setting
     * @param factor  the factor
     * @param mode    the mode byte
     */
    private void configureTiming(@NotNull GameSpeed timing, int setting, int factor, int mode) {
        timing.configure(setting, factor, mode);

        this.state.getInterfaceLink().requestDisplayRefresh();
    }

    /**
     * Sets the replay viewer's playback that recorded Pause and Resume commands pause and continue and the received turns' Replay Speed and Replay
     * Seek commands pause, continue and seek ({@link ReplayRuntime#setPlaybackControl}): on the started runtime and on every runtime the session
     * starts later.
     *
     * @param playbackControl the viewer's playback, or {@code null} for none
     */
    public void setReplayPlaybackControl(ReplayCommandExecutor.@Nullable PlaybackControl playbackControl) {
        this.playbackControl = playbackControl;

        if (this.runtime != null) {
            this.runtime.setPlaybackControl(playbackControl);
        }
    }

    /**
     * Sets whether the next startup uses the replay viewer's local-player presentation.
     * Headless and comparison runs retain their existing player selection.
     *
     * @param interactiveReplay whether the session plays a replay in the interactive viewer
     */
    public void setInteractiveReplay(boolean interactiveReplay) {
        this.interactiveReplay = interactiveReplay;
    }

    /**
     * Sets the options' speed setting that the interactive viewer starts the next replay at, with factor {@code 1}; a replay without it starts at
     * {@link GameSpeed#PRISTINE_SPEED}.
     *
     * @param replaySpeedSetting the speed setting, {@code 0} (Slowest) through {@code 6} (Fastest)
     * @throws IllegalArgumentException if the speed setting is out of range
     */
    public void setReplaySpeedSetting(int replaySpeedSetting) {
        if (replaySpeedSetting < 0 || replaySpeedSetting > GameSpeed.FASTEST) {
            throw Exceptions.newIllegalArgumentException("Replay speed setting must be 0 through 6: {0}", replaySpeedSetting);
        }

        this.replaySpeedSetting = replaySpeedSetting;
    }

    /**
     * Sets the music rotation of the client process, which the next startup advances when it is not a campaign game. A
     * session that is not given one starts as the first game of a process.
     *
     * @param musicRotation the client process's music rotation
     */
    public void setMusicRotation(@NotNull MusicRotation musicRotation) {
        this.musicRotation = musicRotation;
    }

    /**
     * Sets the cheat flags of the previous game of the client process, of which the game keeps {@link GameCheats#KEPT_FLAGS}
     * ({@link ReplayInitialization#setPreviousCheatFlags}). A session that is not given them starts as the first game of a process; a restart
     * of the session keeps them from the game it restarts.
     *
     * @param previousCheatFlags the cheat flags at the end of the previous game
     */
    public void setPreviousCheatFlags(int previousCheatFlags) {
        this.previousCheatFlags = previousCheatFlags;
    }

    /**
     * Sets the header fields the last replay and the last game of the client process left, which the header of a live game shows
     * ({@link ReplayInitialization#setLastReplayHeader}). A session that is not given them starts as the first game of a process.
     *
     * @param lastReplayHeader the header fields of the client process
     */
    public void setLastReplayHeader(@NotNull LastReplayHeader lastReplayHeader) {
        this.lastReplayHeader = lastReplayHeader;
    }

    /**
     * Sets the player colour mode of the client process, which the chat names and the HD team colours follow. A session that is not given one keeps
     * its own, starting with player colours.
     *
     * @param playerColorMode the client process's player colour mode
     */
    public void setPlayerColorMode(@NotNull PlayerColorMode playerColorMode) {
        this.playerColorMode = playerColorMode;
    }

    /**
     * @return the host uptime clock of the client platform ({@link #setHostTickClock})
     */
    public @NotNull HostTickClock getHostTickClock() {
        return this.hostTickClock;
    }

    /**
     * Sets the host uptime clock of the client platform, which the host timing of the next replay startup reads. A session that is not given one
     * reads the monotonic clock of the process ({@link MonotonicHostTickClock}).
     *
     * @param hostTickClock the platform's host tick clock
     */
    public void setHostTickClock(@NotNull HostTickClock hostTickClock) {
        this.hostTickClock = hostTickClock;
    }

    /**
     * Sets the clock of the game's interface, which the interface tick, the stall stamp and the message lines of the next replay startup read
     * ({@link #stampInterfaceClock}). A session that is not given one reads the monotonic clock of the process.
     *
     * @param interfaceClock the clock of the client's frames in milliseconds
     */
    public void setInterfaceClock(@NotNull LongSupplier interfaceClock) {
        this.interfaceClock = interfaceClock;
    }

    /**
     * @return the interface time of the game in milliseconds: the time of the interface clock ({@link #setInterfaceClock}), set back when the
     *         game goes back to a saved state
     */
    public long getInterfaceTime() {
        return this.interfaceClock.getAsLong() + this.interfaceTimeOffset;
    }

    /**
     * Sets the codecs of the sound files of the client platform (WAVE, Ogg Vorbis), which the sound playback of the next replay startup decodes
     * with. A session that is not given them decodes WAVE files only ({@link SoundCodecs#WAVE}).
     *
     * @param soundCodecs the platform's sound codecs
     */
    public void setSoundCodecs(@NotNull SoundCodecs soundCodecs) {
        this.soundCodecs = soundCodecs;
    }

    /**
     * Sets the profile section that the sound work of the session is measured in.
     *
     * @param soundSection the section, or {@code null} to measure nothing
     */
    public void setSoundSection(@Nullable ProfileSection soundSection) {
        this.soundSection = soundSection;

        if (this.soundPlayback != null) {
            this.soundPlayback.setSoundSection(soundSection);
        }
    }

    /**
     * Returns the engine game session of the started game: a replay session for replay playback, a network session for a network game, whose
     * observer has no player, and a local session otherwise.
     *
     * @return the game session, or {@code null} before a successful start
     */
    public @Nullable GameSession getGameSession() {
        return this.gameSession;
    }

    /**
     * @return the session's work scope, which closes with the session: the parent of the engine game session's scope and the scope of the live game's desync dumps
     */
    public @NotNull WorkScope getWork() {
        return this.work;
    }

    /**
     * @return the replay player of the started game, which runs its game loops, or {@code null} before a successful start
     */
    public @Nullable ReplayPlayer getReplayPlayer() {
        return this.runtime == null ? null : this.runtime.getPlayer();
    }

    /**
     * @return the started game's native command types by type byte ({@link ReplayRuntime#getCommandTypes()}), or {@code null} before a successful start
     */
    public @Nullable CommandRegistry<ScrCommandType<?>> getCommandTypes() {
        return this.runtime == null ? null : this.runtime.getCommandTypes();
    }

    /**
     * @return the pacer of the started game's replay player, or {@code null} before a successful start and for a session game ({@link #findSessionPacer()})
     */
    public @Nullable SimulationPacer getPacer() {
        ReplayPlayer player = this.getReplayPlayer();

        return player == null ? null : player.getPacer();
    }

    /**
     * @return the pacer of a session game's network game ({@link NetworkGame#findPacer()}), or {@code null} for any other game and before the network session exists
     */
    public @Nullable SimulationPacer findSessionPacer() {
        SessionNetwork<?> network = this.sessionNetwork;

        return network == null ? null : network.findPacer();
    }

    /**
     * Finds the pacer that runs the game's frames: the pacer of a session game's network game once it exists ({@link #findSessionPacer()}), else
     * the pacer of the replay player ({@link #getPacer()}).
     *
     * @return the pacer that runs the game's frames, or {@code null} without one
     */
    public @Nullable SimulationPacer findActivePacer() {
        SimulationPacer sessionPacer = this.findSessionPacer();

        return sessionPacer == null ? this.getPacer() : sessionPacer;
    }

    /**
     * @return the network session of a session game once it exists, or {@code null} for any other game and before
     */
    private @Nullable NetworkSession findNetworkSession() {
        SessionNetwork<?> network = this.sessionNetwork;

        return network == null ? null : network.findSession();
    }

    /**
     * @return the profile source of a live network game's turn stream ({@link LiveGame#findTransportProfileSource()}), or {@code null} without one
     */
    public @Nullable ProfileSource findTransportProfileSource() {
        return this.liveGame == null ? null : this.liveGame.findTransportProfileSource();
    }

    /**
     * Sets the client audio the session's sounds play on, from the next replay startup on. A session that is not given one plays no sound.
     *
     * @param audio the client audio, or {@code null} for none
     */
    public void setAudio(@Nullable ClientAudio audio) {
        this.audio = audio;
    }

    /**
     * Sets the displayed game screen size with which the next startup, also a replay restart ({@link #reset}), places the start
     * screen of a replay ({@link ReplayRuntime#setScreenSize}). A session that is not given one uses the default screen size.
     *
     * @param screenWidth  the game screen width in map pixels
     * @param screenHeight the game screen height in map pixels
     * @throws IllegalArgumentException if a screen dimension is not positive
     */
    public void setScreenSize(int screenWidth, int screenHeight) {
        if (screenWidth <= 0 || screenHeight <= 0) {
            throw Exceptions.newIllegalArgumentException("The screen size {0} x {1} is not positive.", screenWidth, screenHeight);
        }

        this.screenWidth  = screenWidth;
        this.screenHeight = screenHeight;
    }

    /**
     * @return the first track of the game's music ({@link GameContext#getMusicTrack()}), or {@link Music#NONE} before the runtime exists
     */
    public int getMusicTrack() {
        return this.runtime == null ? Music.NONE : this.state.getGameContext().getMusicTrack();
    }

    /**
     * Sets the test harness listener called in a live game with the frame whose turn is about to be exchanged, before the exchange; the listener
     * may queue local commands ({@link #submitLocalCommand}) into that turn.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setTurnListener(@Nullable LongConsumer listener) {
        this.turnListener = listener;
    }

    /**
     * Sets the client side that presents the output of the game's ticks ({@link ReplayRuntime#setPresentationSink}): the output of each tick
     * that runs after this call is an effect of the tick that plays at the session's play step after it ({@link #followLoop}), also after a replay
     * restart. The startup phases and the loops that ran before are not presented; the loops of a seek are not presented either
     * ({@link TickEffects#setPresenting}).
     *
     * @param presentationSink the client side
     * @throws IllegalStateException if a presentation sink is already set
     */
    public void setPresentationSink(@NotNull PresentationSink presentationSink) {
        if (this.presentationSink != null) {
            throw Exceptions.newIllegalStateException("The presentation sink is set once.");
        }

        this.presentationSink = presentationSink;

        if (this.runtime != null) {
            this.runtime.setPresentationSink(presentationSink);
        }
    }

    /**
     * Sets the cursor modes of the local interface, which the client owns: the game's interface link reaches them through its own path
     * ({@link InterfaceLink#setLocalInterfaceMode}), and a seek back of the session ends them ({@link #requestSeek}).
     *
     * @param localInterfaceMode the cursor modes, or {@code null} for {@link LocalInterfaceMode#NONE}
     */
    public void setLocalInterfaceMode(@Nullable LocalInterfaceMode localInterfaceMode) {
        this.localInterfaceMode = localInterfaceMode != null ? localInterfaceMode : LocalInterfaceMode.NONE;

        this.state.getInterfaceLink().setLocalInterfaceMode(localInterfaceMode);
    }

    /**
     * Sets the listener of the changes of the game that the presentation sink did not present: every restore of the game, after the
     * session dropped what it derived from the game loops after the restored tick ({@link #onRestore}), such as a seek back, and the end of a
     * seek, whose game loops are not presented ({@link #followSeekEnd}).
     *
     * @param resyncListener the listener, or {@code null} for none
     */
    public void setResyncListener(@Nullable Runnable resyncListener) {
        this.resyncListener = resyncListener;
    }

    /**
     * @return the live game, or {@code null} for replay playback
     */
    public @Nullable LiveGame getLiveGame() {
        return this.liveGame;
    }

    /**
     * @return the live game of this session
     * @throws IllegalStateException if this session plays a replay
     */
    @NotNull LiveGame requireLiveGame() {
        if (this.liveGame == null) {
            throw Exceptions.newIllegalStateException("This session plays a replay, not a live game.");
        }

        return this.liveGame;
    }

    /**
     * @return the runtime of the started session
     * @throws IllegalStateException if the session has not started
     */
    private @NotNull ReplayRuntime requireRuntime() {
        ReplayRuntime current = this.runtime;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The session has not started.");
        }

        return current;
    }

    /**
     * @return {@code true} if this session plays a live game, {@code false} otherwise
     */
    public boolean isLive() {
        return this.liveGame != null;
    }

    /**
     * @return {@code true} if this session plays a live game whose replay is recorded ({@link Game#isReplayAllowed()}), {@code false} otherwise
     */
    public boolean isReplayRecorded() {
        return this.liveGame != null && this.state.isReplayAllowed();
    }

    /**
     * @return {@code true} if this session runs a live network game, {@code false} otherwise
     */
    public boolean isNetworkGame() {
        return this.liveGame != null && this.liveGame.isNetworkGame();
    }

    /**
     * @return {@code true} if the local player of the live game is an observer ({@link LiveGame#isLocalObserver()}), {@code false} otherwise
     */
    public boolean isLocalObserver() {
        return this.liveGame != null && this.liveGame.isLocalObserver();
    }

    /**
     * @return {@code true} if the last step awaited a network player's turn without running a frame, {@code false} otherwise
     */
    public boolean isWaitingForTurns() {
        return this.waitingForTurns;
    }

    /**
     * Returns the player whose units the interface shows as the local human's own ({@link LocalPlayerIds#getLocalPlayer()}): the owner of the local
     * human's units ({@link LiveGame#getLocalPlayer()}) unless the game's map set another player.
     *
     * @return the local player
     * @throws IllegalStateException if this session has no live game
     */
    public int getLocalPlayer() {
        int player = this.state.getInterfaceLink().getLocalPlayerIds().getLocalPlayer();
        int commandPlayer = this.requireLiveGame().getLocalPlayer();

        return player == LocalPlayerIds.NONE ? commandPlayer : player;
    }

    /**
     * @return {@code true} if a human other than the local player participates, {@code false} otherwise
     * @throws IllegalStateException if this session has no live game
     */
    public boolean hasOtherHuman() {
        return this.requireLiveGame().hasOtherHuman();
    }

    /**
     * @return the current game seed
     */
    public int getGameSeed() {
        return this.state.getGameContext().getGameSeed();
    }

    /**
     * @return the current live game speed from {@code 0} through {@code 6} ({@link ReplayFrameRunner#getLiveSpeed()})
     * @throws IllegalStateException if this session has no live game
     */
    public int getGameSpeed() {
        this.requireLiveGame();

        return this.state.requireReplayFrameRunner().getLiveSpeed();
    }

    /**
     * @return the outcome screen shown to the local player: {@code 0} running, {@code 2} defeat, {@code 3} victory or draw
     * @throws IllegalStateException if this session has no live game
     */
    public int getLiveOutcome() {
        return this.requireLiveGame().getLocalOutcome();
    }

    /**
     * @return the result of the game for the local player ({@link LiveGame#findLocalResult})
     * @throws IllegalStateException if this session has no live game
     */
    public @NotNull LocalResult findLocalResult() {
        return this.requireLiveGame().findLocalResult(this.state);
    }

    /**
     * @return {@code true} if the last drop of stalled players disconnected the local player from the others ({@link DisconnectResult#DISCONNECTED}), {@code false} otherwise
     */
    public boolean isDisconnected() {
        return this.state.getGameContext().getDisconnectResult() == DisconnectResult.DISCONNECTED.getValue();
    }

    /**
     * @return the running game's trigger local player, or {@code -1} before startup
     */
    public int getTriggerLocalPlayer() {
        return this.state.getTriggerContext() == null ? -1 : this.state.getTriggerContext().getLocalPlayer();
    }

    /**
     * Returns the colour a player is shown in under the client's player colour mode ({@link PlayerColorUtils#getShownColor}).
     *
     * @param player the player slot
     * @return the packed {@code 0xRRGGBBAA} colour, or {@code 0} without player colour rows
     */
    public int getShownColor(int player) {
        return getShownColor(this.state, this.getColorTables()::getPaletteColor, this.playerColorMode.getMode(), player);
    }

    /**
     * Copies the unit colour rows the player slots are shown with under the client's player colour mode ({@link PlayerColorUtils#copyShownRows}).
     *
     * @param destination the array receiving the eight palette indices of every player slot, left unchanged without player colour rows
     * @throws IOException if the {@code tunit.pcx} rows cannot be read
     */
    public void copyShownRows(byte @NotNull [] destination) throws IOException {
        PlayerTable players = this.state.getPlayerTable();
        PlayerColorRows rows = players.getPlayerColorRows();

        if (rows == null) {
            return;
        }

        UnitCreationContext creation = this.state.getUnitSystem().getUnitCreationContext();
        int localPlayer = creation != null ? creation.getLocalPlayer() : -1;

        PlayerColorUtils.copyShownRows(players, rows, this.gameData.getPlayerColorTables(),
                                       this.playerColorMode.getMode(), this.state.getLocalVision().isReplayOrObserver(), localPlayer,
                                       destination);
    }

    /**
     * @return {@code true} if a trigger phase gate pauses frame advancement, {@code false} otherwise
     */
    public boolean isGamePaused() {
        return this.state.getTriggerContext() != null && this.state.getTriggerContext().getPhaseGate() != 0;
    }

    /**
     * @return {@code true} if triggers are enabled while the phase gate is held, {@code false} otherwise
     */
    public boolean isTriggerPaused() {
        return this.state.getTriggerContext() != null && this.state.getTriggerContext().getTriggersEnabledWhileGated() != 0;
    }

    /**
     * @return the session's interface game flags; recorded replay flags are not applied
     */
    public int getGameFlags() {
        return this.gameFlags;
    }

    /**
     * Sets the game flags of a network game (the host's, which its advertisement carries), which its live game takes before its session
     * starts ({@link LiveGame#setGameFlags}).
     *
     * @param gameFlags the flags
     */
    public void setGameFlags(int gameFlags) {
        this.gameFlags = gameFlags;

        if (this.liveGame != null) {
            this.liveGame.setGameFlags(gameFlags);
        }
    }

    /**
     * @return the waiting-for-players countdown in seconds, or {@code -1} when not waiting
     */
    public int getNetworkWaitCountdown() {
        return this.liveGame == null ? -1 : this.liveGame.getWaitCountdown();
    }

    /**
     * Publishes the waiting-for-players countdown in the local interface state ({@link LiveGame#publishWaitCountdown()}).
     */
    public void publishNetworkWaitCountdown() {
        if (this.liveGame != null) {
            this.liveGame.publishWaitCountdown();
        }
    }

    /**
     * @return {@code true} if the waiting dialog's Drop Players may drop a player ({@link LiveGame#canDropWaitingPlayers}), {@code false} otherwise
     */
    public boolean canDropNetworkWaitingPlayers() {
        return this.liveGame != null && this.liveGame.canDropWaitingPlayers();
    }

    /**
     * Lists the players the waiting-for-players dialog shows; the shuffle reseeds and advances the game's C runtime generator.
     *
     * @return the players whose turns are overdue, with their connection states ({@link LiveGame#getWaitingPlayers})
     */
    public @NotNull List<@NotNull WaitingPlayer> getNetworkWaitingPlayers() {
        return this.liveGame == null ? List.of() : this.liveGame.getWaitingPlayers(this.state.getRuntimeRandom());
    }


    /**
     * Lists the players of the active-player walk ({@link ScrTriggerContext#getActivePlayers}) for the alliance and messaging dialogs: in a team
     * network game the force leaders in force order, otherwise slots {@code 0}-{@code 7}, either way without players out of the game.
     *
     * @return the active player slots in walk order, empty before the game's triggers exist
     */
    public int @NotNull [] getActivePlayers() {
        ScrTriggerContext triggers = this.state.getTriggerContext();

        return triggers == null ? new int[0] : triggers.getActivePlayers();
    }

    /**
     * @param slot a slot
     * @return the player record's type
     */
    public int getPlayerType(int slot) {
        return this.state.getPlayerTable().requirePlayer(slot).getType();
    }

    /**
     * @param slot a slot
     * @return the player record's force
     */
    public int getPlayerForce(int slot) {
        return this.state.getPlayerTable().requirePlayer(slot).getTeam();
    }

    /**
     * @param slot a slot
     * @return the player's name
     */
    public @NotNull String getPlayerName(int slot) {
        List<String> names = this.replay.getPlayerNames();

        return slot >= 0 && slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && slot < names.size() ? names.get(slot) : "";
    }

    /**
     * @return {@code true} if a network game has its teams option set, {@code false} otherwise
     */
    public boolean isTeamGame() {
        LiveGame game = this.liveGame;

        return game != null && game.isNetworkGame() && this.state.isTeamGame();
    }

    /**
     * @return {@code true} if the allies option is enabled and the tournament option is clear, {@code false} otherwise
     * @throws IllegalStateException if this session has no live game
     */
    public boolean areAlliancesAllowed() {
        this.requireLiveGame();

        return this.state.areAlliancesAllowed();
    }

    /**
     * @return the local player's alliance values for every player slot
     * @throws IllegalStateException if this session has no live game
     */
    public int @NotNull [] getLocalAlliances() {
        int local = this.getLocalPlayer();
        int[] alliances = new int[PlayerTable.PLAYER_SLOTS];

        for (int player = 0; player < alliances.length; player++) {
            alliances[player] = this.state.getPlayerTable().requirePlayerRelations().getAlliance(local, player);
        }

        return alliances;
    }

    /**
     * @return the local player's unsigned 16-bit shared vision mask
     * @throws IllegalStateException if this session has no live game
     */
    public int getLocalSharedVision() {
        return this.state.getPlayerTable().requirePlayerRelations().getSharedVision(this.getLocalPlayer()) & SHARED_VISION_MASK;
    }

    /**
     * @return {@code true} if a network Top vs Bottom game or a network game with more than one known player runs, {@code false} otherwise
     */
    public boolean hasMultiplayerMinimapButtons() {
        LiveGame game = this.liveGame;

        if (!this.chat.hasGameChat() || game == null || !game.isNetworkGame()) {
            return false;
        }

        if (this.state.getGameContext().getGameType() == GameTemplate.TYPE_TOP_VS_BOTTOM) {
            return true;
        }

        return this.chat.getPlayerCount() > 1;
    }


    /**
     * Starts the common replay runtime with the measured host timing ({@link HostTickClock#readElapsedTicks}).
     * Retains startup failures for inspection without publishing an executable world.
     *
     * @throws IllegalStateException if the session is closed or startup was already requested
     */
    public void startReplay() {
        this.startReplay(null);
    }

    /**
     * Stamps the started game's interface clock at the time of the interface clock ({@link #setInterfaceClock}): the interface tick starts
     * there, and the stall stamp lies two minutes before it. The start stamps them; a client whose clock stood still during the start stamps
     * them again on its next client frame.
     */
    public void stampInterfaceClock() {
        this.stampInterfaceClock(this.state);
    }

    /**
     * Stamps a game's interface clock at the time of the interface clock ({@link #stampInterfaceClock()}).
     *
     * @param game the game
     */
    private void stampInterfaceClock(@NotNull Game game) {
        LocalInterfaceState localInterface = game.getInterfaceLink().getLocalInterface();
        int now = (int) this.getInterfaceTime();

        localInterface.startInterfaceTick(now);
        localInterface.startStallStamp(now);
    }

    /**
     * Starts the common replay runtime with the measured host timing; a restart applies the viewer's choice of the vision before it to the new
     * world before it runs ({@link LocalVision#keepViewerChoice}). Retains startup failures for inspection without publishing an executable
     * world. The replay player of replay playback seeks back through the snapshots of its timeline ({@link #requestSeek}), or by a restart for a
     * game that cannot snapshot; a live game's plays forward only.
     *
     * @param previousVision the vision of the replay before a restart, or {@code null} for a first start
     * @throws IllegalStateException if the session is closed or startup was already requested
     */
    private void startReplay(@Nullable LocalVision previousVision) {
        if (this.closed || this.playbackRequested) {
            throw Exceptions.newIllegalStateException("Replay startup is unavailable for this session.");
        }

        this.playbackRequested = true;
        this.placementSelection.clear();

        try {
            this.hostTiming = this.hostTickClock::readElapsedTicks;

            // One set of sound channels per session; a restart reuses it.
            if (this.soundPlayback == null) {
                this.soundPlayback = new ClientSoundPlayback(this.soundCodecs, this.soundFiles, this.audio);
                this.soundPlayback.setSoundSection(this.soundSection);
            }

            this.soundPlayback.setEnabled(this.soundEffectsEnabled);

            this.runtime = this.createRuntime();

            this.useGame(this.runtime.getGame());
            this.prepareRuntime(this.runtime, this.hostTiming, previousVision);

            ScrSoundPlayer soundPlayer = this.listenToSounds(this.runtime);

            this.runtime.setSeekBack(this.liveGame == null);
            this.runtime.start(this.hostTiming.readElapsedTicks());

            if (this.liveGame != null && this.runtime.getFailure() == null) {
                this.saves.restore(this.runtime, this.liveGame);
            }

            if (this.liveGame != null && this.runtime.getSession() != null) {
                this.liveGame.attachReplaySession(this.runtime.getSession());
            }

            ReplayPlayer player = this.runtime.getPlayer();
            CommandRegistry<ScrCommandType<?>> commandTypes = this.runtime.getCommandTypes();
            SessionNetwork<?> network = this.sessionNetwork;

            if (player != null && commandTypes != null) {
                this.followGame(player.getSimulation(), commandTypes, soundPlayer);
            }

            if (network != null && this.liveGame != null && commandTypes != null && this.runtime.getFailure() == null) {
                this.chat.setGameChat(network.take(this.runtime, this.liveGame));
                this.followGame(this.runtime.getSimulation(), commandTypes, soundPlayer);
            }

            this.configureViewerSpeed(this.runtime);

            if (this.presentationSink != null) {
                this.runtime.setPresentationSink(this.presentationSink);
            }

            if (this.runtime.getFailure() != null) {
                this.retainFailure("Startup " + this.runtime.getPhase(), this.runtime.getFailure());
            }
        } catch (IOException | RuntimeException exception) {
            this.retainFailure("Startup " + (this.runtime == null ? CONSTRUCTION_PHASE : this.runtime.getPhase()), exception);
        }
    }

    /**
     * Creates the runtime of a new game of the session: a replay's or a live game's.
     *
     * @return the created runtime, neither set up nor started
     * @throws IOException                   if a required installed resource cannot be loaded
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    private @NotNull ReplayRuntime createRuntime() throws IOException {
        LiveGame live = this.liveGame;

        if (live == null) {
            return new ReplayRuntime(this.replay,
                                     this.mapFile,
                                     this.gameData,
                                     this.musicRotation,
                                     this.camera.getViewportWidth(), this.camera.getViewportHeight(),
                                     INSTRUCTION_LIMIT);
        }

        return ReplayRuntime.createLiveGame(this.replay,
                                            this.mapFile,
                                            this.gameData,
                                            live.getLocalPlayer(),
                                            live.getLocalSlot(),
                                            live.isNetworkGame(),
                                            live.getTeamSlotRaces(),
                                            this.musicRotation,
                                            this.camera.getViewportWidth(), this.camera.getViewportHeight(),
                                            INSTRUCTION_LIMIT);
    }

    /**
     * Sets up a created runtime for its start: the screen size of its start screen, its host timing, the replay viewer's local player, the
     * session's code constants, the viewer's choice of the vision before a restart ({@link LocalVision#keepViewerChoice}), the message lines,
     * the source file, a live game's session, the interface clock stamp, the local interface, the HUD's display panels ({@link ScrDisplayPanels})
     * and the replay viewer's playback.
     *
     * @param created        the created runtime
     * @param timing         the host timing of the runtime's game
     * @param previousVision the vision of the replay before a restart, or {@code null} for a first start
     * @throws IOException if the terrain palette or the source file cannot be read
     */
    private void prepareRuntime(@NotNull ReplayRuntime created, @NotNull HostTickSource timing, @Nullable LocalVision previousVision) throws IOException {
        Game game = created.getGame();

        created.setScreenSize(this.screenWidth, this.screenHeight);
        game.getInterfaceLink().getLocalDisplay().setInterfaceSize(this.camera.getViewport().getInterfaceWidth(), GameViewport.INTERFACE_HEIGHT);
        created.setHostTickSource(timing);
        created.getInitialization().setPreviousCheatFlags(this.previousCheatFlags);
        created.getInitialization().setLastReplayHeader(this.lastReplayHeader);

        if (this.liveGame == null && this.interactiveReplay) {
            created.useReplayLocalPlayer();
        }

        this.attachCodeConstants(game);

        if (previousVision != null) {
            game.getLocalVision().keepViewerChoice(previousVision.isRevealed(), previousVision.getHiddenPlayers());
        }

        // The message lines are written from the first trigger pass on, before any console exists: the localized
        // texts, the host clock, the subtitle option and the local layout are session inputs.
        MessageLines messageLines = game.getInterfaceLink().getMessageLines();

        messageLines.setHostClock(() -> (int) this.getInterfaceTime());
        messageLines.setSubtitles(this.gameSubtitles);

        if (this.messageLayout != null) {
            messageLines.setLayout(this.messageLayout);
        }

        if (this.textTables != null) {
            this.textTables.install(messageLines);
            this.storeForceNames(game.getGameContext(), this.textTables);
        }

        ColorTables colors = game.getInterfaceLink().getColorTables();

        messageLines.setNameColors(slot -> getShownColor(game, colors::getPaletteColor, this.playerColorMode.getMode(), slot));
        messageLines.setTeamForceNames(slot -> this.isTeamGame()
                                               ? this.getForceDisplayName(game.getPlayerTable().requirePlayer(slot).getTeam())
                                               : null);

        // The game loads from the replay file or the map file; a network setup comes from the lobby without a path, and its
        // session keeps the local copy of the map.
        LocalFile sourcePath = this.liveGame == null || this.liveGame.getSetup().getMapPath() != null
                               ? this.replayPath
                               : this.mapFiles.findArchiveFile();

        if (sourcePath != null) {
            created.setSourceFile(GameSourceFile.read(sourcePath));
        }

        if (this.sessionNetwork != null) {
            created.setSimulationDriver(this.sessionNetwork);
        }

        if (this.liveGame != null) {
            this.liveGame.startSession(game, created.getFrameTiming());
        }

        if (this.liveGame != null && this.liveGame.isNetworkGame()) {
            ClientCamera view = this.camera;

            this.liveGame.setSyncSource(game, () -> Math.max(0, (int) view.getY() / TerrainTileset.TILE_SIZE));
        }

        this.stampInterfaceClock(game);

        LocalInterfaceState localInterface = game.getInterfaceLink().getLocalInterface();

        resetSelectionPanels(localInterface);
        localInterface.setChatLabel(new byte[LocalInterfaceState.CHAT_LABEL_SIZE]);

        // The HUD's native display panels follow the refreshes the game requests from its start on.
        game.getInterfaceLink().setDisplayRefreshListener(new ScrDisplayPanels(this.getResources()));

        created.setPlaybackControl(this.playbackControl);
    }

    /**
     * Stores the localized default name of every force that the map does not name in a game context.
     *
     * @param context the game context
     * @param tables  the localized texts
     */
    private void storeForceNames(@NotNull GameContext context, @NotNull TextTables tables) {
        for (int force = 0; force < PlayerTable.FORCE_COUNT; force++) {
            if (this.getForceName(force) == null) {
                String name = ForceNamesUtils.resolveForceName(tables.getNetwork()::get, false, null, force + 1);

                context.setForceName(force, name.getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    /**
     * Adds the engine sound listener ({@link SoundEffectListener}) to the simulation of a runtime before the start, and so also for the startup
     * phases. The listener submits the sounds of the runtime's game to the tick effect journal of the simulation; they play through a sound
     * player of the session at the session's play steps, the sounds of the startup phases at the first, before the sounds of the first loop, also
     * when the first loop's frame step is without sound ({@link #stepFrame(boolean)}). The sound player places the sounds with the session's
     * view and presentation of the runtime's game.
     *
     * @param created the created runtime, not started, whose game the session shows
     * @return the sound player of the added listener
     * @throws IllegalStateException if the session has no sound playback
     */
    private @NotNull ScrSoundPlayer listenToSounds(@NotNull ReplayRuntime created) {
        ClientSoundPlayback sounds = this.soundPlayback;

        if (sounds == null) {
            throw Exceptions.newIllegalStateException("The session's sound playback is created at the replay's start.");
        }

        Simulation simulation = created.getSimulation();
        ScrSoundPlayer soundPlayer = new ScrSoundPlayer(sounds, this.view, this.presentation, this.camera);

        simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), soundPlayer));

        return soundPlayer;
    }

    /**
     * Follows the game of the runtime's simulation: the engine game session over the simulation ({@link #createGameSession}), the tick effect
     * journal of the simulation with the player of the sounds the sound listener submits to it ({@link #listenToSounds}), and the session's own
     * tick listener ({@link #onTick}, {@link #onRestore}). The live game, the camera and the interface time are parts of the saved states of a live
     * game.
     *
     * @param simulation   the simulation of the runtime's game: its replay player's, or the one the network session runs
     * @param commandTypes the native command types of the runtime's command dispatcher
     * @param soundPlayer  the player of the sounds of the simulation's game, whose listener was added before the game's start
     */
    private void followGame(@NotNull Simulation simulation, @NotNull CommandRegistry<ScrCommandType<?>> commandTypes,
                            @NotNull ScrSoundPlayer soundPlayer) {
        this.closeGameSession();

        LoopDriver driver = this.loopDriver;

        if (driver == null) {
            driver          = new LoopDriver(simulation);
            this.loopDriver = driver;
        } else {
            driver.setSimulation(simulation);
        }

        this.gameSession = this.createGameSession(driver, commandTypes);
        this.tickEffects = simulation.getEffects();
        this.soundPlayer = soundPlayer;

        simulation.addTickListener(new LoopFollower());

        LiveGame live = this.liveGame;

        if (live != null) {
            simulation.addStatePart(live);
            simulation.addStatePart(this.camera);
            simulation.addStatePart(this::saveInterfaceTime);
        }
    }

    /**
     * Saves the interface time of the game ({@link #getInterfaceTime()}), which goes on from the saved time after the restore.
     *
     * @return the saved interface time
     */
    private StatePart.@NotNull SavedValues saveInterfaceTime() {
        long time = this.getInterfaceTime();

        return () -> this.interfaceTimeOffset = time - this.interfaceClock.getAsLong();
    }

    /**
     * Creates the engine game session of the started game through the engine {@link SessionFactory}, over the driver that runs the game loops of
     * the replay session as the simulation's ticks. Replay playback is a replay session of the runtime's replay player. A live game is a local or
     * network session, the local player's commands queued into the outgoing turn ({@link LocalCommandSink}), which the native turns bring back to
     * the replay session; an observer of a network game has neither player nor commands. A network session has the status and the events of the live
     * game ({@link LiveGame#findNetworkStatus()}, {@link LiveGame#getNetworkEvents()}). The session keeps the native command types of the runtime's
     * command dispatcher as the game's command types.
     *
     * @param driver       the driver of the runtime's simulation
     * @param commandTypes the native command types of the runtime's command dispatcher
     * @return the created {@link GameSession} instance
     */
    private @NotNull GameSession createGameSession(@NotNull LoopDriver driver, @NotNull CommandRegistry<ScrCommandType<?>> commandTypes) {
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = this.state.getEngineGame();
        LiveGame live = this.liveGame;

        if (live == null) {
            ReplayPlayer player = this.getReplayPlayer();

            if (player == null) {
                throw Exceptions.newIllegalStateException("The started replay has no replay player.");
            }

            return SessionFactory.createReplay(this.work, driver, player, commandTypes);
        }

        if (live.isLocalObserver()) {
            return SessionFactory.createNetwork(this.work, driver, commandTypes, null, null, live.findNetworkStatus(), live.getNetworkEvents());
        }

        org.fogofwarlabs.sc4j.engine.player.Player localPlayer = engineGame.getPlayer(live.getLocalPlayer());
        CommandSink local = new LocalCommandSink(live, localPlayer);

        if (live.isNetworkGame()) {
            return SessionFactory.createNetwork(this.work, driver, commandTypes, localPlayer, local, live.findNetworkStatus(), live.getNetworkEvents());
        }

        return SessionFactory.createLocal(this.work, driver, commandTypes, localPlayer, local);
    }

    /**
     * Resolves the session locale once ({@link GameLocaleUtils#select}) and applies it to speech.
     *
     * @param requested     the requested locale, or {@code null} for the installed locale
     * @param gameDirectory the game installation directory
     */
    private void applyLocale(@Nullable String requested, @NotNull LocalFolder gameDirectory) {
        // The game data read the executable once; each new game state copies the parsed constants.
        this.codeConstants = this.gameData.getCodeConstants();

        if (!this.codeConstants.isKnown()) {
            LOGGER.warning("NATIVE CODE CONSTANTS unknown: " +
                           gameDirectory.getFolder(GameData.EXECUTABLE_DIRECTORY).getFile(GameData.EXECUTABLE_FILE_NAME));
        }

        this.attachCodeConstants(this.state);

        this.locale = this.installation.getResources().selectLocale(requested, gameDirectory);
        this.mapFiles.setPaths(this.installation.getResources().createSoundPaths(this.locale, this.audioSet));
        this.soundFiles.setPaths(this.installation.getResources().createSoundPaths(this.getSoundLocale(), this.audioSet));
    }

    /**
     * Copies the session's parsed code constants into a game state. Unknown constants do not prevent startup.
     *
     * @param target the game state
     */
    private void attachCodeConstants(@NotNull Game target) {
        if (this.codeConstants != null) {
            target.getGameContext().getCodeConstants().copyFrom(this.codeConstants);
        }
    }


    /**
     * Executes one replay frame with measured host ticks and retains the first failure.
     * Partial state remains visible, but cannot be retried as a completed frame.
     *
     * @return {@code true} if a frame completed, {@code false} otherwise
     */
    public boolean stepFrame() {
        return this.stepFrame(true);
    }

    /**
     * Executes one replay frame, optionally without its sounds, as when running unpaced: the next tick of the engine game session
     * ({@link GameSession#runTick()}). After the loop's tick the session follows the loop ({@link #followLoop}), where the loop's effects play,
     * its presentation through the presentation sink ({@link #setPresentationSink}). A stopped or finished game and a missing network player's
     * turn do not complete a frame ({@link #isWaitingForTurns()}). A step without sound first plays the effects queued before it, such as the
     * sounds of the startup phases ({@link #playQueuedEffects}); a failure of one runs no loop.
     *
     * @param audible whether the frame's sound events are played
     * @return {@code true} if a frame completed, {@code false} otherwise
     */
    public boolean stepFrame(boolean audible) {
        this.waitingForTurns = false;

        GameSession current = this.gameSession;

        if (current == null || !this.canStep()) {
            return false;
        }

        if (!audible && !this.playQueuedEffects()) {
            return false;
        }

        this.loopPending = false;
        this.setLoopsAudible(audible);

        boolean completed = current.runTick();
        boolean followed = this.followLoop();

        return followed && completed;
    }

    /**
     * Runs the game loops of the replay that some host time allows while the viewer's playback is paused, through the update of the replay
     * player ({@link ReplayRuntime#update}) at the pace of its pacer ({@link #getPacer()}): held paused ticks, each running the replay commands
     * of the current frame and the turn step, whose received turn runs the viewer's controls, without a frame. The session follows each loop
     * after its tick ({@link #followLoop}), before the next one is requested and after the update. The update stops at a loop the gate
     * refuses, when the playback resumes ({@link #setReplayPaused}, which the gate may call) and at the game's end. A finished replay runs paused
     * loops too; a stopped or ended replay, a replay whose playback is not paused and a live game run none.
     *
     * @param elapsedMilliseconds the host time since the last update in milliseconds
     * @param tickGate            called before each loop: {@code true} if the loop may run, {@code false} if the update stops
     * @return the loops that ran
     */
    public int updatePausedReplay(long elapsedMilliseconds, @NotNull BooleanSupplier tickGate) {
        ReplaySession replaySession = this.findReplaySession();

        if (this.closed || this.failure != null || replaySession == null || replaySession.isEnded() || !this.replayPaused) {
            return 0;
        }

        return this.updatePlayer(elapsedMilliseconds, tickGate);
    }

    /**
     * @return {@code true} if a seek of the replay runs ({@link #requestSeek}), {@code false} otherwise
     */
    public boolean isSeeking() {
        return this.runtime != null && this.runtime.isSeeking();
    }

    /**
     * Starts a seek of the replay to a frame, which {@link #updateSeek()} runs ({@link ReplayRuntime#requestSeek}): the game loops up to the frame
     * run without presentation and their sounds are discarded. A frame before the last completed frame first restores the game from the nearest
     * snapshot of the replay player's timeline, also at the replay's end, and the seek runs the replay's own frames from there, without the game
     * loops the playback ran paused. The restored game shows its captured vision and message lines, and the session drops what it derived from
     * the later loops: their queued effects. What the viewer chose carries over, as at a restart: the local selection is emptied after the
     * restore with no selection circle marked and the cursor modes end ({@link #clearLocalSelection}), the reveal, the players the vision
     * dialog unchecked ({@link LocalVision#keepViewerChoice}) and the saved screens ({@link GameContext#setSavedScreen}) stay, and the playback
     * goes on unpaused at the speed setting and factor it played at. A new seek replaces the running one, and the end of a seek goes to the
     * listener of the changes that were not presented ({@link #followSeekEnd}). A seek back after a game loop that failed in the simulation's tick
     * runner ({@link #canSeekBackPastFailure()}) restores a snapshot before the failed loop, which ends the failure, and the session drops the
     * stopping reason. A seek forward of a session that cannot step and any other seek after a failure start none; only a restart
     * ({@link #reset()}) leaves such a failure. A failed restore is retained as the stopping reason.
     * <p>
     * A replay whose game cannot snapshot ({@link ReplayRuntime#canSeekBack()}, a simulation plugin without a snapshot form) seeks back by a
     * restart instead ({@link #reset()}): the restarted replay keeps what the viewer chose as every restart does, and the seek runs forward from
     * the replay's start to the frame. A failed restart is retained as the stopping reason.
     *
     * @param frame the frame to reach
     */
    public void requestSeek(long frame) {
        ReplaySession replaySession = this.findReplaySession();
        ReplayRuntime current = this.runtime;

        if (this.closed || replaySession == null || current == null) {
            return;
        }

        boolean back = frame < replaySession.getLastCompletedFrame();

        if (this.failure != null && !(back && this.canSeekBackPastFailure())) {
            return;
        }

        if (!back && !this.canStep()) {
            return;
        }

        if (back && this.liveGame == null && !current.canSeekBack()) {
            this.seekFromRestart(frame);
            this.followSeekEnd();

            return;
        }

        LocalVision vision = this.state.getLocalVision();
        GameContext context = this.state.getGameContext();
        GameSpeed timing = current.getFrameTiming();
        boolean revealed = vision.isRevealed();
        int hiddenPlayers = vision.getHiddenPlayers();
        int[] savedScreensX = new int[GameContext.SAVED_SCREEN_COUNT];
        int[] savedScreensY = new int[GameContext.SAVED_SCREEN_COUNT];

        for (int slot = 0; slot < GameContext.SAVED_SCREEN_COUNT; slot++) {
            savedScreensX[slot] = context.getSavedScreenX(slot);
            savedScreensY[slot] = context.getSavedScreenY(slot);
        }

        int speedSetting = timing.getSpeedIndex();
        int speedFactor = timing.getFactor();

        try {
            current.requestSeek(frame);
        } catch (IOException | RuntimeException exception) {
            this.retainStepFailure(exception);
            this.followSeekEnd();

            return;
        }

        // The restore before the failed game loop ended the runtime's failure.
        if (this.failure != null && current.getFailure() == null) {
            this.failure = null;
        }

        if (back) {
            this.clearLocalSelection();
            vision.keepViewerChoice(revealed, hiddenPlayers);

            for (int slot = 0; slot < GameContext.SAVED_SCREEN_COUNT; slot++) {
                context.setSavedScreen(slot, savedScreensX[slot], savedScreensY[slot]);
            }

            this.resumeAfterSeekBack(speedSetting, speedFactor);
        }

        this.followSeekEnd();
    }

    /**
     * Seeks back a replay whose game cannot snapshot ({@link ReplayRuntime#canSeekBack()}): restarts the replay ({@link #reset()}) and seeks
     * forward from its start to the frame.
     *
     * @param frame the frame to reach
     */
    private void seekFromRestart(long frame) {
        try {
            this.reset();
        } catch (IOException exception) {
            this.retainFailure("Seek restart", exception);

            return;
        }

        ReplayRuntime restarted = this.runtime;

        if (restarted == null || !this.canStep()) {
            return;
        }

        try {
            restarted.requestSeek(frame);
        } catch (IOException | RuntimeException exception) {
            this.retainStepFailure(exception);
        }
    }

    /**
     * Empties the local selection after a seek back restored the game, as a start leaves it, marks the selection circles again for the empty
     * selection ({@link SelectionImages#rebuildNodes}) and ends the cursor modes of the local interface.
     */
    private void clearLocalSelection() {
        LocalSelection selection = this.state.getInterfaceLink().getLocalSelection();

        for (int position = 0; position < LocalSelection.CAPACITY; position++) {
            selection.setSelectedPoolIndexRaw(position, LocalSelection.EMPTY_SLOT);
        }

        // The panels show the emptied selection.
        this.state.getInterfaceLink().getLocalInterface().requestSelectionRefresh();
        this.presentation.getSelectionImages().rebuildNodes();
        this.localInterfaceMode.leaveModes();
    }

    /**
     * Lets the playback go on unpaused after a seek back, as a restarted replay starts: the replay player runs, the restored game's timing
     * takes the playing mode, and the speed setting and factor the viewer played at come back. A viewer that holds the playback paused pauses
     * it again ({@link #setReplayPaused}).
     *
     * @param setting the speed setting the viewer played at
     * @param factor  the factor the viewer played at
     */
    private void resumeAfterSeekBack(int setting, int factor) {
        ReplayRuntime current = this.requireRuntime();
        ReplayPlayer player = current.getPlayer();
        GameSpeed timing = current.getFrameTiming();

        this.replayPaused = false;
        this.pausedMode   = PLAYING_TIMING_MODE;

        if (player != null) {
            player.setPaused(false);
        }

        if (timing.getMode() != PLAYING_TIMING_MODE) {
            this.configureTiming(timing, timing.getSpeedIndex(), timing.getFactor(), PLAYING_TIMING_MODE);
        }

        this.restoreReplaySpeed(setting, factor);
    }

    /**
     * Runs the game loops of the seek ({@link #requestSeek}) for at most the replay player's seek budget, at least one loop
     * ({@link ReplayRuntime#update}). The session follows each loop after its tick ({@link #followLoop}); nothing presents the loops, the
     * replay player does not present their effects and their sounds are discarded. A failed loop ends the seek and is retained as the stopping
     * reason. The end of the seek goes to the listener of the changes that were not presented ({@link #followSeekEnd}).
     *
     * @return the loops that ran
     */
    public int updateSeek() {
        if (!this.isSeeking()) {
            return 0;
        }

        if (!this.canStep()) {
            this.cancelSeek();

            return 0;
        }

        int ran = this.updatePlayer(0, () -> true);

        if (this.failure != null) {
            this.cancelSeek();
        }

        return ran;
    }

    /**
     * Ends the seek of the replay where it is ({@link ReplayRuntime#cancelSeek()}); no later update runs its loops. The listener of the
     * changes that were not presented is called at its end ({@link #followSeekEnd}); without a seek nothing changes.
     */
    public void cancelSeek() {
        if (this.runtime != null) {
            this.runtime.cancelSeek();
        }

        this.followSeekEnd();
    }

    /**
     * Notes whether a seek of the replay runs. When a seek that ran at the session's last look runs no more, the listener of the changes that
     * were not presented is called ({@link #setResyncListener}).
     */
    private void followSeekEnd() {
        boolean seeking = this.isSeeking();
        boolean ended = this.seekRunning && !seeking;

        this.seekRunning = seeking;

        if (ended && this.resyncListener != null) {
            this.resyncListener.run();
        }
    }

    /**
     * Updates the replay player of the runtime while it seeks or its playback is paused ({@link ReplayRuntime#update}), following each loop it
     * runs after the loop's tick: before the next loop is requested and after the update. A failure of a loop or of following one is
     * retained as the stopping reason, and no further loop runs.
     * <p>
     * The paused loops play their sounds. The loops of a seek play none: the replay player does not present them
     * ({@link ReplayPlayer#requestSeek}) and the tick effect journal neither queues nor plays their effects ({@link TickEffects#setPresenting}).
     *
     * @param elapsedMilliseconds the host time since the last update in milliseconds
     * @param tickGate            called before each loop once the loop before it was followed
     * @return the loops that ran
     */
    private int updatePlayer(long elapsedMilliseconds, @NotNull BooleanSupplier tickGate) {
        BooleanSupplier gate = () -> {
            this.followLoop();

            return this.failure == null && tickGate.getAsBoolean();
        };

        this.loopPending = false;
        this.setLoopsAudible(true);

        try {
            return this.requireRuntime().update(elapsedMilliseconds, gate);
        } catch (RuntimeException exception) {
            this.retainStepFailure(exception);

            return 0;
        } finally {
            this.followLoop();
            this.followSeekEnd();
        }
    }

    /**
     * Sets whether the game loops that run next play their sounds ({@link ScrSoundPlayer#setAudible}), for loops the session presents: a frame
     * step without sound mutes the game's sound player and still presents its loop's other effects ({@link #setPresentationSink}). The
     * player mutes a sound when it plays; the step plays the effects queued before it first ({@link #playQueuedEffects}).
     *
     * @param audible whether the loops' sounds play
     */
    private void setLoopsAudible(boolean audible) {
        if (this.soundPlayer != null) {
            this.soundPlayer.setAudible(audible);
        }
    }

    /**
     * Plays the effects the tick effect journal queued before the next loop ({@link TickEffects#play()}), such as the sounds of the startup
     * phases, before a frame step without sound mutes the game's sound player ({@link #setLoopsAudible}); the step then mutes only the sounds
     * of its own loop. A failure of an effect is retained as the stopping reason.
     *
     * @return {@code true} if the queued effects played, {@code false} if one failed
     */
    private boolean playQueuedEffects() {
        TickEffects effects = this.tickEffects;

        if (effects == null) {
            return true;
        }

        try {
            effects.play();
        } catch (RuntimeException exception) {
            this.retainStepFailure(exception);

            return false;
        }

        return true;
    }

    /**
     * Runs the next game loop with a frame as the engine game session's tick ({@link LoopDriver}): a live game's loop runs once the players'
     * turns for its frame arrived ({@link ReplayRuntime#runTick()}). A session game's loop runs through its network game once the network session
     * exists and the participants' inputs arrived; until then it waits as for a turn. A failed loop is retained as the stopping reason.
     *
     * @return {@code true} if a frame completed, {@code false} otherwise
     */
    private boolean runFrame() {
        try {
            SessionNetwork<?> network = this.sessionNetwork;

            if (this.liveGame != null && this.turnListener != null) {
                this.turnListener.accept(this.state.getCurrentFrame());
            }

            // Until the network session exists a session game waits, unless the local participant left: its live game then ends.
            if (network != null && !network.pollStart() && !network.isLeft()) {
                return this.waitForTurns();
            }

            if (this.liveGame != null && !this.liveGame.exchangeTurn(this.state.getCurrentFrame())) {
                // A session game's live game refuses a frame only after the local departure, which ended the game.
                if (network != null) {
                    return false;
                }

                return this.waitForTurns();
            }

            ReplayRuntime current = this.requireRuntime();

            if (current.runTick()) {
                return true;
            }

            // A session game whose tick did not run and did not end waits for a participant's inputs.
            if (network != null && current.getGame().getEnd() == null) {
                return this.waitForTurns();
            }

            return false;
        } catch (RuntimeException exception) {
            this.retainStepFailure(exception);

            return false;
        }
    }

    /**
     * Notes that the live game waits for a network player's turn ({@link #isWaitingForTurns()}).
     *
     * @return {@code false}: no frame completed
     */
    private boolean waitForTurns() {
        this.waitingForTurns = true;

        return false;
    }

    /**
     * Notes a game loop that the simulation ran, which the session follows after the loop's tick ({@link #followLoop}). The listener only reads
     * the game.
     *
     * @param game the engine game after the loop
     * @param tick the tick of the loop
     */
    private void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        this.loopPending = true;
    }

    /**
     * Drops what the session derived from the game loops after the tick a restore brought the game back to: the noted loop and the effects
     * queued for the next play step ({@link TickEffects#dropQueued}). The HUD shows the restored game: its display refreshes
     * ({@link InterfaceLink#requestDisplayRefresh}) with the restored selection of its panels. Then the listener of the changes that were not
     * presented is called ({@link #setResyncListener}).
     */
    private void onRestore() {
        this.loopPending = false;

        TickEffects effects = this.tickEffects;

        if (effects != null) {
            effects.dropQueued();
        }

        this.state.getInterfaceLink().requestDisplayRefresh();

        if (this.resyncListener != null) {
            this.resyncListener.run();
        }
    }

    /**
     * Follows the game loop that the simulation ran last ({@link #onTick}), after the loop's tick and outside it: the loop's effects play
     * ({@link TickEffects#play()}), its sounds when it was audible and its presentation through the presentation sink
     * ({@link #setPresentationSink}). A failure, also one of an effect, is retained as the stopping reason.
     *
     * @return {@code true} if the session followed a loop, {@code false} if no loop ran or following it failed
     */
    private boolean followLoop() {
        if (!this.loopPending) {
            return false;
        }

        this.loopPending = false;

        try {
            TickEffects effects = this.tickEffects;

            if (effects != null) {
                effects.play();
            }

            return true;
        } catch (RuntimeException exception) {
            this.retainStepFailure(exception);

            return false;
        }
    }

    /**
     * Retains the failure of a game loop step as the stopping reason, with the runtime phase, the last completed frame and the
     * state frame, and its boundary.
     *
     * @param exception the failure of the step
     */
    private void retainStepFailure(@NotNull Exception exception) {
        this.retainFailure("Blocked in " + this.requireRuntime().getPhase() + " after completed frame " + this.getLastCompletedFrame() +
                           ", state frame " + this.state.getCurrentFrame(), exception);
    }

    /**
     * Stores the failure that stopped the game and logs the stack of its innermost cause.
     *
     * @param place     the step that failed, the first part of the status ({@link #getStatus()})
     * @param exception the failure
     */
    private void retainFailure(@NotNull String place, @NotNull Throwable exception) {
        SessionFailure retained = new SessionFailure(place, exception);

        LOGGER.warning("SIMULATION STOP: " + retained.describeStack());

        this.failure = retained;
    }

    /**
     * Recreates the current inspection or replay startup state and clears selection while retaining the camera. A restarted replay keeps the speed
     * setting and factor its viewer played at.
     *
     * @throws IOException                   if the embedded map cannot be loaded
     * @throws IllegalStateException         if the session is closed
     * @throws UnsupportedOperationException if this session has a live game
     */
    public void reset() throws IOException {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The session is closed.");
        }

        if (this.liveGame != null) {
            throw Exceptions.newUnsupportedOperationException("A live game cannot be restarted; start a new game instead.");
        }

        Game initialState = ReplayLoaderUtils.createReplayInspectionState(this.replay, this.mapFile, this.gameData);
        boolean restartPlayback = this.playbackRequested;
        LocalVision previousVision = this.state.getLocalVision();
        GameSpeed previousTiming = this.runtime == null ? null : this.runtime.getFrameTiming();

        // The restarted game keeps cheat flags of the game it replaces.
        this.previousCheatFlags = this.state.getCheatFlags();

        this.clearRestartState();
        this.closeGameSession();
        this.useGame(initialState);
        this.attachCodeConstants(initialState);

        this.runtime           = null;
        this.tickEffects       = null;
        this.soundPlayer       = null;
        this.hostTiming        = null;
        this.playbackRequested = false;

        if (restartPlayback) {
            this.startReplay(previousVision);
        }

        if (previousTiming != null) {
            this.restoreReplaySpeed(previousTiming.getSpeedIndex(), previousTiming.getFactor());
        }
    }

    /**
     * Clears what the session keeps of the game before a restart: the replay pause, the failure and the selected placement.
     */
    private void clearRestartState() {
        this.replayPaused = false;
        this.pausedMode   = PLAYING_TIMING_MODE;
        this.failure      = null;

        this.placementSelection.clear();
    }

    /**
     * Makes a game the session's game state, with a new view and presentation over it, and closes the game it replaces
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#close()}). A failing close is logged and the game still replaces the old one. The game starts
     * with the colours of a new game ({@link InterfaceLink#loadColors}).
     *
     * @param game the game, not started yet
     * @throws IOException if the colour tables cannot be read
     */
    private void useGame(@NotNull Game game) throws IOException {
        game.getInterfaceLink().loadColors(this.getResources(), this.mapFile.getTileset());

        if (this.state != game) {
            IgnoreException.execute(
                    this.state.getEngineGame()::close
            );
        }

        this.state        = game;
        this.view         = new ScrGameView(game, this.getResources());
        this.presentation = new ScrPresentation(game);
    }

    /**
     * Configures the speed a started replay's viewer starts at: the viewer's speed setting with factor {@code 1}, which is the replay's speed and
     * the speed its trigger Waits count down with. A live game, a replay without the interactive viewer and a failed start keep their speed.
     *
     * @param started the started runtime
     */
    private void configureViewerSpeed(@NotNull ReplayRuntime started) {
        if (this.liveGame == null && this.interactiveReplay && started.getFailure() == null) {
            started.configureSpeed(this.replaySpeedSetting, START_TIMING_FACTOR, PLAYING_TIMING_MODE);
        }
    }

    /**
     * Restores the speed of a restarted replay or of a game a seek back restored: an unchanged setting and factor leave the duration table
     * intact; a change rebuilds it and, in the interactive viewer, makes the setting the game speed option.
     *
     * @param setting the speed setting from {@code 0} through {@code 6}
     * @param factor  the factor
     */
    private void restoreReplaySpeed(int setting, int factor) {
        if (this.runtime == null || this.liveGame != null) {
            return;
        }

        GameSpeed timing = this.runtime.getFrameTiming();

        if (timing.getSpeedIndex() == setting && timing.getFactor() == factor) {
            return;
        }

        if (this.interactiveReplay && this.runtime.getSession() != null) {
            this.runtime.configureSpeed(setting, factor, timing.getMode());
        } else {
            this.configureTiming(timing, setting, factor, timing.getMode());
        }
    }


    /**
     * Presses the replay viewer's Slow Down: queues its Replay Speed command ({@link ReplaySession#decreaseSpeed()}).
     * Without a replay session nothing happens.
     */
    public void decreaseReplaySpeed() {
        ReplaySession replaySession = this.findReplaySession();

        if (replaySession != null) {
            replaySession.decreaseSpeed();
        }
    }

    /**
     * Presses the replay viewer's Speed Up: queues its Replay Speed command ({@link ReplaySession#increaseSpeed()}).
     * Without a replay session nothing happens.
     */
    public void increaseReplaySpeed() {
        ReplaySession replaySession = this.findReplaySession();

        if (replaySession != null) {
            replaySession.increaseSpeed();
        }
    }

    /**
     * Presses the replay viewer's Play/Pause: queues its Replay Speed command ({@link ReplaySession#playOrPause()}).
     * Without a replay session nothing happens.
     */
    public void playOrPauseReplay() {
        ReplaySession replaySession = this.findReplaySession();

        if (replaySession != null) {
            replaySession.playOrPause();
        }
    }

    /**
     * Clicks the replay viewer's seek bar: queues its Replay Seek command ({@link ReplaySession#seek(int)}).
     * Without a replay session nothing happens.
     *
     * @param frame the frame to seek to
     */
    public void seekReplay(int frame) {
        ReplaySession replaySession = this.findReplaySession();

        if (replaySession != null) {
            replaySession.seek(frame);
        }
    }

    /**
     * @return the runtime of the started game, a replay's or a live game's, or {@code null} before its startup
     */
    @Nullable ReplayRuntime findRuntime() {
        return this.runtime;
    }

    /**
     * @return the session of the replay that plays, or {@code null} before its startup and in a live game
     */
    private @Nullable ReplaySession findReplaySession() {
        return this.runtime == null || this.liveGame != null ? null : this.runtime.getSession();
    }

    /**
     * Places the game start's screen in the local view ({@link StartScreenUtils#placeStartScreen}): a replay start already placed
     * it with the set screen size ({@link #setScreenSize}), a live player's start places it now with the displayed screen size on
     * the local player's start location, and a world without a start places it on the start location of the replay's first
     * human.
     *
     * @param screenWidth  the game screen width in map pixels of a live player's start or a world without a start
     * @param screenHeight the game screen height in map pixels of a live player's start or a world without a start
     * @return the placed screen top-left {@code {x, y}} in map pixels, or {@code null} without a human player or a start location
     */
    public int @Nullable [] placeStartScreen(int screenWidth, int screenHeight) {
        LocalView view = this.state.getInterfaceLink().getLocalView();
        int player = this.runtime != null ? this.runtime.getInitialization().findStartScreenPlayer()
                                          : ReplayInitialization.findFirstHuman(this.replay.getHeader());

        if (!view.isKnown() && !StartScreenUtils.placeStartScreen(this.state, player, screenWidth, screenHeight)) {
            return null;
        }

        return new int[]{view.getScreenX(), view.getScreenY()};
    }


    /**
     * Stops playing game, interface and map sound effects without throwing.
     */
    public void stopSoundEffects() {
        if (this.soundPlayback != null) {
            this.soundPlayback.stopAll();
        }
    }

    /**
     * Plays a sound through the session's sound channels outside the simulation without throwing.
     *
     * @param soundId        the sfxdata index
     * @param sourceUnitType the unit type for per-unit channel rules, or {@code -1}
     * @param volume         the volume from {@code 0} through {@code 100}
     * @return {@code true} if a channel started, {@code false} otherwise
     */
    public boolean playInterfaceSound(int soundId, int sourceUnitType, int volume) {
        return this.soundPlayback != null && this.soundPlayback.playInterface(this.gameData.getSoundTypes(), soundId, sourceUnitType, volume);
    }

    /**
     * Plays a map sound ({@link SessionMapFiles#read}) on the session's map sound channels, outside the installed sound definitions. Never throws.
     *
     * @param wave   the WAVE file
     * @param volume the volume from {@code 0} through {@code 100}
     * @return the playing sound, or {@code null} if nothing started
     */
    public @Nullable PlayingSound playMapSound(byte @NotNull [] wave, int volume) {
        return this.soundPlayback == null ? null : this.soundPlayback.playData(wave, volume);
    }

    /**
     * Stops a sound started by {@link #playMapSound}; a finished or replaced sound does nothing. Never throws.
     *
     * @param sound the playing sound
     */
    public void stopMapSound(@NotNull PlayingSound sound) {
        if (this.soundPlayback != null) {
            this.soundPlayback.stopData(sound);
        }
    }


    /**
     * Leaves an active network game. Closing the session also leaves it.
     */
    public void leaveNetwork() {
        if (this.liveGame != null && this.liveGame.isNetworkGame()) {
            this.liveGame.leaveNetwork();
        }
    }

    /**
     * Requests that the live game drop players whose turns are overdue.
     */
    public void dropWaitingPlayers() {
        if (this.liveGame != null) {
            this.liveGame.dropWaitingPlayers();
        }
    }


    /**
     * Queues a local player's command into the next outgoing turn for execution and recording.
     * Pause and Resume commands remain outside the recorded command stream. The command of the interface's player ({@link #getLocalPlayer()}) is
     * issued by the local human's slot ({@link LiveGame#getLocalPlayer()}).
     *
     * @param player  the issuing player slot: the interface's player or the local human's slot
     * @param opcode  the command type byte
     * @param payload the command bytes after the type byte
     * @return {@code true} if queued, {@code false} otherwise
     * @throws IllegalArgumentException if the player is not the local player
     * @throws IllegalStateException    if this session has no live game
     */
    public boolean submitLocalCommand(int player, int opcode, byte @NotNull [] payload) {
        LiveGame game = this.requireLiveGame();

        if (player != game.getLocalPlayer() && player != this.getLocalPlayer()) {
            throw Exceptions.newIllegalArgumentException("Only the local player {0} issues commands, not {1}.", game.getLocalPlayer(), player);
        }

        return game.submit(opcode, payload);
    }

    /**
     * Toggles the local cheat setting of the live network game.
     *
     * @return {@code true} if enabled after the toggle, {@code false} otherwise
     * @throws IllegalStateException if this session has no live game
     */
    public boolean toggleLocalCheats() {
        LiveGame game = this.requireLiveGame();

        game.setLocalCheatsAllowed(!game.isLocalCheatsAllowed());

        return game.isLocalCheatsAllowed();
    }

    /**
     * Handles text entered between frames in a live single-player game.
     * Queues recognized cheats or discards other text; text checked as a cheat reseeds the game's C runtime generator from
     * the current time ({@link LiveGame#submitText}).
     *
     * @param text the typed line
     * @return {@link LiveGame#TEXT_CHEAT}, {@link LiveGame#TEXT_CHEAT_UNCHANGED} or {@link LiveGame#TEXT_DISCARDED}
     * @throws IllegalStateException if this session has no live game or has not started
     */
    public int submitChat(@NotNull String text) {
        LiveGame game = this.requireLiveGame();

        if (this.state.getFrame() == null || this.state.getCreepField() == null) {
            throw Exceptions.newIllegalStateException("Chat input requires a started game.");
        }

        return game.submitText(text, this.state.getCheatFlags(), this.state.areCheatsEnabled(), this.state.getRuntimeRandom(), readUnixTime());
    }

    /**
     * Applies the local critter effect between frames. It is not a command and is not recorded.
     *
     * @param poolIndex the clicked critter's pool slot in the unit pool
     * @return {@code true} if a live critter was killed, {@code false} otherwise
     * @throws IllegalStateException if this session has no live game
     */
    public boolean killCritterFromInterface(int poolIndex) {
        this.requireLiveGame();

        if (this.state.getUnitSystem().getUnitPool() == null || poolIndex <= 0 ||
            poolIndex > this.state.getUnitSystem().getUnitPool().getCapacity()) {
            return false;
        }

        Unit unit = this.state.getUnitSystem().getUnitPool().getUnit(poolIndex);
        int type = unit.getUnitId();
        boolean critter = type == ScrUnitIds.CRITTER_RHYNADON ||
                          type == ScrUnitIds.CRITTER_BENGALAAS ||
                          type >= ScrUnitIds.CRITTER_SCANTID && type <= ScrUnitIds.CRITTER_URSADON;

        if (!this.state.getUnitSystem().getUnitPool().isAllocated(poolIndex) || unit.getSpriteOrNull() == null || !critter) {
            return false;
        }

        this.state.getLocalInterfaceEffects().killCritter(unit, INSTRUCTION_LIMIT);

        return true;
    }

    /**
     * Completes the trigger local player's Center View wait after the camera reaches its target. Call between frames.
     *
     * @throws IllegalStateException if the session has no started game
     */
    public void completeCenterView() {
        if (this.state.getTriggerContext() == null) {
            throw Exceptions.newIllegalStateException("Center View completion requires a started game.");
        }

        this.state.getTriggerContext().completeCenterView();
    }

    /**
     * Completes the trigger local player's transmission wait when the local portrait timer expires.
     * Call between frames; this local input is not recorded.
     *
     * @throws IllegalStateException if the session has no started game
     */
    public void completeTransmission() {
        if (this.state.getTriggerContext() == null) {
            throw Exceptions.newIllegalStateException("Transmission completion requires a started game.");
        }

        this.state.getTriggerContext().completeTransmission();
    }

    /**
     * @return the colours of the game
     */
    public @NotNull ColorTables getColorTables() {
        return this.state.getInterfaceLink().getColorTables();
    }

    /**
     * @return {@code true} if the game is started and has not failed, {@code false} otherwise
     */
    public boolean hasCyclingColors() {
        ReplayRuntime current = this.runtime;

        return current != null && current.getFailure() == null;
    }

    /**
     * Advances the colour cycles of the game by one step as a local action ({@link InterfaceLink#runLocalAction}).
     */
    public void advanceColorCycles() {
        InterfaceLink link = this.state.getInterfaceLink();

        link.runLocalAction(link.getPaletteAnimation()::update);
    }

    /**
     * Applies the selected live game speed immediately without sending or recording a command.
     *
     * @param speed the game speed, {@code 0} (Slowest) through {@code 6} (Fastest)
     * @throws IllegalArgumentException if the speed is out of range
     * @throws IllegalStateException    if the speed is valid but this session has no live game
     */
    public void applyGameSpeedSetting(int speed) {
        if (speed < 0 || speed > GameSpeed.FASTEST) {
            throw Exceptions.newIllegalArgumentException("Game speed must be 0 through 6: {0}", speed);
        }

        this.requireLiveGame();
        this.state.setRequestedGameSpeed(speed);
    }

    /**
     * Requests a pause from the live game.
     *
     * @throws IllegalStateException if this session has no live game
     */
    public void requestPause() {
        this.requireLiveGame().requestPause();
    }

    /**
     * Requests a resume from the live game.
     *
     * @throws IllegalStateException if this session has no live game
     */
    public void requestResume() {
        this.requireLiveGame().requestResume();
    }

    /**
     * Requests a restart of the live game ({@link LiveGame#requestRestartGame}).
     *
     * @throws IllegalStateException if this session has no live game
     */
    public void requestRestartGame() {
        this.requireLiveGame().requestRestartGame();
    }

    /**
     * Queues the live game's selected network latency. A session game sends nothing: its latency is the least input delay of this machine
     * ({@link ScrNetworkGameFactory#setMinimumDelay}), the native turns in transit of the latency.
     *
     * @param latency the latency {@code 0} low, {@code 1} high, {@code 2} extra high
     * @throws IllegalStateException if this session has no live game
     */
    public void requestLatency(int latency) {
        LiveGame live = this.requireLiveGame();
        SessionNetwork<?> network = this.sessionNetwork;

        if (network == null) {
            live.requestLatency(latency);

            return;
        }

        this.sessionLatency = latency;
        network.setLatency(latency);
        LOGGER.info("SESSION GAME LATENCY: " + latency + ", least input delay " + SessionNetwork.getMinimumDelay(latency) + " ticks");
    }

    /**
     * @return the live game's network latency ({@link LiveGame#getLatency()}); a session game's is the Latency menu's local choice
     * @throws IllegalStateException if this session has no live game
     */
    public int getLatency() {
        LiveGame live = this.requireLiveGame();

        return this.sessionNetwork == null ? live.getLatency() : this.sessionLatency;
    }

    /**
     * Returns whether a session game's network game closed: the other machines took the local departure, or this session closed.
     *
     * @return {@code true} if a session game's network game closed, {@code false} otherwise or for any other game
     */
    public boolean isNetworkGameClosed() {
        SessionNetwork<?> network = this.sessionNetwork;

        return network != null && network.isClosed();
    }

    /**
     * @return {@code true} if this session runs a session game on an engine network game ({@link #startSession}), {@code false} otherwise
     */
    public boolean isSessionGame() {
        return this.sessionNetwork != null;
    }

    /**
     * Runs the frames of a session game due after some client time through its network game's pacer ({@link NetworkGame#runDueTicks}): each
     * through the frame, which runs one frame by {@link #stepFrame} with the client's work around it. The pacer runs the live game loop's frame
     * schedule at the game's frame duration ({@link ScrNetworkGameFactory#createPacer}): a frame that waits for a player's turn keeps its time
     * within the lag limit of the live speed, and the frames a rollback runs again are not paced. An unpaced pass runs frames regardless of the
     * time. Before the network session exists, which {@link #updateNetworkGame()} creates, and after the network game closed, no frame runs.
     *
     * @param elapsedMilliseconds the client time since the previous pass in milliseconds
     * @param unpaced             whether the frames run regardless of the time
     * @param frame               runs one frame ({@link #stepFrame}): {@code true} if it ran, {@code false} if the pass stops
     * @return the frames that ran
     * @throws IllegalStateException if this session runs no session game
     * @throws UncheckedIOException  if the network fails
     */
    public int runSessionFrames(long elapsedMilliseconds, boolean unpaced, @NotNull BooleanSupplier frame) {
        SessionNetwork<?> network = this.sessionNetwork;

        if (network == null) {
            throw Exceptions.newIllegalStateException("This session runs no session game.");
        }

        return network.runDueTicks(elapsedMilliseconds, unpaced, frame);
    }

    /**
     * Ends the wait of a network game for the other players while something holds the game ({@link LiveGame#endWait()}).
     */
    void endWait() {
        if (this.liveGame != null) {
            this.liveGame.endWait();
        }
    }

    /**
     * Carries out the work of a session game's network game between the frames: it creates the network session once the other machines are ready,
     * and after the local leave it answers the other machines until they took the departure, then closes the network game. Any other game does
     * nothing.
     */
    public void updateNetworkGame() {
        SessionNetwork<?> network = this.sessionNetwork;

        if (network != null) {
            network.update();
        }
    }


    /**
     * Writes the live game's recorded commands through its last completed frame as the contents of a replay file.
     * <p>
     * The game thread at the end of the game and the thread of the tick watch both write the replay: one write runs at a time, and each copies the
     * recorded commands when it runs ({@link LiveGame#writeReplay}).
     *
     * @return the contents of the replay file
     * @throws IOException           if the replay cannot be written
     * @throws IllegalStateException if this session has no live game
     */
    public synchronized byte @NotNull [] writeReplay() throws IOException {
        LiveGame game = this.requireLiveGame();
        long frames = Math.max(0, this.getLastCompletedFrame());

        return game.writeReplay(frames, System.currentTimeMillis() / MILLISECONDS_PER_SECOND);
    }


    /**
     * Closes this resource, relinquishing any underlying resources.
     * <p>
     * Closes the session once, leaves an active network game (a session game's network game answers the other machines until they took the
     * departure, {@value NetworkGame#DEPARTURE_MILLIS} ms at most), closes the current game
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#close()}), releases its sound playback, closes the engine game session and the session's
     * work scope, which waits for a desync dump still being written. The installation is closed only when this session opened it; a borrowed
     * installation remains open. A failing step is logged and the later steps still run.
     */
    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            this.placementSelection.clear();

            IgnoreException.execute(
                    this::leaveNetworkGame,
                    this::closeSessionNetwork,
                    this.chat::detachCommunity,
                    this.state.getEngineGame()::close,
                    this::closeSoundPlayback,
                    this::closeGameSession,
                    this.work::close,
                    this::closeOwnedInstallation
            );
        }
    }

    /**
     * Closes the engine game session of the started game, if one was created, which closes its work scope.
     */
    private void closeGameSession() {
        GameSession current = this.gameSession;

        if (current != null) {
            this.gameSession = null;

            current.close();
        }
    }

    /**
     * Leaves the live game if it is a network game.
     */
    private void leaveNetworkGame() {
        if (this.liveGame != null && this.liveGame.isNetworkGame()) {
            this.liveGame.leaveNetwork();
        }
    }

    /**
     * Closes a session game's network game: answers the other machines until they took the local departure, for
     * {@value NetworkGame#DEPARTURE_MILLIS} ms at most.
     */
    private void closeSessionNetwork() {
        SessionNetwork<?> network = this.sessionNetwork;

        if (network != null) {
            network.close();
        }
    }

    /**
     * Closes the sound playback, if one was created.
     */
    private void closeSoundPlayback() {
        if (this.soundPlayback != null) {
            this.soundPlayback.close();
        }
    }

    /**
     * Closes the installation if this session opened it.
     */
    private void closeOwnedInstallation() {
        if (this.ownsInstallation) {
            this.installation.close();
        }
    }
}
