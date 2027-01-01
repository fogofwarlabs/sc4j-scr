package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.GameTemplates;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueSavePopup;
import org.fogofwarlabs.sc4j.scr.core.FileNameUtils;
import org.fogofwarlabs.sc4j.scr.core.TerminatedStringUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSaveRequester;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.save.*;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Saves and restores the game of a session: restores the saved game the session started from, writes saved games into the save folder and keeps
 * the results of the executed Save Game and Load Game commands until the client takes them: the saved game to load
 * ({@link #takeRequestedLoad}) and the failure of a save ({@link #takeFailure}).
 */
public final class SessionSaves {
    /**
     * The minimum host time between network save requests.
     */
    private static final long MULTIPLAYER_SAVE_INTERVAL_MILLISECONDS = 120000;
    /**
     * The host tick of no save sent yet.
     */
    private static final long NO_SAVE_TICK = Long.MIN_VALUE;
    /**
     * The milliseconds of a second, for the {@code time(0)} DWORDs of the saved game commands.
     */
    private static final long MILLISECONDS_PER_SECOND = 1000L;

    private static final @NotNull Logger LOGGER = Logger.of(SessionSaves.class);

    /**
     * Executes the Save Game and Load Game commands of the live session's turns.
     */
    private final class SavedGameCommands implements LiveGame.SavedGameHandler {
        /**
         * Creates a {@link SavedGameCommands} instance.
         */
        private SavedGameCommands() {
        }

        /**
         * Captures the running game as a saved game on every machine executing the Save Game command ({@link #captureGame}).
         *
         * @param time the command's time DWORD, {@code time(0)} of the issuing machine
         * @param name the command's name bytes without terminator, as received: the file name without extension
         * @return the write of the captured saved game
         */
        @Override
        public @NotNull Runnable saveGame(int time, byte @NotNull [] name) {
            return SessionSaves.this.captureGame(name, time);
        }

        /**
         * Ends the running single-player game and starts the saved game.
         *
         * @param time the command's time DWORD
         * @param name the command's name bytes without terminator, as received: the file name without extension
         */
        @Override
        public void loadGame(int time, byte @NotNull [] name) {
            LocalFolder directory = SessionSaves.this.directory;

            if (directory == null || !SessionSaves.this.isValidName(name)) {
                return;
            }

            LocalFile file = findFile(directory, name, SessionSaves.this.getKind());

            if (file != null && file.exists()) {
                SessionSaves.this.requestedLoad = file;
            }
        }
    }

    /**
     * Finds the file of a saved game name in the save folder.
     *
     * @param directory the save folder
     * @param name      the name bytes without terminator: the file name without extension
     * @param kind      the kind of the saved game, whose extension the file has
     * @return the file, which need not exist, or {@code null} if the name is no file name
     */
    private static @Nullable LocalFile findFile(@NotNull LocalFolder directory, byte @NotNull [] name, @NotNull SaveGameKind kind) {
        String fileName = FileNameUtils.readFileName(name);

        if (fileName == null) {
            return null;
        }

        try {
            return directory.getFile(fileName + kind.getExtension());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }


    private final @NotNull ClientSession session;
    private final @NotNull ScrInstallation installation;

    /**
     * The saved game the session restores once its runtime started ({@link #restore}), or {@code null}.
     */
    private @Nullable SaveGameFile restoredGame;
    /**
     * Whether the session started from a saved game ({@link ClientSession#startSavedGame}).
     */
    private boolean savedGame;

    /**
     * The folder the game's saved games are written into and listed from: the restored saved game's own folder, else the folder the client sets
     * ({@link #setDirectory}), or {@code null} without one.
     */
    private @Nullable LocalFolder directory;
    /**
     * The saved game an executed Load Game command requested, until the client takes it ({@link #takeRequestedLoad}).
     */
    private @Nullable LocalFile requestedLoad;
    /**
     * The {@code network.json} key of the last failed Save Game command, until the client takes it ({@link #takeFailure}).
     */
    private @Nullable String failure;
    /**
     * The host tick of the last Save Game request.
     */
    private long lastSaveTick;

    /**
     * Creates a {@link SessionSaves} instance without a saved game and a save folder.
     *
     * @param session      the session whose game is saved
     * @param installation the client's installation
     */
    SessionSaves(@NotNull ClientSession session, @NotNull ScrInstallation installation) {
        this.session      = session;
        this.installation = installation;

        this.restoredGame = null;
        this.savedGame    = false;

        this.directory     = null;
        this.requestedLoad = null;
        this.failure       = null;
        this.lastSaveTick  = NO_SAVE_TICK;
    }

    /**
     * @return {@code true} if the session started from a saved game ({@link ClientSession#startSavedGame}), {@code false} otherwise
     */
    public boolean isSavedGame() {
        return this.savedGame;
    }

    /**
     * Sets the saved game the session starts from.
     *
     * @param saved     the saved game
     * @param directory the folder of its file, or {@code null} without one
     */
    void setSavedGame(@NotNull SaveGameFile saved, @Nullable LocalFolder directory) {
        this.restoredGame = saved;
        this.savedGame    = true;
        this.directory    = directory;
    }

    /**
     * @return the folder the game's saved games are written into and listed from, or {@code null} without one
     */
    public @Nullable LocalFolder getDirectory() {
        return this.directory;
    }

    /**
     * Sets the folder the game's saved games are written into and listed from.
     *
     * @param directory the folder, or {@code null} without one (Save Game and Load Game are then unavailable)
     */
    public void setDirectory(@Nullable LocalFolder directory) {
        this.directory = directory;
    }

    /**
     * @return the expansion and network variant of the game's saved files
     * @throws IllegalStateException if the session has no live game
     */
    public @NotNull SaveGameKind getKind() {
        LiveGame game = this.session.requireLiveGame();

        return SaveGameKind.of(game.getSetup().isExpansion(), game.isNetworkGame());
    }

    /**
     * Checks whether a live game with a save folder and no extended SetDeaths mode may show Save Game. The local player must be first, and the
     * game's simulation plugins must allow a save.
     *
     * @return {@code true} if Save Game is shown, {@code false} otherwise
     */
    public boolean isSaveShown() {
        LiveGame game = this.session.getLiveGame();

        if (game == null || this.directory == null || !game.isLocalPlayerFirst() || !this.session.getView().isSaveAllowed()) {
            return false;
        }

        ScrTriggerContext triggers = this.session.getView().getTriggerContext();

        return triggers == null || (triggers.getExtendedDeathsMode() & ScrTriggerContext.EXTENDED_SET_DEATHS_MODE) == 0;
    }

    /**
     * Checks save availability, tournament restrictions and the interval since the last network save.
     *
     * @param hostTick the host clock in milliseconds
     * @return {@code true} if the save dialog opens, {@code false} otherwise
     * @throws IllegalStateException if the session has no live game
     */
    public boolean canOpenSaveDialog(long hostTick) {
        if (!this.isSaveShown()) {
            return false;
        }

        LiveGame game = this.session.requireLiveGame();

        if (game.getSetup().getTemplate().getOption(GameTemplate.TOURNAMENT) != 0) {
            return false;
        }

        return !game.isNetworkGame() || this.lastSaveTick == NO_SAVE_TICK || hostTick > this.lastSaveTick + MULTIPLAYER_SAVE_INTERVAL_MILLISECONDS;
    }

    /**
     * Checks for a live single-player game with a save folder.
     *
     * @return {@code true} if the load dialog opens, {@code false} otherwise
     */
    public boolean canOpenLoadDialog() {
        LiveGame game = this.session.getLiveGame();

        return game != null && !game.isNetworkGame() && this.directory != null;
    }

    /**
     * Returns the characters a saved game name must not hold: the {@link FileNameUtils#BAD_CHARACTERS_KEY} network text of the client's locale,
     * or {@link FileNameUtils#BAD_CHARACTERS} without text tables.
     *
     * @return the characters
     */
    private @NotNull String getBadFileCharacters() {
        TextTables tables = this.session.findTextTables();

        return tables == null ? FileNameUtils.BAD_CHARACTERS : tables.getNetwork().get(FileNameUtils.BAD_CHARACTERS_KEY);
    }

    /**
     * Checks the name bytes of a Save Game or Load Game command as the name of a saved game file.
     *
     * @param name the name bytes without terminator: the file name without extension
     * @return {@code true} if the name is a valid nonempty saved game file name ({@link FileNameUtils#isValidFileName}), {@code false} otherwise
     */
    private boolean isValidName(byte @NotNull [] name) {
        return name.length != 0 && FileNameUtils.isValidFileName(name, ReplayFile.SAVED_GAME_NAME_SIZE, this.getBadFileCharacters());
    }


    /**
     * @return a handler of the Save Game and Load Game commands of the session's live game
     */
    @NotNull LiveGame.SavedGameHandler createCommandHandler() {
        return new SavedGameCommands();
    }

    /**
     * Returns the requester of saved games of the replay the session plays back, which writes them into the save folder
     * ({@link #setDirectory}).
     *
     * @return the requester, or {@code null} in a live game and without a save folder
     */
    public @Nullable ScrSaveRequester createReplaySaveRequester() {
        return this.session.getLiveGame() != null || this.directory == null ? null : this::saveReplay;
    }

    /**
     * Restores the saved game the session started from into its started game, once: a later start of the session restores nothing.
     *
     * @param runtime the started runtime
     * @param game    the runtime's live game
     * @throws IOException if the saved game cannot be read
     */
    void restore(@NotNull ReplayRuntime runtime, @NotNull LiveGame game) throws IOException {
        SaveGameFile saved = this.restoredGame;

        if (saved != null) {
            this.restoredGame = null;

            SaveGameUtils.read(saved, new SaveGameContext(runtime, game));
        }
    }

    /**
     * Queues a save command with the current Unix time, then stores the host tick. The file is written when the command executes.
     *
     * @param name     the name bytes without terminator: the file name without extension
     * @param hostTick the host clock in milliseconds
     * @throws IllegalStateException if the session has no live game
     */
    public void requestSave(byte @NotNull [] name, long hostTick) {
        this.session.requireLiveGame().requestSaveGame(ClientSession.readUnixTime(), name);
        this.lastSaveTick = hostTick;
    }

    /**
     * Queues a load command with the listed file's time and name.
     *
     * @param file the listed saved game
     * @throws IllegalStateException if the session has no live game
     */
    public void requestLoad(@NotNull LocalFile file) {
        String fileName = file.getName();
        String name = fileName.contains(".") ? fileName.substring(0, fileName.lastIndexOf('.')) : fileName;
        int time;

        try {
            time = (int) (file.getModifiedTime().toEpochMilli() / MILLISECONDS_PER_SECOND);
        } catch (IOException exception) {
            time = 0;
        }

        this.session.requireLiveGame().requestLoadGame(time, name.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Takes the saved game an executed Load Game command requested: the client ends this game and starts that one.
     *
     * @return the saved game file, or {@code null} if none was requested since the last call
     */
    public @Nullable LocalFile takeRequestedLoad() {
        LocalFile load = this.requestedLoad;

        this.requestedLoad = null;

        return load;
    }

    /**
     * Takes the failure of the last executed Save Game command.
     *
     * @return the {@code network.json} key of the failure, or {@code null} if none occurred since the last call
     */
    public @Nullable String takeFailure() {
        String failure = this.failure;

        this.failure = null;

        return failure;
    }

    /**
     * Captures the current game as a saved game, whose write stores it in a temporary file that replaces its destination
     * ({@link LocalFile#write}). A name whose bytes do not convert to a file name ({@link FileNameUtils#readFileName}) captures nothing,
     * and its write opens no file and records the save error, as a capture or write failure does.
     *
     * @param name the command's name bytes without terminator: the file name without extension
     * @param time the command's time DWORD
     * @return the write of the captured saved game
     */
    private @NotNull Runnable captureGame(byte @NotNull [] name, int time) {
        LocalFolder directory = this.directory;
        ReplayRuntime running = this.session.findRuntime();
        LiveGame game = this.session.getLiveGame();

        if (directory == null || running == null || game == null || running.getSession() == null) {
            return () -> this.failure = GlueSavePopup.SAVE_ERROR_KEY;
        }

        if (!this.isValidName(name)) {
            return () -> this.failure = GlueSavePopup.RESERVED_FILE_NAME_KEY;
        }

        LocalFile target = findFile(directory, name, this.getKind());

        if (target == null) {
            return () -> {
                LOGGER.warning("SAVE GAME FAILED: the name " + TerminatedStringUtils.readText(name) + " is no file name");
                this.failure = GlueSavePopup.SAVE_ERROR_KEY;
            };
        }

        int frame = this.session.getView().getCurrentFrame();
        byte[] data;

        try {
            data = SaveGameUtils.write(new SaveGameContext(running, game), this.describeGame(name), time).toByteArray();
        } catch (RuntimeException exception) {
            return () -> {
                LOGGER.warning("SAVE GAME FAILED: " + target + ": " + exception.getMessage());
                this.failure = GlueSavePopup.SAVE_ERROR_KEY;
            };
        }

        return () -> {
            try {
                target.write(data);
                LOGGER.info("SAVE GAME: " + target + " (" + data.length + " bytes, frame " + frame + ")");
            } catch (IOException | RuntimeException exception) {
                LOGGER.warning("SAVE GAME FAILED: " + target + ": " + exception.getMessage());
                this.failure = GlueSavePopup.SAVE_ERROR_KEY;
            }
        };
    }

    /**
     * Builds the saved game banner from the client version, human names, game type, scenario, map path and EUD mode.
     *
     * @param name the saved game name bytes without terminator
     * @return the banner of the saved game
     * @throws IllegalStateException if the session has no live game
     */
    private @NotNull SaveGameDescription describeGame(byte @NotNull [] name) {
        LiveGame game = this.session.requireLiveGame();
        MeleeGameSetup setup = game.getSetup();
        List<String> names = game.getReplay().getPlayerNames();
        List<String> humans = new ArrayList<>();

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && slot < names.size(); slot++) {
            if (game.getPlayerId(slot) >= 0) {
                humans.add(names.get(slot));
            }
        }

        String gameType = SaveGameDescription.CUSTOM_GAME_TYPE;

        try {
            GameTemplates.Template template = GameTemplates.find(GameTemplates.load(this.installation.getResources()),
                                                                 setup.getTemplate().getTypeId(), setup.getTemplate().getSubTypeId());

            if (template != null && !template.getName().isEmpty()) {
                gameType = template.getName();
            }
        } catch (IOException exception) {
            LOGGER.debug("SAVE GAME: no template names: " + exception.getMessage());
        }

        ScrTriggerContext triggers = this.session.getView().getTriggerContext();
        String mapPath = setup.getMapPath();

        return new SaveGameDescription(SaveGameDescription.CLIENT_VERSION,
                                       game.isNetworkGame(),
                                       name,
                                       humans,
                                       gameType,
                                       setup.getScenarioName(),
                                       mapPath == null ? "" : mapPath,
                                       triggers == null ? 0 : triggers.getExtendedDeathsMode());
    }

    /**
     * Writes the running game of the replay the session plays back as a single-player saved game in the save folder, through a temporary file
     * that replaces its destination ({@link LocalFile#write}), and restores the game as it was before the save
     * ({@link StateSnapshot#restore}), so the playback continues unchanged. The save is a copy of the running game, which the simulation plugins do
     * not receive as a save of the game ({@link SaveGameContext#isGameSave()}). The saved game names the player slot as the saving machine's own
     * player record ({@link SaveGameContext#getRecordSlot()}), which the native Load Game plays as.
     * <p>
     * The save needs a running game that can take a snapshot ({@link Game#canSnapshot()}), a valid saved game
     * name and a human player slot; a failed write leaves the game restored.
     *
     * @param name       the file name of the saved game without extension
     * @param playerSlot the player slot the game loaded from the saved game is played as
     * @return {@code true} if the saved game was written, {@code false} otherwise
     */
    private boolean saveReplay(@NotNull String name, int playerSlot) {
        LocalFolder directory = this.directory;
        ReplayRuntime running = this.session.findRuntime();
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);

        if (this.session.getLiveGame() != null || directory == null || running == null || running.getSession() == null ||
            running.getFailure() != null || !this.isValidName(nameBytes)) {
            return false;
        }

        LocalFile target = findFile(directory, nameBytes, SaveGameKind.of(this.session.getReplay().getHeader().getEngine() != 0, false));

        if (target == null || playerSlot < 0 || playerSlot >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return false;
        }

        Player player = this.session.getView().getPlayerTable().getPlayer(playerSlot);
        Game engineGame = this.session.getEngineGame();

        if (player == null || player.getType() != PlayerTypes.HUMAN || !engineGame.canSnapshot()) {
            return false;
        }

        StateSnapshot before = StateSnapshot.capture(engineGame);
        boolean written = false;

        try {
            int saveGameId = ClientSession.readUnixTime();
            byte[] data = SaveGameUtils.write(new SaveGameContext(running, playerSlot), this.describeReplay(nameBytes), saveGameId).toByteArray();

            target.write(data);
            LOGGER.info("SAVE GAME: " + target + " (" + data.length + " bytes, frame " + this.session.getView().getCurrentFrame() + ", replay)");

            written = true;
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("SAVE GAME FAILED: " + target + ": " + exception.getMessage());
        }

        try {
            before.restore(engineGame);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        return written;
    }

    /**
     * Builds the saved game banner of a save of the replay the session plays back from the client version, the human players' names, the map
     * name and the EUD mode.
     *
     * @param name the saved game name bytes without terminator
     * @return the banner of the saved game
     */
    private @NotNull SaveGameDescription describeReplay(byte @NotNull [] name) {
        List<String> humans = new ArrayList<>();

        for (ReplayHeader.ReplayPlayer player : this.session.getReplay().getHeader().getPlayers()) {
            if (player.getType() == PlayerTypes.HUMAN) {
                humans.add(player.getName());
            }
        }

        ScrTriggerContext triggers = this.session.getView().getTriggerContext();

        return new SaveGameDescription(SaveGameDescription.CLIENT_VERSION,
                                       false,
                                       name,
                                       humans,
                                       SaveGameDescription.CUSTOM_GAME_TYPE,
                                       this.session.getReplay().getHeader().getMap(),
                                       "",
                                       triggers == null ? 0 : triggers.getExtendedDeathsMode());
    }
}
