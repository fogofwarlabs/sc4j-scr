package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.OutcomeBox;
import org.fogofwarlabs.sc4j.scr.client.ui.text.GluText;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.LocalResult;
import org.fogofwarlabs.sc4j.scr.game.state.GameEnd;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerPlayerResults;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Shows the outcome box of a loaded game: the victory or defeat box of a live game, also after the local player left a network game, and the
 * victory box of a finished replay. The box leads to the score screen, or back into the game, which then opens no box for an outcome again.
 */
final class OutcomeDialogs {
    private static final @NotNull Logger LOGGER = Logger.of(OutcomeDialogs.class);

    /**
     * The timer ID of a defeat box, which closes it.
     */
    private static final int CLOSE_TIMER = 0;
    /**
     * Whether a network game the local player left ({@link GameEnd#LEFT_NETWORK}) shows the victory box instead of the defeat box; either
     * shows the disconnected text, and its default button opens the score screen.
     */
    private static final boolean DISCONNECTED_BOX_VICTORY = false;

    private final @NotNull ClientSession session;
    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull TriggerSounds triggerSounds;
    private final @NotNull AssetWarnings warnings;
    private final @NotNull ScoreScreens scores;

    /**
     * Whether a box is open. A box that could not be loaded is open without a dialog.
     */
    private boolean open;
    private @Nullable OutcomeBox box;

    private boolean victory;
    /**
     * Whether Continue Playing closed a box, so that the game opens no box for an outcome again.
     */
    private boolean continued;

    /**
     * Creates an {@link OutcomeDialogs} instance without an open box.
     *
     * @param session       the session of the game
     * @param client        the engine client, whose scene time starts the timer of a defeat box
     * @param games         the client's loaded game, whose console view gives the texts and whose menu closes under a box
     * @param contexts      the source of the client resources, whose timers close a defeat box
     * @param triggerSounds the trigger sounds, which stop when a box opens
     * @param warnings      shows a box that cannot be loaded
     * @param scores        opens the score screen of the game
     */
    OutcomeDialogs(@NotNull ClientSession session, @NotNull SceneClient client, @NotNull ClientGames games, @NotNull ClientContextSource contexts,
                   @NotNull TriggerSounds triggerSounds, @NotNull AssetWarnings warnings, @NotNull ScoreScreens scores) {
        this.session       = session;
        this.client        = client;
        this.games         = games;
        this.contexts      = contexts;
        this.triggerSounds = triggerSounds;
        this.warnings      = warnings;
        this.scores        = scores;

        this.open = false;
        this.box  = null;

        this.victory   = false;
        this.continued = false;
    }

    /**
     * @return {@code true} if a box is open, {@code false} otherwise
     */
    boolean isOpen() {
        return this.open;
    }

    /**
     * @return the dialog of the open box, or {@code null} if no box is open or the open one could not be loaded
     */
    @Nullable ScrDialog findDialog() {
        OutcomeBox current = this.box;

        return current == null ? null : current.getDialog();
    }

    /**
     * @return {@code true} if the replay's trigger-local player has the victory state, {@code false} otherwise
     */
    private boolean isReplayVictory() {
        int local = this.session.getTriggerLocalPlayer();

        if (local < 0 || local >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return false;
        }

        Player record = this.session.getView().getPlayerTable().getPlayer(local);

        return record != null && record.getVictoryState() == TriggerPlayerResults.VICTORY;
    }


    /**
     * Opens the box of the retained outcome of a live game ({@link LiveGame#retainOutcome}), unless a box is open or Continue Playing closed one.
     */
    void openOutcome() {
        if (!this.session.isLive() || this.open || this.continued || this.session.getLiveOutcome() == 0) {
            return;
        }

        this.openLiveBox(this.session.getLiveOutcome() == ScrTriggerContext.OUTCOME_VICTORY_SCREEN,
                         this.session.findLocalResult() == LocalResult.DRAW,
                         this.session.isDisconnected());
    }

    /**
     * Opens the box of a network game the local player left ({@link GameEnd#LEFT_NETWORK}), with the disconnected text, unless a box is open.
     */
    void openDisconnected() {
        if (!this.session.isLive() || this.open) {
            return;
        }

        LOGGER.info("LIVE LEFT NETWORK: " + this.session.getLocalDeparture());
        this.openLiveBox(DISCONNECTED_BOX_VICTORY, false, true);
    }

    /**
     * Opens the victory box of a finished replay ({@link OutcomeBox#openReplayFinished}), unless a box is open or closed already: its Exit Replay
     * ends the replay with code {@code 7} and the score screen follows, as Exit Replay of the game menu does.
     */
    void openReplayFinished() {
        ConsoleView console = this.games.findConsoleView();

        if (this.open || this.continued || console == null || console.getGluText() == null) {
            return;
        }

        GluText glue = console.getGluText();

        try {
            this.box = OutcomeBox.openReplayFinished(this.session.getResources(), glue::get);
        } catch (IOException exception) {
            this.warnings.show("Outcome box: " + exception.getMessage());

            return;
        }

        this.victory = true;
        this.open    = true;

        this.coverGame();
    }

    /**
     * Opens the victory or defeat box of a live game. A defeat box closes by a timer, which opens the score screen.
     *
     * @param won          whether to open the victory box instead of the defeat box
     * @param draw         whether the local result is a draw
     * @param disconnected whether the local player is disconnected from the others
     */
    private void openLiveBox(boolean won, boolean draw, boolean disconnected) {
        ConsoleView console = this.games.findConsoleView();
        OutcomeBox opened = null;

        this.victory = won;

        try {
            opened = OutcomeBox.open(this.session.getResources(),
                                     won, draw,
                                     this.session.isNetworkGame(), disconnected,
                                     console == null ? key -> "" : console::getControlString);
        } catch (IOException exception) {
            this.warnings.show("Outcome box: " + exception.getMessage());
        }

        this.box  = opened;
        this.open = true;

        if (!won && opened != null) {
            this.armCloseTimer(opened);
        }

        this.coverGame();
    }

    /**
     * Stops the trigger sounds and closes the page of the game menu under an opened box.
     */
    private void coverGame() {
        GameMenus menus = this.games.findMenus();

        this.triggerSounds.stop();

        if (menus != null) {
            menus.closePage();
        }
    }

    /**
     * Arms the timer of a defeat box, which opens the score screen if the box is still open.
     *
     * @param defeat the defeat box
     */
    private void armCloseTimer(@NotNull OutcomeBox defeat) {
        ClientContext context = this.contexts.find();

        if (context == null) {
            return;
        }

        context.getTimers().arm(defeat, CLOSE_TIMER, OutcomeBox.DEFEAT_CLOSE_MILLISECONDS, (int) this.client.getTime(), now -> {
            context.getTimers().killAll(defeat);

            if (this.box == defeat) {
                this.scores.show(this.victory);
            }
        });
    }

    /**
     * Presses a key in the open box: Escape and Enter take its default buttons, every other key does nothing.
     *
     * @param key the key
     */
    void pressKey(@NotNull Key key) {
        ScrDialog dialog = this.findDialog();

        if (dialog == null) {
            return;
        }

        if (key == Key.ESCAPE) {
            dialog.escape(this::press);
        } else if (key == Key.ENTER || key == Key.KEYPAD_ENTER) {
            dialog.enter(this::press);
        }
    }

    /**
     * Runs a released control of the open box ({@link OutcomeBox#press}).
     *
     * @param control the released control
     * @return {@code true} if the box accepted the control, {@code false} otherwise
     */
    boolean press(int control) {
        OutcomeBox current = this.box;

        if (current == null) {
            return false;
        }

        return switch (current.press(control)) {
            case END_GAME -> {
                this.scores.show(this.victory);

                yield true;
            }
            case CONTINUE_PLAYING -> {
                this.continuePlaying(current);

                yield true;
            }
            default -> false;
        };
    }

    /**
     * Closes a box and continues the game, with the warning of a continued game in its message lines.
     *
     * @param closed the open box
     */
    private void continuePlaying(@NotNull OutcomeBox closed) {
        ClientContext context = this.contexts.find();
        ConsoleView console = this.games.findConsoleView();

        if (console != null) {
            this.session.getPresentation().getInterfaceLink().getMessageLines().writeGameMessage(
                    console.getNetworkText(OutcomeBox.CONTINUE_WARNING).getBytes(StandardCharsets.UTF_8), 0
            );
        }

        if (context != null) {
            context.getTimers().killAll(closed);
        }

        this.close();
        this.continued = true;
    }

    /**
     * Opens the score screen of a game that the player quits: a replay with the victory of its local player, a live game with the outcome of its
     * last box.
     */
    void quitToScore() {
        if (!this.session.isLive()) {
            this.victory = this.isReplayVictory();
        }

        this.scores.show(this.victory);
    }

    /**
     * Closes the open box without an action. A game that continued after a box still opens no box for an outcome.
     */
    void close() {
        this.open = false;
        this.box  = null;
    }
}
