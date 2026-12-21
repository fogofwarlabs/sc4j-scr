package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.jetbrains.annotations.NotNull;

/**
 * Requests a saved game of a replay played back: the running game is written as the live game's Save Game writes it, into the client's saved
 * game folder, and the native Load Game continues it as a live game played as one of its players. The playback goes on as before the save. The
 * client supplies its requester while it plays a replay back ({@link InterfaceLink#getSaveRequester()}); a live game has none, its players save
 * through the Save Game command. The methods run on the thread that runs and draws the game.
 */
public interface ScrSaveRequester {
    /**
     * Writes the running game as a saved game under a name, to be continued as a player.
     *
     * @param name       the file name of the saved game without extension
     * @param playerSlot the player slot the game loaded from the saved game is played as
     * @return {@code true} if the saved game was written, {@code false} otherwise
     */
    boolean saveGame(@NotNull String name, int playerSlot);
}
