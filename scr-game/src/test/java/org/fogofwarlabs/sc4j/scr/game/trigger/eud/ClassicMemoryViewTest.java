package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicKeyStateRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicUnrepresentedRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalKeyStates;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.unit.ClassicUnitTableRegion;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Verifies that {@link ClassicMemoryView} calls observers for DWORD writes without changing the stored bytes, that its byte reads match the DWORD
 * reads, that its search finds byte patterns, and that it returns the reason a DWORD cannot be read.
 */
final class ClassicMemoryViewTest {
    /**
     * The write-ignored GRP pointer table of the emulator storage and its size.
     */
    private static final int GRP_TABLE = 0x51CED0;
    private static final int GRP_TABLE_SIZE = 0xF9C;
    /**
     * The GRP pointer field of an image entry.
     */
    private static final int IMAGE_GRP_FIELD = 0x2C;
    private static final int IMAGE_SLOT = 4999;
    private static final int IMAGE_COUNT = 5000;
    private static final int POINTER = 0x58A364;
    /**
     * A writable emulator storage DWORD outside the ranges of the observers.
     */
    private static final int UNOBSERVED_STORAGE = 0x5145BC;
    /**
     * The size of the map string section of the plain memory read.
     */
    private static final int STRING_SECTION_SIZE = 0x1001;
    /**
     * An address in a range without native regions, at which the search tests add their regions.
     */
    private static final int SEARCH_BASE = 0x0F000000;
    /**
     * The size of the first searched region, longer than one block of a search.
     */
    private static final int SEARCH_SIZE = 0x10010;
    private static final long ADDRESS_END = 0x1_0000_0000L;
    private static final byte @NotNull [] PATTERN = {1, 2, 3, 4, 5};
    /**
     * The offset of a unit field whose access fails the game.
     */
    private static final int FAILING_UNIT_FIELD = 0x74;
    /**
     * The key states whose DWORDs show the live keys and ignore writes.
     */
    private static final int LIVE_KEYS_OFFSET = 0x30;
    private static final int LIVE_KEYS_SIZE = 0x0C;

    private static @NotNull ClassicAddressSpace createSpace() {
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(ClassicStorageRegion.createImageTableRegion());
        space.addAll(ClassicStorageRegion.createEmulatorStorageRegions(MemoryLayout.X64));

        return space;
    }

    /**
     * Creates bytes with the pattern at the given offsets and zeros elsewhere.
     */
    private static byte @NotNull [] createBytes(int size, int @NotNull ... patternOffsets) {
        byte[] bytes = new byte[size];

        for (int offset : patternOffsets) {
            System.arraycopy(PATTERN, 0, bytes, offset, PATTERN.length);
        }

        return bytes;
    }

    private static int getDeathsOperand(int address) {
        return (address - ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES;
    }


    @Test
    void observers_receive_the_writes_to_their_ranges_and_do_not_change_the_stored_bytes() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);
        List<int[]> tableWrites = new ArrayList<>();
        List<int[]> imageWrites = new ArrayList<>();
        int tableEntry = GRP_TABLE + 10 * Integer.BYTES;
        int imageField = ClassicStorageRegion.IMAGE_TABLE + IMAGE_SLOT * ClassicStorageRegion.IMAGE_ENTRY_SIZE + IMAGE_GRP_FIELD;

        view.observeWrites(GRP_TABLE, GRP_TABLE_SIZE, (address, value) -> tableWrites.add(new int[]{address, value}));
        view.observeWrites(ClassicStorageRegion.IMAGE_TABLE, IMAGE_COUNT * ClassicStorageRegion.IMAGE_ENTRY_SIZE,
                           (address, value) -> imageWrites.add(new int[]{address, value}));

        space.writeDword(tableEntry, POINTER);
        space.setExtendedDeaths(getDeathsOperand(imageField), 0, TriggerModifiers.SET_TO, POINTER);
        space.setExtendedDeaths(getDeathsOperand(imageField), 0, TriggerModifiers.ADD, POINTER + 2);
        space.writeDword(UNOBSERVED_STORAGE, 1);

        Assertions.assertEquals(0, space.readDword(tableEntry));
        Assertions.assertEquals(POINTER + 2, space.readDword(imageField));
        Assertions.assertEquals(1, tableWrites.size());
        Assertions.assertArrayEquals(new int[]{tableEntry, POINTER}, tableWrites.getFirst());
        Assertions.assertEquals(2, imageWrites.size());
        Assertions.assertArrayEquals(new int[]{imageField, POINTER}, imageWrites.get(0));
        Assertions.assertArrayEquals(new int[]{imageField, POINTER + 2}, imageWrites.get(1));
    }

    @Test
    void an_unaligned_write_is_observed_as_the_two_aligned_dwords_it_stores() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);
        List<int[]> writes = new ArrayList<>();
        int address = ClassicStorageRegion.IMAGE_TABLE + IMAGE_GRP_FIELD;

        view.observeWrites(ClassicStorageRegion.IMAGE_TABLE, ClassicStorageRegion.IMAGE_ENTRY_SIZE,
                           (written, value) -> writes.add(new int[]{written, value}));

        space.writeDword(address + 1, 0x44332211);

        Assertions.assertEquals(2, writes.size());
        Assertions.assertArrayEquals(new int[]{address, 0x33221100}, writes.get(0));
        Assertions.assertArrayEquals(new int[]{address + Integer.BYTES, 0x44}, writes.get(1));
        Assertions.assertEquals(0x44332211, space.readDword(address + 1));
    }

    @Test
    void read_should_return_bytes_until_no_region_serves_the_address() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);
        int last = ClassicStorageRegion.IMAGE_TABLE + IMAGE_COUNT * ClassicStorageRegion.IMAGE_ENTRY_SIZE - Integer.BYTES;
        byte[] bytes = new byte[12];

        space.writeDword(last, 0x04030201);

        Assertions.assertEquals(Integer.BYTES - 1, view.read(last + 1, bytes, 2, bytes.length - 2));
        Assertions.assertArrayEquals(new byte[]{0, 0, 2, 3, 4, 0, 0, 0, 0, 0, 0, 0}, bytes);
    }

    @Test
    void read_should_return_the_bytes_of_plain_memory_with_the_values_of_the_dword_reads() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);
        byte[] payload = new byte[STRING_SECTION_SIZE];

        for (int index = 0; index < payload.length; index++) {
            payload[index] = (byte) (index * 7);
        }

        space.addAll(ClassicDynamicRegionsUtils.create(new MapStringSection(payload, false)));

        byte[] bytes = new byte[payload.length - 3];

        Assertions.assertEquals(bytes.length, view.read(ClassicDynamicRegionsUtils.STRING_SECTION_BASE + 1, bytes, 0, bytes.length));
        Assertions.assertArrayEquals(Arrays.copyOfRange(payload, 1, payload.length - 2), bytes);

        int dword = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(Integer.BYTES);

        Assertions.assertEquals(space.readDword(ClassicDynamicRegionsUtils.STRING_SECTION_BASE + 1 + Integer.BYTES), dword);
    }

    @Test
    void find_should_return_the_first_match_across_the_blocks_of_a_search() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);
        int first = 0xFFFE;

        space.add(new ClassicStorageRegion(SEARCH_BASE, createBytes(SEARCH_SIZE, first, SEARCH_SIZE - PATTERN.length)));

        long last = SEARCH_BASE + SEARCH_SIZE - PATTERN.length;

        Assertions.assertEquals(SEARCH_BASE + first, view.find(PATTERN, 0, ADDRESS_END));
        Assertions.assertEquals(SEARCH_BASE + first, view.find(PATTERN, SEARCH_BASE + first, ADDRESS_END));
        Assertions.assertEquals(last, view.find(PATTERN, SEARCH_BASE + first + 1, ADDRESS_END));
        Assertions.assertEquals(-1, view.find(PATTERN, last + 1, ADDRESS_END));
    }

    @Test
    void find_should_return_only_a_match_that_lies_completely_in_the_range() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);
        int offset = 9;

        space.add(new ClassicStorageRegion(SEARCH_BASE, createBytes(0x20, offset)));

        long match = SEARCH_BASE + offset;

        Assertions.assertEquals(match, view.find(PATTERN, match, match + PATTERN.length));
        Assertions.assertEquals(-1, view.find(PATTERN, match, match + PATTERN.length - 1));
        Assertions.assertEquals(-1, view.find(PATTERN, match, match));
    }

    @Test
    void find_should_match_across_adjacent_regions_and_not_across_a_gap() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);
        byte[] bytes = createBytes(0x20, 0xE);
        int split = 0x10;

        space.add(new ClassicStorageRegion(SEARCH_BASE, Arrays.copyOf(bytes, split)));
        space.add(new ClassicStorageRegion(SEARCH_BASE + split + Integer.BYTES, Arrays.copyOfRange(bytes, split, bytes.length)));

        Assertions.assertEquals(-1, view.find(PATTERN, 0, ADDRESS_END));

        int adjacent = SEARCH_BASE + 0x1000;

        space.add(new ClassicStorageRegion(adjacent, Arrays.copyOf(bytes, split)));
        space.add(new ClassicStorageRegion(adjacent + split, Arrays.copyOfRange(bytes, split, bytes.length)));

        Assertions.assertEquals(adjacent + 0xE, view.find(PATTERN, 0, ADDRESS_END));
    }

    @Test
    void find_should_skip_memory_that_cannot_be_read() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);

        space.add(new ClassicUnrepresentedRegion(SEARCH_BASE, 0x10, "the memory before the match"));
        space.add(new ClassicStorageRegion(SEARCH_BASE + 0x10, createBytes(0x10, 0)));

        Assertions.assertEquals(SEARCH_BASE + 0x10, view.find(PATTERN, SEARCH_BASE + 1, ADDRESS_END));
    }

    @Test
    void find_should_refuse_an_empty_pattern_and_a_range_outside_the_address_space() {
        ClassicMemoryView view = new ClassicMemoryView(createSpace());

        Assertions.assertThrows(IllegalArgumentException.class, () -> view.find(new byte[0], 0, ADDRESS_END));
        Assertions.assertThrows(IllegalArgumentException.class, () -> view.find(PATTERN, -1, ADDRESS_END));
        Assertions.assertThrows(IllegalArgumentException.class, () -> view.find(PATTERN, 0, ADDRESS_END + 1));
    }

    @Test
    void find_refusal_should_return_the_reason_a_dword_cannot_be_read() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);
        int unrepresented = SEARCH_BASE + 0x100;

        space.add(new ClassicUnrepresentedRegion(unrepresented, 0x10, "the refused memory"));

        Assertions.assertNull(view.findRefusal(ClassicStorageRegion.IMAGE_TABLE + 3));
        Assertions.assertEquals(ClassicMemoryRefusal.EUD_FAILURE, view.findRefusal(SEARCH_BASE));
        Assertions.assertEquals(ClassicMemoryRefusal.UNSUPPORTED, view.findRefusal(unrepresented + 1));
    }

    @Test
    void find_refusal_should_return_an_eud_failure_for_a_unit_field_that_fails_the_game() {
        ClassicAddressSpace space = createSpace();
        ClassicMemoryView view = new ClassicMemoryView(space);

        space.add(new ClassicUnitTableRegion(new UnitPool(ClassicUnitTableRegion.ENTRY_COUNT)));

        Assertions.assertEquals(ClassicMemoryRefusal.EUD_FAILURE, view.findRefusal(ClassicUnitTableRegion.BASE + FAILING_UNIT_FIELD));
    }

    @Test
    void is_write_ignored_should_return_whether_a_dword_write_leaves_the_byte_unchanged() {
        ClassicAddressSpace space = createSpace();
        int liveKeys = ClassicKeyStateRegion.BASE + LIVE_KEYS_OFFSET;

        space.add(new ClassicStorageRegion(SEARCH_BASE, Integer.BYTES + 1));
        space.add(new ClassicKeyStateRegion(new LocalKeyStates()));

        Assertions.assertTrue(space.isWriteIgnored(GRP_TABLE + 1));
        Assertions.assertFalse(space.isWriteIgnored(UNOBSERVED_STORAGE));
        Assertions.assertFalse(space.isWriteIgnored(SEARCH_BASE + Integer.BYTES));
        Assertions.assertTrue(space.isWriteIgnored(SEARCH_BASE + Integer.BYTES + 1), "the byte lies after the end of its region");
        Assertions.assertFalse(space.isWriteIgnored(liveKeys - 1));
        Assertions.assertTrue(space.isWriteIgnored(liveKeys));
        Assertions.assertTrue(space.isWriteIgnored(liveKeys + LIVE_KEYS_SIZE - 1));
        Assertions.assertFalse(space.isWriteIgnored(liveKeys + LIVE_KEYS_SIZE));
    }

    @Test
    void create_message_should_name_the_address() {
        for (ClassicMemoryRefusal refusal : ClassicMemoryRefusal.values()) {
            Assertions.assertTrue(refusal.createMessage(0x9ABCDEF0).contains("0x9ABCDEF0"));
        }
    }
}
