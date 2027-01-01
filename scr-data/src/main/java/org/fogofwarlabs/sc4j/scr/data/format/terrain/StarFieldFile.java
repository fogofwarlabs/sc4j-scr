package org.fogofwarlabs.sc4j.scr.data.format.terrain;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents the star background of the space platform maps ({@code parallax/star.spk}): the layers of stars, the nearest first, each star with its
 * place in the layer and its picture in the layer's frame of {@code parallax/star.dds.grp}.
 */
public final class StarFieldFile {
    /**
     * The number of layers of a star background.
     */
    public static final int LAYER_COUNT = 5;

    private static final int STARS_OFFSET = 4;
    private static final int LAYERS_OFFSET = 8;

    private static final int LAYER_RECORD_SIZE = 8;
    private static final int LAYER_WIDTH_OFFSET = 4;
    private static final int LAYER_HEIGHT_OFFSET = 6;

    private static final int HEADER_SIZE = LAYERS_OFFSET + LAYER_COUNT * LAYER_RECORD_SIZE;

    private static final int STAR_RECORD_SIZE = 12;
    private static final int STAR_Y_OFFSET = 2;
    private static final int STAR_LEFT_OFFSET = 4;
    private static final int STAR_TOP_OFFSET = 6;
    private static final int STAR_WIDTH_OFFSET = 8;
    private static final int STAR_HEIGHT_OFFSET = 10;

    /**
     * Represents a layer of stars.
     */
    public static final class Layer {
        private final int width;
        private final int height;
        private final @NotNull List<@NotNull Star> stars;

        private Layer(int width, int height, @NotNull List<@NotNull Star> stars) {
            this.width  = width;
            this.height = height;
            this.stars  = List.copyOf(stars);
        }

        /**
         * @return the width of the area the star places lie in
         */
        public int getWidth() {
            return this.width;
        }

        /**
         * @return the height of the area the star places lie in
         */
        public int getHeight() {
            return this.height;
        }

        /**
         * @return the stars in file order
         */
        public @NotNull List<@NotNull Star> getStars() {
            return this.stars;
        }
    }

    /**
     * Represents a star of a layer.
     */
    public static final class Star {
        private final int x;
        private final int y;

        private final int left;
        private final int top;
        private final int width;
        private final int height;

        private Star(int x, int y, int left, int top, int width, int height) {
            this.x = x;
            this.y = y;

            this.left   = left;
            this.top    = top;
            this.width  = width;
            this.height = height;
        }

        /**
         * @return the x of the star in the layer's area
         */
        public int getX() {
            return this.x;
        }

        /**
         * @return the y of the star in the layer's area
         */
        public int getY() {
            return this.y;
        }

        /**
         * @return the left texel of the star's picture
         */
        public int getLeft() {
            return this.left;
        }

        /**
         * @return the top texel of the star's picture
         */
        public int getTop() {
            return this.top;
        }

        /**
         * @return the picture's width in texels
         */
        public int getWidth() {
            return this.width;
        }

        /**
         * @return the picture's height in texels
         */
        public int getHeight() {
            return this.height;
        }
    }

    /**
     * Creates a {@link StarFieldFile} instance from {@code .spk} content.
     *
     * @param data the file content
     * @return the created {@link StarFieldFile} instance
     * @throws IOException if the content is shorter than its header, has fewer than {@value #LAYER_COUNT} layers or a star record exceeds the content
     */
    public static @NotNull StarFieldFile parse(byte @NotNull [] data) throws IOException {
        if (data.length < HEADER_SIZE) {
            throw Exceptions.newIOException("The star background is shorter than its header.");
        }

        int layerCount = LittleEndianUtils.readInt32(data, 0);

        if (layerCount < LAYER_COUNT) {
            throw Exceptions.newIOException("The star background has {0} layers.", layerCount);
        }

        List<Layer> layers = new ArrayList<>(LAYER_COUNT);
        long position = Integer.toUnsignedLong(LittleEndianUtils.readInt32(data, STARS_OFFSET));

        for (int layer = 0; layer < LAYER_COUNT; layer++) {
            int record = LAYERS_OFFSET + layer * LAYER_RECORD_SIZE;
            long starCount = Integer.toUnsignedLong(LittleEndianUtils.readInt32(data, record));

            if (position + starCount * STAR_RECORD_SIZE > data.length) {
                throw Exceptions.newIOException("The stars of layer {0} exceed the content.", layer);
            }

            List<Star> stars = new ArrayList<>((int) starCount);

            for (int star = 0; star < starCount; star++) {
                stars.add(readStar(data, (int) position + star * STAR_RECORD_SIZE));
            }

            layers.add(new Layer(LittleEndianUtils.readUnsigned16(data, record + LAYER_WIDTH_OFFSET),
                                 LittleEndianUtils.readUnsigned16(data, record + LAYER_HEIGHT_OFFSET),
                                 stars));

            position += starCount * STAR_RECORD_SIZE;
        }

        return new StarFieldFile(layers);
    }

    private static @NotNull Star readStar(byte @NotNull [] data, int offset) {
        return new Star(LittleEndianUtils.readUnsigned16(data, offset),
                        LittleEndianUtils.readUnsigned16(data, offset + STAR_Y_OFFSET),
                        LittleEndianUtils.readUnsigned16(data, offset + STAR_LEFT_OFFSET),
                        LittleEndianUtils.readUnsigned16(data, offset + STAR_TOP_OFFSET),
                        LittleEndianUtils.readUnsigned16(data, offset + STAR_WIDTH_OFFSET),
                        LittleEndianUtils.readUnsigned16(data, offset + STAR_HEIGHT_OFFSET));
    }


    private final @NotNull List<@NotNull Layer> layers;

    private StarFieldFile(@NotNull List<@NotNull Layer> layers) {
        this.layers = List.copyOf(layers);
    }

    /**
     * @return the {@value #LAYER_COUNT} layers, the nearest first
     */
    public @NotNull List<@NotNull Layer> getLayers() {
        return this.layers;
    }
}
