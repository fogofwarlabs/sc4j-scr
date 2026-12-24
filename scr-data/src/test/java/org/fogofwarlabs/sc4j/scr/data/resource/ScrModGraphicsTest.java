package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.ImageFileWriterUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Checks the HD sprite sheet of a mod's anim file: its levels are ranges of the file, read from the mod files when they are read.
 */
final class ScrModGraphicsTest {
    private static final @NotNull String FRAMES_PATH = "frames.grp";
    private static final @NotNull String HD_PATH = "frames-hd.anim";

    private static final int CANVAS_SIZE = 16;
    private static final int ATLAS_SIZE = 8;

    @Test
    void create_animation_sheet_should_read_the_levels_from_the_mod_file_once_per_read_context() throws IOException {
        byte[] contents = encodeAnim();
        AtomicInteger reads = new AtomicInteger();
        ScrModFiles files = path -> {
            reads.incrementAndGet();

            return contents;
        };
        ScrModGraphics graphics = new ScrModGraphics.Builder(files, FRAMES_PATH).setHdAnimation(HD_PATH).build();
        SpriteSheet sheet = graphics.createAnimationSheet(AssetResolver.AssetSet.HD);
        AnimFile file = AnimFile.parse(contents);
        DdsFile diffuse = file.getEntry(0).getLayerTexture(file.findLayer("diffuse"));

        Assertions.assertNotNull(sheet);
        Assertions.assertNotNull(diffuse);
        Assertions.assertNull(graphics.createAnimationSheet(AssetResolver.AssetSet.HD2));

        LayerStorage color = sheet.getLayer(LayerRoles.COLOR).getStorage();
        LayerStorage mask = sheet.getLayer(LayerRoles.TEAM_MASK).getStorage();
        byte[] expected = new byte[diffuse.getLevelSize(0)];
        byte[] read = new byte[expected.length];
        int parseReads = reads.get();

        diffuse.copyLevel(0, ByteBuffer.wrap(expected));

        try (ContentReadContext context = ContentReadContext.open()) {
            color.getLevel(0).readInto(context, MemorySegment.ofArray(read));
            mask.getLevel(0).readInto(context, MemorySegment.ofArray(new byte[Math.toIntExact(mask.getLevel(0).getByteSize())]));
        }

        Assertions.assertNull(color.getLevel(0).findSegment());
        Assertions.assertArrayEquals(expected, read);
        Assertions.assertEquals(parseReads + 1, reads.get());
    }

    private static byte @NotNull [] encodeAnim() {
        Map<String, byte[]> layers = new LinkedHashMap<>();
        byte[] rgba = new byte[ATLAS_SIZE * ATLAS_SIZE * ImageFileWriterUtils.RGBA_BYTES];

        for (int index = 0; index < rgba.length; index++) {
            rgba[index] = (byte) index;
        }

        layers.put("diffuse", ImageFileWriterUtils.encodeDxt5(ATLAS_SIZE, ATLAS_SIZE, rgba));
        layers.put("teamcolor", ImageFileWriterUtils.encodeDxt5(ATLAS_SIZE, ATLAS_SIZE, new byte[rgba.length]));

        return ImageFileWriterUtils.encodeAnim(ImageFileWriterUtils.ANIM_UNIT_SCALE, CANVAS_SIZE, CANVAS_SIZE,
                                               List.of(new int[]{0, 0, 0, 0, ATLAS_SIZE, ATLAS_SIZE, 0}), layers);
    }
}
