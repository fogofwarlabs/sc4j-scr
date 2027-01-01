package org.fogofwarlabs.sc4j.scr.game.extension;

/**
 * Requests the network actions of the waiting-for-players dialog for the local player of a live network game: leaving the game and dropping
 * the awaited players. The client passes its requester with each press of a control of the dialog
 * ({@link ScrWaitDialogPlugin#onWaitDialogPress}). The methods run on the thread that runs and draws the game.
 */
public interface ScrNetworkRequester {
    /**
     * Leaves the network game as the game menu's Quit Mission does: the local player leaves the network session and the game ends as a
     * defeat, with the score screen. It works at any time, also while the game waits for players.
     */
    void leaveGame();

    /**
     * Presses the waiting dialog's Drop Players button: once the countdown reached zero the overdue players are dropped, or the local player
     * leaves when fewer players respond than stall; before, nothing happens.
     */
    void dropWaitingPlayers();
}
