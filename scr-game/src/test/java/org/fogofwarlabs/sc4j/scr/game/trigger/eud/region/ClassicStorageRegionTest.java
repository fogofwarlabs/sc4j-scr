package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalDisplay;
import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the storage and the modifications of the image, bullet and order tables and the screen size of the local machine.
 */
final class ClassicStorageRegionTest {
    private static final int SCREEN_SIZE = 0x6CEFF0;
    private static final int WIDE_INTERFACE_WIDTH = 853;

    /**
     * Returns the player operand whose extended deaths of unit {@code 0} are the DWORD at an address.
     *
     * @param address the aligned classic address
     * @return the player operand
     */
    private static int getDeathsOperand(int address) {
        return (address - ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES;
    }

    @Test
    void image_bullet_and_order_tables_are_storage() {
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(ClassicStorageRegion.createImageTableRegion());
        space.add(ClassicStorageRegion.createBulletTableRegion());
        space.add(ClassicStorageRegion.createOrderTableRegion());

        Assertions.assertEquals(0, space.readDword(ClassicStorageRegion.IMAGE_TABLE + 64 * 4999 + 60));

        space.writeDword(ClassicStorageRegion.BULLET_TABLE + ClassicStorageRegion.BULLET_ENTRY_SIZE * 3, 42);

        Assertions.assertEquals(42, space.readDword(ClassicStorageRegion.BULLET_TABLE + 112 * 3));

        space.writeDword(ClassicStorageRegion.TYPE_3F_TABLE, -1);

        Assertions.assertEquals(-1, space.readDword(ClassicStorageRegion.TYPE_3F_TABLE));
    }

    @Test
    void entry_tables_store_the_amount_of_an_unmasked_modification_whatever_the_modifier() {
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(ClassicStorageRegion.createImageTableRegion());
        space.add(ClassicStorageRegion.createBulletTableRegion());
        space.add(ClassicStorageRegion.createOrderTableRegion());

        for (int address : new int[]{ClassicStorageRegion.IMAGE_TABLE, ClassicStorageRegion.BULLET_TABLE, ClassicStorageRegion.TYPE_3F_TABLE}) {
            int operand = getDeathsOperand(address);

            space.setExtendedDeaths(operand, 0, TriggerModifiers.ADD, 5);
            space.setExtendedDeaths(operand, 0, TriggerModifiers.ADD, 7);

            Assertions.assertEquals(7, space.readDword(address));

            space.setExtendedDeaths(operand, 0, TriggerModifiers.SUBTRACT, 2);

            Assertions.assertEquals(2, space.readDword(address));

            space.setMaskedExtendedDeaths(operand, 0, TriggerModifiers.ADD, 3, 0xFF);

            Assertions.assertEquals(5, space.readDword(address), "A masked modification is computed before the store.");
        }
    }

    @Test
    void screen_size_region_holds_the_interface_size_of_the_game_start_and_ignores_writes() {
        LocalDisplay display = new LocalDisplay();
        ClassicAddressSpace classic = new ClassicAddressSpace();
        ClassicAddressSpace wide = new ClassicAddressSpace();

        classic.add(ClassicStorageRegion.createScreenSizeRegion(display));
        display.setInterfaceSize(WIDE_INTERFACE_WIDTH, LocalDisplay.CLASSIC_HEIGHT);
        wide.add(ClassicStorageRegion.createScreenSizeRegion(display));

        wide.writeDword(SCREEN_SIZE, 1);

        Assertions.assertEquals(LocalDisplay.CLASSIC_HEIGHT << Short.SIZE | LocalDisplay.CLASSIC_WIDTH, classic.readDword(SCREEN_SIZE));
        Assertions.assertEquals(LocalDisplay.CLASSIC_HEIGHT << Short.SIZE | WIDE_INTERFACE_WIDTH, wide.readDword(SCREEN_SIZE));
        Assertions.assertEquals(0, wide.readDword(SCREEN_SIZE + Integer.BYTES));
        Assertions.assertEquals(StateHashTestUtils.compute(classic::contributeStateHash, StateScope.SHARED),
                                StateHashTestUtils.compute(wide::contributeStateHash, StateScope.SHARED),
                                "The screen size follows the machine.");
    }
}
