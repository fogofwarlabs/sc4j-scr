package org.fogofwarlabs.sc4j.scr.game.extension.simulation;

/**
 * The game was saved, which changed it: the completed Pylons got new psi field sprites and the sprites new selection images. A live game reports
 * the save of each Save Game command it runs, and the playback of its replay reports the same save at the same place. A copy of the running game,
 * such as a saved game written from a replay played back, is not reported.
 */
public final class GameSavedEvent extends SimulationEvent {
    private final int saveGameId;

    /**
     * Creates a {@link GameSavedEvent} instance.
     *
     * @param saveGameId the save ID of the saved game, the Save Game command's time DWORD
     */
    public GameSavedEvent(int saveGameId) {
        this.saveGameId = saveGameId;
    }

    /**
     * @return the save ID of the saved game, the Save Game command's time DWORD
     */
    public int getSaveGameId() {
        return this.saveGameId;
    }
}
