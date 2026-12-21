package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplaySavePoint;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Saves the game of replay playback at a save point of its replay ({@link ReplaySavePoint}), between the commands of the save point's frame.
 */
@FunctionalInterface
public interface ReplaySaveHandler {
    /**
     * Saves the game as the live game's save did, which changes the game the same way.
     *
     * @param game  the simulation state
     * @param point the save point
     */
    void save(@NotNull Game game, @NotNull ReplaySavePoint point);
}
