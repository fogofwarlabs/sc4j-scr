package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.fogofwarlabs.sc4j.engine.trigger.action.SetTimerAction;
import org.fogofwarlabs.sc4j.engine.trigger.condition.TimerCondition;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.map.MapLocations;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicDynamicRegionsUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Checks the active-player walk of the trigger context and the classic trigger lists it fills in walk order, and the game-context memory after the
 * all-units type counts of the trigger count cache, which unit type 228 addresses.
 * <p>
 * The layout of that memory is the contract: it is EUD-visible game-context state, where the count-cache state packs the preparation flag and the
 * prepared location ({@code flag | location << 8}), so the tests set and read those fields directly. The list heads are EUD-visible as well, so the
 * tests read their link DWORDs.
 * <p>
 * Also checks the context as the engine trigger context: the engine timer terms on the native countdown and the CHK conditions as engine
 * conditions, the load of the location records from an {@code MRGN} payload, and the state hash, which covers the shared trigger state and
 * leaves out the state of the local player.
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
     * The state hash fixtures: a player of the upper mission objectives, a map string, gap bytes of the count cache, a classic address, the
     * player whose pending result byte in the trigger globals is the initially active byte of player 0 and the local player of another peer.
     */
    private static final int UPPER_OBJECTIVES_PLAYER = 9;
    private static final int MAP_STRING = 7;
    private static final int COUNT_CACHE_GAP = 0x10000;
    private static final int FAILURE_ADDRESS = 0x500000;
    private static final int INITIALLY_ACTIVE_RESULT_PLAYER = 48;
    private static final int OTHER_LOCAL_PLAYER = 3;

    private static @NotNull Player @NotNull [] createHumans() {
        int[] types = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        Arrays.fill(types, PlayerTypes.HUMAN);

        return TriggerPlayerScenario.createPlayers(types, new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]);
    }


    @Test
    void get_next_active_player_should_walk_the_team_leaders_in_force_order() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER});
        context.initializeClassicPlayerRecords(createHumans());

        Assertions.assertEquals(FIRST_LEADER, context.getNextActivePlayer(ScrTriggerContext.WALK_START));
        Assertions.assertEquals(SECOND_LEADER, context.getNextActivePlayer(FIRST_LEADER));
        Assertions.assertEquals(FOURTH_LEADER, context.getNextActivePlayer(SECOND_LEADER), "A force without a leader is skipped.");
        Assertions.assertEquals(WALK_END, context.getNextActivePlayer(FOURTH_LEADER));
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
    void set_team_leaders_should_keep_a_repeated_slot_only_for_its_first_force() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.setTeamLeaders(new int[]{FIRST_LEADER, FIRST_LEADER, SECOND_LEADER, FIRST_LEADER});
        context.initializeClassicPlayerRecords(createHumans());

        Assertions.assertArrayEquals(new int[]{FIRST_LEADER, SECOND_LEADER}, context.getActivePlayers());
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
        Assertions.assertTrue(new SetTimerAction(0, Integer.MAX_VALUE).execute(context, running));
        Assertions.assertEquals(ScrTriggerContext.COUNTDOWN_MAXIMUM, context.getCountdownTimer());
        Assertions.assertTrue(new SetTimerAction(0, -1).execute(context, running));
        Assertions.assertEquals(0, context.getCountdownTimer());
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
             * @throws UnsupportedOperationException if called, since this context has no game
             */
            @Override
            public @NotNull Game getGame() {
                throw Exceptions.newUnsupportedOperationException("A context without a game.");
            }

            /**
             * @return the player whose triggers run, or {@code null} outside the triggers of a player
             */
            @Override
            public org.fogofwarlabs.sc4j.engine.player.@Nullable Player getCurrentPlayer() {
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
    void compute_state_hash_should_change_with_the_shared_trigger_state() {
        List<Consumer<ScrTriggerContext>> changes = List.of(
                context -> context.leaderboardComputers = 0,
                context -> context.setTeamLeaders(new int[]{FIRST_LEADER, SECOND_LEADER, NO_LEADER, FOURTH_LEADER}),
                context -> context.preparedLocation = PREPARED_LOCATION,
                context -> context.countCacheGap[0] = COUNT_CACHE_GAP,
                context -> context.phaseGate = 1,
                context -> context.triggersEnabledWhileGated = 1,
                context -> context.setPlayerResult(INITIALLY_ACTIVE_RESULT_PLAYER, 1),
                context -> context.setMissionObjectivesStringIndex(UPPER_OBJECTIVES_PLAYER, MAP_STRING),
                context -> context.nextScenarioString = MAP_STRING,
                context -> context.loadUnitProperties(new byte[ScrTriggerContext.UNIT_PROPERTIES_SIZE]),
                context -> context.getLocation(0).setStringIndex(MAP_STRING),
                context -> context.extendedDeathsMode = ScrTriggerContext.EXTENDED_DEATHS_CONDITION_MODE,
                context -> context.eudFailed = true,
                context -> context.eudFailureAddress = FAILURE_ADDRESS,
                ScrTriggerContext::requireFallbackTrigger
        );
        int initial = new ScrTriggerContext().computeStateHash(0);

        for (int index = 0; index < changes.size(); index++) {
            ScrTriggerContext changed = new ScrTriggerContext();

            changes.get(index).accept(changed);

            Assertions.assertNotEquals(initial, changed.computeStateHash(0), "change " + index);
        }
    }

    @Test
    void compute_state_hash_should_leave_out_the_local_player_and_the_playback() {
        ScrTriggerContext context = new ScrTriggerContext();

        context.evaluationControlsInitialized = true;

        int initial = context.computeStateHash(0);

        context.localPlayer       = OTHER_LOCAL_PLAYER;
        context.replayObservation = true;
        context.victoryCountdown  = ScrTriggerContext.VICTORY_COUNTDOWN_RELOAD;
        context.outcomeDisplay    = ScrTriggerContext.OUTCOME_DEFEAT_SCREEN;
        context.centerViewPending = true;

        Assertions.assertEquals(initial, context.computeStateHash(0), "Peers and replays with other local players hash equal trigger states.");
    }
}
