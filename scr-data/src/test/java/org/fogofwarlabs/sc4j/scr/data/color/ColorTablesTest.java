package org.fogofwarlabs.sc4j.scr.data.color;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the reads, the writes and the change counts of the colour tables.
 */
final class ColorTablesTest {
    private static final int ENTRY = 5;
    private static final int COLOR = 0x00332211;
    private static final int PACKED_COLOR = 0x112233FF;
    private static final int HIGH_BYTE_COLOR = 0x7F332211;
    private static final int LIMITED_RED = 0xFF0000FF;
    private static final float RED_ABOVE_ONE = 3;
    private static final int TEXT_ROW_SIZE = 8;
    /**
     * The bytes of a shared colour, four floats.
     */
    private static final int SHARED_COLOR_SIZE = 16;

    /**
     * A colour code whose text row is not the row of its number, and its row.
     */
    private static final int MOVED_CODE = 0x1F;
    private static final int MOVED_CODE_ROW = 23;
    /**
     * A colour code without a row of its own.
     */
    private static final int ROWLESS_CODE = 9;

    /**
     * A tileset with colour cycles, and an entry of one of them.
     */
    private static final int JUNGLE_TILESET = 4;
    private static final int CYCLING_ENTRY = 2;

    @Test
    void every_color_is_read_through_the_palette() {
        ColorTables colors = new ColorTables();

        colors.setPaletteDword(ENTRY, HIGH_BYTE_COLOR);
        colors.writeByte(ColorTable.TEXT, MOVED_CODE_ROW * TEXT_ROW_SIZE + 1, ENTRY);
        colors.writeByte(ColorTable.NEAREST, NearestColor.CYAN.ordinal(), ENTRY);
        colors.writeByte(ColorTable.WIREFRAME, ColorTable.WIREFRAME.getSize() - 1, ENTRY);

        Assertions.assertEquals(HIGH_BYTE_COLOR, colors.getPaletteDword(ENTRY));
        Assertions.assertEquals(PACKED_COLOR, colors.getPaletteColor(ENTRY));
        Assertions.assertEquals(PACKED_COLOR, colors.getTextColor(MOVED_CODE));
        Assertions.assertEquals(colors.getTextColor(0), colors.getTextColor(ROWLESS_CODE));
        Assertions.assertEquals(PACKED_COLOR, colors.getNearestColor(NearestColor.CYAN));
        Assertions.assertEquals(PACKED_COLOR, colors.getWireframeColor(ColorTable.WIREFRAME.getSize() - 1));
    }

    @Test
    void only_a_write_that_changes_a_value_counts() {
        ColorTables colors = new ColorTables();
        long tables = colors.getTableChangeCount();

        colors.setPaletteDword(ENTRY, COLOR);
        colors.setPaletteDword(ENTRY, COLOR);
        colors.writeByte(ColorTable.PALETTE, ENTRY * Integer.BYTES + 2, COLOR >>> 2 * Byte.SIZE);
        colors.writeByte(ColorTable.CIRCLES, 0, ENTRY);
        colors.writeDword(ColorTable.CIRCLES, 0, ENTRY);

        Assertions.assertEquals(1, colors.getPaletteChangeCount());
        Assertions.assertEquals(0, colors.getShownPaletteChangeCount());
        Assertions.assertEquals(tables + 1, colors.getTableChangeCount());
    }

    @Test
    void a_written_palette_entry_is_shown_from_the_next_copy_on() {
        ColorTables colors = new ColorTables();
        int[] shown = new int[ColorTables.PALETTE_ENTRIES];

        colors.writeDword(ColorTable.PALETTE, ENTRY * Integer.BYTES, COLOR);

        Assertions.assertEquals(PACKED_COLOR, colors.getPaletteColor(ENTRY));
        Assertions.assertEquals(0, colors.getShownPaletteDword(ENTRY));

        colors.showPalette();
        colors.copyShownPalette(shown);

        Assertions.assertEquals(COLOR, colors.getShownPaletteDword(ENTRY));
        Assertions.assertEquals(COLOR, shown[ENTRY]);
        Assertions.assertEquals(1, colors.getShownPaletteChangeCount());
        Assertions.assertEquals(1, colors.getFixedShownPaletteChangeCount());
    }

    @Test
    void a_change_of_a_shown_entry_leaves_the_palette() {
        ColorTables colors = new ColorTables();

        colors.setShownPaletteDword(ENTRY, COLOR);

        Assertions.assertEquals(COLOR, colors.getShownPaletteDword(ENTRY));
        Assertions.assertEquals(0, colors.getPaletteDword(ENTRY));
        Assertions.assertEquals(0, colors.getPaletteChangeCount());

        colors.showPalette();

        Assertions.assertEquals(0, colors.getShownPaletteDword(ENTRY));
    }

    @RequiresInstallation
    @Test
    void load_should_reset_every_table_and_the_shown_palette() throws IOException {
        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage);
            ColorTables expected = new ColorTables();
            ColorTables colors = new ColorTables();

            expected.load(resources, JUNGLE_TILESET);
            colors.load(resources, JUNGLE_TILESET);

            for (ColorTable table : ColorTable.values()) {
                for (int offset = 0; offset < table.getSize(); offset += Integer.BYTES) {
                    colors.writeDword(table, offset, COLOR);
                }
            }

            colors.showPalette();

            long fixedChanges = colors.getFixedShownPaletteChangeCount();

            colors.setShownPaletteDword(CYCLING_ENTRY, 0);

            Assertions.assertEquals(fixedChanges, colors.getFixedShownPaletteChangeCount(), "a cycling entry is not counted as fixed");

            colors.load(resources, JUNGLE_TILESET);

            for (int index = 0; index < ColorTables.PALETTE_ENTRIES; index++) {
                Assertions.assertEquals(expected.getPaletteDword(index), colors.getPaletteDword(index), "entry " + index);
                Assertions.assertEquals(expected.getPaletteDword(index), colors.getShownPaletteDword(index), "shown entry " + index);
                Assertions.assertEquals(expected.getCirclePaletteIndex(index), colors.getCirclePaletteIndex(index), "circle group " + index);
                Assertions.assertEquals(expected.getWireframeColor(index), colors.getWireframeColor(index), "wireframe entry " + index);
                Assertions.assertEquals(expected.getWireframeEntry(index), colors.getWireframeEntry(index), "tint index " + index);
            }

            for (NearestColor color : NearestColor.values()) {
                Assertions.assertEquals(expected.getNearestColor(color), colors.getNearestColor(color), color.toString());
            }

            for (SharedColor color : SharedColor.values()) {
                Assertions.assertEquals(expected.getSharedColor(color), colors.getSharedColor(color), color.toString());
            }

            Assertions.assertArrayEquals(expected.copyTextColors(), colors.copyTextColors());
        }
    }

    @Test
    void a_shared_color_is_limited_to_a_displayable_color() {
        ColorTables colors = new ColorTables();
        int offset = SharedColor.BLACK.ordinal() * SHARED_COLOR_SIZE;

        colors.writeDword(ColorTable.SHARED, offset + ColorTables.RED * Float.BYTES, Float.floatToRawIntBits(RED_ABOVE_ONE));
        colors.writeDword(ColorTable.SHARED, offset + ColorTables.GREEN * Float.BYTES, Float.floatToRawIntBits(Float.NaN));
        colors.writeDword(ColorTable.SHARED, offset + ColorTables.BLUE * Float.BYTES, Float.floatToRawIntBits(-1));

        Assertions.assertEquals(LIMITED_RED, colors.getSharedColor(SharedColor.BLACK));
        Assertions.assertEquals(RED_ABOVE_ONE, colors.getSharedChannel(SharedColor.BLACK, ColorTables.RED));
    }

    @Test
    void an_infinite_channel_of_a_shared_color_is_the_largest_finite_value() {
        ColorTables colors = new ColorTables();
        int offset = SharedColor.BLACK.ordinal() * SHARED_COLOR_SIZE;

        colors.writeDword(ColorTable.SHARED, offset + ColorTables.RED * Float.BYTES, Float.floatToRawIntBits(Float.POSITIVE_INFINITY));
        colors.writeDword(ColorTable.SHARED, offset + ColorTables.GREEN * Float.BYTES, Float.floatToRawIntBits(Float.NEGATIVE_INFINITY));

        Assertions.assertEquals(Float.MAX_VALUE, colors.getSharedChannel(SharedColor.BLACK, ColorTables.RED));
        Assertions.assertEquals(-Float.MAX_VALUE, colors.getSharedChannel(SharedColor.BLACK, ColorTables.GREEN));
    }
}
