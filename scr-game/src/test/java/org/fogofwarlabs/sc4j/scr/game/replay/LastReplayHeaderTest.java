package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;

/**
 * Checks the header fields that a client process keeps from its last replay and game.
 */
final class LastReplayHeaderTest {
    private static final int ENDED_FRAME = 1234;
    private static final byte UNTOUCHED = 0x55;

    /**
     * Writes the fields into a header section whose every other byte is {@link #UNTOUCHED}.
     */
    private static byte @NotNull [] write(@NotNull LastReplayHeader last) {
        byte[] section = new byte[ReplayHeaderBuilder.HEADER_SIZE];

        section[ReplayHeaderBuilder.START_COMMAND_OFFSET] = UNTOUCHED;

        last.writeTo(section);

        Assertions.assertEquals(UNTOUCHED, section[ReplayHeaderBuilder.START_COMMAND_OFFSET], "only the kept fields are written");

        return section;
    }

    private static void assertFields(byte @NotNull [] section, int engine, int frames, int campaignMission) {
        Assertions.assertEquals(engine, section[ReplayHeaderBuilder.ENGINE_OFFSET]);
        Assertions.assertEquals(frames, LittleEndianUtils.readInt32(section, ReplayHeaderBuilder.FRAMES_OFFSET));
        Assertions.assertEquals(campaignMission, LittleEndianUtils.readUnsigned16(section, ReplayHeaderBuilder.CAMPAIGN_MISSION_OFFSET));
    }


    @Test
    void write_to_should_take_the_fields_of_the_last_replay_and_the_frames_of_the_last_ended_game() throws IOException {
        ReplayHeader header = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(GameTestResources.REPLAY_TEAM_MELEE))).getHeader();
        LastReplayHeader last = new LastReplayHeader();

        assertFields(write(last), 0, 0, 0);

        last.recordWrittenReplay(header);

        assertFields(write(last), header.getEngine(), 0, header.getCampaignMission());

        last.recordLoadedReplay(header);

        Assertions.assertNotEquals(0, header.getFrames());
        assertFields(write(last), header.getEngine(), (int) header.getFrames(), header.getCampaignMission());

        last.recordGameEnd(ENDED_FRAME);

        assertFields(write(last), header.getEngine(), ENDED_FRAME, header.getCampaignMission());
    }
}
