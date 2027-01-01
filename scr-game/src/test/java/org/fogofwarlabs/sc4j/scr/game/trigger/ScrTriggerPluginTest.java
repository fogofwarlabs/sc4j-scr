package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrTriggerPlugin;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicDynamicRegionsUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Checks the order and the number of the calls that a trigger plugin receives: in a game without EUD triggers, in the evaluation of the classic
 * trigger lists with records in the map strings, and for waiting actions.
 */
final class ScrTriggerPluginTest {
    private static final int FRAME_DURATION = GameSpeed.FASTEST_DURATION;
    /**
     * The replay mode argument while replaying, and the local player of a replay observer.
     */
    private static final int REPLAY_GAME = 1;
    private static final int REPLAY_OBSERVER = 8;

    private static final int FIRST_PLAYER = 0;
    private static final int SECOND_PLAYER = 1;

    private static final int STRINGS_SIZE = 0x4000;
    /**
     * The offsets of two list nodes and of a result DWORD in the map strings.
     */
    private static final int FIRST_LINK = 0x100;
    private static final int SECOND_LINK = 0x1000;
    private static final int RESULT = 0x3000;

    private static final int UNHANDLED_ACTION = TriggerActionIds.FIRST_WITHOUT_HANDLER;

    private static @NotNull ScrTriggerContext createContext(byte @NotNull [] records, @NotNull ScrTriggerPlugin @NotNull ... plugins) {
        int[] types = new int[PlayerTable.PLAYER_SLOTS];

        types[FIRST_PLAYER]  = PlayerTypes.HUMAN;
        types[SECOND_PLAYER] = PlayerTypes.HUMAN;

        ScrTriggerContext context = new ScrTriggerContext();

        context.initializeClassicPlayerRecords(TriggerPlayerScenario.createPlayers(types, new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]));
        context.loadRecords(records);
        context.initializeEvaluation(PlayerProgressTestUtils.createUnitAccounting(), new PlayerRelations(types, false, false, false),
                                     new int[]{0, 0, 0, 0, REPLAY_OBSERVER});

        context.triggerPlugins = plugins;

        return context;
    }

    private static @NotNull ByteBuffer createRecord(byte @NotNull [] records, int index, int condition, int owner) {
        ByteBuffer record = TriggerRecordScenario.createRecord(records, index);

        record.put(TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) condition);
        record.put(TriggerRecordCodec.OWNERS_OFFSET + owner, (byte) 1);

        return record;
    }

    private static int getActionOffset(int action) {
        return TriggerRecordCodec.ACTIONS_OFFSET + action * TriggerRecordCodec.ACTION_SIZE;
    }

    private static void putAction(@NotNull ByteBuffer record, int action, int type) {
        record.put(getActionOffset(action) + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) type);
    }

    private static void putDisabledAction(@NotNull ByteBuffer record, int action, int type) {
        putAction(record, action, type);
        record.put(getActionOffset(action) + TriggerRecordCodec.ACTION_FLAGS_FIELD, (byte) TriggerFlags.ACTION_DISABLED);
    }

    private static void putWait(@NotNull ByteBuffer record, int action) {
        putAction(record, action, TriggerActionIds.WAIT);
        record.putInt(getActionOffset(action) + TriggerRecordCodec.ACTION_DURATION_FIELD, FRAME_DURATION);
    }

    private static void putSetDword(@NotNull ByteBuffer record, int action, int address, int value) {
        int offset = getActionOffset(action);

        putAction(record, action, TriggerActionIds.SET_DEATHS);
        record.putInt(offset + TriggerRecordCodec.ACTION_PLAYER_FIELD, (address - ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES);
        record.putInt(offset + TriggerRecordCodec.ACTION_SECONDARY_FIELD, value);
        record.put(offset + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) TriggerModifiers.SET_TO);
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

    private static @NotNull String formatTrigger(int player, int triggerIndex) {
        return RecordingTriggerPlugin.formatTrigger(player, triggerIndex, 0);
    }

    private static @NotNull String formatAction(int actionIndex, int actionType) {
        return RecordingTriggerPlugin.formatAction(actionIndex, actionType);
    }

    /**
     * Creates the records of three triggers of the first player and one of the second: a preserved one with a disabled action, one whose condition
     * never holds, one that runs once, and the one of the second player.
     */
    private static byte @NotNull [] createPlainRecords() {
        byte[] records = new byte[4 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer preserved = createRecord(records, 0, TriggerConditionIds.ALWAYS, FIRST_PLAYER);
        ByteBuffer never = createRecord(records, 1, TriggerConditionIds.NEVER, FIRST_PLAYER);
        ByteBuffer once = createRecord(records, 2, TriggerConditionIds.ALWAYS, FIRST_PLAYER);
        ByteBuffer other = createRecord(records, 3, TriggerConditionIds.ALWAYS, SECOND_PLAYER);

        putAction(preserved, 0, TriggerActionIds.SET_RESOURCES);
        putDisabledAction(preserved, 1, TriggerActionIds.SET_RESOURCES);
        putAction(preserved, 2, UNHANDLED_ACTION);
        putAction(preserved, 3, TriggerActionIds.PRESERVE_TRIGGER);

        putAction(never, 0, TriggerActionIds.SET_RESOURCES);
        putAction(once, 0, TriggerActionIds.SET_SWITCH);
        putAction(other, 0, TriggerActionIds.PRESERVE_TRIGGER);

        return records;
    }


    @Test
    void each_evaluation_reports_every_trigger_and_every_executed_action_once_in_order() {
        RecordingTriggerPlugin plugin = new RecordingTriggerPlugin();
        ScrTriggerContext context = createContext(createPlainRecords(), plugin);

        runPass(context);

        Assertions.assertEquals(List.of(formatTrigger(FIRST_PLAYER, 0),
                                        formatAction(0, TriggerActionIds.SET_RESOURCES), formatAction(2, UNHANDLED_ACTION), formatAction(3, TriggerActionIds.PRESERVE_TRIGGER),
                                        formatTrigger(FIRST_PLAYER, 1),
                                        formatTrigger(FIRST_PLAYER, 2), formatAction(0, TriggerActionIds.SET_SWITCH),
                                        formatTrigger(SECOND_PLAYER, 0), formatAction(0, TriggerActionIds.PRESERVE_TRIGGER)),
                                plugin.takeCalls());

        runPass(context);

        Assertions.assertEquals(List.of(formatTrigger(FIRST_PLAYER, 0),
                                        formatAction(0, TriggerActionIds.SET_RESOURCES), formatAction(2, UNHANDLED_ACTION), formatAction(3, TriggerActionIds.PRESERVE_TRIGGER),
                                        formatTrigger(FIRST_PLAYER, 1),
                                        formatTrigger(FIRST_PLAYER, 2),
                                        formatTrigger(SECOND_PLAYER, 0), formatAction(0, TriggerActionIds.PRESERVE_TRIGGER)),
                                plugin.takeCalls(),
                                "the trigger that ran once is disabled and still reached");
    }

    @Test
    void every_plugin_is_called_and_the_state_hash_is_the_same_with_and_without_plugins() {
        RecordingTriggerPlugin first = new RecordingTriggerPlugin();
        RecordingTriggerPlugin second = new RecordingTriggerPlugin();
        ScrTriggerContext observed = createContext(createPlainRecords(), first, second);
        ScrTriggerContext plain = createContext(createPlainRecords());

        runPass(observed);
        runPass(plain);

        List<String> calls = first.takeCalls();

        Assertions.assertFalse(calls.isEmpty());
        Assertions.assertEquals(calls, second.takeCalls());
        Assertions.assertEquals(StateHashTestUtils.compute(plain::contributeStateHash, StateScope.SHARED),
                                StateHashTestUtils.compute(observed::contributeStateHash, StateScope.SHARED));
    }

    @Test
    void a_waiting_action_is_reported_once_when_its_wait_ends() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer record = createRecord(records, 0, TriggerConditionIds.ALWAYS, FIRST_PLAYER);

        putAction(record, 0, TriggerActionIds.SET_SWITCH);
        putWait(record, 1);
        putAction(record, 2, TriggerActionIds.SET_RESOURCES);

        RecordingTriggerPlugin plugin = new RecordingTriggerPlugin();
        ScrTriggerContext context = createContext(records, plugin);

        runPass(context);

        Assertions.assertTrue(context.isWaiting(FIRST_PLAYER));
        Assertions.assertEquals(List.of(formatTrigger(FIRST_PLAYER, 0), formatAction(0, TriggerActionIds.SET_SWITCH)), plugin.takeCalls());

        runPass(context);

        Assertions.assertFalse(context.isWaiting(FIRST_PLAYER));
        Assertions.assertEquals(List.of(formatTrigger(FIRST_PLAYER, 0), formatAction(1, TriggerActionIds.WAIT), formatAction(2, TriggerActionIds.SET_RESOURCES)),
                                plugin.takeCalls());

        runPass(context);

        Assertions.assertEquals(List.of(formatTrigger(FIRST_PLAYER, 0)), plugin.takeCalls());
    }

    /**
     * The only trigger of the map links the list of the player to two records in the map strings. Both records run over their bytes.
     */
    @Test
    void the_evaluation_of_the_classic_lists_reports_the_addresses_of_the_triggers() {
        byte[] strings = new byte[STRINGS_SIZE];
        ByteBuffer section = ByteBuffer.wrap(strings).order(ByteOrder.LITTLE_ENDIAN);
        int base = ClassicDynamicRegionsUtils.STRING_SECTION_BASE;
        int firstAddress = base + FIRST_LINK + ClassicTriggerMirror.RECORD_OFFSET;
        int secondAddress = base + SECOND_LINK + ClassicTriggerMirror.RECORD_OFFSET;
        ByteBuffer once = TriggerRecordScenario.createRecordAt(strings, FIRST_LINK + ClassicTriggerMirror.RECORD_OFFSET);
        ByteBuffer preserved = TriggerRecordScenario.createRecordAt(strings, SECOND_LINK + ClassicTriggerMirror.RECORD_OFFSET);

        section.putInt(FIRST_LINK + Integer.BYTES, base + SECOND_LINK);

        once.put(TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) TriggerConditionIds.ALWAYS);
        putSetDword(once, 0, base + RESULT, 1);

        preserved.put(TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) TriggerConditionIds.ALWAYS);
        putSetDword(preserved, 0, base + RESULT, 2);
        putDisabledAction(preserved, 1, TriggerActionIds.SET_DEATHS);
        putAction(preserved, 2, UNHANDLED_ACTION);
        putAction(preserved, 3, TriggerActionIds.PRESERVE_TRIGGER);

        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer node = createRecord(records, 0, TriggerConditionIds.ALWAYS, FIRST_PLAYER);
        int nodeBase = ClassicDynamicRegionsUtils.getFirstTriggerNodeBase(STRINGS_SIZE);
        int nodeAddress = nodeBase + ClassicTriggerMirror.RECORD_OFFSET;

        putSetDword(node, 0, nodeBase + Integer.BYTES, base + FIRST_LINK);

        RecordingTriggerPlugin plugin = new RecordingTriggerPlugin();
        ScrTriggerContext context = createContext(records, plugin);
        MapStringSection stringSection = new MapStringSection(strings, false);
        UnitAccounting accounting = PlayerProgressTestUtils.createUnitAccounting();
        ClassicAddressSpace space = ClassicAddressSpace.create(context, accounting.getScores(), accounting, null, new MessageLines());

        space.addAll(ClassicDynamicRegionsUtils.create(stringSection));
        space.addAll(context.getClassicTriggerRegions(nodeBase));
        context.setExtendedDeathsOperations(space);

        runPass(context);

        Assertions.assertEquals(2, stringSection.readDword(RESULT));
        Assertions.assertEquals(List.of(RecordingTriggerPlugin.formatTrigger(FIRST_PLAYER, 0, nodeAddress), formatAction(0, TriggerActionIds.SET_DEATHS),
                                        RecordingTriggerPlugin.formatTrigger(FIRST_PLAYER, 1, firstAddress), formatAction(0, TriggerActionIds.SET_DEATHS),
                                        RecordingTriggerPlugin.formatTrigger(FIRST_PLAYER, 2, secondAddress),
                                        formatAction(0, TriggerActionIds.SET_DEATHS), formatAction(2, UNHANDLED_ACTION), formatAction(3, TriggerActionIds.PRESERVE_TRIGGER)),
                                plugin.takeCalls());

        // The next pass finds the records at the positions of the last one.
        runPass(context);

        Assertions.assertEquals(List.of(RecordingTriggerPlugin.formatTrigger(FIRST_PLAYER, 0, nodeAddress),
                                        RecordingTriggerPlugin.formatTrigger(FIRST_PLAYER, 1, firstAddress),
                                        RecordingTriggerPlugin.formatTrigger(FIRST_PLAYER, 2, secondAddress),
                                        formatAction(0, TriggerActionIds.SET_DEATHS), formatAction(2, UNHANDLED_ACTION), formatAction(3, TriggerActionIds.PRESERVE_TRIGGER)),
                                plugin.takeCalls());
    }
}
