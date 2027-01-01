package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.debug.CommandFeed;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueFolders;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.CreateGameScreen;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleLayout;
import org.fogofwarlabs.sc4j.scr.client.ui.console.MessageAreaUtils;
import org.fogofwarlabs.sc4j.scr.client.world.GameScreenCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.game.session.DesyncReport;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanGameChat;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.room.*;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HexFormat;

/**
 * Starts the sessions of the requested games: a replay, the game of the launch options or a game of the menus, among them the network game of a
 * lobby or a room.
 */
final class GameStarter {
    private static final @NotNull Logger LOGGER = Logger.of(GameStarter.class);

    /**
     * The default turns in transit for new and saved LAN games.
     */
    private static final int DEFAULT_NETWORK_TURNS_IN_TRANSIT = 3;

    private static final int MESSAGE_TEXT_WIDTH_RESERVE = 20;

    /**
     * Starts a LAN game whose lobby counted down: the lobby's table resolves with the host's seed, the local player plays its own record, and the
     * game takes over the lobby's turn stream with three own turns in transit.
     * <p>
     * The game of an engine room ({@link EngineRoomClient}) starts instead on the room's network game ({@link #startSessionGame}).
     * <p>
     * The game writes its desync dump to the desync folder ({@link DesyncReport#setTarget}).
     *
     * @param clientContext the client resources
     * @param request       the network game request of the lobby
     * @param gameDirectory the StarCraft: Remastered data folder
     * @param locale        the session locale, or {@code null} for the installed one
     * @param build         the run's build identity, which the desync dump names
     * @return the started session
     * @throws IOException if the LAN game has no lobby or map, or the game cannot be loaded
     */
    private static @NotNull ClientSession startNetworkGame(@NotNull ClientContext clientContext,
                                                           @NotNull GlueGameRequest request,
                                                           @NotNull LocalFolder gameDirectory,
                                                           @Nullable String locale, @NotNull String build) throws IOException {
        if (request.getRoomClient() instanceof EngineRoomClient<?> engineClient) {
            return startSessionGame(clientContext, request, engineClient, gameDirectory, locale, build);
        }

        LanClient lanClient = request.getLanClient();
        LocalFile mapPath = request.getPath();
        LanLobby lobby = lanClient == null ? null : lanClient.getLobby();
        ProviderSession providerSession = lanClient == null ? null : lanClient.getSession();

        if (mapPath == null || lobby == null || providerSession == null) {
            throw Exceptions.newIOException("The LAN game has no lobby or map.");
        }

        SavedGame saved = lanClient.getSavedGame();

        if (saved != null) {
            ClientSession started = ClientSession.startNetworkSavedGame(clientContext.getWork(), gameDirectory, clientContext.getInstallation(),
                                                                        saved.getFile(), saved.findMapFile(), lobby.createSavedGamePlayers(),
                                                                        providerSession.getGameName(), lobby.getTurnRate(),
                                                                        providerSession.getLocalId(),
                                                                        lanClient.createTurnTransport(),
                                                                        DEFAULT_NETWORK_TURNS_IN_TRANSIT,
                                                                        locale);

            attachChats(started, lanClient, request.getCommunityChat());
            started.setGameFlags(lanClient.getGameFlags());
            setDesyncDumpTarget(started, clientContext, mapPath, build);

            return started;
        }

        MpqArchive mapArchive = MpqArchive.open(mapPath);
        MeleeGameSetup setup = lobby.createGameSetup(mapArchive.readFile(ChkFile.ARCHIVE_ENTRY), request.getSpeed(), request.isExpansion());

        setup.setMapArchive(mapArchive);
        setup.setClassicLimits((lanClient.getGameFlags() & CreateGameScreen.ORIGINAL_LIMITS_FLAG) != 0);
        LOGGER.info("LAN GAME SETUP: local player " + providerSession.getLocalId() + ", seed 0x" + Integer.toHexString(lobby.getSeed()) +
                    ", speed " + request.getSpeed() + ", options " + HexFormat.of().formatHex(providerSession.getGameData()));

        CommandFeed feed = CommandFeed.fromProperty(clientContext.getInstallLayout());
        ClientSession started = ClientSession.startNetwork(clientContext.getWork(), gameDirectory, clientContext.getInstallation(),
                                                           mapPath, setup, feed != null ? feed.getSeed() : lobby.getSeed(),
                                                           providerSession.getLocalId(),
                                                           lanClient.createTurnTransport(),
                                                           DEFAULT_NETWORK_TURNS_IN_TRANSIT,
                                                           locale);

        attachChats(started, lanClient, request.getCommunityChat());
        started.setGameFlags(lanClient.getGameFlags());
        setDesyncDumpTarget(started, clientContext, mapPath, build);

        if (feed != null) {
            feed.attach(started);
        }

        return started;
    }

    /**
     * Starts the game of an engine room whose network game started: the room's resolution gives the setup, the seed and the native network ids
     * of the participants, and the game runs on the room's network game ({@link ClientSession#startSession}). The original unit limits follow
     * the room's game flags.
     * <p>
     * The game writes its desync dump to the desync folder ({@link DesyncReport#setTarget}).
     *
     * @param clientContext the client resources
     * @param request       the network game request of the room
     * @param client        the room client whose network game started
     * @param gameDirectory the StarCraft: Remastered data folder
     * @param locale        the session locale, or {@code null} for the installed one
     * @param build         the run's build identity, which the desync dump names
     * @param <A>           the type of the network's addresses
     * @return the started session
     * @throws IOException if the room's game has not started or has no map, or the game cannot be loaded
     */
    private static <A> @NotNull ClientSession startSessionGame(@NotNull ClientContext clientContext,
                                                               @NotNull GlueGameRequest request,
                                                               @NotNull EngineRoomClient<A> client,
                                                               @NotNull LocalFolder gameDirectory,
                                                               @Nullable String locale, @NotNull String build) throws IOException {
        LocalFile mapPath = request.getPath();
        ScrRoomResolution resolution;
        NativePeerIds peerIds;

        synchronized (client) {
            ScrGameStartSource<A> source = client.getStartSource();

            resolution = source == null ? null : source.getResolution();
            peerIds    = resolution == null ? null : source.createPeerIds();
        }

        if (mapPath == null || resolution == null || peerIds == null) {
            throw Exceptions.newIOException("The room's game has not started or has no map.");
        }

        MpqArchive mapArchive = MpqArchive.open(mapPath);
        MeleeGameSetup setup = resolution.createGameSetup(mapArchive.readFile(ChkFile.ARCHIVE_ENTRY), peerIds.getLocalPeer(),
                                                          ScrRoomClient.DEFAULT_TURN_RATE, request.isExpansion());
        int gameFlags = ScrLobbyOptions.read(resolution.getRoom().getOptions()).getGameFlags();

        setup.setMapArchive(mapArchive);
        setup.setClassicLimits((gameFlags & ScrRoomClient.ORIGINAL_LIMITS_FLAG) != 0);
        LOGGER.info("SESSION GAME SETUP: local player " + peerIds.getLocalPlayerId() + ", seed 0x" + Integer.toHexString(resolution.getSeed()) +
                    ", speed " + setup.getSpeed() + ", flags " + gameFlags);

        ClientSession started = ClientSession.startSession(clientContext.getWork(), gameDirectory, clientContext.getInstallation(),
                                                           mapPath, setup, resolution.getSeed(),
                                                           client, peerIds,
                                                           locale);
        GameCommunityChat communityChat = request.getCommunityChat();

        if (communityChat != null) {
            started.getChat().attachCommunity(communityChat);
        }

        started.setGameFlags(gameFlags);
        setDesyncDumpTarget(started, clientContext, mapPath, build);

        return started;
    }

    /**
     * Attaches the game's chat to the LAN client and, for a game over Beacon.Link with the channel chat, the community.
     *
     * @param started       the started session
     * @param lanClient     the LAN client of the game
     * @param communityChat the community part of the game, or {@code null}
     */
    private static void attachChats(@NotNull ClientSession started, @NotNull LanClient lanClient, @Nullable GameCommunityChat communityChat) {
        started.getChat().attach(lanClient, new LanGameChat(lanClient));

        if (communityChat != null) {
            started.getChat().attachCommunity(communityChat);
        }
    }

    private static void setDesyncDumpTarget(@NotNull ClientSession started, @NotNull ClientContext clientContext, @NotNull LocalFile mapPath,
                                            @NotNull String build) {
        LiveGame liveGame = started.getLiveGame();
        String mapName = mapPath.getName();
        LocalFolder folder = clientContext.getInstallLayout().getDesyncDirectory();

        if (liveGame != null) {
            liveGame.getDesyncReport().setTarget(started.getWork(), folder, mapName, build);
        }
    }

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;

    private final @NotNull ViewGeometry geometry;
    private final @NotNull RunPacing runPacing;
    private final @NotNull LiveReplayWriter replayWriter;
    private final @NotNull ScoreScreens scoreScreens;
    /**
     * The run's build identity, which the desync dumps of network games name.
     */
    private final @NotNull String build;

    /**
     * Creates a {@link GameStarter} instance.
     *
     * @param client       the engine client, which gives the interface clock and the sound codecs
     * @param options      the options of the run, which hold the game of the launch options
     * @param games        the client's loaded game, whose cheat flags a game that replaces it keeps
     * @param contexts     the client resources
     * @param geometry     the geometry of the window, whose game screen size a game starts with
     * @param runPacing    creates the host tick clock of a game
     * @param replayWriter writes the replay of the game that a started one replaces
     * @param scoreScreens the score screens, which disable Save Replay for a game with the original unit limits
     * @param build        the run's build identity, which the desync dumps of network games name
     */
    GameStarter(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull ClientContextSource contexts,
                @NotNull ViewGeometry geometry, @NotNull RunPacing runPacing, @NotNull LiveReplayWriter replayWriter,
                @NotNull ScoreScreens scoreScreens, @NotNull String build) {
        this.client   = client;
        this.options  = options;
        this.games    = games;
        this.contexts = contexts;

        this.geometry     = geometry;
        this.runPacing    = runPacing;
        this.replayWriter = replayWriter;
        this.scoreScreens = scoreScreens;
        this.build        = build;
    }


    /**
     * Creates the session of a requested game and starts it, with the preview steps of the options. A session whose map the options only inspect
     * does not start.
     *
     * @param game the requested game
     * @return the session, which the caller closes
     * @throws IOException if the game has no file, the client resources cannot be opened or the game cannot be loaded; no session stays open
     */
    @NotNull ClientSession start(@NotNull PendingGame game) throws IOException {
        ClientSession session = this.create(game);

        try {
            this.prepare(session, game);
            this.play(session);
        } catch (IOException | RuntimeException exception) {
            session.close();

            throw exception;
        }

        return session;
    }

    /**
     * Creates the session of a requested game, which does not run yet.
     *
     * @param game the requested game
     * @return the created session
     * @throws IOException if the game has no file, the client resources cannot be opened or the game cannot be loaded
     */
    private @NotNull ClientSession create(@NotNull PendingGame game) throws IOException {
        GlueGameRequest request = game.findRequest();
        ClientOptions.Melee melee = this.options.getMelee();
        LocalFile file = game.findFile();

        if (request != null) {
            return this.startRequestedGame(request);
        }

        if (melee != null && melee.getCampaign() != null && file == null) {
            return ClientSession.startCampaign(this.contexts.require().getWork(),
                                               this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                               melee.getCampaign(), melee.getName(), melee.getSpeed(), melee.findRandomSeed(),
                                               this.options.getLocale());
        }

        if (file == null) {
            throw Exceptions.newIOException("The game {0} has no file.", game);
        }

        if (melee != null && file.equals(melee.getMap())) {
            MeleeGameSetup setup = melee.isUsingMapSettings()
                                   ? MeleeGameSetup.loadUseMapSettings(file,
                                                                       melee.getName(), melee.getRace(), melee.getSlot(),
                                                                       melee.getSpeed(),
                                                                       this.options.isMapCompatibility())
                                   : MeleeGameSetup.load(file,
                                                         melee.getName(), melee.getRace(),
                                                         melee.getComputers(),
                                                         melee.getSlot(),
                                                         melee.getSpeed(),
                                                         this.options.isMapCompatibility());

            return ClientSession.startMelee(this.contexts.require().getWork(),
                                            this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                            file, setup, melee.findRandomSeed(),
                                            this.options.getLocale());
        }

        return ClientSession.load(this.contexts.require().getWork(),
                                  this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                  file,
                                  this.options.getLocale());
    }

    /**
     * Gives a created session the settings of the options, the folder of its saved games and the size of the game screen.
     *
     * @param session the session
     * @param game    the requested game
     * @throws IOException if the client resources cannot be opened
     */
    private void prepare(@NotNull ClientSession session, @NotNull PendingGame game) throws IOException {
        session.setAudioSet(this.options.getAudioSet());
        session.setOriginalUnitVoices(this.options.getSoundSettings().isOriginalUnitVoices());

        this.chooseSaveDirectory(session, game);

        this.geometry.attachCamera(session.getCamera());

        GameViewport viewport = this.geometry.getViewport();

        // A replay starts on the start screen of the native scale's screen size.
        float startZoom = session.getCamera().getNativeZoom();

        session.setScreenSize(viewport.getViewTileWidth(startZoom), viewport.getViewTileHeight(startZoom));
        session.setInteractiveReplay(!this.options.isHidden());
        session.setReplaySpeedSetting(this.options.getGameSpeed());
    }

    /**
     * Chooses the folder of a session's saved games: the folder of a live game's player, unless the session has one, and the single-player folder
     * of the run's player for a replay.
     *
     * @param session the session
     * @param game    the requested game
     * @throws IOException if the client resources cannot be opened
     */
    private void chooseSaveDirectory(@NotNull ClientSession session, @NotNull PendingGame game) throws IOException {
        GlueFolders folders = GlueFolders.of(this.options.getInstallLayout());

        if (session.isLive() && session.getSaves().getDirectory() == null) {
            GlueGameRequest request = game.findRequest();
            ClientOptions.Melee melee = this.options.getMelee();
            String player = request != null ? request.getPlayerName() : melee != null ? melee.getName() : "";

            if (!player.isEmpty()) {
                ClientPlayer clientPlayer = this.contexts.require().getPlayer();

                session.getSaves().setDirectory(session.isNetworkGame() ? folders.getNetworkSaveDirectory() : folders.getSaveDirectory(clientPlayer));
            }
        } else if (!session.isLive()) {
            // The saved games of a replay played back go into the run player's single-player folder.
            session.getSaves().setDirectory(folders.getSaveDirectory(this.contexts.require().getPlayer()));
        }
    }

    /**
     * Starts a prepared session, unless the options only inspect its map, and runs the preview steps of the options.
     *
     * @param session the session
     * @throws IOException if the client resources cannot be opened or the session cannot start
     */
    private void play(@NotNull ClientSession session) throws IOException {
        if (!this.options.isInspectMap()) {
            this.connect(session);

            session.startReplay();

            if (session.getSaves().isSavedGame()) {
                this.showSavedScreen(session);
            }
        }

        for (int previewStep = 0; previewStep < this.options.getPreviewSteps(); previewStep++) {
            if (!session.stepFrame()) {
                break;
            }
        }

        if (this.options.getPreviewSteps() > 0) {
            LOGGER.debug("REPLAY STATE: completed frame " + session.getLastCompletedFrame() +
                         ", state frame " + session.getView().getCurrentFrame() +
                         ", turn marker count " + session.getView().getCommandDispatchMarkerCount() +
                         ", status " + session.getStatus());
            LOGGER.debug("JAVA RNG DIAGNOSTIC: state " + Integer.toUnsignedString(session.getView().getRandomState()) +
                         ", enabled " + session.getView().getRandomEnabled() +
                         ", calls " + session.getView().getRandomCallCount() +
                         "; original runtime state not collected.");
        }
    }

    /**
     * Connects a session to the client resources before its start: the game writes its message lines from the first frame, which needs the text
     * tables of its locale and the layout of the display. The recording of a game that the session replaces ends
     * ({@link LiveReplayWriter#endRecording}).
     *
     * @param session the session
     * @throws IOException if the client resources cannot be opened
     */
    private void connect(@NotNull ClientSession session) throws IOException {
        ClientContext context = this.contexts.require();

        session.setTextTables(context.getTextTables(session.getLocale()));
        session.setMusicRotation(context.getMusicRotation());
        // A game that replaces a running one (a restart) keeps cheat flags of that game, else of the last game that ended.
        session.setPreviousCheatFlags(this.games.isLoaded() ? this.games.requireSession().getView().getCheatFlags() : context.getCheatFlags());

        // A running game ends here, before the game that replaces it starts.
        this.replayWriter.endRecording(this.games.findSession(), context.getLastReplayHeader());

        session.setLastReplayHeader(context.getLastReplayHeader());
        session.setPlayerColorMode(context.getPlayerColorMode());
        session.setAudio(context.getAudio());

        session.setHostTickClock(this.runPacing.createTickClock());
        session.setInterfaceClock(this.client::getTime);
        session.setSoundCodecs(this.client.getPlatform().getSoundCodecs());
        session.setMessageLayout(MessageAreaUtils.createTextLayout(context.getGameFonts().getFont(InterfaceFonts.NORMAL),
                                                                   () -> ConsoleLayout.INTERFACE_WIDTH - MESSAGE_TEXT_WIDTH_RESERVE));
    }

    /**
     * Starts a game that the menus requested.
     *
     * @param request the request of the menus
     * @return the started session
     * @throws IOException if the request has no map or file, the client resources cannot be opened or the game cannot be loaded
     */
    private @NotNull ClientSession startRequestedGame(@NotNull GlueGameRequest request) throws IOException {
        LocalFile map = request.getPath();

        this.scoreScreens.setClassicLimits(false);

        switch (request.getKind()) {
            case MELEE, USE_MAP_SETTINGS -> {
                if (map == null) {
                    throw Exceptions.newIOException("The custom game has no map.");
                }

                MeleeGameSetup setup = request.getKind() == GlueGameRequest.Kind.USE_MAP_SETTINGS
                                       ? MeleeGameSetup.loadUseMapSettings(map,
                                                                           request.getPlayerName(), request.getRace(), 0,
                                                                           this.options.getGameSpeed(),
                                                                           this.options.isMapCompatibility())
                                       : MeleeGameSetup.load(map,
                                                             request.getPlayerName(), request.getRace(),
                                                             request.getComputerRaces(),
                                                             0,
                                                             this.options.getGameSpeed(),
                                                             this.options.isMapCompatibility());

                GameTemplate template = request.getTemplate();

                if (request.getKind() == GlueGameRequest.Kind.MELEE && template != null) {
                    setup.setTemplate(template);
                } else if (request.getKind() == GlueGameRequest.Kind.USE_MAP_SETTINGS) {
                    setup.setHumanSlotComputers(request.getComputerRaces());
                }

                byte[] raceChoices = request.getRaceChoices();

                if (raceChoices != null) {
                    setup.setRaceChoices(raceChoices);
                }

                setup.setClassicLimits(!this.options.isExtendedUnitLimits());
                this.scoreScreens.setClassicLimits(setup.isClassicLimits());

                return ClientSession.startMelee(this.contexts.require().getWork(),
                                                this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                                map, setup, null,
                                                this.options.getLocale());
            }
            case NETWORK -> {
                LocalFolder gameDirectory = this.options.requireGameDirectory();
                ClientContext context = this.contexts.require();

                return startNetworkGame(context, request, gameDirectory, this.options.getLocale(), this.build);
            }
            case SAVED_GAME -> {
                if (map == null) {
                    throw Exceptions.newIOException("The saved game has no file.");
                }

                return ClientSession.startSavedGame(this.contexts.require().getWork(),
                                                    this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                                    map, this.options.getInstallLayout().getFiles(),
                                                    this.options.getLocale());
            }
            default -> {
                return ClientSession.startCampaign(this.contexts.require().getWork(),
                                                   this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                                   Integer.toString(request.getCampaignMission()),
                                                   request.getPlayerName(),
                                                   this.options.getGameSpeed(), null,
                                                   this.options.getLocale());
            }
        }
    }

    /**
     * Moves the camera of a restored session to its saved screen position.
     *
     * @param restored the restored session
     */
    private void showSavedScreen(@NotNull ClientSession restored) {
        LocalView view = restored.getPresentation().getInterfaceLink().getLocalView();

        GameScreenCamera.ofPlayView(restored.getCamera(), this.geometry.getViewport()).moveTo(view.getScreenX(), view.getScreenY());
    }
}
