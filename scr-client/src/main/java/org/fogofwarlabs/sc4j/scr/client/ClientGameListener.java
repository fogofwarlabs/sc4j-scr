package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.jetbrains.annotations.NotNull;

/**
 * Receives the sessions of the games that the client plays. The stage of the engine client ({@link GameStage}) reports the ticks and the ends of
 * the games. All methods are called on the thread of the client. The default methods do nothing, except {@link #takeSession}, which closes the
 * session.
 */
public interface ClientGameListener {
    /**
     * The listener without effect.
     */
    @NotNull ClientGameListener NONE = new ClientGameListener() {
    };

    /**
     * Called after a game was loaded, before the stage shows it and before its first tick. A previous game was left before ({@link #onGameLeft}).
     *
     * @param session the session of the game, which can have failed at its start ({@link ClientSession#findFailure()})
     */
    default void onGameLoaded(@NotNull ClientSession session) {
    }

    /**
     * Called once for each loaded game ({@link #onGameLoaded}), when the client leaves it: at the return to the menus, after a Restart Game
     * command, when the next game is loaded or its load failed, and when the client closes. The session of the game is still open.
     */
    default void onGameLeft() {
    }

    /**
     * Passes the ownership of a session to the listener when the client returns to the menus. The client no longer uses the session, and the
     * listener must close it. The default closes it at once.
     *
     * @param session the open session
     */
    default void takeSession(@NotNull ClientSession session) {
        session.close();
    }

    /**
     * Called when the client closes, after the running game was left ({@link #onGameLeft}). The client closes the session of that game after the
     * call. The listener must close the session it took ({@link #takeSession}).
     */
    default void onClientClosed() {
    }
}
