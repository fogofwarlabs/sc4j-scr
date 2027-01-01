package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.MemoryLayout;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Checks which installed wireframe frame a written copy of a wireframe GRP shows.
 */
final class ClassicWireframeRegionTest {
    private static final int BASE = 0x190913E0;

    private static final int FRAME_COUNT = 4;
    private static final int HEADER_SIZE = 6;
    private static final int FILE_ENTRY_SIZE = 8;
    private static final int COPY_ENTRY_SIZE = 12;

    /**
     * The entry WORD of the width and height, and the entry DWORD of the data offset.
     */
    private static final int ENTRY_SIZE_OFFSET = 2;
    private static final int ENTRY_DATA_OFFSET = 4;
    private static final int ONE_ROW_OF_TWO = 0x0102;

    /**
     * The row offset WORD, a run of two pixels and its colour.
     */
    private static final int FRAME_DATA_SIZE = 4;
    private static final int RUN_OF_TWO = 0x42;

    private static final int FILE_SIZE = HEADER_SIZE + FRAME_COUNT * (FILE_ENTRY_SIZE + FRAME_DATA_SIZE);
    private static final int COPY_SIZE = HEADER_SIZE + FRAME_COUNT * (COPY_ENTRY_SIZE + FRAME_DATA_SIZE);
    private static final int COPY_DATA = HEADER_SIZE + FRAME_COUNT * COPY_ENTRY_SIZE;

    /**
     * Creates a GRP file whose frames hold one row of two pixels in a colour of their own, the last frame in that of frame {@code 2}.
     */
    private static byte @NotNull [] createFile() {
        ByteBuffer file = ByteBuffer.allocate(FILE_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        file.putShort((short) FRAME_COUNT).putShort((short) 2).putShort((short) 1);

        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            file.putShort((short) 0).putShort((short) ONE_ROW_OF_TWO).putInt(HEADER_SIZE + FRAME_COUNT * FILE_ENTRY_SIZE + frame * FRAME_DATA_SIZE);
        }

        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            file.putShort((short) Short.BYTES).put((byte) RUN_OF_TWO).put((byte) Math.min(frame, 2));
        }

        return file.array();
    }

    private ClassicWireframeRegion region;

    @BeforeEach
    void create_region() throws IOException {
        this.region = new ClassicWireframeRegion(BASE, COPY_SIZE, createFile(), MemoryLayout.X64);
    }

    /**
     * Writes the eight-byte frame entry of a frame, whose data are those of another frame in the copy.
     */
    private void writeEntry(int frame, int dataFrame) {
        int entry = HEADER_SIZE + frame * FILE_ENTRY_SIZE;

        this.region.writeByte(entry + ENTRY_SIZE_OFFSET, ONE_ROW_OF_TWO & 0xFF);
        this.region.writeByte(entry + ENTRY_SIZE_OFFSET + 1, ONE_ROW_OF_TWO >>> Byte.SIZE);

        for (int index = 0; index < Integer.BYTES; index++) {
            this.region.writeByte(entry + ENTRY_DATA_OFFSET + index, COPY_DATA + dataFrame * FRAME_DATA_SIZE >>> index * Byte.SIZE & 0xFF);
        }
    }


    @Test
    void every_frame_shows_itself_before_the_first_write() {
        for (int frame = -1; frame <= FRAME_COUNT; frame++) {
            Assertions.assertEquals(frame, this.region.findShownFrame(frame));
        }
    }

    @Test
    void a_written_frame_shows_the_last_installed_frame_with_its_picture() {
        this.writeEntry(1, 0);

        Assertions.assertEquals(0, this.region.findShownFrame(1));

        this.writeEntry(1, 2);

        Assertions.assertEquals(FRAME_COUNT - 1, this.region.findShownFrame(1), "frames 2 and 3 hold the same picture");
        Assertions.assertEquals(FRAME_COUNT, this.region.findShownFrame(FRAME_COUNT), "a frame past the frame count");
    }

    @Test
    void a_picture_without_an_installed_frame_keeps_the_frame() {
        this.writeEntry(1, 0);
        this.region.writeByte(COPY_DATA + Short.BYTES + 1, 0x55);

        Assertions.assertEquals(1, this.region.findShownFrame(1), "a colour no installed frame has");

        this.region.writeByte(HEADER_SIZE + FILE_ENTRY_SIZE + ENTRY_DATA_OFFSET + 2, 0x7F);

        Assertions.assertEquals(1, this.region.findShownFrame(1), "data past the copy");
    }

    @Test
    void the_copy_of_the_32_bit_layout_holds_the_file_and_shows_the_frames_of_its_entries() throws IOException {
        byte[] file = createFile();
        ClassicWireframeRegion copy = new ClassicWireframeRegion(BASE, FILE_SIZE + 1, file, MemoryLayout.X86);

        for (int offset = 0; offset < FILE_SIZE; offset++) {
            Assertions.assertEquals(file[offset] & 0xFF, copy.readByte(offset));
        }

        Assertions.assertEquals(0, copy.readByte(FILE_SIZE), "The copy is padded with zeros.");

        copy.writeByte(HEADER_SIZE + FILE_ENTRY_SIZE + ENTRY_DATA_OFFSET, HEADER_SIZE + FRAME_COUNT * FILE_ENTRY_SIZE);

        Assertions.assertEquals(0, copy.findShownFrame(0), "An unchanged entry keeps its frame.");
        Assertions.assertEquals(0, copy.findShownFrame(1), "The entry of frame 1 has the data of frame 0.");
    }

    @Test
    void a_snapshot_restores_the_shown_frames() throws IOException {
        this.writeEntry(1, 0);

        ClassicWireframeRegion restored = new ClassicWireframeRegion(BASE, COPY_SIZE, createFile(), MemoryLayout.X64);

        Assertions.assertNotEquals(StateHashTestUtils.compute(this.region::contributeStateHash, StateScope.SHARED),
                                   StateHashTestUtils.compute(restored::contributeStateHash, StateScope.SHARED));

        SystemSnapshotScenario.copySnapshot(this.region, restored);

        Assertions.assertEquals(0, restored.findShownFrame(1));
        Assertions.assertEquals(StateHashTestUtils.compute(this.region::contributeStateHash, StateScope.SHARED),
                                StateHashTestUtils.compute(restored::contributeStateHash, StateScope.SHARED));
    }
}
