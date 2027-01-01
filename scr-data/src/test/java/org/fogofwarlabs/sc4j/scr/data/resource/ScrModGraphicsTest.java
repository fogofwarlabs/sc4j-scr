package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.ImageFileWriterUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.AnimTextureUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Checks the HD sprite sheet of a mod's anim file: its levels are ranges of the file, read from the mod files once per read context.
 */
final class ScrModGraphicsTest {
    private static final @NotNull String FRAMES_PATH = "frames.grp";
    private static final @NotNull String HD_PATH = "frames-hd.anim";

    private static final int CANVAS_SIZE = 16;
    private static final int ATLAS_SIZE = 8;

    @Test
    void create_animation_sheet_should_read_the_mod_file_once_per_read_context() throws IOException {
        byte[] contents = encodeAnim();
        AtomicInteger reads = new AtomicInteger();
        ScrModFiles files = path -> {
            reads.incrementAndGet();

            return contents;
        };
        ScrModGraphics graphics = new ScrModGraphics.Builder(files, FRAMES_PATH).setHdAnimation(HD_PATH).build();
        AnimFile file = AnimFile.parse(contents);
        DdsFile diffuse = file.getEntry(0).getLayerTexture(file.findLayer("diffuse"));

        Assertions.assertNotNull(diffuse);

        byte[] expected = diffuse.getLevel(0).toArray(ValueLayout.JAVA_BYTE);
        SpriteSheet sheet;

        try (ContentReadContext context = ContentReadContext.open()) {
            sheet = graphics.createAnimationSheet(AssetResolver.AssetSet.HD, context);

            Assertions.assertNotNull(sheet);
            Assertions.assertNull(graphics.createAnimationSheet(AssetResolver.AssetSet.HD2, context));
            Assertions.assertNull(sheet.getLayer(LayerRoles.COLOR).getStorage().getLevel(0).findSegment());
            Assertions.assertArrayEquals(expected, readLevel(sheet, LayerRoles.COLOR, context));

            readLevel(sheet, LayerRoles.TEAM_MASK, context);
        }

        Assertions.assertEquals(1, reads.get(), "the sheet and its levels share one read");

        try (ContentReadContext context = ContentReadContext.open()) {
            Assertions.assertArrayEquals(expected, readLevel(sheet, LayerRoles.COLOR, context));

            readLevel(sheet, LayerRoles.TEAM_MASK, context);
        }

        Assertions.assertEquals(2, reads.get(), "another context reads the file once more");
    }

    private static byte @NotNull [] readLevel(@NotNull SpriteSheet sheet, @NotNull LayerRole role, @NotNull ContentReadContext context) throws IOException {
        ByteContent level = sheet.getLayer(role).getStorage().getLevel(0);
        byte[] bytes = new byte[Math.toIntExact(level.getByteSize())];

        level.readInto(context, MemorySegment.ofArray(bytes));

        return bytes;
    }

    private static byte @NotNull [] encodeAnim() throws IOException {
        Map<String, byte[]> layers = new LinkedHashMap<>();
        byte[] rgba = new byte[ATLAS_SIZE * ATLAS_SIZE * ImageFileWriterUtils.RGBA_BYTES];

        for (int index = 0; index < rgba.length; index++) {
            rgba[index] = (byte) index;
        }

        layers.put("diffuse", ImageFileWriterUtils.encodeDxt5(ATLAS_SIZE, ATLAS_SIZE, rgba));
        layers.put("teamcolor", ImageFileWriterUtils.encodeDxt5(ATLAS_SIZE, ATLAS_SIZE, new byte[rgba.length]));

        return ImageFileWriterUtils.encodeAnim(AnimTextureUtils.UNIT_SCALE, CANVAS_SIZE, CANVAS_SIZE,
                                               List.of(new int[]{0, 0, 0, 0, ATLAS_SIZE, ATLAS_SIZE, 0}), layers);
    }
}
