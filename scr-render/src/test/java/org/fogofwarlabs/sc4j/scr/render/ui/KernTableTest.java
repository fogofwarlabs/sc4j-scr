package org.fogofwarlabs.sc4j.scr.render.ui;

import org.fogofwarlabs.sc4j.base.system.PlatformFonts;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTTKerningentry;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks that {@link KernTable} maps every character to the glyph {@code stb_truetype} maps it to, and that its kerning of the printable ASCII
 * pairs is the {@code kern} table's, in the system fonts Arial (a format {@code 12} character map) and Malgun Gothic (format {@code 4}). A
 * system without the font skips its case.
 */
final class KernTableTest {
    private static final int FIRST_PRINTABLE = 0x20;
    private static final int LAST_PRINTABLE = 0x7E;

    private static final int GLYPH_INDEX_SHIFT = 16;

    private static byte @NotNull [] readSystemFont(@NotNull String fileName) throws IOException {
        Path file = PlatformFonts.ofSystem().findFont(List.of(fileName));

        Assumptions.assumeTrue(file != null, "The system has no " + fileName);

        return Files.readAllBytes(file);
    }

    @ParameterizedTest
    @ValueSource(strings = {"arial.ttf", "malgun.ttf"})
    void glyph_indices_match_stb_truetype_for_every_code_point(@NotNull String fileName) throws IOException {
        byte[] font = readSystemFont(fileName);
        KernTable table = KernTable.read(font);
        ByteBuffer data = MemoryUtil.memAlloc(font.length);

        try (STBTTFontinfo information = STBTTFontinfo.malloc()) {
            data.put(font).flip();

            Assertions.assertTrue(STBTruetype.stbtt_InitFont(information, data));

            for (int codePoint = 0; codePoint <= Character.MAX_CODE_POINT; codePoint++) {
                int expected = STBTruetype.stbtt_FindGlyphIndex(information, codePoint);

                if (table.findGlyphIndex(codePoint) != expected) {
                    Assertions.assertEquals(expected, table.findGlyphIndex(codePoint), "U+" + Integer.toHexString(codePoint));
                }
            }
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"arial.ttf", "malgun.ttf"})
    void kerning_of_printable_pairs_is_the_kern_table_value(@NotNull String fileName) throws IOException {
        byte[] font = readSystemFont(fileName);
        KernTable table = KernTable.read(font);
        ByteBuffer data = MemoryUtil.memAlloc(font.length);
        int kernedPairs = 0;

        try (STBTTFontinfo information = STBTTFontinfo.malloc()) {
            data.put(font).flip();

            Assertions.assertTrue(STBTruetype.stbtt_InitFont(information, data));

            Map<Long, Integer> pairs = new HashMap<>();

            try (STBTTKerningentry.Buffer entries = STBTTKerningentry.malloc(STBTruetype.stbtt_GetKerningTableLength(information))) {
                STBTruetype.stbtt_GetKerningTable(information, entries);

                for (STBTTKerningentry entry : entries) {
                    pairs.put((long) entry.glyph1() << GLYPH_INDEX_SHIFT | entry.glyph2(), entry.advance());
                }
            }

            for (int left = FIRST_PRINTABLE; left <= LAST_PRINTABLE; left++) {
                for (int right = FIRST_PRINTABLE; right <= LAST_PRINTABLE; right++) {
                    long glyphs = (long) STBTruetype.stbtt_FindGlyphIndex(information, left) << GLYPH_INDEX_SHIFT |
                                  STBTruetype.stbtt_FindGlyphIndex(information, right);
                    int expected = pairs.getOrDefault(glyphs, 0);

                    Assertions.assertEquals(expected, table.getKerning(left, right), (char) left + "" + (char) right);

                    if (expected != 0) {
                        kernedPairs++;
                    }
                }
            }
        } finally {
            MemoryUtil.memFree(data);
        }

        Assertions.assertTrue(kernedPairs > 0);
    }
}
