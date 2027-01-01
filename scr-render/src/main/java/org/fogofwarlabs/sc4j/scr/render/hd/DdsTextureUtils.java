package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureLayout;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

/**
 * Creates textures from level {@code 0} of DDS textures and reads its texels: compressed blocks as they are stored, uncompressed pixels as
 * {@link TexelFormat#RGBA8}. The {@link TextureLayout} of a texture converts the blocks on a device that does not store their format.
 */
final class DdsTextureUtils {
    /**
     * Returns the format of the texels of {@link #readTexels}.
     *
     * @param file the DDS texture
     * @return the format of the compressed blocks, or {@link TexelFormat#RGBA8} for uncompressed pixels
     */
    static @NotNull TexelFormat getTexelFormat(@NotNull DdsFile file) {
        TexelFormat format = file.getFormat().findTexelFormat();

        return format != null ? format : TexelFormat.RGBA8;
    }

    /**
     * Reads the texels of level {@code 0}.
     *
     * @param file the DDS texture
     * @return the texels in the format of {@link #getTexelFormat}; compressed blocks are a read-only view of the file's bytes
     */
    static @NotNull ByteBuffer readTexels(@NotNull DdsFile file) {
        return file.getFormat().findTexelFormat() != null ? file.getLevel(0).asByteBuffer() : ByteBuffer.wrap(file.decodeRgba());
    }

    /**
     * Creates a {@link Texture} instance with level {@code 0} of a DDS texture.
     *
     * @param device   the graphics device
     * @param file     the DDS texture
     * @param sampling the sampling of the texture
     * @return the created {@link Texture} instance
     */
    static @NotNull Texture createTexture(@NotNull GraphicsDevice device, @NotNull DdsFile file, @NotNull TextureSampling sampling) {
        Texture texture = device.createTexture(file.getWidth(), file.getHeight(), getTexelFormat(file), sampling);

        texture.write(0, 0, file.getWidth(), file.getHeight(), readTexels(file));

        return texture;
    }


    private DdsTextureUtils() {
    }
}
