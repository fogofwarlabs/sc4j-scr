package org.fogofwarlabs.sc4j.scr.game.trigger.eud.unit;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.unit.NativeUnitFields;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the owner, the unit type with its spare WORD, the kill count and the timer pair of the classic unit table.
 */
final class ClassicUnitTableRegionTest {
    private static final int OWNER = 0x4C;
    private static final int UNIT_TYPE = 0x64;
    private static final int TIMER_PAIR = 0xE0;
    private static final int NATIVE_TIMER_PAIR = 0x144;
    private static final int CLASSIC_EVENT_BYTES = 0x8C;
    private static final int KILL_COUNT = 0x8F;
    private static final int WORD_MASK = 0xFFFF;

    private static final int POOL_INDEX = 4;
    private static final int ENTRY_OFFSET = (POOL_INDEX - 1) * ClassicUnitTableRegion.ENTRY_SIZE;

    @Test
    void write_dword_should_keep_an_owner_that_is_no_player_slot_for_the_read_only() throws IOException {
        UnitPool pool = new UnitPool(UnitPool.CLASSIC_UNIT_CAPACITY);
        ClassicUnitTableRegion region = new ClassicUnitTableRegion(pool);
        Unit unit = pool.getUnit(POOL_INDEX);

        region.writeDword(ENTRY_OFFSET + OWNER, 0x0003_0611);
        region.writeByte(ENTRY_OFFSET + OWNER, 7);
        region.writeDword(ENTRY_OFFSET + OWNER, 0x0002_050C);

        Assertions.assertEquals(7, unit.getOwnerIndex(), "The unit keeps its owner.");
        Assertions.assertEquals(0x05, unit.getPrimaryOrder(), "The other bytes are stored.");
        Assertions.assertEquals(0x02, unit.getPrimaryOrderState());
        Assertions.assertEquals(0x0002_050C, region.readDword(ENTRY_OFFSET + OWNER));

        ClassicUnitTableRegion restored = restore(region, new ClassicUnitTableRegion(pool));

        Assertions.assertEquals(0x0002_050C, restored.readDword(ENTRY_OFFSET + OWNER));
        Assertions.assertEquals(StateHashTestUtils.compute(region::contributeStateHash, StateScope.SHARED),
                                StateHashTestUtils.compute(restored::contributeStateHash, StateScope.SHARED));

        long shadowedHash = StateHashTestUtils.compute(region::contributeStateHash, StateScope.SHARED);

        region.writeByte(ENTRY_OFFSET + OWNER, 11);

        Assertions.assertEquals(11, unit.getOwnerIndex());
        Assertions.assertEquals(0x0002_050B, region.readDword(ENTRY_OFFSET + OWNER));
        Assertions.assertNotEquals(shadowedHash, StateHashTestUtils.compute(region::contributeStateHash, StateScope.SHARED));
    }

    @Test
    void write_dword_should_keep_a_type_past_the_unit_types_for_the_read_only() throws IOException {
        UnitPool pool = new UnitPool(UnitPool.CLASSIC_UNIT_CAPACITY);
        ClassicUnitTableRegion region = new ClassicUnitTableRegion(pool);
        Unit unit = pool.getUnit(POOL_INDEX);

        region.writeDword(ENTRY_OFFSET + UNIT_TYPE, 227);
        region.writeDword(ENTRY_OFFSET + UNIT_TYPE, 0x1234_00E4);

        Assertions.assertEquals(227, unit.getUnitId(), "The unit keeps its type.");
        Assertions.assertEquals(0x1234, unit.getSpareWord(), "The spare word is stored.");
        Assertions.assertEquals(0x1234_00E4, region.readDword(ENTRY_OFFSET + UNIT_TYPE));

        ClassicUnitTableRegion restored = restore(region, new ClassicUnitTableRegion(pool));

        Assertions.assertEquals(0x1234_00E4, restored.readDword(ENTRY_OFFSET + UNIT_TYPE));
        Assertions.assertEquals(StateHashTestUtils.compute(region::contributeStateHash, StateScope.SHARED),
                                StateHashTestUtils.compute(restored::contributeStateHash, StateScope.SHARED));

        region.writeDword(ENTRY_OFFSET + UNIT_TYPE, 0x0001_0025);

        Assertions.assertEquals(0x25, unit.getUnitId());
        Assertions.assertEquals(0x0001_0025, region.readDword(ENTRY_OFFSET + UNIT_TYPE));
    }

    @Test
    void kill_count_byte_is_the_kill_count_of_the_unit() {
        UnitPool pool = new UnitPool(UnitPool.CLASSIC_UNIT_CAPACITY);
        ClassicUnitTableRegion region = new ClassicUnitTableRegion(pool);
        Unit unit = pool.getUnit(POOL_INDEX);

        region.writeDword(ENTRY_OFFSET + CLASSIC_EVENT_BYTES, 0x7F03_0201);

        Assertions.assertEquals(0x7F, unit.getKillCount());
        Assertions.assertEquals(0x03, unit.getRankIncrease());

        unit.setKillCount(unit.getKillCount() + 1);

        Assertions.assertEquals(0x80, region.readByte(ENTRY_OFFSET + KILL_COUNT));
        Assertions.assertEquals(0x8003_0201, region.readDword(ENTRY_OFFSET + CLASSIC_EVENT_BYTES));

        unit.setKillCount(0x101);

        Assertions.assertEquals(0x01, unit.getKillCount(), "The kill count is a byte.");
    }

    @Test
    void unit_word_after_the_type_is_stored_as_the_spare_word() {
        UnitPool pool = new UnitPool(UnitPool.CLASSIC_UNIT_CAPACITY);
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(new ClassicUnitTableRegion(pool));

        int address = ClassicUnitTableRegion.BASE + 3 * ClassicUnitTableRegion.ENTRY_SIZE + UNIT_TYPE;
        int type = space.readDword(address) & WORD_MASK;

        space.writeDword(address, type | 0x1234_0000);

        Assertions.assertEquals(0x1234, pool.getUnit(4).getSpareWord());
        Assertions.assertEquals(type | 0x1234_0000, space.readDword(address));
    }

    @Test
    void timer_pair_reads_the_following_dword_and_stores_one_result_to_both() {
        UnitPool pool = new UnitPool(UnitPool.CLASSIC_UNIT_CAPACITY);
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(new ClassicUnitTableRegion(pool));

        int address = ClassicUnitTableRegion.BASE + TIMER_PAIR;
        Unit unit = pool.getUnit(1);

        for (int index = 0; index < Integer.BYTES; index++) {
            NativeUnitFields.writeByte(unit, NATIVE_TIMER_PAIR + index, 1);
            NativeUnitFields.writeByte(unit, NATIVE_TIMER_PAIR + Integer.BYTES + index, 2);
        }

        Assertions.assertEquals(0x02020202, space.readDword(address));

        space.setExtendedDeaths(getDeathsOperand(address), 0, TriggerModifiers.ADD, 3);

        Assertions.assertEquals(0x02020205, space.readDword(address));

        for (int index = 0; index < Integer.BYTES; index++) {
            Assertions.assertEquals(NativeUnitFields.readByte(unit, NATIVE_TIMER_PAIR + Integer.BYTES + index),
                                    NativeUnitFields.readByte(unit, NATIVE_TIMER_PAIR + index));
        }
    }

    /**
     * Returns the player operand whose extended deaths of unit {@code 0} are the DWORD at an address.
     *
     * @param address the aligned classic address
     * @return the player operand
     */
    private static int getDeathsOperand(int address) {
        return (address - ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES;
    }

    private static @NotNull ClassicUnitTableRegion restore(@NotNull ClassicUnitTableRegion source,
                                                           @NotNull ClassicUnitTableRegion restored) throws IOException {
        SystemSnapshotScenario.copySnapshot(source, restored);

        return restored;
    }
}
