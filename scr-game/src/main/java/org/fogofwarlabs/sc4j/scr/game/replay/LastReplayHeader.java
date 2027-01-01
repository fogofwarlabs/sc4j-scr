package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the replay header fields of a client process that a game start does not write: the engine byte, the frame count and the campaign
 * mission. A running live game shows those of the last replay the process played back or wrote and the frame count of its last ended game,
 * {@code 0} before the first one.
 */
public final class LastReplayHeader {
    private int engine;
    private int frames;
    private int campaignMission;

    /**
     * Creates a {@link LastReplayHeader} instance of a process without a replay or an ended game.
     */
    public LastReplayHeader() {
        this.engine          = 0;
        this.frames          = 0;
        this.campaignMission = 0;
    }

    /**
     * Takes the fields of a replay that was loaded for playback.
     *
     * @param header the header of the replay
     */
    public void recordLoadedReplay(@NotNull ReplayHeader header) {
        this.recordWrittenReplay(header);
        this.recordGameEnd(header.getFrames());
    }

    /**
     * Takes the engine byte and the campaign mission of a live game whose replay was written.
     *
     * @param header the header of the game
     */
    public void recordWrittenReplay(@NotNull ReplayHeader header) {
        this.engine          = header.getEngine();
        this.campaignMission = header.getCampaignMission();
    }

    /**
     * Takes the frame count of a live game that ended.
     *
     * @param frames the frame the game ended at
     */
    public void recordGameEnd(long frames) {
        this.frames = (int) frames;
    }

    /**
     * Writes the fields into the header section of a starting live game.
     *
     * @param section the header section, changed in place
     */
    public void writeTo(byte @NotNull [] section) {
        section[ReplayHeaderBuilder.ENGINE_OFFSET] = (byte) this.engine;

        LittleEndianUtils.writeInt32(section, ReplayHeaderBuilder.FRAMES_OFFSET, this.frames);
        LittleEndianUtils.writeInt16(section, ReplayHeaderBuilder.CAMPAIGN_MISSION_OFFSET, this.campaignMission);
    }
}
