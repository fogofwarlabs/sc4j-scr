package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The result of a live game for the local player, which the outcome box and the score screen show ({@link LiveGame#findLocalResult}). It follows
 * the player's victory state and the result of the last drop of stalled session members ({@link DisconnectResult}).
 */
public enum LocalResult {
    /**
     * The game has no result for the local player.
     */
    NONE,
    /**
     * The local player won, or observes the game.
     */
    VICTORY,
    /**
     * The local player lost, or has no victory state yet.
     */
    DEFEAT,
    /**
     * The game ended in a draw.
     */
    DRAW,
    /**
     * The local player is disconnected from the others.
     */
    DISCONNECTED;

    /**
     * Decides the local result.
     *
     * @param victoryState     the victory state of the local player's record ({@link Player#getVictoryState()}), not used for an observer
     * @param observer         whether the local player is an observer
     * @param disconnectResult the value of the last drop's result ({@link DisconnectResult#getValue()}), {@code 0} for none
     * @return the local result
     */
    public static @NotNull LocalResult decide(int victoryState, boolean observer, int disconnectResult) {
        if (disconnectResult == DisconnectResult.HALF_DROPPED.getValue()) {
            return NONE;
        }

        if (disconnectResult == DisconnectResult.DISCONNECTED.getValue()) {
            return observer ? NONE : DISCONNECTED;
        }

        if (observer) {
            return VICTORY;
        }

        return switch (victoryState) {
            case Player.VICTORY_STATE_DROPPED -> DISCONNECTED;
            case Player.VICTORY_STATE_VICTORY -> VICTORY;
            case Player.VICTORY_STATE_DRAW -> DRAW;
            default -> DEFEAT;
        };
    }
}
