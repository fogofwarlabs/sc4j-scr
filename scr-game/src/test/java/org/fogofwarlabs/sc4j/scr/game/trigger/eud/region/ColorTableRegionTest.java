package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTable;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.data.color.SharedColor;
import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.MemoryLayout;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.RemasteredAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.RemasteredRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks that writes at the addresses of the colour tables change the colours, and that the simulation cannot read them.
 */
final class ColorTableRegionTest {
    private static final int PALETTE_ENTRY = 0x6F;
    private static final int PALETTE_DWORD = 0x00FF00FF;
    private static final int MAGENTA = 0xFF00FFFF;
    private static final int LAST_CIRCLE_GROUP = 0xFF;
    private static final int CIRCLE_GROUP_SIZE = 8;
    private static final int CIRCLE_COLOR_ENTRY = 3;
    /**
     * The bytes of a shared colour, four floats.
     */
    private static final int SHARED_COLOR_SIZE = 16;
    private static final float HALF = 0.5f;

    /**
     * A system snapshot part that writes and reads the local section of colour tables.
     */
    private static final class ColorPart implements SnapshotContributor {
        private final @NotNull ColorTables colors;

        private ColorPart(@NotNull ColorTables colors) {
            this.colors = colors;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.colors.writeLocalSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.colors.readLocalSnapshot(reader);
        }
    }

    private static @NotNull RemasteredAddressSpace createSpace(@NotNull MemoryLayout layout, @NotNull ColorTables colors) {
        List<RemasteredRegion> regions = new ArrayList<>();

        for (ColorTable table : ColorTable.values()) {
            regions.add(new ColorTableRegion(colors, table, layout));
        }

        return new RemasteredAddressSpace(layout, regions);
    }


    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void a_write_at_the_address_of_a_table_changes_its_colour(@NotNull MemoryLayout layout) {
        ColorTables colors = new ColorTables();
        RemasteredAddressSpace space = createSpace(layout, colors);
        long shared = layout.getColorTableAddress(ColorTable.SHARED) + (long) SharedColor.WHITE.ordinal() * SHARED_COLOR_SIZE;

        space.writeDword(layout.getColorTableAddress(ColorTable.PALETTE) + PALETTE_ENTRY * Integer.BYTES, PALETTE_DWORD);
        space.writeByte(layout.getColorTableAddress(ColorTable.TEXT) + 1, PALETTE_ENTRY);
        space.writeByte(layout.getColorTableAddress(ColorTable.CIRCLES) + LAST_CIRCLE_GROUP * CIRCLE_GROUP_SIZE + CIRCLE_COLOR_ENTRY, PALETTE_ENTRY);
        space.writeDword(layout.getColorTableAddress(ColorTable.TINT), PALETTE_ENTRY);
        space.writeDword(shared, Float.floatToRawIntBits(HALF));

        Assertions.assertEquals(MAGENTA, colors.getPaletteColor(PALETTE_ENTRY));
        Assertions.assertEquals(0, colors.getShownPaletteDword(PALETTE_ENTRY), "a write leaves the shown palette");
        Assertions.assertEquals(MAGENTA, colors.getTextColor(0));
        Assertions.assertEquals(MAGENTA, colors.getCircleColor(LAST_CIRCLE_GROUP));
        Assertions.assertEquals(PALETTE_ENTRY, colors.getWireframeEntry(0));
        Assertions.assertEquals(HALF, colors.getSharedChannel(SharedColor.WHITE, ColorTables.RED));
        Assertions.assertEquals(StateHash.OFFSET_BASIS, StateHashTestUtils.compute(space::contributeStateHash));
    }

    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void a_read_of_a_colour_table_is_refused(@NotNull MemoryLayout layout) {
        RemasteredAddressSpace space = createSpace(layout, new ColorTables());

        for (ColorTable table : ColorTable.values()) {
            Assertions.assertThrows(UnsupportedOperationException.class, () -> space.readByte(layout.getColorTableAddress(table)), table.toString());
        }
    }

    @Test
    void a_local_snapshot_restores_every_table() throws IOException {
        ColorTables source = new ColorTables();
        ColorTables target = new ColorTables();
        RemasteredAddressSpace space = createSpace(MemoryLayout.X86, source);

        for (ColorTable table : ColorTable.values()) {
            space.writeByte(MemoryLayout.X86.getColorTableAddress(table) + table.getSize() - 1, PALETTE_ENTRY);
        }

        source.setShownPaletteDword(PALETTE_ENTRY, PALETTE_DWORD);

        SystemSnapshotScenario.copySnapshot(new ColorPart(source), new ColorPart(target));

        Assertions.assertNotEquals(0, target.getPaletteChangeCount());
        Assertions.assertNotEquals(0, target.getTableChangeCount());
        Assertions.assertEquals(PALETTE_DWORD, target.getShownPaletteDword(PALETTE_ENTRY));
        Assertions.assertEquals(0, target.getPaletteDword(PALETTE_ENTRY));
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(new ColorPart(source)),
                                     SystemSnapshotScenario.captureSnapshot(new ColorPart(target)));
    }
}
