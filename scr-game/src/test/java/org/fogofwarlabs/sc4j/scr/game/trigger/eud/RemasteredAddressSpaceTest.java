package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.util.List;

/**
 * Checks which addresses the memory of StarCraft: Remastered represents, and the values, the hash and the snapshot of its storage.
 */
final class RemasteredAddressSpaceTest {
    private static final int VALUE = 0x01020304;
    private static final int BYTE_VALUE = 0xAB;
    private static final int REGION_SIZE = 8;

    /**
     * An address of the program code, which both layouts hold before their data.
     */
    private static final long CODE_ADDRESS = 0x1000L;

    /**
     * A region over its own bytes.
     */
    private static final class ArrayRegion implements RemasteredRegion {
        private final long address;
        private final byte @NotNull [] bytes;

        private ArrayRegion(long address) {
            this.address = address;
            this.bytes   = new byte[REGION_SIZE];
        }

        /**
         * @return the address of the first byte ({@link MemoryLayout})
         */
        @Override
        public long getAddress() {
            return this.address;
        }

        /**
         * @return the size in bytes
         */
        @Override
        public int getSize() {
            return this.bytes.length;
        }


        /**
         * Reads the unsigned byte at an offset.
         *
         * @param offset the byte offset, below {@link #getSize()}
         * @return the unsigned byte at the offset
         */
        @Override
        public int readByte(int offset) {
            return Byte.toUnsignedInt(this.bytes[offset]);
        }

        /**
         * Stores one byte, changing the state that holds it.
         *
         * @param offset the byte offset, below {@link #getSize()}
         * @param value  the byte value in the low eight bits
         */
        @Override
        public void writeByte(int offset, int value) {
            this.bytes[offset] = (byte) value;
        }
    }

    private static @NotNull RemasteredAddressSpace createSpace(@NotNull MemoryLayout layout) {
        return new RemasteredAddressSpace(layout, List.of());
    }


    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void the_zeroed_data_outside_the_trigger_globals_is_storage(@NotNull MemoryLayout layout) {
        RemasteredAddressSpace space = createSpace(layout);
        long first = layout.getZeroedDataAddress();
        long last = layout.getZeroedDataEnd() - Integer.BYTES;

        space.writeDword(first, VALUE);
        space.writeByte(last + 1, BYTE_VALUE);
        space.writeByte(layout.getTriggerGlobalsEnd(), BYTE_VALUE);

        Assertions.assertEquals(VALUE, space.readDword(first));
        Assertions.assertEquals(VALUE >>> Byte.SIZE & 0xFF, space.readByte(first + 1));
        Assertions.assertEquals(BYTE_VALUE << Byte.SIZE, space.readDword(last));
        Assertions.assertEquals(BYTE_VALUE, space.readByte(layout.getTriggerGlobalsEnd()));

        for (long address : new long[]{0, CODE_ADDRESS, first - 1, layout.getZeroedDataEnd(), layout.getPlayerResultsAddress(),
                                       layout.getCurrentRecordAddress(), layout.getTriggerGlobalsEnd() - 1}) {
            UnsupportedOperationException refused = Assertions.assertThrows(UnsupportedOperationException.class, () -> space.readByte(address));

            Assertions.assertTrue(refused.getMessage().contains("0x" + Long.toHexString(address) + " of the " + layout), refused.getMessage());
            Assertions.assertThrows(UnsupportedOperationException.class, () -> space.writeDword(address, VALUE));
        }
    }

    @Test
    void a_region_replaces_the_storage() {
        long address = MemoryLayout.X64.getZeroedDataAddress();
        ArrayRegion region = new ArrayRegion(address);
        RemasteredAddressSpace space = new RemasteredAddressSpace(MemoryLayout.X64, List.of(region));

        space.writeDword(address, VALUE);
        space.writeDword(address + REGION_SIZE, VALUE);

        Assertions.assertEquals(VALUE, region.readDword(0));
        Assertions.assertEquals(VALUE, space.readDword(address));

        RemasteredAddressSpace stored = createSpace(MemoryLayout.X64);

        stored.writeDword(address + REGION_SIZE, VALUE);

        Assertions.assertEquals(StateHashTestUtils.compute(stored::contributeStateHash),
                                StateHashTestUtils.compute(space::contributeStateHash),
                                "The region's own bytes are not hashed.");
    }

    @Test
    void overlapping_regions_are_refused() {
        long address = MemoryLayout.X86.getZeroedDataAddress();

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new RemasteredAddressSpace(MemoryLayout.X86, List.of(new ArrayRegion(address),
                                                                                           new ArrayRegion(address + REGION_SIZE - Integer.BYTES))));
    }

    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void only_values_that_differ_from_the_start_change_the_hash(@NotNull MemoryLayout layout) {
        RemasteredAddressSpace space = createSpace(layout);
        long address = layout.getZeroedDataAddress();

        Assertions.assertEquals(StateHash.OFFSET_BASIS, StateHashTestUtils.compute(space::contributeStateHash));

        space.writeDword(address, VALUE);

        long changed = StateHashTestUtils.compute(space::contributeStateHash);

        Assertions.assertTrue(space.hasStoredChanges());
        Assertions.assertNotEquals(StateHash.OFFSET_BASIS, changed);

        space.writeDword(address, VALUE + 1);

        Assertions.assertNotEquals(changed, StateHashTestUtils.compute(space::contributeStateHash));

        space.writeDword(address, layout.getStartDword(address));

        Assertions.assertFalse(space.hasStoredChanges());
        Assertions.assertEquals(StateHash.OFFSET_BASIS, StateHashTestUtils.compute(space::contributeStateHash));
    }

    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void a_snapshot_restores_the_storage(@NotNull MemoryLayout layout) throws IOException {
        RemasteredAddressSpace source = createSpace(layout);
        RemasteredAddressSpace target = createSpace(layout);
        long address = layout.getZeroedDataAddress();

        source.writeDword(address, VALUE);
        target.writeDword(address + Integer.BYTES, VALUE);

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(VALUE, target.readDword(address));
        Assertions.assertEquals(0, target.readDword(address + Integer.BYTES));
        Assertions.assertEquals(StateHashTestUtils.compute(source::contributeStateHash), StateHashTestUtils.compute(target::contributeStateHash));

        SystemSnapshotScenario.copySnapshot(createSpace(layout), target);

        Assertions.assertFalse(target.hasStoredChanges());
    }

    @Test
    void only_a_snapshot_with_stored_values_names_its_layout() throws IOException {
        RemasteredAddressSpace source = createSpace(MemoryLayout.X86);
        RemasteredAddressSpace target = createSpace(MemoryLayout.X64);

        SystemSnapshotScenario.copySnapshot(source, target);

        source.writeDword(MemoryLayout.X86.getZeroedDataAddress(), VALUE);

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, target));
    }
}
