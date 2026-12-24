package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.engine.resource.graphics.BlockStorage;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Checks the format {@link HdImageLoader} uploads a sprite sheet layer in: S3TC blocks as they are or decoded, the other block formats as they
 * are.
 */
final class HdImageLoaderTest {
    private static final int SIZE = 4;

    @Test
    void s3tc_layers_upload_as_blocks_or_decoded_and_other_block_layers_as_they_are() {
        BlockStorage s3tc = createTexture(TexelFormat.BC1);
        BlockStorage bptc = createTexture(TexelFormat.BC7);

        Assertions.assertEquals(TexelFormat.BC1, HdImageLoader.getInternalFormat(s3tc, true));
        Assertions.assertEquals(TexelFormat.RGBA8, HdImageLoader.getInternalFormat(s3tc, false));
        Assertions.assertEquals(TexelFormat.BC7, HdImageLoader.getInternalFormat(bptc, true));
        Assertions.assertEquals(TexelFormat.BC7, HdImageLoader.getInternalFormat(bptc, false));
    }

    private static @NotNull BlockStorage createTexture(@NotNull TexelFormat format) {
        return BlockStorage.of(format, SIZE, SIZE, List.of(ByteContent.copyOf(new byte[Math.toIntExact(format.getDataSize(SIZE, SIZE))])));
    }
}
