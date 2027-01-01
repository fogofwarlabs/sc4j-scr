package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.client.glue.campaign.CampaignEpisodes;
import org.fogofwarlabs.sc4j.scr.client.glue.score.GlueResume;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;

/**
 * Ends the loaded game: returns to the menus, starts the game again, loads a saved game in its place or closes the program. Every way stores the
 * automatic replay of a live game.
 */
final class GameExit {
    private static final @NotNull Logger LOGGER = Logger.of(GameExit.class);

    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull ClientStage stage;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull GameRequests requests;
    private final @NotNull LiveReplayWriter replayWriter;

    private final @NotNull GlueState glueState;
    private final @NotNull ReplayPlayback playback;
    private final @NotNull TriggerSounds triggerSounds;
    private final @NotNull WindowCursor cursor;
    private final @NotNull GameDialogLayers dialogLayers;

    /**
     * Creates a {@link GameExit} instance.
     *
     * @param client        the engine client, whose window closes with the program
     * @param games         the client's loaded game
     * @param stage         the stage that shows the game
     * @param contexts      the client resources, which keep the global state of the ended game
     * @param requests      takes the request of the next game
     * @param replayWriter  writes the automatic replay
     * @param glueState     the menus
     * @param playback      the playback, which stops with the game
     * @param triggerSounds the trigger sounds, which stop with the game
     * @param cursor        the cursor of the window, which the console releases
     * @param dialogLayers  the open dialogs of the game
     */
    GameExit(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull ClientStage stage, @NotNull ClientContextSource contexts,
             @NotNull GameRequests requests, @NotNull LiveReplayWriter replayWriter, @NotNull GlueState glueState, @NotNull ReplayPlayback playback,
             @NotNull TriggerSounds triggerSounds, @NotNull WindowCursor cursor, @NotNull GameDialogLayers dialogLayers) {
        this.client       = client;
        this.games        = games;
        this.stage        = stage;
        this.contexts     = contexts;
        this.requests     = requests;
        this.replayWriter = replayWriter;

        this.glueState     = glueState;
        this.playback      = playback;
        this.triggerSounds = triggerSounds;
        this.cursor        = cursor;
        this.dialogLayers  = dialogLayers;
    }


    /**
     * Closes the game and shows the menus again. The listener of the games receives the session ({@link ClientStage#passSession}).
     *
     * @param resume the screen and the state that the menus continue with
     */
    void returnToMenus(@NotNull GlueResume resume) {
        this.glueState.setResume(resume);
        this.requests.clearPlayed();

        ClientContext context = this.contexts.find();

        // Every way back to the menus ends the game; a game that ended without its score (a stop, a fatal box) still writes its replay once.
        this.replayWriter.endRecording(this.games.findSession(), context == null ? null : context.getLastReplayHeader());

        this.games.closeMenus();

        LoadedGame finished = this.games.findGame();

        if (finished != null) {
            finished.getOutcomes().close();
        }

        this.playback.setPlaying(false);
        this.closeInterface();

        this.stage.leave();

        if (finished != null) {
            if (context != null) {
                context.keepGlobalState(finished.getSession());
            }

            this.stage.passSession(finished.getSession());
        }

        this.games.setGame(null);

        if (context != null) {
            context.getMusic().fadeOut();
        }
    }

    /**
     * Closes a single-player game and returns to the menus without a score screen. Does nothing without a loaded game.
     */
    void endWithoutScore() {
        this.endWithoutScore(null);
    }

    /**
     * Closes a single-player game and returns to the menus without a score screen, at the ready room of a campaign mission if one was chosen. Does
     * nothing without a loaded game.
     *
     * @param chosenMission the campaign mission the menus open ({@link GlueResume#withChosenMission}), or {@code null} for none
     */
    void endWithoutScore(CampaignEpisodes.@Nullable Entry chosenMission) {
        if (!this.games.isLoaded()) {
            return;
        }

        this.triggerSounds.stop();
        this.replayWriter.saveAtEnd(this.games.findSession());
        this.returnToMenus(GlueResume.createAfterGame(this.requests.findPlayed(), false).withChosenMission(chosenMission));
    }

    /**
     * Ends the game with the program: the window of the client closes.
     */
    void endProgram() {
        this.triggerSounds.stop();
        this.replayWriter.saveAtEnd(this.games.findSession());
        this.client.getDisplay().getWindow().requestClose();
    }

    /**
     * Requests a live game that a Restart Game command ended again ({@link GameRequests#repeat}), after its replay was stored. A game without a
     * request ends as Quit Mission does.
     */
    void restart() {
        if (!this.requests.repeat()) {
            this.endWithoutScore();

            return;
        }

        LOGGER.info("RESTART GAME: " + this.requests.findPending());

        this.stage.leave();
        this.stopForNextGame();
    }

    /**
     * Requests the saved game that a command of a live game chose, after the replay of the live game was stored, and shows a failed save in the
     * message area.
     *
     * @return {@code true} if a saved game was requested, {@code false} otherwise
     */
    boolean loadRequestedSave() {
        ConsoleView console = this.games.findConsoleView();
        ClientSession session = this.games.findSession();

        if (session == null) {
            return false;
        }

        String failure = session.getSaves().takeFailure();

        if (failure != null && console != null) {
            session.getPresentation().getInterfaceLink().getMessageLines().writeGameMessage(
                    console.getNetworkText(failure).getBytes(StandardCharsets.UTF_8), 0
            );
        }

        LocalFile save = session.getSaves().takeRequestedLoad();

        if (save == null) {
            return false;
        }

        GlueGameRequest played = this.requests.findPlayed();
        MeleeGameSetup setup = session.getLiveGame() == null ? null : session.getLiveGame().getSetup();
        String player = played != null ? played.getPlayerName() : setup == null ? "" : setup.getHumanName();

        LOGGER.info("LOAD GAME: " + save);

        this.stopForNextGame();
        this.requests.request(GlueGameRequest.createSavedGame(save, player,
                                                              setup != null && setup.isExpansion(), setup == null ? 0 : setup.getCampaignMission()));

        return true;
    }

    /**
     * Closes the interface of the game: releases the cursor, then closes the dialogs, the game screen and the console.
     */
    void closeInterface() {
        this.cursor.release();
        this.dialogLayers.close();

        GameScene scene = GameScene.find(this.client);

        if (scene != null) {
            scene.closeScreen();
        }

        GameInterface closed = this.games.findInterface();

        if (closed != null) {
            closed.close();
        }

        this.games.setInterface(null);
    }

    /**
     * Stops the game, which stays loaded until the requested game replaces it.
     */
    private void stopForNextGame() {
        this.games.closeMenuPage();

        this.triggerSounds.stop();
        this.replayWriter.saveAtEnd(this.games.findSession());
        this.playback.setPlaying(false);
    }
}
