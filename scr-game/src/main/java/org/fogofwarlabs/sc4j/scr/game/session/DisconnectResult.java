package org.fogofwarlabs.sc4j.scr.game.session;

import org.jetbrains.annotations.Nullable;

/**
 * How a drop of stalled session members ended, as the game context keeps it. The players that respond decide: the stalled players leave while
 * at least half of the players respond, and the local player is disconnected from the others otherwise.
 */
public enum DisconnectResult {
    /**
     * Exactly half of the players respond; the stalled players were dropped and the game goes on.
     */
    HALF_DROPPED(1),
    /**
     * Fewer players respond than stall; the local player is disconnected from the others.
     */
    DISCONNECTED(2);

    /**
     * Decides how a drop ends.
     *
     * @param present the number of players in the session
     * @param stalled the number of those players that do not respond
     * @return the result, or {@code null} for a drop while more than half of the players respond, which keeps no result
     */
    public static @Nullable DisconnectResult decide(int present, int stalled) {
        int responsive = present - stalled;

        if (responsive == stalled) {
            return HALF_DROPPED;
        }

        return responsive < stalled ? DISCONNECTED : null;
    }


    private final int value;

    DisconnectResult(int value) {
        this.value = value;
    }

    /**
     * @return the value of the result in the game context
     */
    public int getValue() {
        return this.value;
    }
}
