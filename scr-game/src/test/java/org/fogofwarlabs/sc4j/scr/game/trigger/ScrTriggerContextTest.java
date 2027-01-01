package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.state.StateHashParts;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.fogofwarlabs.sc4j.engine.trigger.action.PauseTimerAction;
import org.fogofwarlabs.sc4j.engine.trigger.action.SetTimerAction;
import org.fogofwarlabs.sc4j.engine.trigger.condition.TimerCondition;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.map.MapLocations;
import org.fogofwarlabs.sc4j.scr.game.player.*;
import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicDynamicRegionsUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.GameStructureView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Checks the active-player walk, the classic trigger lists, the count-cache memory, the engine trigger terms, the location load, the saved
 * trigger section and the state hash of {@link ScrTriggerContext}.
 * <p>
 * The count-cache memory after the all-units type counts (unit type {@code 228}) and the classic list heads are EUD-visible, so their layout
 * is the contract: the count-cache state packs the preparation flag and the prepared location ({@code flag | location << 8}), and the list
 * heads hold link DWORDs.
 * <p>
 * The state hash changes with every shared value and leaves out the values that follow the local player. A breakdown names the parts of the held
 * state in a fixed order.
 */
final class ScrTriggerContextTest {
    private static final int EMPTY_TYPE = ScrUnitIds.NONE;

    private static final int COUNTDOWN_SECONDS = 90;

    /**
     * The player whose all-units count of type {@code 228} is the count-cache state.
     */
    private static final int STATE_PLAYER = 0;
    /**
     * The player whose all-units count of type {@code 228} is the gap bytes after the count-cache state.
     */
    private static final int GAP_PLAYER = 2;
    /**
     * The player whose all-units count of type {@code 228} is the all-units count of the Marine.
     */
    private static final int MARINE_PLAYER = 1;
    /**
     * The units of type {@code 228} the test adds for {@link #GAP_PLAYER}.
     */
    private static final int GAP_UNIT_COUNT = 2;

    private static final int PREPARATION_FLAG = 2;
    private static final int PREPARED_LOCATION = 5;
    /**
     * The shift of the prepared location in the count-cache state, the BYTE after the preparation flag.
     */
    private static final int PREPARED_LOCATION_SHIFT = Byte.SIZE;

    private static final int COMPLETED_COUNT = 4;

    /*
     * The active-player walk fixtures: eight humans; a team network game names leaders for forces 1, 2 and 4.
     */
    private static final int FIRST_LEADER = 5;
    private static final int SECOND_LEADER = 1;
    private static final int FOURTH_LEADER = 3;
    private static final int WRITTEN_LEADER = 6;
    private static final int NO_LEADER = -1;
    private static final int DEFEATED_PLAYER = SECOND_LEADER;
    /**
     * The walk result after the last active player: the number of playable slots.
     */
    private static final int WALK_END = 8;
    /**
     * The active players of the slot walk when {@link #DEFEATED_PLAYER} is out of the game.
     */
    private static final int @NotNull [] SLOTS_WITHOUT_DEFEATED_PLAYER = {0, 2, 3, 4, 5, 6, 7};

    /**
     * The offset of the first node's link address in a classic list head.
     */
    private static final int FIRST_LINK_OFFSET = 2 * Integer.BYTES;

    /*
     * The first record of the short MRGN section the location load copies.
     */
    private static final int LOCATION_LEFT = 32;
    private static final int LOCATION_TOP = 64;
    private static final int LOCATION_RIGHT = 95;
    private static final int LOCATION_BOTTOM = 127;
    private static final int LOCATION_STRING = 3;
    private static final int LOCATION_ELEVATION = 0x8;

    /*
     * The saved trigger records fixtures: a trigger of all players and a trigger of one player with a marked condition amount, and an
     * initially-active byte of player 0 that no player binding sets.
     */
    private static final int SAVED_RECORD_TRIGGERS = 2;
    private static final int SAVED_RECORD_PLAYER = 6;
    private static final byte SAVED_RECORD_MARK = 0x5A;
    private static final int SAVED_INITIALLY_ACTIVE = 0x7E;

    /*
     * The state hash fixtures: a player of the upper mission objectives, a map string, gap bytes of the count cache, a classic address, the
     * classic address of the storage region of the hashed address space, the player whose pending result byte in the trigger globals is the
     * initially active byte of player 0 and the local player of another machine.
     */
    private static final int UPPER_OBJECTIVES_PLAYER = 9;
    private static final int MAP_STRING = 7;
    private static final int COUNT_CACHE_GAP = 0x10000;
    private static final int FAILURE_ADDRESS = 0x500000;
    private static final int STORAGE_BASE = 0x00590000;
    private static final int INITIALLY_ACTIVE_RESULT_PLAYER = 48;
    private static final int OTHER_LOCAL_PLAYER = 3;

    /**
     * The names of the state hash parts of a new context.
     */
    private static final @NotNull List<@NotNull String> EMPTY_STATE_HASH_PARTS = List.of(
            "scheduling", "leaderboard", "evaluation", "players", "controls", "objectives", "locations", "extended deaths", "empty trigger"
    );
    /**
     * The names of the state hash parts of a context with records, the classic trigger lists, an address space and the fallback record.
     */
    private static final @NotNull List<@NotNull String> STATE_HASH_PARTS = List.of(
            "scheduling", "leaderboard", "evaluation", "players",
            "records 0", "records 1", "records 2", "records 3",
            "records 4", "records 5", "records 6", "records 7",
            "controls", "objectives", "locations", "extended deaths",
            "mirror", "region 00590000 ClassicStorageRegion", "empty trigger"
    );


    private static @NotNull Player @NotNull [] createHumans() {
        int[] types = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        Arrays.fill(types, PlayerTypes.HUMAN);

        return TriggerPlayerScenario.createPlayers(types, new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]);
    }

    /**
     * Creates a {@link ScrTriggerContext} instance with running records of two team leaders, the classic trigger lists, changed scheduling,
     * control, objective, location and EUD failure state, an address space with one storage region and the fallback record.
     *
     * @return the created {@link ScrTriggerContext} instance
     */
    private static @NotNull ScrTriggerContext createHashedContext() {
        ScrTriggerContext context = new ScrTriggerContext();
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ClassicAddressSpace space = new ClassicAddressSpace();

        records[TriggerRecordCodec.OWNERS_OFFSET + FIRST_LEADER]  = 1;
        records[TriggerRecordCodec.OWNERS_OFFSET + SECOND_LEADER] = 1;

        context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER});
        context.initializeClassicPlayerRecords(createHumans());
        context.loadRecords(records);
        context.getClassicTriggerRegions(ClassicDynamicRegionsUtils.getFirstTriggerNodeBase(0));
        context.modifyCountdownTimer(TriggerModifiers.SET_TO, COUNTDOWN_SECONDS);
        context.setMissionObjectivesStringIndex(UPPER_OBJECTIVES_PLAYER, MAP_STRING);
        context.getLocation(0).setStringIndex(MAP_STRING);
        context.requireFallbackTrigger();

        context.preparedLocation  = PREPARED_LOCATION;
        context.eudFailureAddress = FAILURE_ADDRESS;

        space.add(new ClassicStorageRegion(STORAGE_BASE, Integer.BYTES));
        space.writeDword(STORAGE_BASE, FAILURE_ADDRESS);
        context.setExtendedDeathsOperations(space);

        return context;
    }

    /**
     * Collects the names of the parts of the shared state hash breakdown of a context.
     *
     * @param context the context
     * @return the name of every part, in breakdown order
     */
    private static @NotNull List<@NotNull String> createStateHashPartNames(@NotNull ScrTriggerContext context) {
        StateHashParts parts = new StateHashParts(0, StateScope.SHARED);

        context.contributeStateHashParts(parts);

        return parts.createBreakdown(0).getNames();
    }


    @Test
    void get_next_walk_position_should_walk_the_team_leaders_in_force_order() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER});
        context.initializeClassicPlayerRecords(createHumans());

        Assertions.assertEquals(0, context.getNextWalkPosition(ScrTriggerContext.WALK_START));
        Assertions.assertEquals(1, context.getNextWalkPosition(0));
        Assertions.assertEquals(3, context.getNextWalkPosition(1), "A force without a leader is skipped.");
        Assertions.assertEquals(WALK_END, context.getNextWalkPosition(3));
        Assertions.assertEquals(FIRST_LEADER, context.getWalkPlayer(0));
        Assertions.assertEquals(SECOND_LEADER, context.getWalkPlayer(1));
        Assertions.assertEquals(FOURTH_LEADER, context.getWalkPlayer(3));
    }

    @Test
    void get_next_walk_position_should_keep_its_position_when_the_walk_changes() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER});
        context.initializeClassicPlayerRecords(createHumans());
        context.setTeamWalk(false);

        Assertions.assertEquals(1, context.getNextWalkPosition(0));

        context.setTeamWalk(true);

        Assertions.assertEquals(3, context.getNextWalkPosition(1), "The walk goes on with the force after the second one.");

        context.setTeamWalk(false);

        Assertions.assertEquals(4, context.getNextWalkPosition(3), "The walk goes on with the slot after slot 3.");

        context.setTeamWalk(true);

        Assertions.assertEquals(WALK_END, context.getNextWalkPosition(4), "No force follows position 4.");
    }

    @Test
    void get_active_players_should_skip_players_out_of_the_game_with_and_without_team_leaders() {
        Player[] players = createHumans();
        ScrTriggerContext slots = new ScrTriggerContext();
        ScrTriggerContext leaders = new ScrTriggerContext();

        players[DEFEATED_PLAYER].setVictoryState(Player.VICTORY_STATE_DEFEATED);
        slots.initializeClassicPlayerRecords(players);
        leaders.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER});
        leaders.initializeClassicPlayerRecords(players);

        Assertions.assertArrayEquals(SLOTS_WITHOUT_DEFEATED_PLAYER, slots.getActivePlayers());
        Assertions.assertArrayEquals(new int[]{FIRST_LEADER, FOURTH_LEADER}, leaders.getActivePlayers());
    }

    @Test
    void get_active_players_should_visit_a_repeated_leader_once_for_each_of_its_forces() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.setTeamLeaders(new int[]{FIRST_LEADER, FIRST_LEADER, SECOND_LEADER, FIRST_LEADER});
        context.initializeClassicPlayerRecords(createHumans());

        Assertions.assertArrayEquals(new int[]{FIRST_LEADER, FIRST_LEADER, SECOND_LEADER, FIRST_LEADER}, context.getActivePlayers());
    }

    @Test
    void set_team_walk_should_end_the_walk_of_the_leaders_and_start_it_with_those_of_the_game_start() throws IOException {
        ScrTriggerContext context = new ScrTriggerContext();
        ScrTriggerContext restored = new ScrTriggerContext();
        ScrTriggerContextSystem source = new ScrTriggerContextSystem();
        ScrTriggerContextSystem target = new ScrTriggerContextSystem();

        source.setContext(context);
        target.setContext(restored);
        context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER});
        context.initializeClassicPlayerRecords(createHumans());
        restored.initializeClassicPlayerRecords(createHumans());
        context.setTeamWalk(false);

        Assertions.assertEquals(PlayerTable.PLAYABLE_PLAYER_SLOTS, context.getActivePlayers().length);

        SystemSnapshotScenario.copySnapshot(source, target);
        restored.setTeamWalk(true);

        Assertions.assertArrayEquals(new int[]{FIRST_LEADER, SECOND_LEADER, FOURTH_LEADER}, restored.getActivePlayers());
    }

    @Test
    void write_game_data_byte_should_change_the_team_leaders_the_walk_visits() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER});
        context.initializeClassicPlayerRecords(createHumans());

        Assertions.assertEquals(FIRST_LEADER, context.readGameDataByte(GameStructureView.TEAM_LEADERS_OFFSET));
        Assertions.assertEquals(0xFF, context.readGameDataByte(GameStructureView.TEAM_LEADERS_OFFSET + 2), "A force without a leader reads 0xFF.");

        context.writeGameDataByte(GameStructureView.TEAM_LEADERS_OFFSET + 2, WRITTEN_LEADER);

        Assertions.assertArrayEquals(new int[]{FIRST_LEADER, SECOND_LEADER, WRITTEN_LEADER, FOURTH_LEADER}, context.getActivePlayers());

        context.setTeamWalk(false);
        context.writeGameDataByte(GameStructureView.TEAM_LEADERS_OFFSET + 2, NO_LEADER);

        Assertions.assertEquals(PlayerTable.PLAYABLE_PLAYER_SLOTS, context.getActivePlayers().length, "A write starts no walk of the leaders.");
    }

    @Test
    void set_team_walk_should_visit_slot_0_for_every_force_in_a_game_that_started_without_leaders() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.initializeClassicPlayerRecords(createHumans());
        context.setTeamWalk(true);

        Assertions.assertArrayEquals(new int[PlayerTable.FORCE_COUNT], context.getActivePlayers());
    }

    @Test
    void initialize_classic_player_records_should_take_the_initially_active_players_from_the_walk() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER});
        context.initializeClassicPlayerRecords(createHumans());

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            boolean leader = player == FIRST_LEADER || player == SECOND_LEADER || player == FOURTH_LEADER;

            Assertions.assertEquals(leader, context.isInitiallyActive(player), "Only the team leaders are initially active.");
        }
    }

    @Test
    void get_classic_trigger_regions_should_allocate_the_nodes_in_walk_order() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ScrTriggerContext context = new ScrTriggerContext();
        int firstNodeBase = ClassicDynamicRegionsUtils.getFirstTriggerNodeBase(0);

        records[TriggerRecordCodec.OWNERS_OFFSET + FIRST_LEADER]  = 1;
        records[TriggerRecordCodec.OWNERS_OFFSET + SECOND_LEADER] = 1;

        context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER});
        context.initializeClassicPlayerRecords(createHumans());
        context.loadRecords(records);

        List<ClassicRegion> regions = context.getClassicTriggerRegions(firstNodeBase);
        ClassicRegion heads = regions.getFirst();

        Assertions.assertEquals(firstNodeBase, heads.readDword(FIRST_LEADER * ClassicTriggerMirror.HEAD_SIZE + FIRST_LINK_OFFSET),
                                "The leader of force 1 is walked first, so its node is allocated first.");
        Assertions.assertNotEquals(firstNodeBase, heads.readDword(SECOND_LEADER * ClassicTriggerMirror.HEAD_SIZE + FIRST_LINK_OFFSET));
    }

    @Test
    void location_counts_of_type_228_write_the_count_cache_state_and_its_gap_bytes() {
        ScrTriggerContext context = new ScrTriggerContext();
        UnitAccounting.TriggerSnapshot counts = context.createAccountingSnapshot();

        context.preparationFlag  = PREPARATION_FLAG;
        context.preparedLocation = PREPARED_LOCATION;

        counts.addLocationUnit(EMPTY_TYPE, STATE_PLAYER, 0, 0);
        counts.addLocationUnit(EMPTY_TYPE, GAP_PLAYER, 0, 0);
        counts.addLocationUnit(EMPTY_TYPE, GAP_PLAYER, 0, 0);

        Assertions.assertEquals(PREPARATION_FLAG + 1, context.preparationFlag);
        Assertions.assertEquals(PREPARED_LOCATION, context.preparedLocation);
        Assertions.assertEquals(PREPARATION_FLAG + 1 | PREPARED_LOCATION << PREPARED_LOCATION_SHIFT,
                                counts.getCommandCount(STATE_PLAYER, EMPTY_TYPE, false));
        Assertions.assertEquals(GAP_UNIT_COUNT, counts.getCommandCount(GAP_PLAYER, EMPTY_TYPE, false));

        counts.clear();

        Assertions.assertEquals(GAP_UNIT_COUNT, counts.getCommandCount(GAP_PLAYER, EMPTY_TYPE, false));
    }

    @Test
    void clear_should_clear_an_all_units_count_that_a_completed_count_of_type_228_wrote() {
        ScrTriggerContext context = new ScrTriggerContext();
        UnitAccounting.TriggerSnapshot counts = context.createAccountingSnapshot();

        counts.addCompletedType(EMPTY_TYPE, MARINE_PLAYER, COMPLETED_COUNT);

        Assertions.assertEquals(COMPLETED_COUNT, counts.getCommandCount(MARINE_PLAYER, ScrUnitIds.TERRAN_MARINE, false));

        counts.clear();

        Assertions.assertEquals(0, counts.getCommandCount(MARINE_PLAYER, ScrUnitIds.TERRAN_MARINE, false));
    }

    @Test
    void engine_timer_terms_compare_and_set_the_native_countdown_in_game_seconds() {
        ScrTriggerContext context = new ScrTriggerContext();
        RunningTrigger running = new StandardRunningTrigger(new Trigger.Builder().addPlayer(0).build(),
                                                            new org.fogofwarlabs.sc4j.engine.player.Player(0));
        TriggerTimers timers = context.requireTimers();

        context.modifyCountdownTimer(TriggerModifiers.SET_TO, COUNTDOWN_SECONDS);

        Assertions.assertEquals(1, timers.getCount());
        Assertions.assertTrue(new TimerCondition(0, Comparison.EXACTLY, COUNTDOWN_SECONDS).test(context));
        Assertions.assertFalse(new TimerCondition(1, Comparison.AT_LEAST, 0).test(context));

        timers.countDown(COUNTDOWN_SECONDS);

        Assertions.assertEquals(COUNTDOWN_SECONDS, context.getCountdownTimer());
        Assertions.assertTrue(new SetTimerAction(0, ValueOperation.SET, Integer.MAX_VALUE).execute(context, running));
        Assertions.assertEquals(ScrTriggerContext.COUNTDOWN_MAXIMUM, context.getCountdownTimer());
        Assertions.assertTrue(new SetTimerAction(0, ValueOperation.SET, -1).execute(context, running));
        Assertions.assertEquals(0, context.getCountdownTimer());

        Assertions.assertTrue(new PauseTimerAction(0, true).execute(context, running));
        Assertions.assertTrue(context.isCountdownPaused());
        Assertions.assertTrue(timers.isPaused(0));

        Assertions.assertTrue(new PauseTimerAction(0, false).execute(context, running));
        Assertions.assertFalse(context.isCountdownPaused());
    }

    @Test
    void a_chk_condition_is_an_engine_condition_of_the_scr_trigger_context_only() {
        ScrTriggerContext context = new ScrTriggerContext();
        TriggerCondition always = new TriggerDefinition.Condition(0, 0, 0, 0, 0, TriggerConditionIds.ALWAYS, 0, 0, 0);
        TriggerCondition countdown = new TriggerDefinition.Condition(0, 0, COUNTDOWN_SECONDS, 0, TriggerModifiers.EXACTLY,
                                                                     TriggerConditionIds.COUNTDOWN_TIMER, 0, 0, 0);
        TriggerContext other = new TriggerContext() {
            /**
             * @return the game whose triggers run
             * @throws UnsupportedOperationException if called
             */
            @Override
            public @NotNull Game getGame() {
                throw Exceptions.newUnsupportedOperationException("A context without a game.");
            }

            /**
             * @return the player whose triggers run, or {@code null} outside the triggers of a player
             */
            @Override
            public org.fogofwarlabs.sc4j.engine.player.@Nullable Player findCurrentPlayer() {
                return null;
            }
        };

        Assertions.assertTrue(always.test(context));
        Assertions.assertFalse(countdown.test(context));

        context.modifyCountdownTimer(TriggerModifiers.SET_TO, COUNTDOWN_SECONDS);

        Assertions.assertTrue(countdown.test(context));
        Assertions.assertThrows(IllegalArgumentException.class, () -> always.test(other));
    }

    @Test
    void load_locations_should_copy_the_records_of_a_section_size_and_refuse_another_size() {
        ByteBuffer section = ByteBuffer.allocate(MapLocations.SHORT_LOCATION_COUNT * MapLocations.LOCATION_RECORD_SIZE)
                                       .order(ByteOrder.LITTLE_ENDIAN);
        ScrTriggerContext context = new ScrTriggerContext();

        section.putInt(MapLocations.LOCATION_LEFT_OFFSET, LOCATION_LEFT)
               .putInt(MapLocations.LOCATION_TOP_OFFSET, LOCATION_TOP)
               .putInt(MapLocations.LOCATION_RIGHT_OFFSET, LOCATION_RIGHT)
               .putInt(MapLocations.LOCATION_BOTTOM_OFFSET, LOCATION_BOTTOM)
               .putShort(MapLocations.LOCATION_STRING_OFFSET, (short) LOCATION_STRING)
               .putShort(MapLocations.LOCATION_ELEVATION_OFFSET, (short) LOCATION_ELEVATION);

        context.loadLocations(section.array());

        TriggerLocation location = context.getLocation(0);

        Assertions.assertEquals(LOCATION_LEFT, location.getLeft());
        Assertions.assertEquals(LOCATION_TOP, location.getTop());
        Assertions.assertEquals(LOCATION_RIGHT, location.getRight());
        Assertions.assertEquals(LOCATION_BOTTOM, location.getBottom());
        Assertions.assertEquals(LOCATION_STRING, location.getStringIndex());
        Assertions.assertEquals(LOCATION_ELEVATION, location.getElevationFlags());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> context.loadLocations(new byte[MapLocations.LOCATION_RECORD_SIZE]));
    }

    @Test
    void append_saved_player_records_should_restore_the_running_records_of_a_saved_game() {
        byte[] records = new byte[SAVED_RECORD_TRIGGERS * TriggerRecordCodec.RECORD_SIZE];
        ScrTriggerContext context = new ScrTriggerContext();
        ScrTriggerContext restored = new ScrTriggerContext();

        records[TriggerRecordCodec.OWNERS_OFFSET + TriggerPlayerSelectors.ALL_PLAYERS]                   = 1;
        records[TriggerRecordCodec.RECORD_SIZE + TriggerRecordCodec.OWNERS_OFFSET + SAVED_RECORD_PLAYER] = 1;
        records[TriggerRecordCodec.RECORD_SIZE + TriggerRecordCodec.CONDITION_AMOUNT_FIELD]              = SAVED_RECORD_MARK;

        context.initializeClassicPlayerRecords(createHumans());
        context.loadRecords(records);
        context.setPlayerResult(INITIALLY_ACTIVE_RESULT_PLAYER, SAVED_INITIALLY_ACTIVE);

        Assertions.assertThrows(IllegalStateException.class, () -> restored.appendSavedPlayerRecords(0, new byte[0]));

        restored.initializeClassicPlayerRecords(createHumans());
        restored.restoreSavedInitiallyActive(context.getSavedInitiallyActive());

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            for (int index = 0; index < context.getPlayerRecordCount(player); index++) {
                restored.appendSavedPlayerRecords(player, context.getPlayerRecord(player, index));
            }
        }

        Assertions.assertEquals(SAVED_RECORD_TRIGGERS, restored.getPlayerRecordCount(SAVED_RECORD_PLAYER));
        Assertions.assertArrayEquals(context.writeSaveRecords(), restored.writeSaveRecords(), "the saved records restore the same trigger section");
        Assertions.assertThrows(IllegalArgumentException.class, () -> restored.restoreSavedInitiallyActive(new byte[1]));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> restored.appendSavedPlayerRecords(PlayerTable.PLAYABLE_PLAYER_SLOTS, new byte[0]));
    }

    @Test
    void contribute_state_hash_should_change_with_the_shared_trigger_state() {
        List<Consumer<ScrTriggerContext>> changes = List.of(
                context -> context.leaderboardComputers = 0,
                context -> context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER}),
                context -> context.preparedLocation = PREPARED_LOCATION,
                context -> context.countCacheGap[0] = COUNT_CACHE_GAP,
                context -> context.phaseGate = 1,
                context -> context.triggersEnabledWhileGated = 1,
                context -> context.setPlayerResult(INITIALLY_ACTIVE_RESULT_PLAYER, 1),
                context -> context.setMissionObjectivesStringIndex(UPPER_OBJECTIVES_PLAYER, MAP_STRING),
                context -> context.loadUnitProperties(new byte[ScrTriggerContext.UNIT_PROPERTIES_SIZE]),
                context -> context.getLocation(0).setStringIndex(MAP_STRING),
                context -> context.extendedDeathsMode = ScrTriggerContext.EXTENDED_DEATHS_CONDITION_MODE,
                context -> context.eudFailed = true,
                context -> context.eudFailureAddress = FAILURE_ADDRESS,
                ScrTriggerContext::requireFallbackTrigger
        );
        long initial = StateHashTestUtils.compute(new ScrTriggerContext()::contributeStateHash, StateScope.SHARED);

        for (int index = 0; index < changes.size(); index++) {
            ScrTriggerContext changed = new ScrTriggerContext();

            changes.get(index).accept(changed);

            Assertions.assertNotEquals(initial, StateHashTestUtils.compute(changed::contributeStateHash, StateScope.SHARED), "change " + index);
        }
    }

    @Test
    void read_snapshot_should_restore_the_player_ids_of_the_replay_player() throws IOException {
        ScrTriggerContext context = new ScrTriggerContext();
        ScrTriggerContext restored = new ScrTriggerContext();
        ScrTriggerContextSystem source = new ScrTriggerContextSystem();
        ScrTriggerContextSystem target = new ScrTriggerContextSystem();

        source.setContext(context);
        target.setContext(restored);
        context.setReplayPlayer(OTHER_LOCAL_PLAYER);

        Assertions.assertNotSame(context.getLocalPlayerIds(), context.getSessionPlayerIds());

        context.getSessionPlayerIds().setLocalHuman(FIRST_LEADER);
        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(OTHER_LOCAL_PLAYER, restored.getSessionPlayer());
        Assertions.assertEquals(FIRST_LEADER, restored.getSessionPlayerIds().getLocalHuman());

        context.setReplayPlayer(LocalPlayerIds.NONE);
        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertSame(restored.getLocalPlayerIds(), restored.getSessionPlayerIds());
    }

    @Test
    void contribute_state_hash_should_leave_out_the_local_player_and_the_playback() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.evaluationControlsInitialized = true;

        long initial = StateHashTestUtils.compute(context::contributeStateHash, StateScope.SHARED);

        context.getLocalPlayerIds().setLocalPlayer(OTHER_LOCAL_PLAYER);
        context.multiplayerSession = 1;
        context.victoryCountdown   = ScrTriggerContext.VICTORY_COUNTDOWN_RELOAD;
        context.outcomeDisplay     = ScrTriggerContext.OUTCOME_DEFEAT_SCREEN;
        context.centerViewPending  = true;

        Assertions.assertEquals(initial,
                                StateHashTestUtils.compute(context::contributeStateHash, StateScope.SHARED),
                                "Peers and replays with other local players hash equal trigger states.");
    }

    @Test
    void contribute_state_hash_parts_should_name_the_held_state_in_order() {
        Assertions.assertEquals(EMPTY_STATE_HASH_PARTS, createStateHashPartNames(new ScrTriggerContext()));
        Assertions.assertEquals(STATE_HASH_PARTS, createStateHashPartNames(createHashedContext()));
    }
}
