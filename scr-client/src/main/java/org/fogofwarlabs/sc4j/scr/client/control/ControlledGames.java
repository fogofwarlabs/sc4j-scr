package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.scr.client.ClientGameListener;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrLocalClient;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the session that the script functions of a controlled client read: that of the running game, otherwise that of the last game. The session
 * of the last game without a network stays open until the next game is loaded ({@link #findSession()}).
 */
public final class ControlledGames implements ClientGameListener {
    /**
     * Creates a {@link ControlledGames} instance and adds the SC:R functions to the script console of a control ({@link ScrControlApi}). It must be
     * called while the first scene is created, before the console opens.
     *
     * @param stage   the stage of the engine client
     * @param control the control of the engine client
     * @return the created {@link ControlledGames} instance, which receives the games of the client
     * @throws IllegalStateException if the script console of the control is already open
     */
    public static @NotNull ControlledGames connect(@NotNull GameStage stage, @NotNull ClientControl control) {
        ControlledGames games = new ControlledGames(stage);

        // Split the time of a longer tick into several passes: a pass of the client runs a limited number of interface ticks.
        control.getSimulationControl().setMaximumFrameTime(GameSpeed.FASTEST_DURATION);
        control.addConsoleApi(new ScrControlApi(games, control.getSimulationControl()));

        return games;
    }


    private final @NotNull GameStage stage;

    /**
     * The session of the running game or of the last one, or {@code null} before the first game.
     */
    private @Nullable ClientSession session;
    /**
     * Whether this instance owns {@link #session} and must close it ({@link #takeSession}).
     */
    private boolean sessionOwned;
    /**
     * Whether {@link #session} is the session of the running game.
     */
    private boolean running;

    /**
     * Creates a {@link ControlledGames} instance without a game.
     *
     * @param stage the stage that shows the games
     */
    private ControlledGames(@NotNull GameStage stage) {
        this.stage = stage;

        this.session      = null;
        this.sessionOwned = false;
        this.running      = false;
    }

    /**
     * Finds the session of the running game, otherwise the session of the last game.
     *
     * @return the session, or {@code null} if it is closed or no game was loaded
     */
    public @Nullable ClientSession findSession() {
        ClientSession last = this.session;

        return last != null && !last.isClosed() ? last : null;
    }

    /**
     * Finds the session of the running game.
     *
     * @return the session, or {@code null} if no game runs
     */
    public @Nullable ClientSession findRunningSession() {
        return this.running ? this.findSession() : null;
    }

    /**
     * Finds the local client of the running game, otherwise that of the last game.
     *
     * @return the local client, or {@code null} if the session of the game is closed or no game was loaded
     */
    public @Nullable ScrLocalClient findLocalClient() {
        ClientSession last = this.findSession();

        return last == null ? null : last.getPresentation().getInterfaceLink();
    }

    /**
     * Finds the session of the running game if the game has not ended on the stage.
     *
     * @return the session, or {@code null} if the stage shows no game or the running game ended
     */
    @Nullable ClientSession findUnendedSession() {
        return this.stage.findSession() != null && this.stage.findEnd() == null ? this.findRunningSession() : null;
    }


    /**
     * Called after a game was loaded, before the stage shows it and before its first tick. A previous game was left before ({@link #onGameLeft}).
     * <p>
     * Closes the owned session of the last game.
     *
     * @param session the session of the game, which can have failed at its start ({@link ClientSession#findFailure()})
     */
    @Override
    public void onGameLoaded(@NotNull ClientSession session) {
        this.closeOwnedSession();

        this.session = session;
        this.running = true;
    }

    /**
     * Called once for each loaded game ({@link #onGameLoaded}), when the client leaves it: at the return to the menus, after a Restart Game
     * command, when the next game is loaded or its load failed, and when the client closes. The session of the game is still open.
     */
    @Override
    public void onGameLeft() {
        this.running = false;
    }

    /**
     * Passes the ownership of a session to the listener when the client returns to the menus. The client no longer uses the session, and the
     * listener must close it.
     * <p>
     * Stops the sound effects of the session and keeps it open until the next game is loaded or the client closes. The session of a network game
     * is closed at once.
     *
     * @param session the open session
     */
    @Override
    public void takeSession(@NotNull ClientSession session) {
        if (session.isNetworkGame()) {
            session.close();

            return;
        }

        this.closeOwnedSession();

        session.stopSoundEffects();

        this.session      = session;
        this.sessionOwned = true;
    }

    /**
     * Called when the client closes, after the running game was left ({@link #onGameLeft}). The client closes the session of that game after the
     * call. The listener must close the session it took ({@link #takeSession}).
     */
    @Override
    public void onClientClosed() {
        this.closeOwnedSession();
    }

    private void closeOwnedSession() {
        ClientSession owned = this.session;

        if (owned != null && this.sessionOwned) {
            this.session      = null;
            this.sessionOwned = false;

            owned.close();
        }
    }
}
