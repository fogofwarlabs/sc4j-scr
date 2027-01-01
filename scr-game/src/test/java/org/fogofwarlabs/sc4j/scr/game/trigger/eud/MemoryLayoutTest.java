package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Checks the address arithmetic, the order of the trigger globals and the start values of the StarCraft: Remastered memory layouts.
 */
final class MemoryLayoutTest {
    private static final int PLAYERS = 8;
    /**
     * The number of indices that name one DWORD when addresses wrap at 32 bits, and the distance between two of them.
     */
    private static final int WRAPPED_NAMES = 4;
    private static final int WRAPPED_NAME_DISTANCE = 0x40000000;

    private static final int BACKWARD_INDEX = -5;
    private static final long INDEX_COUNT = 1L << Integer.SIZE;

    private static final long X86_CRYPT_TABLE = 0xDBCB90L;
    private static final long X64_CRYPT_TABLE = 0x10B55D0L;

    @Test
    void x86_wraps_an_index_at_32_bits() {
        long timers = MemoryLayout.X86.getWaitTimersAddress();
        long expected = timers + (long) BACKWARD_INDEX * Integer.BYTES;

        for (int name = 0; name < WRAPPED_NAMES; name++) {
            Assertions.assertEquals(expected,
                                    MemoryLayout.X86.getElementAddress(timers, BACKWARD_INDEX + name * WRAPPED_NAME_DISTANCE, Integer.BYTES));
        }

        Assertions.assertEquals(timers - 1, MemoryLayout.X86.getElementAddress(timers, -1, Byte.BYTES));
    }

    @Test
    void x64_reads_an_index_unsigned() {
        long timers = MemoryLayout.X64.getWaitTimersAddress();

        Assertions.assertEquals(timers + (INDEX_COUNT + BACKWARD_INDEX) * Integer.BYTES,
                                MemoryLayout.X64.getElementAddress(timers, BACKWARD_INDEX, Integer.BYTES));
        Assertions.assertEquals(timers + INDEX_COUNT - 1, MemoryLayout.X64.getElementAddress(timers, -1, Byte.BYTES));
    }

    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void the_values_of_the_players_follow_each_other(@NotNull MemoryLayout layout) {
        Assertions.assertEquals(layout.getWaitingAddress(), layout.getPlayerResultsAddress() + PLAYERS);
        Assertions.assertEquals(layout.getWaitTimersAddress(), layout.getWaitingAddress() + PLAYERS);
        Assertions.assertEquals(layout.getInitiallyActiveAddress(), layout.getWaitTimersAddress() + PLAYERS * Integer.BYTES);
        Assertions.assertEquals(layout.getCurrentRecordAddress(), layout.getInitiallyActiveAddress() + PLAYERS);
        Assertions.assertTrue(layout.isTriggerGlobal(layout.getPlayerResultsAddress()));
        Assertions.assertTrue(layout.isTriggerGlobal(layout.getTriggerGlobalsEnd() - 1));
        Assertions.assertFalse(layout.isTriggerGlobal(layout.getTriggerGlobalsEnd()));
    }

    @Test
    void the_zeroed_data_starts_with_the_crypt_table_at_its_place() {
        StormCrypt crypt = new StormCrypt();
        long size = (long) StormCrypt.TABLE_SIZE * Integer.BYTES;

        for (int index = 0; index < StormCrypt.TABLE_SIZE; index++) {
            Assertions.assertEquals(crypt.getTableDword(index), MemoryLayout.X86.getStartDword(X86_CRYPT_TABLE + (long) index * Integer.BYTES));
            Assertions.assertEquals(crypt.getTableDword(index), MemoryLayout.X64.getStartDword(X64_CRYPT_TABLE + (long) index * Integer.BYTES));
        }

        Assertions.assertEquals(0, MemoryLayout.X86.getStartDword(X86_CRYPT_TABLE - Integer.BYTES));
        Assertions.assertEquals(0, MemoryLayout.X86.getStartDword(X86_CRYPT_TABLE + size));
        Assertions.assertEquals(0, MemoryLayout.X64.getStartDword(X64_CRYPT_TABLE - Integer.BYTES));
        Assertions.assertEquals(0, MemoryLayout.X64.getStartDword(X64_CRYPT_TABLE + size));
    }
}
