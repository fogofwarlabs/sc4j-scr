package org.fogofwarlabs.sc4j.scr.data.format.image;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelDecoder;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.foreign.MemorySegment;

/**
 * Reads DXT1, DXT3, DXT5 and uncompressed RGB texture levels from the source array without copying it.
 * DX10 extension headers are rejected.
 */
public final class DdsFile {
    private static final int BYTE_MASK = 0xFF;

    private static final int MAGIC = 0x20534444;
    private static final int HEADER_SIZE = 128;
    private static final int DECLARED_HEADER_SIZE = 124;

    private static final int DECLARED_HEADER_SIZE_OFFSET = 4;
    private static final int HEIGHT_OFFSET = 12;
    private static final int WIDTH_OFFSET = 16;
    private static final int MIPMAP_COUNT_OFFSET = 28;
    private static final int PIXEL_FLAGS_OFFSET = 80;
    private static final int FOUR_CHARACTER_CODE_OFFSET = 84;
    private static final int BIT_COUNT_OFFSET = 88;
    private static final int RED_MASK_OFFSET = 92;
    private static final int GREEN_MASK_OFFSET = 96;
    private static final int BLUE_MASK_OFFSET = 100;
    private static final int ALPHA_MASK_OFFSET = 104;

    private static final int MAXIMUM_DIMENSION = 16384;
    private static final int MAXIMUM_MIPMAP_COUNT = 15;

    private static final int PIXEL_FORMAT_FOUR_CHARACTER_CODE = 0x4;
    private static final int PIXEL_FORMAT_RGB = 0x40;
    private static final int PIXEL_FORMAT_ALPHA_PIXELS = 0x1;

    private static final int FOUR_CHARACTER_DXT1 = 0x31545844;
    private static final int FOUR_CHARACTER_DXT3 = 0x33545844;
    private static final int FOUR_CHARACTER_DXT5 = 0x35545844;
    private static final int FOUR_CHARACTER_DX10 = 0x30315844;

    private static final int RGB32_BIT_COUNT = 32;
    private static final int RGB24_BIT_COUNT = 24;
    private static final int RGB32_BYTES_PER_PIXEL = 4;
    private static final int RGB24_BYTES_PER_PIXEL = 3;

    /**
     * The RGBA output: four bytes per pixel in red, green, blue, alpha order.
     */
    private static final int CHANNEL_COUNT = 4;
    private static final int CHANNEL_RED = 0;
    private static final int CHANNEL_GREEN = 1;
    private static final int CHANNEL_BLUE = 2;
    private static final int CHANNEL_ALPHA = 3;
    private static final int MAXIMUM_COMPONENT = 255;

    /**
     * Identifies the stored pixel layout.
     */
    public enum Format {
        /**
         * BC1 blocks of eight bytes with optional one-bit alpha.
         */
        DXT1(TexelFormat.BC1),
        /**
         * BC2 blocks of sixteen bytes with explicit four-bit alpha.
         */
        DXT3(TexelFormat.BC2),
        /**
         * BC3 blocks of sixteen bytes with interpolated alpha.
         */
        DXT5(TexelFormat.BC3),
        /**
         * Uncompressed 32-bit pixels described by the header masks.
         */
        RGB32(null),
        /**
         * Uncompressed 24-bit pixels described by the header masks.
         */
        RGB24(null);

        private final @Nullable TexelFormat texelFormat;

        Format(@Nullable TexelFormat texelFormat) {
            this.texelFormat = texelFormat;
        }

        /**
         * @return the engine format of the compressed blocks, or {@code null} for uncompressed formats
         */
        public @Nullable TexelFormat findTexelFormat() {
            return this.texelFormat;
        }
    }

    /**
     * Creates a {@link DdsFile} instance from a whole DDS file array.
     *
     * @param data the DDS file content
     * @return the created {@link DdsFile} instance
     * @throws IOException if the header or data size is invalid
     */
    public static @NotNull DdsFile parse(byte @NotNull [] data) throws IOException {
        return parse(data, 0, data.length);
    }

    /**
     * Creates a {@link DdsFile} instance from a DDS file embedded in a larger container.
     *
     * @param data   the container content
     * @param offset the first byte of the DDS magic
     * @param length the DDS file length in bytes
     * @return the created {@link DdsFile} instance
     * @throws IOException if the range, header or data size is invalid
     */
    public static @NotNull DdsFile parse(byte @NotNull [] data, int offset, int length) throws IOException {
        if (offset < 0 || length < HEADER_SIZE || (long) offset + length > data.length) {
            throw Exceptions.newIOException("DDS range is outside the container: {0}+{1}", offset, length);
        }

        if (LittleEndianUtils.readInt32(data, offset) != MAGIC ||
            LittleEndianUtils.readInt32(data, offset + DECLARED_HEADER_SIZE_OFFSET) != DECLARED_HEADER_SIZE) {
            throw Exceptions.newIOException("Missing DDS magic or header size at offset {0}", offset);
        }

        int height = LittleEndianUtils.readInt32(data, offset + HEIGHT_OFFSET);
        int width = LittleEndianUtils.readInt32(data, offset + WIDTH_OFFSET);
        int mipmapCount = Math.max(1, LittleEndianUtils.readInt32(data, offset + MIPMAP_COUNT_OFFSET));
        int pixelFlags = LittleEndianUtils.readInt32(data, offset + PIXEL_FLAGS_OFFSET);
        int fourCharacterCode = LittleEndianUtils.readInt32(data, offset + FOUR_CHARACTER_CODE_OFFSET);
        int bitCount = LittleEndianUtils.readInt32(data, offset + BIT_COUNT_OFFSET);

        if (width <= 0 || height <= 0 || width > MAXIMUM_DIMENSION || height > MAXIMUM_DIMENSION || mipmapCount > MAXIMUM_MIPMAP_COUNT) {
            throw Exceptions.newIOException("Invalid DDS dimensions: {0} by {1}, mipmaps {2}", width, height, mipmapCount);
        }

        Format format;
        int[] masks = new int[CHANNEL_COUNT];

        if ((pixelFlags & PIXEL_FORMAT_FOUR_CHARACTER_CODE) != 0) {
            format = switch (fourCharacterCode) {
                case FOUR_CHARACTER_DXT1 -> Format.DXT1;
                case FOUR_CHARACTER_DXT3 -> Format.DXT3;
                case FOUR_CHARACTER_DXT5 -> Format.DXT5;
                case FOUR_CHARACTER_DX10 -> throw Exceptions.newIOException("DDS DX10 extension headers are not supported.");
                default -> throw Exceptions.newIOException("Unsupported DDS four-character code 0x{0}", Integer.toHexString(fourCharacterCode));
            };
        } else if ((pixelFlags & PIXEL_FORMAT_RGB) != 0 && (bitCount == RGB32_BIT_COUNT || bitCount == RGB24_BIT_COUNT)) {
            format               = bitCount == RGB32_BIT_COUNT ? Format.RGB32 : Format.RGB24;
            masks[CHANNEL_RED]   = LittleEndianUtils.readInt32(data, offset + RED_MASK_OFFSET);
            masks[CHANNEL_GREEN] = LittleEndianUtils.readInt32(data, offset + GREEN_MASK_OFFSET);
            masks[CHANNEL_BLUE]  = LittleEndianUtils.readInt32(data, offset + BLUE_MASK_OFFSET);
            masks[CHANNEL_ALPHA] = (pixelFlags & PIXEL_FORMAT_ALPHA_PIXELS) != 0 ? LittleEndianUtils.readInt32(data, offset + ALPHA_MASK_OFFSET) : 0;
        } else {
            throw Exceptions.newIOException("Unsupported DDS pixel format flags 0x{0}, bits {1}", Integer.toHexString(pixelFlags), bitCount);
        }

        TexelFormat texelFormat = format.findTexelFormat();
        int[] levelOffsets = new int[mipmapCount];
        int[] levelSizes = new int[mipmapCount];
        long position = offset + HEADER_SIZE;

        for (int level = 0; level < mipmapCount; level++) {
            long size = texelFormat != null
                        ? texelFormat.getLevelSize(width, height, level)
                        : (long) TexelFormat.getLevelExtent(width, level) * TexelFormat.getLevelExtent(height, level) * (bitCount / Byte.SIZE);

            if (position + size > (long) offset + length) {
                throw Exceptions.newIOException("DDS level {0} exceeds the file length.", level);
            }

            levelOffsets[level] = (int) position;
            levelSizes[level]   = (int) size;

            position += size;
        }

        return new DdsFile(data, width, height, format, masks, levelOffsets, levelSizes);
    }

    private static int normalizeMaskedComponent(int value, int mask) {
        int shift = Integer.numberOfTrailingZeros(mask);
        int bits = Integer.bitCount(mask);
        int component = (value & mask) >>> shift;

        return bits >= Byte.SIZE ? component >>> (bits - Byte.SIZE) : component * MAXIMUM_COMPONENT / ((1 << bits) - 1);
    }


    private final byte @NotNull [] data;

    private final int width;
    private final int height;

    private final @NotNull Format format;
    private final int @NotNull [] masks;

    private final int @NotNull [] levelOffsets;
    private final int @NotNull [] levelSizes;

    private DdsFile(byte @NotNull [] data,
                    int width, int height,
                    @NotNull Format format, int @NotNull [] masks,
                    int @NotNull [] levelOffsets, int @NotNull [] levelSizes) {
        this.data = data;

        this.width  = width;
        this.height = height;

        this.format = format;
        this.masks  = masks;

        this.levelOffsets = levelOffsets;
        this.levelSizes   = levelSizes;
    }

    /**
     * @return the level-0 width in pixels
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the level-0 height in pixels
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the stored pixel format
     */
    public @NotNull Format getFormat() {
        return this.format;
    }

    /**
     * @return the number of stored mipmap levels, at least {@code 1}
     */
    public int getMipmapCount() {
        return this.levelOffsets.length;
    }

    /**
     * @param level the mipmap level
     * @return the stored byte size of the level
     */
    public int getLevelSize(int level) {
        return this.levelSizes[level];
    }

    /**
     * @param level the mipmap level
     * @return the offset of the level's first byte in the source array
     */
    public int getLevelOffset(int level) {
        return this.levelOffsets[level];
    }


    /**
     * Returns a stored level's raw bytes as a read-only view of the source array, without a copy.
     *
     * @param level the mipmap level
     * @return the read-only segment of {@link #getLevelSize(int)} bytes
     */
    public @NotNull MemorySegment getLevel(int level) {
        return MemorySegment.ofArray(this.data).asSlice(this.levelOffsets[level], this.levelSizes[level]).asReadOnly();
    }

    /**
     * Decodes level {@code 0} to row-major RGBA bytes.
     *
     * @return {@code width * height * 4} bytes in red, green, blue, alpha order
     */
    public byte @NotNull [] decodeRgba() {
        byte[] result = new byte[this.width * this.height * CHANNEL_COUNT];
        TexelFormat texelFormat = this.format.findTexelFormat();

        if (texelFormat != null) {
            TexelDecoder.decode(texelFormat, this.width, this.height, this.getLevel(0), MemorySegment.ofArray(result));

            return result;
        }

        int source = this.levelOffsets[0];
        int bytesPerPixel = this.format == Format.RGB32 ? RGB32_BYTES_PER_PIXEL : RGB24_BYTES_PER_PIXEL;

        for (int pixel = 0; pixel < this.width * this.height; pixel++) {
            int value = 0;

            for (int byteIndex = 0; byteIndex < bytesPerPixel; byteIndex++) {
                value |= (this.data[source + pixel * bytesPerPixel + byteIndex] & BYTE_MASK) << (byteIndex * Byte.SIZE);
            }

            for (int channel = 0; channel < CHANNEL_COUNT; channel++) {
                result[pixel * CHANNEL_COUNT + channel] = (byte) (this.masks[channel] == 0
                                                                  ? MAXIMUM_COMPONENT
                                                                  : normalizeMaskedComponent(value, this.masks[channel]));
            }
        }

        return result;
    }
}
