package org.fogofwarlabs.sc4j.scr.data.format.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Represents a save of a live game that its replay holds ({@link ReplayWriter#setSavePoints}, {@link ReplayFile#getSavePoints()}): the frame
 * the save ran in, before the frame's commands from an index on, and the save ID of its Save Game command.
 */
public final class ReplaySavePoint {
    private final int frame;
    private final int commandIndex;
    private final int saveGameId;

    /**
     * Creates a {@link ReplaySavePoint} instance.
     *
     * @param frame        the frame counter of the frame the save ran in
     * @param commandIndex the index, among the replay's commands of the frame, of the first command that ran after the save
     * @param saveGameId   the Save Game command's time DWORD
     * @throws IllegalArgumentException if the frame or the command index is negative
     */
    public ReplaySavePoint(int frame, int commandIndex, int saveGameId) {
        if (frame < 0 || commandIndex < 0) {
            throw Exceptions.newIllegalArgumentException("A save point lies at frame {0} before command {1}; neither may be negative.", frame,
                                                         commandIndex);
        }

        this.frame        = frame;
        this.commandIndex = commandIndex;
        this.saveGameId   = saveGameId;
    }

    /**
     * @return the frame counter of the frame the save ran in
     */
    public int getFrame() {
        return this.frame;
    }

    /**
     * @return the index, among the replay's commands of the frame, of the first command that ran after the save
     */
    public int getCommandIndex() {
        return this.commandIndex;
    }

    /**
     * @return the Save Game command's time DWORD
     */
    public int getSaveGameId() {
        return this.saveGameId;
    }


    /**
     * Checks whether this save point lies before another one: in an earlier frame, or in the same frame before an earlier command.
     *
     * @param other the other save point
     * @return {@code true} if this save point lies before the other one, {@code false} otherwise
     */
    public boolean isBefore(@NotNull ReplaySavePoint other) {
        return this.frame < other.frame || this.frame == other.frame && this.commandIndex < other.commandIndex;
    }
}
