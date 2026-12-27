package org.fogofwarlabs.sc4j.scr.render;

import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.scr.data.format.image.GrpFile;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.GrpSheetUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Checks that {@link ClassicFrame} gives the pixels and the coverage the GRP decoder gives for every frame of a sheet imported by
 * {@link GrpSheetUtils}, frames that share their line data included.
 */
final class ClassicFrameTest {
    @Test
    void of_should_match_the_grp_decoder_for_every_frame() throws IOException {
        ByteBuffer contents = ByteBuffer.allocate(6 + 3 * 8 + 6 + 6).order(ByteOrder.LITTLE_ENDIAN);

        // Header: three frames on a 5 by 3 canvas.
        contents.putShort((short) 3).putShort((short) 5).putShort((short) 3);
        // Frames 0 and 1 share the line data at 30 at different places; frame 2 has its own at 36.
        contents.put((byte) 1).put((byte) 1).put((byte) 3).put((byte) 1).putInt(30);
        contents.put((byte) 2).put((byte) 0).put((byte) 3).put((byte) 1).putInt(30);
        contents.put((byte) 0).put((byte) 2).put((byte) 2).put((byte) 1).putInt(36);
        // Line data: a literal of three pixels, then a repeat of two pixels.
        contents.putShort((short) 2).put((byte) 0x03).put((byte) 4).put((byte) 5).put((byte) 6);
        contents.putShort((short) 2).put((byte) 0x42).put((byte) 7).put((byte) 0).put((byte) 0);

        GrpFile file = GrpFile.parse(contents.array());
        SpriteSheet sheet = GrpSheetUtils.createSheet(file);

        for (int frameIndex = 0; frameIndex < file.getFrameCount(); frameIndex++) {
            GrpFile.Frame expected = file.decodeFrame(frameIndex);
            ClassicFrame frame = ClassicFrame.of(sheet, frameIndex);

            Assertions.assertEquals(expected.getXOffset(), frame.getXOffset());
            Assertions.assertEquals(expected.getYOffset(), frame.getYOffset());
            Assertions.assertArrayEquals(expected.getPixels(), frame.getPixels());
            Assertions.assertArrayEquals(expected.getCoverage(), frame.getCoverage());
        }
    }
}
