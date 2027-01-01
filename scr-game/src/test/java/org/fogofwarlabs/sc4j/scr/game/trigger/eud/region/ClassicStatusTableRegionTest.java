package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.presentation.HostStatusTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.StatusFunction;
import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.MemoryLayout;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.util.List;

/**
 * Checks the rows of the classic status panel table, the effect of writes on the table of the game, and its state hash and snapshot.
 */
final class ClassicStatusTableRegionTest {
    private static final int TABLE = 0x5193A0;
    private static final int TABLE_SIZE = 0xAB0;

    private static final int MARINE_CHECK = 0x424980;
    private static final int MARINE_DRAW = 0x426F50;
    private static final int BUILDING_DRAW = 0x427890;

    private static final int WRITTEN_ID = 7;
    private static final int UNKNOWN_FUNCTION = 0x401000;
    private static final int BYTE_MASK = 0xFF;

    private static @NotNull ClassicAddressSpace createSpace(@NotNull HostStatusTable table) {
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(new ClassicStatusTableRegion(table));

        return space;
    }

    private static int getRowAddress(int unitId) {
        return TABLE + unitId * ClassicStatusTableRegion.ROW_SIZE;
    }

    private static int getCheckAddress(int unitId) {
        return getRowAddress(unitId) + ClassicStatusTableRegion.CHECK_FUNCTION_OFFSET;
    }

    private static int getDrawAddress(int unitId) {
        return getRowAddress(unitId) + ClassicStatusTableRegion.DRAW_FUNCTION_OFFSET;
    }


    @ParameterizedTest
    @CsvSource({
            "0, 0, 0x424980, 0x426F50",
            "4, 4, 0x424500, 0x425EE0",
            "13, 13, 0x424520, 0x426EE0",
            "36, 36, 0x424AC0, 0x427260",
            "42, 42, 0x425900, 0x427D30",
            "68, 68, 0x424AF0, 0x4273E0",
            "72, 72, 0x424B50, 0x4274A0",
            "85, 85, 0x424980, 0x425EE0",
            "91, 0, 0x424500, 0x425EE0",
            "106, 106, 0x425180, 0x427890",
            "125, 125, 0x424F10, 0x427C90",
            "158, 158, 0x425180, 0x425EE0",
            "202, 0, 0x425180, 0x427890",
            "214, 0, 0x425180, 0x427890",
            "227, 227, 0x424520, 0x426EE0"
    })
    void row_should_hold_the_unit_id_and_the_functions_of_its_type(int unitId, int id, int check, int draw) {
        ClassicAddressSpace space = createSpace(new HostStatusTable());

        Assertions.assertEquals(id, space.readDword(getRowAddress(unitId)));
        Assertions.assertEquals(check, space.readDword(getCheckAddress(unitId)));
        Assertions.assertEquals(draw, space.readDword(getDrawAddress(unitId)));
    }

    @Test
    void write_should_change_the_table_of_the_game() {
        HostStatusTable table = new HostStatusTable();
        ClassicAddressSpace space = createSpace(table);

        space.writeDword(getRowAddress(ScrUnitIds.TERRAN_MARINE), WRITTEN_ID);
        space.writeDword(getCheckAddress(ScrUnitIds.TERRAN_MARINE), 0);
        space.writeDword(getDrawAddress(ScrUnitIds.TERRAN_MARINE), BUILDING_DRAW);
        space.writeDword(getDrawAddress(ScrUnitIds.TERRAN_GHOST), 0);

        Assertions.assertEquals(WRITTEN_ID, table.getUnitId(ScrUnitIds.TERRAN_MARINE));
        Assertions.assertEquals(StatusFunction.NONE, table.getCheckFunction(ScrUnitIds.TERRAN_MARINE));
        Assertions.assertEquals(StatusFunction.DRAW_BUILDING, table.getDrawFunction(ScrUnitIds.TERRAN_MARINE));
        Assertions.assertEquals(StatusFunction.NONE, table.getDrawFunction(ScrUnitIds.TERRAN_GHOST));
        Assertions.assertEquals(WRITTEN_ID, space.readDword(getRowAddress(ScrUnitIds.TERRAN_MARINE)));
        Assertions.assertEquals(0, space.readDword(getCheckAddress(ScrUnitIds.TERRAN_MARINE)));
        Assertions.assertEquals(BUILDING_DRAW, space.readDword(getDrawAddress(ScrUnitIds.TERRAN_MARINE)));
        Assertions.assertEquals(0, space.readDword(getDrawAddress(ScrUnitIds.TERRAN_GHOST)));
    }

    @Test
    void write_should_keep_the_function_of_the_game_when_the_value_names_no_function() {
        HostStatusTable table = new HostStatusTable();
        ClassicAddressSpace space = createSpace(table);
        int address = getDrawAddress(ScrUnitIds.TERRAN_MARINE);

        space.writeDword(address, UNKNOWN_FUNCTION);

        Assertions.assertEquals(StatusFunction.DRAW_UNIT, table.getDrawFunction(ScrUnitIds.TERRAN_MARINE));
        Assertions.assertEquals(UNKNOWN_FUNCTION, space.readDword(address), "The table stores the value.");

        space.writeDword(address, space.readDword(address) + BUILDING_DRAW - UNKNOWN_FUNCTION);

        Assertions.assertEquals(StatusFunction.DRAW_BUILDING, table.getDrawFunction(ScrUnitIds.TERRAN_MARINE), "A sum starts from the stored value.");
        Assertions.assertEquals(BUILDING_DRAW, space.readDword(address));
    }

    @Test
    void byte_and_unaligned_access_should_reach_the_dwords_of_the_table() {
        HostStatusTable table = new HostStatusTable();
        ClassicStatusTableRegion region = new ClassicStatusTableRegion(table);
        int draw = ClassicStatusTableRegion.DRAW_FUNCTION_OFFSET;

        Assertions.assertEquals(MARINE_DRAW & BYTE_MASK, region.readByte(draw));
        Assertions.assertEquals(MARINE_CHECK >>> Byte.SIZE | MARINE_DRAW << 3 * Byte.SIZE,
                                region.readDword(ClassicStatusTableRegion.CHECK_FUNCTION_OFFSET + 1));

        region.writeByte(draw, BUILDING_DRAW);

        Assertions.assertEquals(StatusFunction.DRAW_UNIT, table.getDrawFunction(ScrUnitIds.TERRAN_MARINE), "The changed address names no function.");

        region.writeByte(draw + 1, BUILDING_DRAW >>> Byte.SIZE);

        Assertions.assertEquals(StatusFunction.DRAW_BUILDING, table.getDrawFunction(ScrUnitIds.TERRAN_MARINE));
    }

    @Test
    void snapshot_and_state_hash_should_hold_the_table_and_the_stored_values() throws IOException {
        HostStatusTable table = new HostStatusTable();
        HostStatusTable restoredTable = new HostStatusTable();
        ClassicAddressSpace space = createSpace(table);
        ClassicAddressSpace restored = createSpace(restoredTable);
        long created = StateHashTestUtils.compute(space::contributeStateHash, StateScope.SHARED);

        space.writeDword(getRowAddress(ScrUnitIds.TERRAN_MARINE), WRITTEN_ID);
        space.writeDword(getDrawAddress(ScrUnitIds.TERRAN_GHOST), 0);

        long written = StateHashTestUtils.compute(space::contributeStateHash, StateScope.SHARED);

        space.writeDword(getDrawAddress(ScrUnitIds.TERRAN_MARINE), UNKNOWN_FUNCTION);

        Assertions.assertNotEquals(created, written);
        Assertions.assertNotEquals(written, StateHashTestUtils.compute(space::contributeStateHash, StateScope.SHARED));

        restored.writeDword(getDrawAddress(ScrUnitIds.TERRAN_VULTURE), UNKNOWN_FUNCTION);

        SystemSnapshotScenario.copySnapshot(space, restored);

        Assertions.assertEquals(WRITTEN_ID, restoredTable.getUnitId(ScrUnitIds.TERRAN_MARINE));
        Assertions.assertEquals(StatusFunction.NONE, restoredTable.getDrawFunction(ScrUnitIds.TERRAN_GHOST));
        Assertions.assertEquals(StatusFunction.DRAW_UNIT, restoredTable.getDrawFunction(ScrUnitIds.TERRAN_MARINE));
        Assertions.assertEquals(UNKNOWN_FUNCTION, restored.readDword(getDrawAddress(ScrUnitIds.TERRAN_MARINE)));
        Assertions.assertEquals(MARINE_DRAW, restored.readDword(getDrawAddress(ScrUnitIds.TERRAN_VULTURE)), "The older value is gone.");
        Assertions.assertEquals(StateHashTestUtils.compute(space::contributeStateHash, StateScope.SHARED),
                                StateHashTestUtils.compute(restored::contributeStateHash, StateScope.SHARED));
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(space), SystemSnapshotScenario.captureSnapshot(restored));
    }

    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void emulator_storage_should_hold_the_table_only_in_x64(@NotNull MemoryLayout layout) {
        List<ClassicRegion> regions = ClassicStorageRegion.createEmulatorStorageRegions(layout);
        List<ClassicRegion> tables = regions.stream().filter(region -> region.getBase() == TABLE).toList();

        Assertions.assertEquals(layout == MemoryLayout.X64 ? 1 : 0, tables.size());
        Assertions.assertEquals(ClassicStorageRegion.createEmulatorStorageRegions(MemoryLayout.X64).size(), regions.size() - tables.size() + 1);
        Assertions.assertEquals(TABLE_SIZE, new ClassicStatusTableRegion(new HostStatusTable()).getSize());

        for (ClassicRegion table : tables) {
            Assertions.assertEquals(TABLE_SIZE, table.getSize());
        }
    }
}
