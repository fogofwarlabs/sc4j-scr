package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.glue.score.GlueResume;
import org.fogofwarlabs.sc4j.scr.client.glue.score.ScoreScreen;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ForceNamesUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.text.GluText;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.FileNameUtils;
import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.presentation.TimerTextUtils;
import org.fogofwarlabs.sc4j.scr.game.session.LocalResult;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Ends the loaded game with its score: collects the data of the score screen, stores the automatic replay and passes both to the menus, which show
 * the score and continue from it.
 */
final class ScoreScreens {
    private static final @NotNull Logger LOGGER = Logger.of(ScoreScreens.class);

    /**
     * The score screen's local player after a replay without a human record.
     */
    private static final int REPLAY_VIEWER_PLAYER = -1;
    private static final int MILLISECONDS_PER_SECOND = 1000;

    /**
     * Decodes the next scenario name of the game context ({@link GameContext#getNextScenario()}).
     *
     * @param session the session of the ended game
     * @return the next-scenario name, or {@code null} when none is present
     */
    private static @Nullable String findNextScenario(@NotNull ClientSession session) {
        byte[] name = session.getView().getGameContext().getNextScenario();

        return name.length == 0 ? null : LegacyTextUtils.decode(name, 0, name.length);
    }

    /**
     * Resolves the four score-row force names when the current settings and interface permit them.
     *
     * @param session the session of the ended game
     * @param console the console view of the game, or {@code null} without one
     * @return the four force names, or {@code null} when the settings or the interface do not permit them
     */
    private static @NotNull String @Nullable [] findForceNames(@NotNull ClientSession session, @Nullable ConsoleView console) {
        GameSettings settings = session.getView().getGameSettings();
        boolean teamGame = session.getView().isTeamGame();

        if (settings == null || console == null ||
            !teamGame && (settings.getVictoryCondition() != 0 || settings.getCreateInitialUnits() != 0 || settings.getTournamentMode() != 0)) {
            return null;
        }

        String[] forces = new String[PlayerTable.FORCE_COUNT];

        for (int force = 0; force < forces.length; force++) {
            forces[force] = ForceNamesUtils.resolveForceName(console::getNetworkText, teamGame, session.getForceName(force), force + 1);
        }

        return forces;
    }

    /**
     * Collects the scenario's force names, which the score screen shows as map texts.
     *
     * @param session the session of the ended game
     * @return the scenario's nonempty force names
     */
    private static @NotNull Set<@NotNull String> getMapForceNames(@NotNull ClientSession session) {
        Set<String> names = new HashSet<>();

        for (int force = 0; force < PlayerTable.FORCE_COUNT; force++) {
            String name = session.getForceName(force);

            if (name != null && !name.isEmpty()) {
                names.add(name);
            }
        }

        return names;
    }

    /**
     * Returns the live local player or the replay trigger-local player, using the viewer sentinel when absent.
     *
     * @param session the session of the ended game
     * @return the score screen's local player, or {@link #REPLAY_VIEWER_PLAYER} when absent
     */
    private static int getLocalPlayer(@NotNull ClientSession session) {
        if (session.isLive()) {
            return session.getLocalPlayer();
        }

        int local = session.getTriggerLocalPlayer();

        return local >= 0 && local < PlayerTable.PLAYABLE_PLAYER_SLOTS ? local : REPLAY_VIEWER_PLAYER;
    }

    /**
     * Collects the names of the score rows: the names of the replay's player records, in a single-player game with the computer's name for its
     * computer players.
     *
     * @param session      the session of the ended game
     * @param computerName the name of a computer player
     * @return the name of each player slot, {@code null} for a slot without a record
     */
    private static @Nullable String @NotNull [] getPlayerNames(@NotNull ClientSession session, @NotNull String computerName) {
        String[] names = new String[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        List<ReplayHeader.ReplayPlayer> players = session.getReplay().getHeader().getPlayers();

        for (int index = 0; index < players.size() && index < PlayerTable.PLAYABLE_PLAYER_SLOTS; index++) {
            names[index] = session.getReplay().getPlayerNames().get(index);
        }

        if (session.isNetworkGame()) {
            return names;
        }

        for (int slot = 0; slot < names.length; slot++) {
            Player record = session.getView().getPlayerTable().getPlayer(slot);

            if (record != null && (record.getType() == PlayerTypes.COMPUTER || record.getType() == PlayerTypes.COMPUTER_LEFT)) {
                names[slot] = computerName;
            }
        }

        return names;
    }

    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull TriggerSounds triggerSounds;
    private final @NotNull LiveReplayWriter replayWriter;

    private final @NotNull GameRequests requests;
    private final @NotNull GameExit exit;

    /**
     * Whether the running game uses the original unit limits (the extended unit limits option is off), which disable Save Replay.
     */
    private boolean classicLimits;

    /**
     * Creates a {@link ScoreScreens} instance.
     *
     * @param options       the options of the run, whose files hold the next scenario
     * @param games         the client's loaded game
     * @param triggerSounds the trigger sounds, which stop with the game
     * @param replayWriter  writes the automatic replay of the game, which Save Replay copies
     * @param requests      holds the request of the menus that started the game
     * @param exit          closes the game and shows the menus
     */
    ScoreScreens(@NotNull ClientOptions options, @NotNull ClientGames games, @NotNull TriggerSounds triggerSounds,
                 @NotNull LiveReplayWriter replayWriter, @NotNull GameRequests requests, @NotNull GameExit exit) {
        this.options       = options;
        this.games         = games;
        this.triggerSounds = triggerSounds;
        this.replayWriter  = replayWriter;

        this.requests = requests;
        this.exit     = exit;

        this.classicLimits = false;
    }

    /**
     * Sets whether the running game uses the original unit limits, which disable Save Replay of its score screen.
     *
     * @param classicLimits whether the game uses the original unit limits
     */
    void setClassicLimits(boolean classicLimits) {
        this.classicLimits = classicLimits;
    }


    /**
     * Collects the score of the loaded game, saves its replay, closes the game and shows the score screen of the menus. Does nothing without a
     * loaded game. The score of a live game shows the result of the local player ({@link ClientSession#findLocalResult()}).
     *
     * @param victory whether the outcome box showed a victory, which the menus continue from and the score of a replay shows
     */
    void show(boolean victory) {
        ClientSession session = this.games.findSession();

        if (session == null) {
            return;
        }

        ConsoleView console = this.games.findConsoleView();
        ConsoleModel model = this.games.findConsoleModel();
        GluText glueText = console == null ? null : console.getGluText();

        int lastFrame = (int) Math.max(0, session.getLastCompletedFrame());
        long seconds = Integer.toUnsignedLong(TimerTextUtils.calculateElapsedSeconds(lastFrame, GameSpeed.FASTEST_DURATION));

        boolean multiplayer = session.isNetworkGame();
        String computerName = multiplayer && console != null ? console.getNetworkText("strCOMPUTER")
                                                             : glueText == null ? "Computer" : glueText.get("slotCOMPUTER");
        ScoreScreen score = new ScoreScreen(session.getView(),
                                            getPlayerNames(session, computerName),
                                            computerName,
                                            multiplayer,
                                            findForceNames(session, console),
                                            getLocalPlayer(session),
                                            session.isLive() ? session.findLocalResult() == LocalResult.VICTORY : victory,
                                            model == null ? ScrRaceIds.TERRAN : model.getRace(),
                                            seconds);

        score.setActionsPerMinute(ScoreScreen.computeActionsPerMinute(session.getReplay().getCommands(),
                                                                      ActionRates.createCommandIssuerSlots(session),
                                                                      seconds * MILLISECONDS_PER_SECOND));
        score.setMapForceNames(getMapForceNames(session));

        boolean replayRecorded = !session.isLive() || session.isReplayRecorded();

        score.setReplaySavingAllowed(!this.replayWriter.isCampaignGame() && !this.classicLimits && replayRecorded);
        this.classicLimits = false;

        this.triggerSounds.stop();
        this.replayWriter.saveAtEnd(session);

        // A live game whose replay is not recorded has no replay to watch or copy.
        LocalFile written = !replayRecorded ? null : session.isLive() ? this.replayWriter.getLastWritten() : session.getReplayPath();

        if (multiplayer && !this.replayWriter.isCampaignGame() && written != null && written.exists()) {
            score.setWatchedReplay(written);
        }

        this.exit.returnToMenus(GlueResume.createAfterGame(this.requests.findPlayed(), victory)
                                          .withScore(score, this.createReplaySaver(written))
                                          .withNextScenario(multiplayer ? null : findNextScenario(session),
                                                            this.options.getInstallLayout().getFiles()));
    }

    /**
     * Creates the target of the score screen's Save Replay, which copies the replay of the game into the replay folder.
     *
     * @param written the replay of the game, or {@code null} for none
     * @return the created target
     */
    private GlueResume.@NotNull ReplaySaver createReplaySaver(@Nullable LocalFile written) {
        return new GlueResume.ReplaySaver() {
            /**
             * Returns the folder the dialog lists and writes into.
             * <p>
             * A replay saver returns the replay folder the Save Replay dialog lists and writes into.
             *
             * @return the folder the dialog lists and writes into
             */
            @Override
            public @NotNull LocalFolder getDirectory() {
                return ScoreScreens.this.replayWriter.getReplayDirectory();
            }

            /**
             * Saves under a name: writes the replay into {@link #getDirectory()}, or sends the Save Game command whose execution writes the game.
             * <p>
             * A replay saver writes the game's replay into {@link #getDirectory()}.
             *
             * @param name the name the dialog read from its name box: the bytes cut to a saved game name buffer, without trailing spaces and without terminator
             * @return {@code true} if the save was written or sent, {@code false} otherwise
             */
            @Override
            public boolean save(byte @NotNull [] name) {
                String fileName = FileNameUtils.readFileName(name);

                if (fileName == null || written == null) {
                    return false;
                }

                LocalFile target;

                try {
                    target = this.getDirectory().getFile(fileName + this.getExtension());
                    written.copyTo(target);
                } catch (IOException | IllegalArgumentException exception) {
                    LOGGER.warning("LIVE REPLAY SAVE FAILED: " + exception.getMessage());

                    return false;
                }

                LOGGER.info("LIVE REPLAY SAVED: " + target);

                return true;
            }
        };
    }
}
