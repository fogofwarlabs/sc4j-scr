package org.fogofwarlabs.sc4j.scr.data.resource.importer;

import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.FrameValues;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SheetLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelDecoder;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.ImageFileWriterUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tests the sprite sheet of a single-entry HD anim: its frames, flags, layer roles and level bytes, also of the installed anims, and the
 * engine decoder on the blocks of the installed anims.
 */
final class AnimTextureUtilsTest {
    private static final int HD_SCALE = 4;
    private static final int HD2_SCALE = 2;

    private static final int CANVAS_WIDTH = 13;
    private static final int CANVAS_HEIGHT = 10;

    private static final int ATLAS_WIDTH = 16;
    private static final int ATLAS_HEIGHT = 8;

    private static final int CANVAS_PLACED_FLAG = 1;
    private static final int UNLIT_FLAG = 8;

    private static final @NotNull String ANIM_PATH = "anim/main_000.anim";
    private static final @NotNull String ANIM_SUFFIX = ".anim";
    /**
     * Fewer installed anims than this means the storage was not read.
     */
    private static final int MINIMUM_INSTALLED_ANIMS = 900;

    /**
     * The frames: atlas x, atlas y, canvas x, canvas y, width, height, flags.
     */
    private static final @NotNull List<int @NotNull []> FRAMES = List.of(
            new int[]{0, 0, 2, 3, 8, 8, CANVAS_PLACED_FLAG},
            new int[]{8, 4, 1, 0, 8, 4, UNLIT_FLAG | CANVAS_PLACED_FLAG},
            new int[]{12, 0, 5, 6, 0, 0, 0}
    );

    @Test
    void create_sheet_should_copy_every_frame_value_and_flag() throws IOException {
        SpriteSheet sheet = AnimTextureUtils.createSheet(AnimFile.parse(encodeAnim(HD_SCALE, FRAMES, ATLAS_WIDTH, ATLAS_HEIGHT)));
        SpriteLayout layout = sheet.getLayout();
        FrameValues<Integer> flags = layout.getValues(ScrFrameProperties.FLAGS);

        Assertions.assertEquals(CANVAS_WIDTH, layout.getBoxWidth());
        Assertions.assertEquals(CANVAS_HEIGHT, layout.getBoxHeight());
        Assertions.assertEquals(CANVAS_WIDTH / 2, layout.getAnchorX());
        Assertions.assertEquals(CANVAS_HEIGHT / 2, layout.getAnchorY());
        Assertions.assertEquals(AnimTextureUtils.UNIT_SCALE, layout.getUnitsPerPixel());
        Assertions.assertEquals(ATLAS_WIDTH, layout.getAtlasWidth());
        Assertions.assertEquals(ATLAS_HEIGHT, layout.getAtlasHeight());
        Assertions.assertEquals(FRAMES.size(), layout.getFrameCount());

        for (int index = 0; index < FRAMES.size(); index++) {
            int[] values = FRAMES.get(index);
            SpriteFrame frame = layout.getFrame(index);

            Assertions.assertEquals(values[0], frame.getAtlasX());
            Assertions.assertEquals(values[1], frame.getAtlasY());
            Assertions.assertEquals(values[2], frame.getX());
            Assertions.assertEquals(values[3], frame.getY());
            Assertions.assertEquals(values[4], frame.getWidth());
            Assertions.assertEquals(values[5], frame.getHeight());
            Assertions.assertEquals(values[6], flags.get(index));
        }

        Assertions.assertTrue(ScrFrameProperties.isCanvasPlaced(flags.get(0)));
        Assertions.assertFalse(ScrFrameProperties.isUnlit(flags.get(0)));
        Assertions.assertTrue(ScrFrameProperties.isUnlit(flags.get(1)));
        Assertions.assertFalse(ScrFrameProperties.isCanvasPlaced(flags.get(2)));
    }

    @Test
    void create_sheet_should_give_known_layers_their_roles_and_leave_out_the_others() throws IOException {
        SpriteSheet hd = AnimTextureUtils.createSheet(AnimFile.parse(encodeAnim(HD_SCALE, FRAMES, ATLAS_WIDTH, ATLAS_HEIGHT)));
        SpriteSheet half = AnimTextureUtils.createSheet(AnimFile.parse(encodeAnim(HD2_SCALE, FRAMES, ATLAS_WIDTH / 2, ATLAS_HEIGHT / 2)));

        Assertions.assertEquals(List.of(LayerRoles.COLOR, LayerRoles.TEAM_MASK, ScrLayerRoles.NORMAL),
                                hd.getLayers().stream().map(SheetLayer::getRole).toList());
        Assertions.assertEquals(TexelFormat.BC3, hd.getLayer(LayerRoles.COLOR).getStorage().getTexelFormat());
        Assertions.assertEquals(HD_SCALE, hd.getTexelsPerPixel(LayerRoles.COLOR));
        Assertions.assertEquals(ATLAS_WIDTH, half.getLayout().getAtlasWidth());
        Assertions.assertEquals(ATLAS_HEIGHT, half.getLayout().getAtlasHeight());
        Assertions.assertEquals(HD2_SCALE, half.getTexelsPerPixel(LayerRoles.COLOR));
    }

    @Test
    void create_sheet_should_read_the_level_bytes_of_the_anim_from_memory_or_from_the_file() throws IOException {
        byte[] contents = encodeAnim(HD_SCALE, FRAMES, ATLAS_WIDTH, ATLAS_HEIGHT);
        AnimFile file = AnimFile.parse(contents);
        DdsFile diffuse = file.getEntry(0).getLayerTexture(file.findLayer("diffuse"));
        ResourceFiles files = new ResourceFiles() {
            @Override
            public @NotNull String getLocation() {
                return "memory";
            }

            @Override
            public byte @NotNull [] read(@NotNull String path) {
                return contents;
            }
        };

        Assertions.assertNotNull(diffuse);

        byte[] expected = new byte[diffuse.getLevelSize(0)];

        diffuse.copyLevel(0, ByteBuffer.wrap(expected));

        ByteContent resident = AnimTextureUtils.createSheet(file).getLayer(LayerRoles.COLOR).getStorage().getLevel(0);
        LayerStorage ranged;
        byte[] read = new byte[expected.length];

        try (ContentReadContext context = ContentReadContext.open()) {
            ranged = AnimTextureUtils.createSheet(files, ANIM_PATH, context).getLayer(LayerRoles.COLOR).getStorage();

            ranged.getLevel(0).readInto(context, MemorySegment.ofArray(read));
        }

        MemorySegment segment = resident.findSegment();

        Assertions.assertNotNull(segment);
        Assertions.assertArrayEquals(expected, segment.toArray(ValueLayout.JAVA_BYTE));
        Assertions.assertNull(ranged.getLevel(0).findSegment());
        Assertions.assertArrayEquals(expected, read);
        Assertions.assertEquals(diffuse.getMipmapCount(), ranged.getLevelCount());
    }

    @Test
    void create_sheet_should_cut_a_frame_that_leaves_the_atlas() throws IOException {
        List<int[]> frames = List.of(new int[]{ATLAS_WIDTH - 4, 2, 1, 3, 8, 8, 0}, new int[]{ATLAS_WIDTH + 4, 0, 0, 0, 8, 8, 0});
        SpriteLayout layout = AnimTextureUtils.createSheet(AnimFile.parse(encodeAnim(HD_SCALE, frames, ATLAS_WIDTH, ATLAS_HEIGHT))).getLayout();
        SpriteFrame cut = layout.getFrame(0);

        Assertions.assertEquals(ATLAS_WIDTH - 4, cut.getAtlasX());
        Assertions.assertEquals(2, cut.getAtlasY());
        Assertions.assertEquals(1, cut.getX());
        Assertions.assertEquals(3, cut.getY());
        Assertions.assertEquals(4, cut.getWidth());
        Assertions.assertEquals(ATLAS_HEIGHT - 2, cut.getHeight());
        Assertions.assertTrue(layout.getFrame(1).isEmpty());
    }

    @Test
    void create_sheet_should_leave_out_a_layer_of_another_aspect_ratio() throws IOException {
        Map<String, byte[]> layers = new LinkedHashMap<>();

        layers.put("teamcolor", encodeTexture(ATLAS_HEIGHT, ATLAS_HEIGHT, (byte) 0x80));
        layers.put("diffuse", encodeTexture(ATLAS_WIDTH, ATLAS_HEIGHT, (byte) 0x40));
        layers.put("normal", encodeTexture(ATLAS_WIDTH / 2, ATLAS_HEIGHT / 2, (byte) 0x10));

        AnimFile file = AnimFile.parse(ImageFileWriterUtils.encodeAnim(HD_SCALE, CANVAS_WIDTH, CANVAS_HEIGHT, FRAMES, layers));
        SpriteSheet sheet = AnimTextureUtils.createSheet(file);

        Assertions.assertEquals(List.of(LayerRoles.COLOR, ScrLayerRoles.NORMAL), sheet.getLayers().stream().map(SheetLayer::getRole).toList());
        Assertions.assertEquals(ATLAS_WIDTH, sheet.getLayout().getAtlasWidth());
    }

    @Test
    @RequiresInstallation
    void every_installed_single_entry_hd_anim_imports_with_its_frames_and_flags() throws IOException {
        int checked = 0;

        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            for (String path : storage.getFileNames()) {
                if (!path.endsWith(ANIM_SUFFIX) || !storage.isLocallyAvailable(path)) {
                    continue;
                }

                AnimFile file = AnimFile.parse(storage.readFile(path));

                if (file.getEntryCount() != 1 || file.getEntry(0).isReference() || AnimTextureUtils.UNIT_SCALE % file.getScale() != 0) {
                    continue;
                }

                AnimFile.Entry entry = file.getEntry(0);
                SpriteLayout layout = AnimTextureUtils.createSheet(file).getLayout();
                FrameValues<Integer> flags = layout.getValues(ScrFrameProperties.FLAGS);

                Assertions.assertEquals(entry.getFrameCount(), layout.getFrameCount(), path);

                for (int index = 0; index < entry.getFrameCount(); index++) {
                    SpriteFrame frame = layout.getFrame(index);

                    Assertions.assertEquals(entry.getFrameX(index), frame.getAtlasX(), path);
                    Assertions.assertEquals(entry.getFrameY(index), frame.getAtlasY(), path);
                    Assertions.assertEquals(entry.getFrameXOffset(index), frame.getX(), path);
                    Assertions.assertEquals(entry.getFrameYOffset(index), frame.getY(), path);
                    Assertions.assertEquals(entry.getFrameWidth(index), frame.getWidth(), path);
                    Assertions.assertEquals(entry.getFrameHeight(index), frame.getHeight(), path);
                    Assertions.assertEquals(entry.getFrameFlags(index), flags.get(index), path);
                }

                checked++;
            }
        }

        Assertions.assertTrue(checked > MINIMUM_INSTALLED_ANIMS, "anims checked: " + checked);
    }

    @Test
    @RequiresInstallation
    void the_engine_decoder_decodes_every_installed_anim_layer_as_the_dds_decoder_does() throws IOException {
        Set<TexelFormat> formats = EnumSet.noneOf(TexelFormat.class);
        int checked = 0;

        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            for (String path : storage.getFileNames()) {
                if (!path.endsWith(ANIM_SUFFIX) || !storage.isLocallyAvailable(path)) {
                    continue;
                }

                AnimFile file = AnimFile.parse(storage.readFile(path));

                if (file.getEntryCount() != 1 || file.getEntry(0).isReference()) {
                    continue;
                }

                for (int layer = 0; layer < file.getLayerCount(); layer++) {
                    DdsFile texture = file.getEntry(0).getLayerTexture(layer);
                    TexelFormat format = texture == null ? null : AnimTextureUtils.toTexelFormat(texture.getFormat());

                    if (format == null) {
                        continue;
                    }

                    byte[] decoded = new byte[Math.toIntExact(TexelFormat.RGBA8.getDataSize(texture.getWidth(), texture.getHeight()))];

                    TexelDecoder.decode(format, texture.getWidth(), texture.getHeight(), texture.getLevel(0), MemorySegment.ofArray(decoded));

                    Assertions.assertArrayEquals(texture.decodeRgba(), decoded, path + " " + file.getLayerName(layer));

                    formats.add(format);
                    checked++;
                }
            }
        }

        Assertions.assertTrue(checked > MINIMUM_INSTALLED_ANIMS, "layers checked: " + checked + ", formats: " + formats);
    }

    private static byte @NotNull [] encodeAnim(int scale, @NotNull List<int @NotNull []> frames, int textureWidth, int textureHeight) {
        Map<String, byte[]> layers = new LinkedHashMap<>();

        layers.put("diffuse", encodeTexture(textureWidth, textureHeight, (byte) 0x40));
        layers.put("teamcolor", encodeTexture(textureWidth, textureHeight, (byte) 0x80));
        layers.put("extra", encodeTexture(textureWidth, textureHeight, (byte) 0x20));
        layers.put("normal", encodeTexture(textureWidth, textureHeight, (byte) 0x10));

        return ImageFileWriterUtils.encodeAnim(scale, CANVAS_WIDTH, CANVAS_HEIGHT, frames, layers);
    }

    private static byte @NotNull [] encodeTexture(int width, int height, byte value) {
        byte[] rgba = new byte[width * height * ImageFileWriterUtils.RGBA_BYTES];

        for (int index = 0; index < rgba.length; index++) {
            rgba[index] = (byte) (value + index);
        }

        return ImageFileWriterUtils.encodeDxt5(width, height, rgba);
    }
}
