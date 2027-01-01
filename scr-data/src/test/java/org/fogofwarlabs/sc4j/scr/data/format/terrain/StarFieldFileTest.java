package org.fogofwarlabs.sc4j.scr.data.format.terrain;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Verifies that star backgrounds read the stars of each layer in file order and reject content that ends early.
 */
final class StarFieldFileTest {
    private static final int HEADER_SIZE = 8 + StarFieldFile.LAYER_COUNT * 8;
    private static final int STAR_SIZE = 12;

    /**
     * Creates a star background whose layers {@code 0} and {@code 2} hold one star each.
     */
    private static byte @NotNull [] createTwoStars() {
        ByteBuffer contents = ByteBuffer.allocate(HEADER_SIZE + 2 * STAR_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        contents.putInt(StarFieldFile.LAYER_COUNT).putInt(HEADER_SIZE);

        for (int layer = 0; layer < StarFieldFile.LAYER_COUNT; layer++) {
            contents.putInt(layer == 0 || layer == 2 ? 1 : 0).putShort((short) (640 + layer)).putShort((short) (480 + layer));
        }

        contents.putShort((short) 1).putShort((short) 2).putShort((short) 3).putShort((short) 4).putShort((short) 5).putShort((short) 6);
        contents.putShort((short) 0xFFFF).putShort((short) 0).putShort((short) 0).putShort((short) 0).putShort((short) 1).putShort((short) 1);

        return contents.array();
    }

    @Test
    void parse_reads_the_stars_of_each_layer() throws IOException {
        StarFieldFile stars = StarFieldFile.parse(createTwoStars());

        Assertions.assertEquals(StarFieldFile.LAYER_COUNT, stars.getLayers().size());
        Assertions.assertEquals(642, stars.getLayers().get(2).getWidth());
        Assertions.assertEquals(482, stars.getLayers().get(2).getHeight());
        Assertions.assertTrue(stars.getLayers().get(1).getStars().isEmpty());

        StarFieldFile.Star star = stars.getLayers().getFirst().getStars().getFirst();

        Assertions.assertEquals(1, star.getX());
        Assertions.assertEquals(2, star.getY());
        Assertions.assertEquals(3, star.getLeft());
        Assertions.assertEquals(4, star.getTop());
        Assertions.assertEquals(5, star.getWidth());
        Assertions.assertEquals(6, star.getHeight());
        Assertions.assertEquals(0xFFFF, stars.getLayers().get(2).getStars().getFirst().getX());
    }

    @Test
    void parse_rejects_content_that_ends_early() {
        byte[] contents = createTwoStars();

        Assertions.assertThrows(IOException.class, () -> StarFieldFile.parse(new byte[0]));
        Assertions.assertThrows(IOException.class, () -> StarFieldFile.parse(Arrays.copyOf(contents, contents.length - 1)));

        ByteBuffer.wrap(contents).order(ByteOrder.LITTLE_ENDIAN).putInt(0, 0);

        Assertions.assertThrows(IOException.class, () -> StarFieldFile.parse(contents));
    }
}
