package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.glue.score.GlueResume;
import org.fogofwarlabs.sc4j.scr.game.state.GameEnd;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * Runs the frames of the loaded game that are due in a pass, with the requested seek, the loops of a paused replay and the steps that follow the end
 * of the game. {@link ReplayPlayback} holds the speed and the clock of the playback.
 */
final class SessionPlayback {
    private static final @NotNull Logger LOGGER = Logger.of(SessionPlayback.class);

    private static final long PLAYBACK_BUDGET_NANOSECONDS = 30_000_000L;

    /**
     * The result of a due frame ({@link #runDueFrame}) that ran; the playback continues.
     */
    private static final int FRAME_RAN = 0;
    /**
     * The result of a due frame that did not run because a network game waits for a player's turn.
     */
    private static final int FRAME_WAITING = 1;
    /**
     * The result of a due frame that stops the playback.
     */
    private static final int FRAME_STOPPED = 2;

    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull ClientStage stage;
    private final @NotNull ReplayPlayback playback;
    private final @NotNull ReplaySeek seek;

    private final @NotNull ClientInput input;
    private final @NotNull LocalInput localInput;
    private final @NotNull GlueState glueState;
    private final @NotNull GameDialogs dialogs;

    private final @NotNull GameRequests requests;
    private final @NotNull GameExit exit;
    private final @NotNull EndNotice endNotice;
    private final @NotNull LiveReplayWriter replayWriter;

    /**
     * The number of frames that the running paced pass ran ({@link #runPacedFrame}).
     */
    private int pacedFrames;
    /**
     * The result of the last frame of the running paced pass: {@link #FRAME_RAN}, {@link #FRAME_WAITING} or {@link #FRAME_STOPPED}.
     */
    private int pacedResult;

    /**
     * The game speed option last applied to a running single-player game ({@link #applyGameSpeedOption()}).
     */
    private int appliedGameSpeedOption;

    /**
     * Creates a {@link SessionPlayback} instance.
     *
     * @param options      the options of the run, which hold the game speed of a single-player game
     * @param games        the client's loaded game
     * @param stage        the stage that shows the game
     * @param playback     the speed and the clock of the playback
     * @param seek         runs the requested seek
     * @param input        the input of the client, which routes a pointer move that the game wrote
     * @param localInput   the input state that a frame reads
     * @param glueState    the menus, whose popup over a replay stops it
     * @param dialogs      the dialogs over the game, which pause a single-player game
     * @param requests     holds the request of the menus that started the game
     * @param exit         ends or restarts the game
     * @param endNotice    the fatal notice of a game that cannot continue
     * @param replayWriter writes the replay of a stopped game
     */
    SessionPlayback(@NotNull ClientOptions options, @NotNull ClientGames games, @NotNull ClientStage stage, @NotNull ReplayPlayback playback,
                    @NotNull ReplaySeek seek, @NotNull ClientInput input, @NotNull LocalInput localInput, @NotNull GlueState glueState,
                    @NotNull GameDialogs dialogs, @NotNull GameRequests requests, @NotNull GameExit exit, @NotNull EndNotice endNotice,
                    @NotNull LiveReplayWriter replayWriter) {
        this.options  = options;
        this.games    = games;
        this.stage    = stage;
        this.playback = playback;
        this.seek     = seek;

        this.input      = input;
        this.localInput = localInput;
        this.glueState  = glueState;
        this.dialogs    = dialogs;

        this.requests     = requests;
        this.exit         = exit;
        this.endNotice    = endNotice;
        this.replayWriter = replayWriter;

        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.appliedGameSpeedOption = options.getGameSpeed();
    }


    /**
     * Applies a changed configured speed to a live single-player game.
     */
    void applyGameSpeedOption() {
        int speed = this.options.getGameSpeed();

        if (speed == this.appliedGameSpeedOption) {
            return;
        }

        this.appliedGameSpeedOption = speed;

        if (this.games.isLoaded() && this.games.requireSession().isLive() && !this.games.requireSession().isNetworkGame()) {
            this.games.requireSession().applyGameSpeedSetting(speed);
        }
    }

    /**
     * Advances the playback of the loaded game by one pass: a game that ended returns to the menus or starts again, a requested seek runs its frames,
     * and otherwise the frames due at the speed of the game run within {@value #PLAYBACK_BUDGET_NANOSECONDS} ns. A held or paused game runs none.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     */
    void advance(long elapsedMilliseconds) {
        // A session game's network game answers the other machines between the frames, also after the local leave. The network session, which this
        // call creates, is shown before its first tick.
        this.games.requireSession().updateNetworkGame();
        this.stage.update();

        if (this.handleEnd()) {
            return;
        }

        this.localInput.supplyKeyStates();

        GameInterface shown = this.games.findInterface();

        if (shown != null) {
            shown.pollHotkeyPress();
        }

        this.games.requirePresenter().update();

        this.playback.setPacer(this.games.requireSession().getPacer());

        if (this.seek.advance()) {
            return;
        }

        if (!this.games.requireSession().isLive()) {
            this.games.requireSession().setReplayPaused(!this.playback.isPlaying());
        }

        boolean replayPopupOpen = !this.games.requireSession().isLive() && (this.games.isPopupOpen() || this.glueState.isPopupOverGame());

        if (!this.playback.isPlaying() && !this.games.requireSession().isLive() && !replayPopupOpen) {
            this.runPausedReplayLoops(elapsedMilliseconds);

            return;
        }

        if (!this.playback.isPlaying() || this.dialogs.isSinglePlayerPaused() || replayPopupOpen) {
            this.playback.resetClock();

            return;
        }

        this.games.requirePresenter().receiveChat();
        this.runDueFrames(elapsedMilliseconds);
    }

    /**
     * Carries out the end of the loaded game: shows the notice of an EUD failure, returns to the menus after the closed fatal notice or an ended
     * replay, restarts a live game and shows the disconnected box of a left network game.
     *
     * @return {@code true} if the pass runs no frames, {@code false} if it continues
     */
    private boolean handleEnd() {
        if (this.endNotice.takeClosed()) {
            this.exit.returnToMenus(GlueResume.createAfterFatalNotice(this.requests.findPlayed()));

            return true;
        }

        ScrTriggerContext triggers = this.games.requireSession().getView().getTriggerContext();

        if (this.games.requireSession().getEnd() == GameEnd.EUD_FAILURE && !this.endNotice.isShown() && triggers != null) {
            // A step that did not present its trigger events (a seek, a preview step) ended the game: its notice shows now.
            this.endNotice.showEudFailure(false, ~triggers.getEudFailureAddress());
        }

        if (this.games.requireSession().getEnd() == GameEnd.RESTART && this.games.requireSession().isLive()) {
            this.exit.restart();

            return true;
        }

        if (this.games.requireSession().getEnd() == GameEnd.RESTART) {
            // A Restart Game command ended the replay: its scenario reload from the replay file fails, so the main menu shows the
            // scenario load error.
            this.exit.returnToMenus(GlueResume.createAfterFatalNotice(this.requests.findPlayed()));
            this.glueState.showReplayLoadError();

            return true;
        }

        if (this.games.requireSession().getEnd() == GameEnd.LEFT_NETWORK) {
            // The local player is no longer in the network session (the others or a faulty turn dropped it): the game runs no further frame, and
            // the disconnected box leads to the score screen.
            this.games.requireOutcomes().openDisconnected();
            this.playback.resetClock();

            return true;
        }

        return false;
    }

    /**
     * Runs the frames of the playing game that are due at its speed: through the network game of a session game, otherwise through the pacer of the
     * replay player.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     */
    private void runDueFrames(long elapsedMilliseconds) {
        boolean live = this.games.requireSession().isLive();
        boolean unlimited = this.playback.isUnlimited();
        long deadline = System.nanoTime() + PLAYBACK_BUDGET_NANOSECONDS;

        // A held game takes no turns, so its time does not count as waiting for the other players.
        if (live && this.playback.isHeld()) {
            this.games.requireSession().endWait();
        }

        if (live && this.games.requireSession().isSessionGame()) {
            this.runSessionFrames(elapsedMilliseconds, unlimited, deadline);
        } else if (!this.playback.hasPacer()) {
            this.stopGameWithoutPacer();
        } else if (unlimited) {
            this.runUnpacedFrames(false, deadline);
        } else if (live) {
            this.runLiveFrames(elapsedMilliseconds, deadline);
        } else {
            this.runPacedFrames(elapsedMilliseconds, deadline);
        }
    }

    /**
     * Runs the frames of a session game due through its network game's pacer ({@link ClientSession#runSessionFrames}), each with its
     * presentation ({@link #runPacedFrame}), silent while unpaced. A frame that waits for a player's turn keeps its time, so the game catches up
     * once the turn arrived.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     * @param unpaced             whether the frames run without host-clock pacing (the unlimited playback speed)
     * @param deadline            the host time in nanoseconds when the playback budget is spent
     */
    private void runSessionFrames(long elapsedMilliseconds, boolean unpaced, long deadline) {
        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.games.requireSession().runSessionFrames(elapsedMilliseconds, unpaced, () -> this.runPacedFrame(!unpaced, deadline));
    }

    /**
     * Ends the playback of a game without a replay player, whose start or restart failed: its step runs no frame, stops the playback and
     * shows why ({@link #runDueFrame}).
     *
     * @throws IllegalStateException if the game can still step: a running game always has the pacer of its replay player
     */
    private void stopGameWithoutPacer() {
        if (this.games.requireSession().canStep()) {
            throw Exceptions.newIllegalStateException("The running game has no pacer.");
        }

        this.runDueFrame(true);
    }

    /**
     * Runs the frames of replay playback due at the playback speed through the pacer of the replay player ({@link ReplayPlayback#runDueFrames}),
     * each with its presentation ({@link #runPacedFrame}), until the pacer has run the due frames, a frame cannot run or the playback budget is
     * spent (after at least one frame).
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     * @param deadline            the host time in nanoseconds when the playback budget is spent
     */
    private void runPacedFrames(long elapsedMilliseconds, long deadline) {
        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.playback.runDueFrames(elapsedMilliseconds, this.games.requireSession().getFrameDuration(), () -> this.runPacedFrame(true, deadline));

        if (this.pacedResult == FRAME_WAITING) {
            this.playback.resetClock();
        }
    }

    /**
     * Runs the frames of a live game due by its native frame schedule through the pacer of the game's replay player
     * ({@link ReplayPlayback#runLiveFrames}), each with its presentation ({@link #runPacedFrame}); a session game runs the same schedule through its
     * network game ({@link #runSessionFrames}). A frame that waits for a player's turn keeps the time of itself and of the later due frames, so the
     * game catches up once the turn arrived; a spent playback budget keeps the time of the frames it did not run.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     * @param deadline            the host time in nanoseconds when the playback budget is spent
     */
    private void runLiveFrames(long elapsedMilliseconds, long deadline) {
        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.playback.runLiveFrames(elapsedMilliseconds, this.games.requireSession().getLivePacing(), () -> this.runPacedFrame(true, deadline));
    }

    /**
     * Runs frames without host-clock pacing (the unlimited playback speed) through the pacer of the game's replay player
     * ({@link ReplayPlayback#runUnpacedFrames}), each with its presentation ({@link #runPacedFrame}), until a frame cannot run or the playback
     * budget is spent (after at least one frame).
     *
     * @param audible  whether the frames' sound events are played
     * @param deadline the host time in nanoseconds when the playback budget is spent
     */
    private void runUnpacedFrames(boolean audible, long deadline) {
        this.pacedFrames = 0;
        this.pacedResult = FRAME_RAN;

        this.playback.runUnpacedFrames(() -> this.runPacedFrame(audible, deadline));

        if (this.pacedResult == FRAME_WAITING) {
            this.playback.resetClock();
        }
    }

    /**
     * Runs one frame of a paced pass ({@link #runDueFrame}) unless the playback budget is spent after the pass's first frame.
     *
     * @param audible  whether the frame's sound events are played
     * @param deadline the host time in nanoseconds when the playback budget is spent
     * @return {@code true} if the frame ran and the pass continues, {@code false} if the pass stops
     */
    private boolean runPacedFrame(boolean audible, long deadline) {
        if (this.pacedFrames > 0 && System.nanoTime() >= deadline) {
            return false;
        }

        this.pacedFrames++;
        this.pacedResult = this.runDueFrame(audible);

        return this.pacedResult == FRAME_RAN;
    }

    /**
     * Runs one due frame of the session ({@link ClientSession#stepFrame}), whose step presents the loop it ran through this presentation sink,
     * then presents a live game's saved game commands; a staged saved-game load stops the running pass. A frame that ends or stops the playback
     * shows why (the replay's victory box, the stop message of a live game).
     *
     * @param audible whether the frame's sound events are played
     * @return what the frame did: {@link #FRAME_RAN}, {@link #FRAME_WAITING} or {@link #FRAME_STOPPED}
     */
    private int runDueFrame(boolean audible) {
        ClientSession current = this.games.requireSession();

        // A network game continues under the victory or defeat box: the turns run until the player leaves (the session's close sends the
        // Storm leave).
        if (current.isLive() && current.getLiveOutcome() != 0 && !current.isNetworkGame()) {
            this.playback.setPlaying(false);

            return FRAME_STOPPED;
        }

        // The pointer move that a write of the moved bit owes.
        this.input.routeWrittenMove();
        this.localInput.supplyView();

        boolean stepped = current.stepFrame(audible);

        if (current.isLive() && this.exit.loadRequestedSave()) {
            return FRAME_STOPPED;
        }

        if (!stepped && current.isWaitingForTurns()) {
            // A network game waits for a player's turn: no frame ran; retry on the next update.
            return FRAME_WAITING;
        }

        if (!stepped) {
            this.playback.setPlaying(false);
            this.playback.resetClock();

            if (current.isLive() && current.getEnd() == GameEnd.RESTART) {
                this.stage.leave();
            }

            if (!current.isLive() && current.isFinished()) {
                this.games.requireOutcomes().openReplayFinished();
            }

            if (current.isLive() && current.getLiveOutcome() == 0 && !current.isEnded()) {
                // The simulation stopped (for example an unimplemented trigger): the game shows why.
                String boundary = current.getFailureBoundary();
                String message = "Game stopped: " + (boundary != null ? boundary : current.getStatus());

                LOGGER.info("LIVE STOPPED: " + message);
                // The game ends here: its replay holds every command executed up to the stop, as at a normal end.
                this.replayWriter.saveAtEnd(current);

                if (current.isNetworkGame()) {
                    current.leaveNetwork();
                    this.endNotice.showStop(message);
                }
            }

            return FRAME_STOPPED;
        }

        // A recorded Pause command paused the replay's playback (ReplayCommandExecutor.PlaybackControl).
        if (!this.playback.isPlaying()) {
            this.playback.resetClock();

            return FRAME_STOPPED;
        }

        return FRAME_RAN;
    }

    /**
     * Runs the game loops of a paused replay that are due at the playback speed, without frames, through the update of the replay player
     * ({@link ClientSession#updatePausedReplay}) paced by its pacer ({@link ReplayPlayback#runPausedLoops}): their turn steps run the viewer's
     * controls, which may continue the playback. Before each loop the gate gives the player the viewer's pause, as the start of each update does,
     * so a loop that continued the playback ends the update; the gate also stops it once the playback budget is spent. Unpaced playback runs one
     * loop per update; a replay without a replay player, whose start failed, runs none.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     */
    private void runPausedReplayLoops(long elapsedMilliseconds) {
        if (!this.games.requireSession().hasFrameTiming() || !this.playback.hasPacer()) {
            this.playback.resetClock();

            return;
        }

        ClientSession current = this.games.requireSession();
        long deadline = System.nanoTime() + PLAYBACK_BUDGET_NANOSECONDS;
        BooleanSupplier tickGate = () -> {
            current.setReplayPaused(!this.playback.isPlaying());

            return System.nanoTime() < deadline;
        };

        this.playback.runPausedLoops(elapsedMilliseconds, current.getFrameDuration(), elapsed -> current.updatePausedReplay(elapsed, tickGate));
    }
}
