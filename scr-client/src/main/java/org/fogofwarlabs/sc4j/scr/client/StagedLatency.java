package org.fogofwarlabs.sc4j.scr.client;

import org.jetbrains.annotations.NotNull;

/**
 * Keeps the latency that the player chose in the options popup until the popup closes, and then sends it to the running network game. A choice
 * stays over a change of the game until it is sent.
 */
final class StagedLatency {
    /**
     * The latency without a live network game or without a choice.
     */
    private static final int NO_LATENCY = -1;

    private final @NotNull ClientGames games;
    private final @NotNull GlueState glueState;

    private int latency;

    /**
     * Creates a {@link StagedLatency} instance without a choice.
     *
     * @param games     the client's loaded game
     * @param glueState the menus, whose popups delay the choice while one is open over the game
     */
    StagedLatency(@NotNull ClientGames games, @NotNull GlueState glueState) {
        this.games     = games;
        this.glueState = glueState;

        this.latency = NO_LATENCY;
    }

    /**
     * Returns the latency that the options popup shows: the chosen one, otherwise the latency of the game.
     *
     * @return the shown latency, or {@code -1} without a live network game
     */
    int getShown() {
        ClientSession session = this.games.findSession();

        if (session == null || !session.isLive() || !session.isNetworkGame()) {
            return NO_LATENCY;
        }

        return this.latency != NO_LATENCY ? this.latency : session.getLatency();
    }


    /**
     * Keeps a chosen latency until the popups close.
     *
     * @param chosen the chosen latency
     */
    void stage(int chosen) {
        this.latency = chosen;
    }

    /**
     * Sends the chosen latency to the live network game once no popup of the menus is open over the game. For another game the choice is discarded
     * without being sent.
     */
    void send() {
        ClientSession session = this.games.findSession();

        if (session == null || this.latency == NO_LATENCY || !this.glueState.getPopupLayersOverGame().isEmpty()) {
            return;
        }

        if (session.isLive() && session.isNetworkGame()) {
            session.requestLatency(this.latency);
        }

        this.latency = NO_LATENCY;
    }
}
