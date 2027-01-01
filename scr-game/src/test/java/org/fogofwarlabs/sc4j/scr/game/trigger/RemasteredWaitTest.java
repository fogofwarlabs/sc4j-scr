package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.MemoryLayout;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicHostValueRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Checks Wait actions of current players past player 7, whose waiting byte and wait DWORD lie in the memory of StarCraft: Remastered.
 */
final class RemasteredWaitTest {
    private static final int FRAME_DURATION = GameSpeed.FASTEST_DURATION;
    /**
     * The replay mode argument while replaying, and the local player of a replay observer.
     */
    private static final int REPLAY_GAME = 1;
    private static final int REPLAY_OBSERVER = 8;

    private static final int OWNER = 0;
    private static final int OTHER_PLAYER = 2;
    /**
     * The Set Deaths player of unit type {@code 0} that addresses the current-player DWORD.
     */
    private static final int CURRENT_PLAYER_DEATHS = 203155;

    /**
     * A player whose waiting byte and wait DWORD are storage in both layouts, and the player whose wait DWORD covers this waiting byte.
     */
    private static final int STORAGE_PLAYER = 0x2000;
    private static final int CLEARING_PLAYER = 0x7FE;

    /**
     * The player whose wait DWORD is the first text colour of {@link MemoryLayout#X86}, and the players whose wait DWORDs cover the waiting byte
     * of the player before them.
     */
    private static final int X86_TEXT_PLAYER = 0x4BBD;
    private static final int @NotNull [] X86_TEXT_CHAIN = {0x12ED, 0x4B9, 0x12C, 0x49, 0x10};
    private static final long @NotNull [] X86_TEXT_CHAIN_WAITING = {0xDB99F9L, 0xDB8BC5L, 0xDB8838L, 0xDB8755L, 0xDB871CL};

    /**
     * A player whose wait DWORD is a text colour of {@link MemoryLayout#X64} and whose waiting byte lies in the Storm crypt table.
     */
    private static final int X64_TEXT_PLAYER = 0x4DD2;
    /**
     * The player whose wait DWORD is the first palette colour of {@link MemoryLayout#X86}, before the trigger globals.
     */
    private static final int X86_PALETTE_PLAYER = -0x83DAB;
    /**
     * A player whose waiting byte is storage of {@link MemoryLayout#X64} and whose wait DWORD lies past the image.
     */
    private static final int X64_PAST_IMAGE_PLAYER = 0x100000;

    /**
     * The player whose waiting byte is a byte of the wait DWORDs and whose wait DWORD is the current-record pointer.
     */
    private static final int CURRENT_RECORD_PLAYER = 10;

    private static final int FIRST_VALUE = 0x00112233;
    private static final int SECOND_VALUE = 0x00445566;
    private static final int MINERALS = 50;
    private static final int GRAY_STEP = 0x010101;

    /**
     * The snapshot part of a trigger context ({@link ScrTriggerContext#writeSnapshot}).
     */
    private static final class ContextPart implements SnapshotContributor {
        private final @NotNull ScrTriggerContext context;

        private ContextPart(@NotNull ScrTriggerContext context) {
            this.context = context;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.context.writeSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.context.readSnapshot(reader);
        }
    }

    private static @NotNull ScrTriggerContext createContext(@NotNull MemoryLayout layout, @NotNull ColorTables colors, byte @NotNull [] records) {
        int[] types = new int[PlayerTable.PLAYER_SLOTS];

        types[OWNER] = PlayerTypes.HUMAN;

        Player[] players = TriggerPlayerScenario.createPlayers(types, new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]);
        ScrTriggerContext context = new ScrTriggerContext(layout, colors);

        context.initializeClassicPlayerRecords(players);
        context.loadRecords(records);
        context.initializeEvaluation(PlayerProgressTestUtils.createUnitAccounting(), new PlayerRelations(types, false, false, false),
                                     new int[]{0, 0, 0, 0, REPLAY_OBSERVER});

        ClassicAddressSpace space = ClassicAddressSpace.create(context, PlayerProgressTestUtils.createPlayerScores(), null, null, new MessageLines());

        space.add(ClassicHostValueRegion.createCurrentPlayerRegion(context));
        context.setExtendedDeathsOperations(space);

        return context;
    }

    private static @NotNull ScrTriggerContext createContext(@NotNull MemoryLayout layout, byte @NotNull [] records) {
        return createContext(layout, new ColorTables(), records);
    }

    private static @NotNull ScrTriggerContext createContext(@NotNull MemoryLayout layout) {
        return createContext(layout, new byte[0]);
    }

    /**
     * Creates colour tables whose palette entries are grays of their own index.
     */
    private static @NotNull ColorTables createGrayColors() {
        ColorTables colors = new ColorTables();

        for (int index = 0; index < ColorTables.PALETTE_ENTRIES; index++) {
            colors.setPaletteDword(index, index * GRAY_STEP);
        }

        return colors;
    }

    private static @NotNull ByteBuffer createOwnerRecord(byte @NotNull [] records) {
        ByteBuffer record = TriggerRecordScenario.createRecord(records, 0);

        record.put(TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) TriggerConditionIds.ALWAYS);
        record.put(TriggerRecordCodec.OWNERS_OFFSET + OWNER, (byte) 1);

        return record;
    }

    /**
     * Encodes a Set Deaths that stores the current-player DWORD and a Wait.
     *
     * @param record   the record
     * @param action   the index of the first of the two actions
     * @param player   the current player of the Wait
     * @param duration the duration DWORD of the Wait
     * @return the index of the action after them
     */
    private static int putWaitOf(@NotNull ByteBuffer record, int action, int player, int duration) {
        int setPlayer = TriggerRecordCodec.ACTIONS_OFFSET + action * TriggerRecordCodec.ACTION_SIZE;
        int wait = setPlayer + TriggerRecordCodec.ACTION_SIZE;

        record.putInt(setPlayer + TriggerRecordCodec.ACTION_PLAYER_FIELD, CURRENT_PLAYER_DEATHS);
        record.putInt(setPlayer + TriggerRecordCodec.ACTION_SECONDARY_FIELD, player);
        record.put(setPlayer + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.SET_DEATHS);
        record.put(setPlayer + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) TriggerModifiers.SET_TO);

        record.putInt(wait + TriggerRecordCodec.ACTION_DURATION_FIELD, duration);
        record.put(wait + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.WAIT);

        return action + 2;
    }

    private static void putSetMinerals(@NotNull ByteBuffer record, int action) {
        int setMinerals = TriggerRecordCodec.ACTIONS_OFFSET + action * TriggerRecordCodec.ACTION_SIZE;

        record.putInt(setMinerals + TriggerRecordCodec.ACTION_PLAYER_FIELD, OWNER);
        record.putInt(setMinerals + TriggerRecordCodec.ACTION_SECONDARY_FIELD, MINERALS);
        record.put(setMinerals + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.SET_RESOURCES);
        record.put(setMinerals + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) TriggerModifiers.SET_TO);
    }

    /**
     * Advances trigger evaluation through its next execution pass.
     *
     * @param context the trigger context
     */
    private static void runPass(@NotNull ScrTriggerContext context) {
        do {
            ScrTriggerSystem.update(context, FRAME_DURATION, REPLAY_GAME, 0, 0);
        } while (context.getCycleCountdown() != ScrTriggerContext.CYCLE_COUNTDOWN_RELOAD);
    }


    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void wait_actions_write_block_clear_and_write_again(@NotNull MemoryLayout layout) {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer record = createOwnerRecord(records);
        int action = putWaitOf(record, 0, STORAGE_PLAYER, FIRST_VALUE);

        action = putWaitOf(record, action, STORAGE_PLAYER, FRAME_DURATION);
        action = putWaitOf(record, action, CLEARING_PLAYER, 0);
        action = putWaitOf(record, action, STORAGE_PLAYER, SECOND_VALUE);

        putSetMinerals(record, action);

        ScrTriggerContext context = createContext(layout, records);
        Player owner = context.requirePlayer(OWNER);

        runPass(context);

        Assertions.assertTrue(context.isWaiting(STORAGE_PLAYER));
        Assertions.assertEquals(FIRST_VALUE, context.getWaitTimer(STORAGE_PLAYER));
        Assertions.assertFalse(context.isWaiting(OWNER));

        runPass(context);

        Assertions.assertEquals(FIRST_VALUE, context.getWaitTimer(STORAGE_PLAYER), "The waiting byte blocks the second Wait.");
        Assertions.assertFalse(context.isWaiting(OWNER));

        runPass(context);

        Assertions.assertTrue(context.isWaiting(OWNER), "The blocked Wait starts for the owner in the next pass.");
        Assertions.assertEquals(FRAME_DURATION, context.getWaitTimer(OWNER));

        runPass(context);

        Assertions.assertFalse(context.isWaiting(OWNER));
        Assertions.assertFalse(context.isWaiting(STORAGE_PLAYER), "The wait DWORD of the clearing player covers the waiting byte.");
        Assertions.assertTrue(context.isWaiting(CLEARING_PLAYER));
        Assertions.assertEquals(FIRST_VALUE, context.getWaitTimer(STORAGE_PLAYER));
        Assertions.assertEquals(0, owner.getMinerals());

        runPass(context);

        Assertions.assertTrue(context.isWaiting(STORAGE_PLAYER));
        Assertions.assertEquals(SECOND_VALUE, context.getWaitTimer(STORAGE_PLAYER));

        runPass(context);

        Assertions.assertEquals(MINERALS, owner.getMinerals());
    }

    @Test
    void the_waiting_bytes_of_an_x86_text_colour_are_cleared_down_to_the_timer_of_player_2() {
        ColorTables colors = createGrayColors();
        ScrTriggerContext context = createContext(MemoryLayout.X86, colors, new byte[0]);
        MemoryLayout layout = MemoryLayout.X86;

        Assertions.assertTrue(context.isWaiting(X86_TEXT_PLAYER), "The Storm crypt table blocks the first write.");

        context.beginWait(X86_TEXT_CHAIN[0], 0);

        Assertions.assertFalse(context.isWaiting(X86_TEXT_PLAYER));

        context.beginWait(X86_TEXT_PLAYER, FIRST_VALUE);

        for (int index = 1; index < X86_TEXT_CHAIN.length; index++) {
            int player = X86_TEXT_CHAIN[index];

            Assertions.assertEquals(X86_TEXT_CHAIN_WAITING[index], layout.getElementAddress(layout.getWaitingAddress(), player, Byte.BYTES));
            Assertions.assertTrue(context.isWaiting(X86_TEXT_CHAIN[index - 1]));
            Assertions.assertFalse(context.isWaiting(player));

            context.beginWait(player, 0);

            Assertions.assertFalse(context.isWaiting(X86_TEXT_CHAIN[index - 1]));
        }

        Assertions.assertEquals(colors.getPaletteColor(FIRST_VALUE >>> Byte.SIZE), colors.getTextColor(0));
        Assertions.assertEquals(1, context.getWaitTimer(OTHER_PLAYER));
        Assertions.assertFalse(context.isWaiting(OTHER_PLAYER));
    }

    @Test
    void the_crypt_table_turns_an_x64_wait_into_a_wait_of_the_owner() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putWaitOf(createOwnerRecord(records), 0, X64_TEXT_PLAYER, FIRST_VALUE);

        ColorTables colors = createGrayColors();
        ScrTriggerContext context = createContext(MemoryLayout.X64, colors, records);

        runPass(context);

        Assertions.assertFalse(context.isWaiting(OWNER));

        runPass(context);

        Assertions.assertTrue(context.isWaiting(OWNER));
        Assertions.assertEquals(FIRST_VALUE, context.getWaitTimer(OWNER));
        Assertions.assertEquals(0, colors.getTableChangeCount());
    }

    @Test
    void only_x86_reaches_memory_before_the_trigger_globals() {
        ColorTables colors = new ColorTables();
        ScrTriggerContext x86 = createContext(MemoryLayout.X86, colors, new byte[0]);
        ScrTriggerContext x64 = createContext(MemoryLayout.X64);

        x86.beginWait(X86_PALETTE_PLAYER, FIRST_VALUE);

        Assertions.assertEquals(FIRST_VALUE, colors.getPaletteDword(0));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> x64.isWaiting(X86_PALETTE_PLAYER));
    }

    @Test
    void a_colour_written_by_a_wait_changes_no_hash() {
        ScrTriggerContext first = createContext(MemoryLayout.X86);
        ScrTriggerContext second = createContext(MemoryLayout.X86);

        first.beginWait(X86_PALETTE_PLAYER, FIRST_VALUE);
        second.beginWait(X86_PALETTE_PLAYER, SECOND_VALUE);

        Assertions.assertEquals(StateHashTestUtils.compute(first::contributeStateHash, StateScope.SHARED),
                                StateHashTestUtils.compute(second::contributeStateHash, StateScope.SHARED));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> first.getWaitTimer(X86_PALETTE_PLAYER));
    }

    @Test
    void a_refused_wait_writes_nothing() {
        ScrTriggerContext context = createContext(MemoryLayout.X64);
        long hash = StateHashTestUtils.compute(context::contributeStateHash, StateScope.SHARED);

        Assertions.assertFalse(context.isWaiting(X64_PAST_IMAGE_PLAYER));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> context.beginWait(X64_PAST_IMAGE_PLAYER, FIRST_VALUE));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> context.beginWait(CURRENT_RECORD_PLAYER, FIRST_VALUE));
        Assertions.assertEquals(hash, StateHashTestUtils.compute(context::contributeStateHash, StateScope.SHARED));
    }

    @Test
    void the_layouts_have_equal_hashes_and_snapshots_until_a_trigger_reaches_the_storage() throws IOException {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer record = createOwnerRecord(records);

        putSetMinerals(record, putWaitOf(record, 0, OWNER, FRAME_DURATION));

        ScrTriggerContext x86 = createContext(MemoryLayout.X86, records);
        ScrTriggerContext x64 = createContext(MemoryLayout.X64, records);

        runPass(x86);
        runPass(x64);

        Assertions.assertTrue(x86.isWaiting(OWNER));
        Assertions.assertEquals(StateHashTestUtils.compute(x86::contributeStateHash, StateScope.SHARED),
                                StateHashTestUtils.compute(x64::contributeStateHash, StateScope.SHARED));
        Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(new ContextPart(x86)),
                                     SystemSnapshotScenario.captureSnapshot(new ContextPart(x64)));

        long hash = StateHashTestUtils.compute(x86::contributeStateHash, StateScope.SHARED);

        x86.beginWait(STORAGE_PLAYER, FIRST_VALUE);

        Assertions.assertNotEquals(hash, StateHashTestUtils.compute(x86::contributeStateHash, StateScope.SHARED));
        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(new ContextPart(x86), new ContextPart(x64)));

        ScrTriggerContext restored = createContext(MemoryLayout.X86, records);

        SystemSnapshotScenario.copySnapshot(new ContextPart(x86), new ContextPart(restored));

        Assertions.assertEquals(FIRST_VALUE, restored.getWaitTimer(STORAGE_PLAYER));
        Assertions.assertTrue(restored.isWaiting(STORAGE_PLAYER));
        Assertions.assertEquals(StateHashTestUtils.compute(x86::contributeStateHash, StateScope.SHARED),
                                StateHashTestUtils.compute(restored::contributeStateHash, StateScope.SHARED));
    }
}
