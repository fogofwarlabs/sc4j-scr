package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.ShownSession;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.scr.client.control.ScrSimulationEndUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shows the loaded game on the stage of the engine client ({@link GameStage}) and measures it in the client's profile ({@link ShownSession}). It
 * reports the ends that the stage does not find itself, or finds without the SC:R details ({@link ScrSimulationEndUtils}), and passes the sessions of
 * the games to the listener of the client ({@link ClientGameListener}).
 */
final class ClientStage {
    private final @NotNull GameStage stage;
    private final @NotNull ShownSession shownSession;
    private @NotNull ClientGameListener listener;

    /**
     * The session of the loaded game, or {@code null} without a game.
     */
    private @Nullable ClientSession session;
    /**
     * Whether an end of the loaded game was reported.
     */
    private boolean ended;

    /**
     * Creates a {@link ClientStage} instance without a game.
     *
     * @param client the engine client
     */
    ClientStage(@NotNull SceneClient client) {
        this.stage        = client.getStage();
        this.shownSession = new ShownSession(client);
        this.listener     = ClientGameListener.NONE;

        this.session = null;
        this.ended   = false;
    }

    /**
     * Sets the listener of the games. The default is {@link ClientGameListener#NONE}.
     *
     * @param listener the listener, called for the games that the client loads afterwards
     */
    void setListener(@NotNull ClientGameListener listener) {
        this.listener = listener;
    }


    /**
     * Passes a loaded game to the listener ({@link ClientGameListener#onGameLoaded}), then shows it before its first tick and reports the end of a
     * game that failed at its start. The game before it must be left ({@link #leave()}).
     *
     * @param session the session of the game, which can have failed at its start ({@link ClientSession#findFailure()})
     */
    void load(@NotNull ClientSession session) {
        SessionFailure failure = session.findFailure();

        this.session = session;
        this.ended   = false;

        this.listener.onGameLoaded(session);

        this.update();

        if (failure != null) {
            this.end(ScrSimulationEndUtils.createFailure(failure, ScrSimulationEndUtils.START_PHASE));
        }
    }

    /**
     * Shows the loaded game with its current game session and pacer. It must be called before the ticks of a pass: a restart of a replay replaces
     * the session and the pacer, and a session game has no pacer before its network session exists. A game that ended before it was shown is not
     * shown.
     */
    void update() {
        ClientSession loaded = this.session;
        GameSession gameSession = loaded == null ? null : loaded.getGameSession();
        SimulationPacer pacer = loaded == null ? null : loaded.findActivePacer();

        if (gameSession != null && pacer != null && (!this.ended || this.stage.findSession() != null)) {
            this.shownSession.openShared(gameSession, pacer);
        }
    }

    /**
     * Reports the end of a loaded game that failed or accessed an EUD address without native memory in one of the ticks of a pass. It must be called
     * after the ticks of the pass and before the stage looks for an end ({@link GameStage#endUpdate()}), which would find no SC:R details.
     */
    void checkEnd() {
        ClientSession loaded = this.session;

        if (loaded == null || this.ended) {
            return;
        }

        SessionFailure failure = loaded.findFailure();
        ScrTriggerContext triggers = loaded.getView().getTriggerContext();

        if (failure != null) {
            this.end(ScrSimulationEndUtils.createFailure(failure, ScrSimulationEndUtils.TICK_PHASE));
        } else if (triggers != null && triggers.hasEudFailure()) {
            this.end(ScrSimulationEndUtils.createEudFailure(triggers.getEudFailureAddress()));
        }
    }

    /**
     * Reports the end of the loaded game, the first one of the game.
     *
     * @param end the end
     */
    void end(@NotNull SimulationEnd end) {
        if (!this.ended) {
            this.ended = true;

            this.stage.end(end);
        }
    }

    /**
     * Reports a game that could not be loaded. The game before it must be left ({@link #leave()}).
     *
     * @param failure the exception of the load
     */
    void failLoad(@NotNull Throwable failure) {
        this.stage.end(ScrSimulationEndUtils.createLoadFailure(failure));
    }

    /**
     * Ends the measurement of the loaded game with the report of the profile's session. The game stays on the stage.
     */
    void endProfile() {
        this.shownSession.getProfile().end();
    }

    /**
     * Leaves the loaded game and calls the listener ({@link ClientGameListener#onGameLeft}). The session of the game must still be open. Does nothing
     * if the game was left before or no game was loaded.
     */
    void leave() {
        if (this.session == null) {
            return;
        }

        this.session = null;

        this.listener.onGameLeft();
        this.shownSession.close();
    }

    /**
     * Passes the session of a game that was left to the listener, which closes it ({@link ClientGameListener#takeSession}).
     *
     * @param left the session
     */
    void passSession(@NotNull ClientSession left) {
        this.listener.takeSession(left);
    }

    /**
     * Reports to the listener that the client closes ({@link ClientGameListener#onClientClosed}). The loaded game must be left ({@link #leave()}).
     */
    void close() {
        this.listener.onClientClosed();
    }
}
