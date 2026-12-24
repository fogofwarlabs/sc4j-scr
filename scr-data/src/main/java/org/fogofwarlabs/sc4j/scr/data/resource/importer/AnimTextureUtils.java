package org.fogofwarlabs.sc4j.scr.data.resource.importer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.BlockStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SheetLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Imports a single-entry HD anim ({@code anim/main_NNN.anim}) as an engine {@link SpriteSheet}. The entry's canvas is the frame box with the
 * anchor at its center, each frame keeps its rectangle and atlas position, and its flags are the {@link ScrFrameProperties#FLAGS} values; a
 * rectangle that leaves the atlas is cut at the right and bottom edges of the atlas. Each DDS layer of a known name becomes a
 * {@link BlockStorage} layer of its role ({@code diffuse} {@link LayerRoles#COLOR}, {@code teamcolor} {@link LayerRoles#TEAM_MASK}, the others
 * {@link ScrLayerRoles}) with all its mip levels and its blocks as they are; layers of other names and layers whose aspect ratio differs from
 * the atlas's are left out. The layout is in scale-{@value #UNIT_SCALE} pixels, {@value #UNIT_SCALE} units per pixel; an HD2 anim (scale
 * {@code 2}) holds its textures at half the resolution of the atlas.
 */
public final class AnimTextureUtils {
    /**
     * The pixel scale of the frame geometry of an HD anim.
     */
    public static final int UNIT_SCALE = 4;

    /**
     * The divisor of the canvas size that places the anchor at the canvas center.
     */
    private static final int HALF_DIVISOR = 2;
    /**
     * The role of each known anim layer name.
     */
    private static final @NotNull Map<String, LayerRole> LAYER_ROLES = Map.of("diffuse", LayerRoles.COLOR,
                                                                              "teamcolor", LayerRoles.TEAM_MASK,
                                                                              "bright", ScrLayerRoles.BRIGHT,
                                                                              "emissive", ScrLayerRoles.EMISSIVE,
                                                                              "normal", ScrLayerRoles.NORMAL,
                                                                              "specular", ScrLayerRoles.SPECULAR,
                                                                              "ao_depth", ScrLayerRoles.AO_DEPTH);

    /**
     * Creates the bytes of one level of a layer's DDS texture.
     */
    @FunctionalInterface
    private interface LevelContents {
        /**
         * Creates the bytes of one level.
         *
         * @param texture the DDS texture of the layer
         * @param level   the mip level
         * @return the created bytes
         */
        @NotNull ByteContent create(@NotNull DdsFile texture, int level);
    }

    /**
     * Creates a {@link SpriteSheet} instance of the one entry of an HD anim whose levels are read-only views of the anim's bytes, which the caller
     * does not change afterwards.
     *
     * @param file the HD anim
     * @return the created {@link SpriteSheet} instance
     * @throws IOException if the anim is not a single-entry anim of a scale dividing {@value #UNIT_SCALE}, has no layer of a known name or a layer is not a block-compressed DDS texture
     */
    public static @NotNull SpriteSheet createSheet(@NotNull AnimFile file) throws IOException {
        return createSheet(file, (texture, level) -> ByteContent.wrap(texture.getLevel(level)));
    }

    /**
     * Reads an HD anim file and creates a {@link SpriteSheet} instance of its one entry whose levels are ranges of the file, read from the file at
     * each read. The levels read in the given context share its one read of the file; another context reads the file once more.
     *
     * @param files   the files that hold the anim's file, open while the levels are read
     * @param path    the path of the anim's file
     * @param context the context of the read
     * @return the created {@link SpriteSheet} instance
     * @throws IOException if the file cannot be read, the anim is not a single-entry anim of a scale dividing {@value #UNIT_SCALE}, has no layer of a known name or a layer is not a block-compressed DDS texture
     */
    public static @NotNull SpriteSheet createSheet(@NotNull ResourceFiles files, @NotNull String path, @NotNull ContentReadContext context) throws IOException {
        AnimFile file = AnimFile.parse(context.openShared(files, path).readAllBytes());

        return createSheet(file, (texture, level) -> ByteContent.ofResource(files, path, texture.getLevelOffset(level), texture.getLevelSize(level)));
    }

    /**
     * Returns the engine block compression of a DDS format.
     *
     * @param format the DDS format
     * @return the block-compressed texel format, or {@code null} for an uncompressed format
     */
    public static @Nullable TexelFormat toTexelFormat(DdsFile.@NotNull Format format) {
        return switch (format) {
            case DXT1 -> TexelFormat.BC1;
            case DXT3 -> TexelFormat.BC2;
            case DXT5 -> TexelFormat.BC3;
            case RGB32, RGB24 -> null;
        };
    }

    private static @NotNull SpriteSheet createSheet(@NotNull AnimFile file, @NotNull LevelContents contents) throws IOException {
        if (file.getEntryCount() != 1 || file.getEntry(0).isReference() || file.getScale() < 1 || UNIT_SCALE % file.getScale() != 0) {
            throw Exceptions.newIOException("Not a single-entry HD anim of scale 1, 2 or 4: {0} entries, scale {1}",
                                            file.getEntryCount(), file.getScale());
        }

        AnimFile.Entry entry = file.getEntry(0);
        Map<LayerRole, SheetLayer> layers = new LinkedHashMap<>();

        for (int layer = 0; layer < file.getLayerCount(); layer++) {
            String name = file.getLayerName(layer);
            LayerRole role = LAYER_ROLES.get(name);
            DdsFile texture = role == null || layers.containsKey(role) ? null : entry.getLayerTexture(layer);

            if (texture != null) {
                layers.put(role, SheetLayer.of(role, createStorage(texture, name, contents)));
            }
        }

        if (layers.isEmpty()) {
            throw Exceptions.newIOException("The HD anim has no layer of a known name.");
        }

        // The atlas covers the colour layer, else the first layer.
        LayerStorage atlas = (layers.containsKey(LayerRoles.COLOR) ? layers.get(LayerRoles.COLOR) : layers.values().iterator().next()).getStorage();
        int unitsPerTexel = UNIT_SCALE / file.getScale();
        int atlasWidth = atlas.getWidth() * unitsPerTexel;
        int atlasHeight = atlas.getHeight() * unitsPerTexel;

        layers.values().removeIf(layer -> !hasSameAspectRatio(layer.getStorage(), atlas));

        try {
            SpriteLayout.Builder layout = SpriteLayout.builder(entry.getWidth(), entry.getHeight(), atlasWidth, atlasHeight)
                                                      .setUnitsPerPixel(UNIT_SCALE)
                                                      .setAnchor(entry.getWidth() / HALF_DIVISOR, entry.getHeight() / HALF_DIVISOR);

            for (int frame = 0; frame < entry.getFrameCount(); frame++) {
                int atlasX = Math.min(entry.getFrameX(frame), atlasWidth);
                int atlasY = Math.min(entry.getFrameY(frame), atlasHeight);

                layout.addFrame(new SpriteFrame(entry.getFrameXOffset(frame), entry.getFrameYOffset(frame),
                                                Math.min(entry.getFrameWidth(frame), atlasWidth - atlasX),
                                                Math.min(entry.getFrameHeight(frame), atlasHeight - atlasY),
                                                atlasX, atlasY));
                layout.setValue(ScrFrameProperties.FLAGS, frame, entry.getFrameFlags(frame));
            }

            return new SpriteSheet(layout.build(), new ArrayList<>(layers.values()));
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Invalid HD anim frames or layers: {0}", exception.getMessage());
        }
    }

    private static boolean hasSameAspectRatio(@NotNull LayerStorage first, @NotNull LayerStorage second) {
        return (long) first.getWidth() * second.getHeight() == (long) first.getHeight() * second.getWidth();
    }

    private static @NotNull BlockStorage createStorage(@NotNull DdsFile texture, @NotNull String layerName, @NotNull LevelContents contents) throws IOException {
        TexelFormat format = toTexelFormat(texture.getFormat());

        if (format == null) {
            throw Exceptions.newIOException("The HD anim layer {0} is not block-compressed: {1}", layerName, texture.getFormat());
        }

        List<ByteContent> levels = new ArrayList<>(texture.getMipmapCount());

        for (int level = 0; level < texture.getMipmapCount(); level++) {
            levels.add(contents.create(texture, level));
        }

        try {
            return BlockStorage.of(format, texture.getWidth(), texture.getHeight(), levels);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Invalid HD anim layer {0}: {1}", layerName, exception.getMessage());
        }
    }

    private AnimTextureUtils() {
    }
}
