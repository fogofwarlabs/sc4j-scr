package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.collection.FrozenSlotTable;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashParts;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.fogofwarlabs.sc4j.engine.trigger.action.WaitAction;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTable;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.game.ai.ComputerPlayerPhase;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrTriggerPlugin;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.map.MapLocation;
import org.fogofwarlabs.sc4j.scr.game.map.MapLocations;
import org.fogofwarlabs.sc4j.scr.game.map.MapStringSection;
import org.fogofwarlabs.sc4j.scr.game.player.*;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.*;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicWireframeRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ColorTableRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Retains the trigger scheduling, records and map trigger state of one game.
 * <p>
 * The class also owns the trigger state layout of the game context (locations, switches, countdown and leaderboard) and the layout of the saved
 * trigger part.
 * <p>
 * It is the context of the native trigger tables of the SC:R conditions and actions ({@link ScrTriggerCondition}, {@link ScrTriggerAction}),
 * which it holds in its condition and action registries, and it holds the operands of the condition under test ({@link TriggerConditionOperands}).
 * <p>
 * It is the engine trigger context of the game too: the engine conditions and actions run on it with the native countdown as the one timer in
 * game seconds ({@link #findTimers}), the trigger text of the local player as the messages ({@link #findMessages}) and the game's locations as
 * the regions ({@link #findRegions}). Its running triggers are the native executions of the players' trigger lists ({@link ScrRunningTrigger}),
 * which it hands out as the engine running triggers of their engine triggers ({@link #getTriggers()}, {@link #create}).
 */
public final class ScrTriggerContext implements TriggerContext, RunningTriggerFactory {
    /**
     * The {@link #getCountdownDisplay()} value while the countdown text is hidden.
     */
    public static final int COUNTDOWN_HIDDEN = -1;
    /**
     * The {@link #getOutcomeDisplay()} value of a due defeat screen.
     */
    public static final int OUTCOME_DEFEAT_SCREEN = 2;
    /**
     * The {@link #getOutcomeDisplay()} value of a due victory screen.
     */
    public static final int OUTCOME_VICTORY_SCREEN = 3;
    /**
     * The {@link #getExtendedDeathsMode()} bit of a map with an extended Deaths condition.
     */
    public static final int EXTENDED_DEATHS_CONDITION_MODE = 1;
    /**
     * The {@link #getExtendedDeathsMode()} bit of a map with an extended Set Deaths action.
     */
    public static final int EXTENDED_SET_DEATHS_MODE = 2;

    /**
     * The number of locations of a game: one for each location slot of its map ({@link MapLocations#LOCATION_COUNT}).
     */
    public static final int LOCATION_COUNT = MapLocations.LOCATION_COUNT;
    /**
     * The size of one location record of the game context, which has the layout of an {@code MRGN} record
     * ({@link MapLocations#LOCATION_RECORD_SIZE}).
     */
    public static final int LOCATION_RECORD_SIZE = MapLocations.LOCATION_RECORD_SIZE;
    /**
     * The game context offset of the location records.
     */
    public static final int LOCATIONS_OFFSET = 0xEB70;
    /**
     * The size of the saved trigger header: eight initially-active bytes and eight WORD record counts.
     */
    public static final int SAVED_RECORDS_HEADER_SIZE = 0x18;
    /**
     * The size of the map's unit property records ({@code UPRP}, {@code 64} records of {@code 20} bytes).
     */
    public static final int UNIT_PROPERTIES_SIZE = 0x500;
    /**
     * The position argument that starts the active-player walk ({@link #getNextWalkPosition}).
     */
    public static final int WALK_START = -1;

    /**
     * The {@link #initializeEvaluation} control of the stop byte.
     */
    public static final int CONTROL_STOP_FLAGS = 0;
    /**
     * The {@link #initializeEvaluation} control of the decoded session state.
     */
    public static final int CONTROL_SESSION_STATE = 1;
    /**
     * The {@link #initializeEvaluation} control of the multiplayer session BYTE.
     */
    public static final int CONTROL_MULTIPLAYER_SESSION = 2;
    /**
     * The {@link #initializeEvaluation} control of the cheat result flags DWORD.
     */
    public static final int CONTROL_RESULT_FLAGS = 3;
    /**
     * The {@link #initializeEvaluation} control of the local player DWORD.
     */
    public static final int CONTROL_LOCAL_PLAYER = 4;
    /**
     * The number of {@link #initializeEvaluation} controls.
     */
    public static final int CONTROL_COUNT = 5;

    /**
     * The decoded session state at which the record and action loops stop.
     */
    static final int STOPPING_SESSION_STATE = 0x21;
    /**
     * The periodic callback WORD after it ran the leaderboard.
     */
    static final int PERIODIC_COUNTDOWN_RELOAD = 15;
    /**
     * The game-clock WORD after it advanced the elapsed time.
     */
    static final int CLOCK_COUNTDOWN_RELOAD = 15;
    /**
     * The trigger-cycle WORD after an evaluation pass.
     */
    static final int CYCLE_COUNTDOWN_RELOAD = 30;
    /**
     * The victory countdown WORD after it made the outcome screen due, and after a defeat of the local player.
     */
    static final int VICTORY_COUNTDOWN_RELOAD = 45;
    /**
     * The pause request of the next trigger step while no plugin requested a change.
     */
    static final int NO_PAUSE_REQUEST = 0;
    /**
     * The pause request of the next trigger step after a plugin requested Pause Game ({@link #requestPauseGame()}).
     */
    static final int PAUSE_REQUEST = 1;
    /**
     * The pause request of the next trigger step after a plugin requested Unpause Game ({@link #requestUnpauseGame()}).
     */
    static final int UNPAUSE_REQUEST = 2;
    /**
     * The largest countdown, {@code 99} hours, {@code 59} minutes and {@code 59} seconds.
     */
    static final int COUNTDOWN_MAXIMUM = 359999;
    /**
     * The number of switches, one bit each.
     */
    static final int SWITCH_COUNT = 256;
    /**
     * The shift from a switch to its DWORD.
     */
    static final int SWITCH_DWORD_SHIFT = 5;
    /**
     * The mask of a switch's bit within its DWORD.
     */
    static final int SWITCH_BIT_MASK = Integer.SIZE - 1;

    /**
     * The offsets of the bound DWORDs in a location record of the game context, as in an {@code MRGN} record.
     */
    private static final int LOCATION_LEFT_OFFSET = MapLocations.LOCATION_LEFT_OFFSET;
    private static final int LOCATION_TOP_OFFSET = MapLocations.LOCATION_TOP_OFFSET;
    private static final int LOCATION_RIGHT_OFFSET = MapLocations.LOCATION_RIGHT_OFFSET;
    private static final int LOCATION_BOTTOM_OFFSET = MapLocations.LOCATION_BOTTOM_OFFSET;
    /**
     * The offset of the location-name string WORD in a location record of the game context, as in an {@code MRGN} record.
     */
    private static final int LOCATION_STRING_OFFSET = MapLocations.LOCATION_STRING_OFFSET;

    /**
     * The campaign missions from this one on cannot skip transmissions.
     */
    private static final int UNSKIPPABLE_MISSION = 0x20;

    /**
     * The number of unused bytes between the current-record pointer and the fallback record of the trigger globals ({@link MemoryLayout#X64}).
     */
    private static final int UNUSED_GLOBALS_SIZE = 8;

    /**
     * The masks of a BYTE and a WORD of trigger state.
     */
    private static final int BYTE_MASK = 0xFF;
    private static final int WORD_MASK = 0xFFFF;

    /**
     * The names of the parts of the state hash ({@link #contributeStateHashParts}).
     */
    private static final @NotNull String SCHEDULING_HASH_PART = "scheduling";
    private static final @NotNull String LEADERBOARD_HASH_PART = "leaderboard";
    private static final @NotNull String EVALUATION_HASH_PART = "evaluation";
    private static final @NotNull String PLAYERS_HASH_PART = "players";
    private static final @NotNull String RECORDS_HASH_PART_PREFIX = "records ";
    private static final @NotNull String CONTROLS_HASH_PART = "controls";
    private static final @NotNull String OBJECTIVES_HASH_PART = "objectives";
    private static final @NotNull String LOCATIONS_HASH_PART = "locations";
    private static final @NotNull String EXTENDED_DEATHS_HASH_PART = "extended deaths";
    private static final @NotNull String MIRROR_HASH_PART = "mirror";
    private static final @NotNull String EMPTY_TRIGGER_HASH_PART = "empty trigger";
    private static final @NotNull String REMASTERED_MEMORY_HASH_PART = "remastered memory";

    /*
     * Trigger state in the game context, which the EUD game-data block shows at the same offsets.
     */
    /**
     * The mission objectives string DWORDs of the {@code 12} players.
     */
    static final int MISSION_OBJECTIVES_OFFSET = 0xE5D4;
    private static final int COUNTDOWN_OFFSET = 0xE604;
    private static final int ELAPSED_OFFSET = 0xE608;
    private static final int LEADERBOARD_COMPUTERS_OFFSET = 0xE618;
    private static final int LEADERBOARD_TYPE_OFFSET = 0xE61C;
    private static final int LEADERBOARD_LOCATION_OFFSET = 0xE61D;
    private static final int LEADERBOARD_UNIT_OFFSET = 0xE61E;
    private static final int LEADERBOARD_GOAL_OFFSET = 0xE620;
    private static final int LEADERBOARD_STRING_OFFSET = 0xE624;
    private static final int SWITCHES_OFFSET = 0xEB50;
    private static final int COUNTDOWN_PAUSED_OFFSET = 0xFF5C;
    /**
     * The mask of a byte offset within its WORD.
     */
    private static final int WORD_OFFSET_MASK = Short.BYTES - 1;

    /**
     * The offset of the WORD record counts in the saved trigger header.
     */
    private static final int SAVED_RECORD_COUNTS = 0x08;

    /**
     * The DWORD of the first leaderboard pair after the all-units type counts of the count cache: the mode and location BYTEs and the gap bytes
     * come first.
     */
    private static final int LEADERBOARD_PAIRS_DWORD = 4;
    /**
     * The DWORDs of one leaderboard pair: the player slot and the value.
     */
    private static final int LEADERBOARD_PAIR_SIZE = 2;
    /**
     * The shift of the location BYTE above the mode BYTE.
     */
    private static final int COUNT_CACHE_LOCATION_SHIFT = Byte.SIZE;
    /**
     * The bits of the first count-cache DWORD above the mode and location BYTEs, the first gap bytes.
     */
    private static final int COUNT_CACHE_GAP_MASK = 0xFFFF0000;


    /**
     * Serves the game-context DWORDs after the all-units type counts of the trigger count cache, which an index past those counts addresses: the
     * count-cache mode and location BYTEs and two gap bytes in the first DWORD, gap DWORDs up to {@link #LEADERBOARD_PAIRS_DWORD}, then the
     * leaderboard pairs of player slot and value.
     */
    private final class CountCacheTail implements ContextDwordTable {
        /**
         * Returns a DWORD by its native linear index.
         *
         * @param index the DWORD index from the start of the table
         * @return the DWORD
         * @throws UnsupportedOperationException if the DWORD lies past the leaderboard pairs
         */
        @Override
        public int getByNativeIndex(int index) {
            ScrTriggerContext context = ScrTriggerContext.this;

            if (index == 0) {
                return context.preparationFlag & BYTE_MASK |
                       (context.preparedLocation & BYTE_MASK) << COUNT_CACHE_LOCATION_SHIFT |
                       context.countCacheGap[0];
            }

            if (index < LEADERBOARD_PAIRS_DWORD) {
                return context.countCacheGap[index];
            }

            int pair = this.requirePair(index);

            return (index - LEADERBOARD_PAIRS_DWORD) % LEADERBOARD_PAIR_SIZE == 0 ? context.leaderboardPlayerIndices[pair]
                                                                                  : context.leaderboardValues[pair];
        }

        /**
         * Sets a DWORD by its native linear index.
         *
         * @param index the DWORD index from the start of the table
         * @param value the new DWORD
         * @throws UnsupportedOperationException if the DWORD lies past the leaderboard pairs
         */
        @Override
        public void setByNativeIndex(int index, int value) {
            ScrTriggerContext context = ScrTriggerContext.this;

            if (index == 0) {
                context.preparationFlag  = value & BYTE_MASK;
                context.preparedLocation = value >>> COUNT_CACHE_LOCATION_SHIFT & BYTE_MASK;
                context.countCacheGap[0] = value & COUNT_CACHE_GAP_MASK;

                return;
            }

            if (index < LEADERBOARD_PAIRS_DWORD) {
                context.countCacheGap[index] = value;

                return;
            }

            int pair = this.requirePair(index);

            if ((index - LEADERBOARD_PAIRS_DWORD) % LEADERBOARD_PAIR_SIZE == 0) {
                context.leaderboardPlayerIndices[pair] = value;
            } else {
                context.leaderboardValues[pair] = value;
            }
        }

        /**
         * Returns the leaderboard pair of a DWORD after the gap bytes.
         *
         * @param index the DWORD index after the all-units type counts
         * @return the leaderboard pair
         * @throws UnsupportedOperationException if the DWORD lies past the leaderboard pairs
         */
        private int requirePair(int index) {
            int pair = (index - LEADERBOARD_PAIRS_DWORD) / LEADERBOARD_PAIR_SIZE;

            if (pair >= ScrTriggerContext.this.leaderboardValues.length) {
                throw Exceptions.newUnsupportedOperationException("Count-cache DWORD {0} lies past the leaderboard pairs.", index);
            }

            return pair;
        }
    }

    /**
     * Holds the wait of one player's triggers in the trigger globals: the player's waiting byte and wait DWORD, which every running trigger of
     * the player shares. The wait counts milliseconds of game time, which each trigger update counts down by its frame duration
     * ({@link #getWaitCountdown()}); the wait without expiry ({@code -1}) is {@link TriggerWait#WITHOUT_EXPIRY}. It starts and ends the wait as
     * the Wait action and the countdown do ({@link #beginWait}, {@link #endWait}).
     */
    private final class PlayerWait implements TriggerWait {
        private final int player;

        /**
         * Creates a {@link PlayerWait} instance.
         *
         * @param player the player slot, {@code 0} up to {@code 7}
         */
        private PlayerWait(int player) {
            this.player = player;
        }

        /**
         * @return {@code true} if the wait runs, {@code false} otherwise
         */
        @Override
        public boolean isRunning() {
            return ScrTriggerContext.this.waitingPlayers[this.player] != 0;
        }

        /**
         * @return the remaining time in the wait unit, {@code 0} if the wait does not run, {@link #WITHOUT_EXPIRY} for a wait without expiry
         */
        @Override
        public int getRemaining() {
            ScrTriggerContext context = ScrTriggerContext.this;

            if (context.waitingPlayers[this.player] == 0) {
                return 0;
            }

            int waitTimer = context.waitTimers[this.player];

            return waitTimer < 0 ? WITHOUT_EXPIRY : waitTimer;
        }

        /**
         * Starts the wait for a time.
         *
         * @param time the time in the wait unit; {@code 0} or less starts no wait, {@link #WITHOUT_EXPIRY} waits until {@link #end()}
         */
        @Override
        public void start(int time) {
            if (time <= 0) {
                return;
            }

            ScrTriggerContext.this.beginWait(this.player, time == WITHOUT_EXPIRY ? TriggerActionsUtils.WAIT_WITHOUT_EXPIRY : time);
        }

        /**
         * Ends the wait.
         */
        @Override
        public void end() {
            ScrTriggerContext.this.endWait(this.player);
        }


        /**
         * Counts the wait down by a time, to {@code 0} at the least. A wait that does not run and a wait of {@link #WITHOUT_EXPIRY} stay as they
         * are.
         *
         * @param time the time that passed, in the wait unit
         */
        @Override
        public void countDown(int time) {
            ScrTriggerContext context = ScrTriggerContext.this;
            int remaining = context.waitTimers[this.player];

            if (context.waitingPlayers[this.player] == 0 || remaining == TriggerActionsUtils.WAIT_WITHOUT_EXPIRY) {
                return;
            }

            if (Integer.compareUnsigned(remaining, time) > 0) {
                context.waitTimers[this.player] = remaining - time;
            } else {
                context.endWait(this.player);
            }
        }
    }

    /**
     * A part of the state hash of the trigger context: its values in the state hash ({@link ScrTriggerContext#contributeStateHash}) and its entries
     * of a breakdown ({@link ScrTriggerContext#contributeStateHashParts}). Both walk the same parts in the same order
     * ({@link ScrTriggerContext#stateHashParts}).
     */
    private abstract static class StateHashPart {
        /**
         * Mixes the part into the state hash, as the pass of a scope holds it.
         *
         * @param hash  the hash being computed
         * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
         */
        abstract void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope);

        /**
         * Adds the entries of the part to a breakdown under construction, each hashed alone.
         *
         * @param parts the parts of the breakdown
         */
        abstract void contributeStateHashParts(@NotNull StateHashParts parts);
    }

    /**
     * A part of the state hash that a breakdown holds as one entry.
     */
    private static final class SingleStateHashPart extends StateHashPart {
        private final @NotNull String name;
        private final @NotNull Consumer<@NotNull StateHash> values;

        /**
         * Creates a {@link SingleStateHashPart} instance.
         *
         * @param name   the name of the entry in a breakdown
         * @param values the operation that mixes the values of the part into a state hash
         */
        private SingleStateHashPart(@NotNull String name, @NotNull Consumer<@NotNull StateHash> values) {
            this.name   = name;
            this.values = values;
        }

        /**
         * Mixes the part into the state hash, as the pass of a scope holds it.
         *
         * @param hash  the hash being computed
         * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
         */
        @Override
        void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            this.values.accept(hash);
        }

        /**
         * Adds the entries of the part to a breakdown under construction, each hashed alone.
         *
         * @param parts the parts of the breakdown
         */
        @Override
        void contributeStateHashParts(@NotNull StateHashParts parts) {
            parts.add(this.name, (hash, scope) -> this.values.accept(hash));
        }
    }

    /**
     * The running records of the trigger players: one entry per record list, {@code records <player>}, none without record lists.
     */
    private final class RecordsStateHashPart extends StateHashPart {
        /**
         * Mixes the part into the state hash, as the pass of a scope holds it.
         *
         * @param hash  the hash being computed
         * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
         */
        @Override
        void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            ScrTriggerContext context = ScrTriggerContext.this;

            if (context.playerRecords != null) {
                for (int player = 0; player < context.playerRecords.length; player++) {
                    context.contributeRecordStateHash(hash, player);
                }
            }
        }

        /**
         * Adds the entries of the part to a breakdown under construction, each hashed alone.
         *
         * @param parts the parts of the breakdown
         */
        @Override
        void contributeStateHashParts(@NotNull StateHashParts parts) {
            ScrTriggerContext context = ScrTriggerContext.this;

            if (context.playerRecords != null) {
                for (int index = 0; index < context.playerRecords.length; index++) {
                    int player = index;

                    parts.add(RECORDS_HASH_PART_PREFIX + player, (hash, scope) -> context.contributeRecordStateHash(hash, player));
                }
            }
        }
    }

    /**
     * The state of the EUD emulation that {@link ScrTriggerContext#writeEmulationSnapshot} writes before the fallback record: whether the
     * context has the classic address space, then its trigger lists ({@link ClassicTriggerMirror#contributeStateHash}) and its regions
     * ({@link ClassicAddressSpace#contributeStateHash}). A breakdown holds the trigger lists as {@code mirror} and the parts of the address space
     * ({@link ClassicAddressSpace#contributeStateHashParts}), and nothing without the classic address space.
     */
    private final class EmulationStateHashPart extends StateHashPart {
        /**
         * Mixes the part into the state hash, as the pass of a scope holds it.
         *
         * @param hash  the hash being computed
         * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
         */
        @Override
        void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            ScrTriggerContext context = ScrTriggerContext.this;
            ClassicAddressSpace space = context.extendedDeathsOperations instanceof ClassicAddressSpace classic ? classic : null;

            hash.mixBoolean(space != null);

            if (space != null) {
                this.contributeMirrorStateHash(hash);

                space.contributeStateHash(hash, scope);
            }
        }

        /**
         * Adds the entries of the part to a breakdown under construction, each hashed alone.
         *
         * @param parts the parts of the breakdown
         */
        @Override
        void contributeStateHashParts(@NotNull StateHashParts parts) {
            ScrTriggerContext context = ScrTriggerContext.this;

            if (context.extendedDeathsOperations instanceof ClassicAddressSpace space) {
                parts.add(MIRROR_HASH_PART, (hash, scope) -> this.contributeMirrorStateHash(hash));
                space.contributeStateHashParts(parts);
            }
        }

        private void contributeMirrorStateHash(@NotNull StateHash hash) {
            ScrTriggerContext context = ScrTriggerContext.this;
            ClassicTriggerMirror mirror = context.triggerMirror;

            hash.mixBoolean(mirror != null);

            if (mirror != null) {
                mirror.contributeStateHash(hash, context);
            }
        }
    }

    /**
     * The fallback record of the classic trigger walk: whether it has an execution, and its state ({@link ScrRunningTrigger#contributeStateHash}).
     * A breakdown holds it as {@code empty trigger}.
     */
    private final class EmptyTriggerStateHashPart extends StateHashPart {
        /**
         * Mixes the part into the state hash, as the pass of a scope holds it.
         *
         * @param hash  the hash being computed
         * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
         */
        @Override
        void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            ScrRunningTrigger empty = ScrTriggerContext.this.emptyTrigger;

            hash.mixBoolean(empty != null);

            if (empty != null) {
                empty.contributeStateHash(hash);
            }
        }

        /**
         * Adds the entries of the part to a breakdown under construction, each hashed alone.
         *
         * @param parts the parts of the breakdown
         */
        @Override
        void contributeStateHashParts(@NotNull StateHashParts parts) {
            parts.add(EMPTY_TRIGGER_HASH_PART, this::contributeStateHash);
        }
    }

    /**
     * The stored memory of the program around the trigger globals ({@link RemasteredAddressSpace#contributeStateHash}). It adds nothing while the
     * memory holds its start values. A breakdown holds it as {@code remastered memory}, and nothing without a change.
     */
    private final class RemasteredMemoryStateHashPart extends StateHashPart {
        /**
         * Mixes the part into the state hash, as the pass of a scope holds it.
         *
         * @param hash  the hash being computed
         * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
         */
        @Override
        void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            ScrTriggerContext.this.remasteredMemory.contributeStateHash(hash);
        }

        /**
         * Adds the entries of the part to a breakdown under construction, each hashed alone.
         *
         * @param parts the parts of the breakdown
         */
        @Override
        void contributeStateHashParts(@NotNull StateHashParts parts) {
            RemasteredAddressSpace memory = ScrTriggerContext.this.remasteredMemory;

            if (memory.hasStoredChanges()) {
                parts.add(REMASTERED_MEMORY_HASH_PART, (hash, scope) -> memory.contributeStateHash(hash));
            }
        }
    }

    /**
     * Tests whether a game-context offset holds trigger state of this context: the team leaders, the mission objectives, the countdown and
     * elapsed clocks, the leaderboard, the switches, the locations and the countdown pause.
     *
     * @param contextOffset a game-context offset
     * @return {@code true} if the offset holds trigger state of this context, {@code false} otherwise
     */
    public static boolean hasGameDataOffset(int contextOffset) {
        return (contextOffset >= GameStructureView.TEAM_LEADERS_OFFSET && contextOffset < GameStructureView.TEAM_LEADERS_OFFSET + Integer.BYTES) ||
               (contextOffset >= MISSION_OBJECTIVES_OFFSET && contextOffset < ELAPSED_OFFSET + Integer.BYTES) ||
               (contextOffset >= LEADERBOARD_COMPUTERS_OFFSET && contextOffset < LEADERBOARD_STRING_OFFSET + Integer.BYTES) ||
               (contextOffset >= SWITCHES_OFFSET && contextOffset < COUNTDOWN_PAUSED_OFFSET + Integer.BYTES);
    }

    /**
     * Tests whether a game-context offset starts a bound DWORD of a location (its left, top, right or bottom bound), which an EUD DWORD write
     * stores whole ({@link #writeLocationBound}).
     *
     * @param contextOffset a game-context offset
     * @return {@code true} if the offset starts a bound of a location, {@code false} otherwise
     */
    public static boolean isLocationBoundOffset(int contextOffset) {
        if (contextOffset < LOCATIONS_OFFSET || contextOffset >= COUNTDOWN_PAUSED_OFFSET) {
            return false;
        }

        int field = (contextOffset - LOCATIONS_OFFSET) % LOCATION_RECORD_SIZE;

        return field < LOCATION_STRING_OFFSET && (field & ClassicRegion.DWORD_OFFSET_MASK) == 0;
    }

    /**
     * Returns the game-context offset of the trigger state field that holds a byte: the DWORD, the location WORD or the leaderboard BYTE or WORD.
     *
     * @param contextOffset a game-context offset
     * @return the offset of the field holding the byte
     * @throws IllegalArgumentException if the offset holds no trigger state of this context
     */
    private static int getGameDataFieldBase(int contextOffset) {
        if (!hasGameDataOffset(contextOffset)) {
            throw Exceptions.newIllegalArgumentException("ScrTriggerContext offset {0} is not trigger state.", String.format("0x%X", contextOffset));
        }

        if (contextOffset >= LOCATIONS_OFFSET && contextOffset < COUNTDOWN_PAUSED_OFFSET) {
            int record = LOCATIONS_OFFSET + (contextOffset - LOCATIONS_OFFSET) / LOCATION_RECORD_SIZE * LOCATION_RECORD_SIZE;
            int field = contextOffset - record;

            return record + (field < LOCATION_STRING_OFFSET ? field & ~ClassicRegion.DWORD_OFFSET_MASK : field & ~WORD_OFFSET_MASK);
        }

        if (contextOffset == LEADERBOARD_TYPE_OFFSET || contextOffset == LEADERBOARD_LOCATION_OFFSET) {
            return contextOffset;
        }

        if (contextOffset == LEADERBOARD_UNIT_OFFSET || contextOffset == LEADERBOARD_UNIT_OFFSET + 1) {
            return LEADERBOARD_UNIT_OFFSET;
        }

        return contextOffset & ~ClassicRegion.DWORD_OFFSET_MASK;
    }

    /**
     * Creates the record lists of the trigger players, every list empty.
     *
     * @return the empty record lists of players {@code 0}-{@code 7}
     */
    private static @NotNull ScrRunningTrigger @NotNull [] @NotNull [] createEmptyPlayerRecords() {
        ScrRunningTrigger[][] records = new ScrRunningTrigger[PlayerTable.PLAYABLE_PLAYER_SLOTS][];

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            records[player] = new ScrRunningTrigger[0];
        }

        return records;
    }

    /**
     * Checks a switch index.
     *
     * @param index the switch index
     * @return the switch index
     * @throws IllegalArgumentException if the index is not {@code 0} through {@code 255}
     */
    private static int requireSwitch(int index) {
        if (index < 0 || index >= SWITCH_COUNT) {
            throw Exceptions.newIllegalArgumentException("Switch {0} is not a switch 0 through 255.", index);
        }

        return index;
    }

    /**
     * Checks a zero-based location index.
     *
     * @param location the location index
     * @return the location index
     * @throws IllegalArgumentException if the index is not {@code 0} through {@code 254}
     */
    private static int requireLocation(int location) {
        if (location < 0 || location >= LOCATION_COUNT) {
            throw Exceptions.newIllegalArgumentException("Location {0} is not a location 0 through 254.", location);
        }

        return location;
    }

    /**
     * Checks that a player owns triggers, as the players the trigger walk visits.
     *
     * @param player the player slot
     * @throws IllegalArgumentException if the player is not {@code 0} through {@code 7}
     */
    private static void requireTriggerPlayer(int player) {
        if (player < 0 || player >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("Player {0} owns no triggers.", player);
        }
    }

    /**
     * Checks a number modifier.
     *
     * @param modifier the modifier
     * @throws IllegalArgumentException if the modifier is not set, add or subtract
     */
    private static void requireNumericModifier(int modifier) {
        if (!TriggerModifiers.isNumericModifier(modifier)) {
            throw Exceptions.newIllegalArgumentException("Modifier {0} is not set, add or subtract.", modifier);
        }
    }


    final byte @NotNull [] waitingPlayers;
    /**
     * The unused bytes and the fallback record after the current-record pointer of the trigger globals ({@link FallbackRecordRegion}).
     */
    final byte @NotNull [] fallbackRecord;
    final int @NotNull [] waitTimers;
    /**
     * The waits of players {@code 0}-{@code 7} over {@link #waitingPlayers} and {@link #waitTimers}.
     */
    private final @NotNull PlayerWait @NotNull [] playerWaits;
    /**
     * The milliseconds of game time by which a trigger update counts the waits down: the frame duration of the last update,
     * {@link GameSpeed#FASTEST_DURATION} before the first. Outside the hash, as every update sets it before it counts the waits down.
     */
    int waitFrameDuration;
    int cycleCountdown;
    int periodicCountdown;
    int clockCountdown;
    int elapsedClockTicks;
    int countdownTimer;
    int countdownPaused;
    /**
     * The seconds the countdown text shows, or {@link #COUNTDOWN_HIDDEN}; presentation state outside the hash.
     */
    int countdownDisplay;
    /**
     * The victory countdown WORD, at whose end the outcome screen of the local player is due; outside the hash, as a defeat of the local player
     * reloads it and only a live game counts it down.
     */
    int victoryCountdown;
    private @Nullable GameSpeed frameTiming;

    long playerEvaluationFlags;
    int preparationFlag;
    /**
     * Whether the active-player walk of a trigger pass runs; outside the hash, as it is {@code false} between updates.
     */
    boolean passRunning;
    boolean evaluationStateInitialized;
    boolean evaluationControlsInitialized;
    int evaluationStopFlags;
    int currentPlayer;
    /**
     * Whether the active-player walk visits the leaders of the forces ({@link #teamLeaderSlots}) instead of slots {@code 0}-{@code 7}.
     */
    boolean teamWalk;
    /**
     * The leader slot BYTE of each force, force {@code 1} in the lowest, whether the walk visits them or not: those of the game start, all
     * {@code 0} in a game that started without teams. The hash mixes them while the walk visits them ({@link #teamWalk}).
     */
    int teamLeaderSlots;
    boolean currentPlayerInitialized;
    @NotNull ScrRunningTrigger @Nullable [] @NotNull [] playerRecords;
    int currentRecordPlayer;
    int currentRecordIndex;
    boolean currentRecordInitialized;
    int phaseGate;
    int triggersEnabledWhileGated;
    /**
     * The Pause Game or Unpause Game a plugin requested for the next trigger step; outside the hash, as the trigger step takes it.
     */
    int pauseRequest;
    /**
     * The order and iscript budget of the trigger actions; outside the hash, as the caller of each trigger update supplies it.
     */
    int instructionLimit;

    @Nullable Game world;
    @NotNull Player @Nullable [] players;
    @Nullable UnitAccounting accounting;
    UnitAccounting.@Nullable TriggerSnapshot accountingSnapshot;
    @Nullable PlayerRelations relations;
    @Nullable ComputerPlayerPhase computerPhase;
    /**
     * The plugins of the world that observe the triggers ({@link #setWorld}), in extension order; outside the hash, as they change no game state.
     */
    @NotNull ScrTriggerPlugin @NotNull [] triggerPlugins;
    /**
     * The player IDs of the local machine, whose local player's triggers present text, sounds, transmissions and view changes; outside the hash, as
     * they differ between machines and between a live game and its replay.
     */
    private @NotNull LocalPlayerIds localPlayerIds;
    /**
     * The player IDs of the session of replay playback that presents the triggers of another player ({@link #setReplayPlayer}), or {@code null} if
     * the session uses those of the local machine.
     */
    private @Nullable LocalPlayerIds replayPlayerIds;
    /**
     * The initially active bytes of players {@code 0}-{@code 7}, nonzero for a player the active-player walk visited when the
     * classic trigger players were bound.
     */
    final byte @NotNull [] initiallyActive;
    private int decodedSessionState;
    int multiplayerSession;
    int resultFlags;
    /**
     * The outcome screen due for the local player ({@link #getOutcomeDisplay()}); outside the hash, as it follows the local player's result.
     */
    int outcomeDisplay;

    final int @NotNull [] switches;
    private final int @NotNull [] missionObjectives;
    /**
     * The mission objectives of players {@code 8}-{@code 11}, reachable only through the EUD emulation or a written current player.
     */
    private final int @NotNull [] upperMissionObjectives;
    byte @Nullable [] unitProperties;
    final @NotNull TriggerLocation @NotNull [] locations;
    int preparedLocation;
    /**
     * The gap bytes of the count cache after the location BYTE and before the leaderboard pairs, as DWORDs: the first one holds only the two
     * bytes above the mode and location BYTEs. Only a count-cache index past the all-units counts writes them.
     */
    final int @NotNull [] countCacheGap;
    @Nullable ScrTriggerSystem.ExtendedDeathsOperations extendedDeathsOperations;
    int extendedDeathsMode;
    /**
     * The classic trigger lists of the EUD emulation, built with the address space.
     */
    @Nullable ClassicTriggerMirror triggerMirror;
    /**
     * The zeroed record that a link without a node or room for a record executes.
     */
    @Nullable ScrRunningTrigger emptyTrigger;
    /**
     * The execution and memory view that {@link RegionRecordRunnerUtils#runRegionRecord} reuses for every record it runs in place.
     */
    @Nullable ScrRunningTrigger regionRecord;
    RegionRecordRunnerUtils.@Nullable RunningRecordView regionRecordView;
    /**
     * Whether an EUD access the address space does not serve ended this game.
     */
    boolean eudFailed;
    /**
     * The classic DWORD address of the trigger access that ended the game, {@code 0} until then.
     */
    int eudFailureAddress;
    /**
     * The definitions last decoded from records that run in place, reused while their bytes are unchanged.
     */
    final @NotNull DecodedRecordCache decodedRecords;
    /**
     * Receives the next link of a walk when it is read through the address space.
     */
    final int @NotNull [] linkScratch;
    /**
     * The records each player's walk ran last, by position in the walk ({@link ClassicTriggerWalkUtils#evaluateMirroredPlayer}).
     */
    final @NotNull WalkCache @NotNull [] walkCaches;

    int leaderboardType;
    int leaderboardLocation;
    int leaderboardUnitType;
    int leaderboardGoal;
    int leaderboardString;
    final int @NotNull [] leaderboardPlayerIndices;
    final int @NotNull [] leaderboardValues;
    int leaderboardComputers;

    /**
     * Whether a waiting Center View of the local player's triggers waits for the camera ({@link #completeCenterView()}); outside the hash, as
     * only the local player's triggers set it.
     */
    boolean centerViewPending;
    final @NotNull TriggerEvents events;

    private final @NotNull FrozenSlotTable<ScrTriggerCondition> conditionRegistry;
    private final @NotNull FrozenSlotTable<ScrTriggerAction> actionRegistry;
    final @NotNull TriggerConditionOperands conditionOperands;

    /**
     * The memory of the program around the trigger globals, which a player index past player {@code 7} reaches.
     */
    private final @NotNull RemasteredAddressSpace remasteredMemory;

    private final @NotNull TriggerTimers timers;
    private final @NotNull TriggerMessages messages;

    /**
     * The parts of the state hash in order, which {@link #contributeStateHash} and {@link #contributeStateHashParts} both walk.
     */
    private final @NotNull StateHashPart @NotNull [] stateHashParts;

    /**
     * Creates a {@link ScrTriggerContext} instance with the wait and countdown values of a new game and the memory of the 64-bit program
     * ({@link MemoryLayout#X64}).
     */
    public ScrTriggerContext() {
        this(MemoryLayout.X64);
    }

    /**
     * Creates a {@link ScrTriggerContext} instance with the wait and countdown values of a new game and new colour tables.
     *
     * @param memoryLayout the memory layout of the program whose memory a player index past player {@code 7} reaches
     */
    public ScrTriggerContext(@NotNull MemoryLayout memoryLayout) {
        this(memoryLayout, new ColorTables());
    }

    /**
     * Creates a {@link ScrTriggerContext} instance with the wait and countdown values of a new game.
     *
     * @param memoryLayout the memory layout of the program whose memory a player index past player {@code 7} reaches
     * @param colors       the colours of the game, which writes to the memory reach
     */
    public ScrTriggerContext(@NotNull MemoryLayout memoryLayout, @NotNull ColorTables colors) {
        this.waitingPlayers    = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.fallbackRecord    = new byte[UNUSED_GLOBALS_SIZE + TriggerRecordCodec.RECORD_SIZE];
        this.waitTimers        = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.playerWaits       = new PlayerWait[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.waitFrameDuration = GameSpeed.FASTEST_DURATION;
        this.cycleCountdown    = 1;
        this.periodicCountdown = PERIODIC_COUNTDOWN_RELOAD;
        this.clockCountdown    = CLOCK_COUNTDOWN_RELOAD;
        this.elapsedClockTicks = 0;
        this.countdownTimer    = 0;
        this.countdownPaused   = 0;
        this.countdownDisplay  = COUNTDOWN_HIDDEN;
        this.victoryCountdown  = 1;
        this.frameTiming       = null;

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            this.playerWaits[player] = new PlayerWait(player);
        }

        this.playerEvaluationFlags         = 0;
        this.preparationFlag               = 0;
        this.passRunning                   = false;
        this.evaluationStateInitialized    = false;
        this.evaluationControlsInitialized = false;
        this.evaluationStopFlags           = 0;
        this.currentPlayer                 = 0;
        this.teamWalk                      = false;
        this.teamLeaderSlots               = 0;
        this.currentPlayerInitialized      = false;
        this.playerRecords                 = null;
        this.currentRecordPlayer           = 0;
        this.currentRecordIndex            = 0;
        this.currentRecordInitialized      = false;
        this.phaseGate                     = 0;
        this.triggersEnabledWhileGated     = 0;
        this.pauseRequest                  = NO_PAUSE_REQUEST;
        this.instructionLimit              = 0;

        this.world               = null;
        this.players             = null;
        this.accounting          = null;
        this.accountingSnapshot  = null;
        this.relations           = null;
        this.computerPhase       = null;
        this.triggerPlugins      = new ScrTriggerPlugin[0];
        this.localPlayerIds      = new LocalPlayerIds(0, 0);
        this.replayPlayerIds     = null;
        this.initiallyActive     = new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.decodedSessionState = 0;
        this.multiplayerSession  = 0;
        this.resultFlags         = 0;
        this.outcomeDisplay      = 0;

        this.switches               = new int[SWITCH_COUNT / Integer.SIZE];
        this.missionObjectives      = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.upperMissionObjectives = new int[PlayerTable.PLAYER_SLOTS - PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.unitProperties         = null;
        this.locations              = new TriggerLocation[LOCATION_COUNT];

        for (int index = 0; index < LOCATION_COUNT; index++) {
            this.locations[index] = new TriggerLocation(index);
        }

        this.preparedLocation         = 0;
        this.countCacheGap            = new int[LEADERBOARD_PAIRS_DWORD];
        this.extendedDeathsOperations = null;
        this.extendedDeathsMode       = 0;
        this.triggerMirror            = null;
        this.emptyTrigger             = null;
        this.regionRecord             = null;
        this.regionRecordView         = null;
        this.eudFailed                = false;
        this.eudFailureAddress        = 0;
        this.decodedRecords           = new DecodedRecordCache();
        this.linkScratch              = new int[1];
        this.walkCaches               = ClassicTriggerWalkUtils.createWalkCaches();

        this.leaderboardType     = 0;
        this.leaderboardLocation = 0;
        this.leaderboardUnitType = 0;
        this.leaderboardGoal     = 0;
        this.leaderboardString   = 0;
        // The cached pairs stay zero until the first leaderboard calculation.
        this.leaderboardPlayerIndices = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.leaderboardValues        = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        // The leaderboards include computer players.
        this.leaderboardComputers = 1;

        this.centerViewPending = false;
        this.events            = new TriggerEvents();

        this.conditionRegistry = TriggerConditions.createRegistry();
        this.actionRegistry    = TriggerActionsUtils.createRegistry();
        this.conditionOperands = new TriggerConditionOperands();

        List<RemasteredRegion> regions = new ArrayList<>();

        regions.add(new PlayerGlobalsRegion(this, memoryLayout));
        regions.add(new FallbackRecordRegion(this, memoryLayout));

        for (ColorTable table : ColorTable.values()) {
            regions.add(new ColorTableRegion(colors, table, memoryLayout));
        }

        this.remasteredMemory = new RemasteredAddressSpace(memoryLayout, regions);

        this.timers   = new ScrTriggerTimers(this);
        this.messages = this::displayMessage;

        this.stateHashParts = new StateHashPart[]{
                new SingleStateHashPart(SCHEDULING_HASH_PART, this::contributeSchedulingStateHash),
                new SingleStateHashPart(LEADERBOARD_HASH_PART, this::contributeLeaderboardStateHash),
                new SingleStateHashPart(EVALUATION_HASH_PART, this::contributeEvaluationStateHash),
                new SingleStateHashPart(PLAYERS_HASH_PART, this::contributePlayerStateHash),
                new RecordsStateHashPart(),
                new SingleStateHashPart(CONTROLS_HASH_PART, this::contributeControlStateHash),
                new SingleStateHashPart(OBJECTIVES_HASH_PART, this::contributeObjectiveStateHash),
                new SingleStateHashPart(LOCATIONS_HASH_PART, this::contributeLocationStateHash),
                new SingleStateHashPart(EXTENDED_DEATHS_HASH_PART, this::contributeExtendedDeathsStateHash),
                new EmulationStateHashPart(),
                new EmptyTriggerStateHashPart(),
                new RemasteredMemoryStateHashPart()
        };
    }

    /**
     * @return the game whose triggers run
     * @throws UnsupportedOperationException if the evaluation runs without the world state
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.game.@NotNull Game getGame() {
        Game current = this.world;

        if (current == null) {
            throw Exceptions.newUnsupportedOperationException("The trigger evaluation runs without the world state.");
        }

        return current.getEngineGame();
    }

    /**
     * @return the player whose triggers run, or {@code null} outside the triggers of a player
     * @throws UnsupportedOperationException if the evaluation runs without the world state
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.player.@Nullable Player findCurrentPlayer() {
        int player = this.currentPlayer;

        if (!this.currentPlayerInitialized || player < 0 || player >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return null;
        }

        org.fogofwarlabs.sc4j.engine.game.Game game = this.getGame();

        return player < game.getPlayerCount() ? game.getPlayer(player) : null;
    }

    /**
     * Returns the time by which the trigger system counts every {@link TriggerWait} down in the running update, in the wait unit of the
     * triggers ({@link WaitAction}). The value may change from one update to the next.
     * <p>
     * The default returns {@code 1}: waits in ticks, counted down every tick.
     * <p>
     * The wait unit is the millisecond of game time: returns the frame duration of the update, {@link GameSpeed#FASTEST_DURATION} before the
     * first update.
     *
     * @return the time of the update, in the wait unit
     */
    @Override
    public int getWaitCountdown() {
        return this.waitFrameDuration;
    }

    /**
     * Finds the timers of the trigger system.
     * <p>
     * The default returns {@code null}: a trigger system without timers.
     *
     * @return the timers: the native countdown as one timer in game seconds
     */
    @Override
    public @NotNull TriggerTimers findTimers() {
        return this.timers;
    }

    /**
     * Finds the messages service of the trigger system.
     * <p>
     * The default returns {@code null}: a trigger system without messages.
     * <p>
     * A message for the local player is written as trigger text; a message for another player shows nowhere.
     *
     * @return the messages
     */
    @Override
    public @NotNull TriggerMessages findMessages() {
        return this.messages;
    }

    /**
     * Finds the regions service of the trigger system.
     * <p>
     * The default returns {@code null}: a trigger system whose regions never move.
     *
     * @return the locations of the world ({@link Game#getTriggerLocations()}), or {@code null} before the context has its world
     */
    @Override
    public @Nullable TriggerRegions findRegions() {
        Game current = this.world;

        return current != null ? current.getTriggerLocations() : null;
    }

    /**
     * @return the engine triggers of the players' trigger lists ({@link ScrRunningTrigger#getTrigger()}), the list of player {@code 0} first, each in list order: the trigger list of a trigger system whose running triggers this context creates ({@link #create})
     */
    public @NotNull List<@NotNull Trigger> getTriggers() {
        List<Trigger> triggers = new ArrayList<>();

        if (this.playerRecords != null) {
            for (ScrRunningTrigger[] records : this.playerRecords) {
                for (ScrRunningTrigger record : records) {
                    triggers.add(record.getTrigger());
                }
            }
        }

        return List.copyOf(triggers);
    }

    /**
     * Creates the running trigger of a trigger for a player.
     * <p>
     * Returns the native execution of the trigger: the index counts the executions of the players' trigger lists in the order of
     * {@link #getTriggers()}. A trigger system that walks it reads and writes the native execution state.
     *
     * @param trigger      the trigger
     * @param triggerIndex the index of the trigger in the system's trigger list
     * @param player       the player it runs for
     * @return the created running trigger
     * @throws IllegalArgumentException if the trigger lists have no execution at the index, or it is not an execution of the player's list or of the trigger
     */
    @Override
    public @NotNull ScrRunningTrigger create(@NotNull Trigger trigger, int triggerIndex, org.fogofwarlabs.sc4j.engine.player.@NotNull Player player) {
        ScrRunningTrigger[][] lists = this.playerRecords;
        int index = triggerIndex;

        if (lists != null && index >= 0) {
            for (int owner = 0; owner < lists.length; owner++) {
                if (index < lists[owner].length) {
                    ScrRunningTrigger running = lists[owner][index];

                    if (owner != player.getIndex() || running.getTrigger() != trigger) {
                        throw Exceptions.newIllegalArgumentException("Trigger {0} of the trigger lists is not the given trigger of player {1}.",
                                                                     triggerIndex, player.getIndex());
                    }

                    return running;
                }

                index -= lists[owner].length;
            }
        }

        throw Exceptions.newIllegalArgumentException("The trigger lists have no trigger {0}.", triggerIndex);
    }

    /**
     * Displays the message of an engine trigger action: trigger text of the local player while the evaluation has its world, nothing otherwise.
     *
     * @param player the player the message is for
     * @param text   the text
     */
    private void displayMessage(org.fogofwarlabs.sc4j.engine.player.@NotNull Player player, @NotNull String text) {
        Game current = this.world;

        if (current == null || player.getIndex() != this.getLocalPlayer()) {
            return;
        }

        current.getInterfaceLink().getMessageLines().writeTriggerText(text.getBytes(StandardCharsets.UTF_8), false, 0);
    }

    /**
     * @return the frozen registry of the handler of every condition type
     */
    public @NotNull FrozenSlotTable<ScrTriggerCondition> getConditionRegistry() {
        return this.conditionRegistry;
    }

    /**
     * @return the frozen registry of the handler of every action type
     */
    public @NotNull FrozenSlotTable<ScrTriggerAction> getActionRegistry() {
        return this.actionRegistry;
    }

    /**
     * Returns the victory countdown WORD. Victory, Defeat and Draw set it to {@code 1} while a trigger pauses the game and to {@code 45}
     * otherwise; the non-replay branch of the trigger update counts it down.
     *
     * @return the victory countdown
     */
    public int getVictoryCountdown() {
        return this.victoryCountdown;
    }

    /**
     * @return the game-paused DWORD as the last trigger update left it: Pause Game sets it and Unpause Game clears it; the frame runner passes it back as the phase gate of the next update
     */
    public int getPhaseGate() {
        return this.phaseGate;
    }

    /**
     * @return the trigger pause BYTE as the last trigger update left it: nonzero while a trigger paused the game, so trigger evaluation continues under the phase gate
     */
    public int getTriggersEnabledWhileGated() {
        return this.triggersEnabledWhileGated;
    }

    /**
     * Returns the seconds the trigger countdown text shows, as the once-per-second update last set it. The text keeps its value between those
     * updates, so a Set Countdown Timer shows at the next second.
     *
     * @return the shown seconds, or {@link #COUNTDOWN_HIDDEN} after the update hid the text
     */
    public int getCountdownDisplay() {
        return this.countdownDisplay;
    }

    /**
     * @return the presentation output of the last trigger update for the local player
     */
    public @NotNull TriggerEvents getEvents() {
        return this.events;
    }

    /**
     * @param index the zero-based location index
     * @return the location record
     */
    public @NotNull TriggerLocation getLocation(int index) {
        return this.locations[index];
    }

    /**
     * @param index the switch index from {@code 0} through {@code 255}
     * @return {@code true} if the switch bit is set, {@code false} otherwise
     */
    public boolean isSwitchSet(int index) {
        return (this.switches[index >>> SWITCH_DWORD_SHIFT] & 1 << (index & SWITCH_BIT_MASK)) != 0;
    }

    /**
     * @param player the trigger-owner index
     * @return the map string index stored by Set Mission Objectives
     */
    public int getMissionObjectivesStringIndex(int player) {
        return player < this.missionObjectives.length ? this.missionObjectives[player]
                                                      : this.upperMissionObjectives[player - this.missionObjectives.length];
    }

    /**
     * @return the elapsed game-clock DWORD, advanced every sixteen trigger calls
     */
    public int getElapsedClockTicks() {
        return this.elapsedClockTicks;
    }

    /**
     * @return the leaderboard type BYTE: the action id of the last leaderboard action ({@code 17..21}, {@code 33..37}, {@code 40} Greed), {@code 0} for none
     */
    public int getLeaderboardType() {
        return this.leaderboardType & BYTE_MASK;
    }

    /**
     * @return the leaderboard label map string WORD ({@code 0} for none)
     */
    public int getLeaderboardString() {
        return this.leaderboardString & WORD_MASK;
    }

    /**
     * @param position the leaderboard cache position in {@code 0..7}
     * @return the cached player slot, or {@code -1} for an unused position
     */
    public int getLeaderboardPlayerIndex(int position) {
        return this.leaderboardPlayerIndices[position];
    }

    /**
     * @param position the leaderboard cache position in {@code 0..7}
     * @return the retained leaderboard value
     */
    public int getLeaderboardValue(int position) {
        return this.leaderboardValues[position];
    }

    /**
     * Sets the address space that extended Deaths and Set Deaths operands of an EUD-mode map act on.
     * <p>
     * While {@link #getExtendedDeathsMode()} is nonzero, Deaths and Set Deaths operands that are not player groups or unit groups go through this
     * address space. The caller must bind the provider to the same world's state. A {@code null} provider selects
     * {@link ClassicAddressSpace#create(ScrTriggerContext, Game)} over the world's counters and message lines.
     *
     * @param extendedDeathsOperations the address operations, or {@code null} for the represented classic address space
     */
    public void setExtendedDeathsOperations(@Nullable ScrTriggerSystem.ExtendedDeathsOperations extendedDeathsOperations) {
        this.extendedDeathsOperations = extendedDeathsOperations;
    }

    /**
     * Finds the classic EUD address space of the game.
     *
     * @return the address space, or {@code null} if the game has not created it or uses other {@link ScrTriggerSystem.ExtendedDeathsOperations}
     */
    public @Nullable ClassicAddressSpace findAddressSpace() {
        return this.extendedDeathsOperations instanceof ClassicAddressSpace space ? space : null;
    }

    /**
     * Returns the classic EUD address space of the game. If the game has not created it, the call creates it as the first EUD access of a trigger
     * does, which changes the state of the game.
     *
     * @return the address space
     * @throws UnsupportedOperationException if the game uses other {@link ScrTriggerSystem.ExtendedDeathsOperations} or cannot create the space
     */
    public @NotNull ClassicAddressSpace requireAddressSpace() {
        if (ExtendedDeathsUtils.getExtendedDeathsOperations(this) instanceof ClassicAddressSpace space) {
            return space;
        }

        throw Exceptions.newUnsupportedOperationException("The game uses other operations than the classic EUD address space.");
    }

    /**
     * Returns the EUD mode bits the {@code TRIG} scan sets: {@link #EXTENDED_DEATHS_CONDITION_MODE} for an extended Deaths condition,
     * {@link #EXTENDED_SET_DEATHS_MODE} for an extended Set Deaths action.
     *
     * @return the EUD mode bits of the map triggers
     */
    public int getExtendedDeathsMode() {
        return this.extendedDeathsMode;
    }

    /**
     * Creates the classic trigger lists once, appending a node for every running trigger of every player of the active-player walk
     * ({@link #getNextWalkPosition}) in walk and list order, and returns their regions for the EUD address space.
     *
     * @param firstNodeBase the classic address the allocator gives the first node
     * @return the list-head region followed by the node regions
     * @throws UnsupportedOperationException if the trigger players are not bound
     */
    public @NotNull List<ClassicRegion> getClassicTriggerRegions(int firstNodeBase) {
        if (this.triggerMirror == null) {
            if (this.playerRecords == null) {
                throw Exceptions.newUnsupportedOperationException("The classic trigger lists require bound trigger players.");
            }

            ClassicTriggerMirror mirror = new ClassicTriggerMirror(firstNodeBase);

            for (int position = this.getNextWalkPosition(WALK_START); position < PlayerTable.PLAYABLE_PLAYER_SLOTS;
                 position = this.getNextWalkPosition(position)) {
                int player = this.getWalkPlayer(position);
                ScrRunningTrigger[] records = this.playerRecords[player];

                for (int index = 0; index < records.length; index++) {
                    mirror.append(player, index, records[index]);
                }
            }

            this.triggerMirror = mirror;
        }

        return this.triggerMirror.getRegions();
    }

    /**
     * Returns the classic address the allocator gives the allocation after the trigger nodes of the classic trigger lists: past the last node the
     * lists were created with ({@link #getClassicTriggerRegions}), which a released list does not move.
     *
     * @return the classic address after the trigger nodes
     * @throws UnsupportedOperationException if the classic trigger lists have not been created
     */
    public int getClassicTriggerAllocationEnd() {
        if (this.triggerMirror == null) {
            throw Exceptions.newUnsupportedOperationException("The classic trigger lists have not been created.");
        }

        return this.triggerMirror.getNextBase();
    }

    /**
     * Sets the shared script pool that Run AI Script starts records in.
     *
     * @param computerPhase the world's computer-player phase, or {@code null} without one, so Run AI Script throws an {@link UnsupportedOperationException}
     */
    public void setComputerPhase(@Nullable ComputerPlayerPhase computerPhase) {
        this.computerPhase = computerPhase;
    }

    /**
     * Sets the world whose state the trigger routines of this context act on, with its plugins that observe the triggers. Every trigger update sets
     * the world again.
     *
     * @param world the world
     */
    public void setWorld(@NotNull Game world) {
        this.world          = world;
        this.triggerPlugins = world.getGamePlugins().getTriggerPlugins();
    }

    /**
     * @return the local player DWORD of trigger evaluation, whose triggers present text, sounds, transmissions and view changes ({@code 8} when no player is local)
     */
    public int getLocalPlayer() {
        return this.localPlayerIds.getLocalPlayer();
    }

    /**
     * @return the player IDs of the local machine, whose local player is the one of trigger evaluation
     */
    public @NotNull LocalPlayerIds getLocalPlayerIds() {
        return this.localPlayerIds;
    }

    /**
     * Sets the player IDs whose local player trigger evaluation reads. Call it before {@link #initializeEvaluation}, which sets the local player.
     *
     * @param localPlayerIds the player IDs of the game's local machine
     */
    public void setLocalPlayerIds(@NotNull LocalPlayerIds localPlayerIds) {
        this.localPlayerIds = localPlayerIds;
    }

    /**
     * Returns the local player of the session, which the local player addresses of the classic memory hold and whose pass result the result cheats
     * (There Is No Cow Level, Game Over Man, Staying Alive) set.
     *
     * @return the local player of the player IDs of the session ({@link #getSessionPlayerIds()})
     */
    public int getSessionPlayer() {
        return this.getSessionPlayerIds().getLocalPlayer();
    }

    /**
     * Returns the player IDs of the session, which the classic memory holds and its writes change.
     *
     * @return the player IDs of the local machine ({@link #getLocalPlayerIds()}), or those of the replay player ({@link #setReplayPlayer}) in replay
     *         playback that presents the triggers of another player
     */
    public @NotNull LocalPlayerIds getSessionPlayerIds() {
        return this.replayPlayerIds == null ? this.localPlayerIds : this.replayPlayerIds;
    }

    /**
     * @return the multiplayer session BYTE ({@code 0} in a single-player game)
     */
    public int getMultiplayerSession() {
        return this.multiplayerSession & BYTE_MASK;
    }

    /**
     * @return the game's frame timing (the frame durations), or {@code null} when not supplied
     */
    public @Nullable GameSpeed getFrameTiming() {
        return this.frameTiming;
    }

    /**
     * Sets the game's frame timing, whose duration table an EUD region serves.
     *
     * @param frameTiming the timing the frame runner reads
     */
    public void setFrameTiming(@NotNull GameSpeed frameTiming) {
        this.frameTiming = frameTiming;
    }

    /**
     * @return the trigger-cycle WORD
     */
    public int getCycleCountdown() {
        return this.cycleCountdown;
    }

    /**
     * Sets the trigger-cycle WORD, as an EUD write of its classic address does: with {@code 0} the next frame's decrement finds it zero and
     * evaluates the triggers.
     *
     * @param value the WORD in the low sixteen bits
     */
    public void setCycleCountdown(int value) {
        this.cycleCountdown = value & WORD_MASK;
    }

    /**
     * @return the periodic callback WORD
     */
    public int getPeriodicCountdown() {
        return this.periodicCountdown;
    }

    /**
     * @return the game-clock WORD
     */
    public int getClockCountdown() {
        return this.clockCountdown;
    }

    /**
     * Returns the wait DWORD of a player. A player past {@code 7} addresses the memory after the wait DWORDs ({@link RemasteredAddressSpace}).
     *
     * @param player the player slot, any value
     * @return the wait DWORD
     * @throws UnsupportedOperationException if the memory of the DWORD is not represented
     */
    public int getWaitTimer(int player) {
        MemoryLayout layout = this.remasteredMemory.getLayout();

        return this.remasteredMemory.readDword(layout.getElementAddress(layout.getWaitTimersAddress(), player, Integer.BYTES));
    }

    /**
     * Tests the waiting byte of a player. A player past {@code 7} addresses the memory after the waiting bytes ({@link RemasteredAddressSpace}).
     *
     * @param player the player slot, any value
     * @return {@code true} if the waiting byte is nonzero, {@code false} otherwise
     * @throws UnsupportedOperationException if the memory of the byte is not represented
     */
    public boolean isWaiting(int player) {
        MemoryLayout layout = this.remasteredMemory.getLayout();

        return this.remasteredMemory.readByte(layout.getElementAddress(layout.getWaitingAddress(), player, Byte.BYTES)) != 0;
    }

    /**
     * Returns the wait of a player's triggers: the player's waiting byte and wait DWORD in the trigger globals, which every running trigger of
     * the player shares.
     *
     * @param player the player slot, {@code 0} up to {@code 7}
     * @return the wait, the same object for the player in every call
     * @throws ArrayIndexOutOfBoundsException if the player slot is out of range
     */
    public @NotNull TriggerWait getWait(int player) {
        return this.playerWaits[player];
    }

    /**
     * Sets the local player of the session of replay playback ({@link #getSessionPlayer()}): the first human of the replay. It does not change the
     * player whose triggers are presented ({@link #getLocalPlayer()}). Call it before {@link #initializeEvaluation}: playback that presents the
     * triggers of this player uses the player IDs of the local machine.
     *
     * @param replayPlayer the slot, {@code 8} for a replay without a human, or {@code -1} outside replay playback
     */
    public void setReplayPlayer(int replayPlayer) {
        this.replayPlayerIds = replayPlayer < 0 ? null : new LocalPlayerIds(replayPlayer, replayPlayer);
    }

    /**
     * Sets the leader slots of a team network game, which the active-player walk ({@link #getNextWalkPosition}) visits in force order instead of
     * slots {@code 0}-{@code 7}. Only a game with a multiplayer session and the teams option starts with leaders; a written option starts and ends
     * the walk later ({@link #setTeamWalk}).
     *
     * @param leaders the leader slot of forces {@code 1}-{@code 4}, a value outside {@code 0}-{@code 7} for none, or {@code null} without leaders
     */
    public void setTeamLeaders(int @Nullable [] leaders) {
        int slots = 0;

        for (int force = 0; leaders != null && force < PlayerTable.FORCE_COUNT; force++) {
            slots |= (leaders[force] & BYTE_MASK) << force * Byte.SIZE;
        }

        this.teamLeaderSlots = slots;

        this.setTeamWalk(leaders != null);
    }

    /**
     * Starts or ends the walk of the force leaders, as a written teams option does.
     *
     * @param enabled whether the active-player walk visits the leader of each force instead of slots {@code 0}-{@code 7}; in a game that started
     *                without teams slot {@code 0} leads all four forces
     */
    public void setTeamWalk(boolean enabled) {
        this.teamWalk = enabled;
    }

    /**
     * Returns the next position of the active-player walk, which every trigger player loop, player group and the alliance and messaging dialogs
     * share: in a team network game ({@link #setTeamLeaders}) a position is the index of a force, otherwise a slot {@code 0}-{@code 7}. The walk
     * skips the positions whose player ({@link #getWalkPlayer}) is no playable slot or is rejected by {@link Player#isActive} at the time of the
     * step. It visits a player that leads several forces once for each of them.
     *
     * @param position the position the walk returned last, or {@link #WALK_START}
     * @return the next position, or {@link PlayerTable#PLAYABLE_PLAYER_SLOTS} at the end of the walk
     * @throws IllegalStateException if the classic players have not been bound
     */
    public int getNextWalkPosition(int position) {
        Player[] players = this.players;

        if (players == null) {
            throw Exceptions.newIllegalStateException("Classic trigger players have not been initialized.");
        }

        int end = this.teamWalk ? PlayerTable.FORCE_COUNT : PlayerTable.PLAYABLE_PLAYER_SLOTS;

        for (int next = position + 1; next < end; next++) {
            int player = this.getWalkPlayer(next);

            if (player < PlayerTable.PLAYABLE_PLAYER_SLOTS && players[player].isActive()) {
                return next;
            }
        }

        return PlayerTable.PLAYABLE_PLAYER_SLOTS;
    }

    /**
     * Returns the player at a position of the active-player walk. A loop reads it before its body, which can change the leaders and the walk.
     *
     * @param position the position {@link #getNextWalkPosition} returned
     * @return the player slot
     */
    public int getWalkPlayer(int position) {
        return this.teamWalk ? this.teamLeaderSlots >>> position * Byte.SIZE & BYTE_MASK : position;
    }

    /**
     * Lists the players of one whole active-player walk ({@link #getNextWalkPosition}).
     *
     * @return the active player slots, in walk order, a player that leads several forces once for each of them
     * @throws IllegalStateException if the classic players have not been bound
     */
    public int @NotNull [] getActivePlayers() {
        int[] active = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        int count = 0;

        for (int position = this.getNextWalkPosition(WALK_START); position < PlayerTable.PLAYABLE_PLAYER_SLOTS;
             position = this.getNextWalkPosition(position)) {
            active[count++] = this.getWalkPlayer(position);
        }

        return Arrays.copyOf(active, count);
    }

    /**
     * Returns the pending result byte of a player. A player past {@code 7} addresses the memory after the result bytes
     * ({@link RemasteredAddressSpace}): players {@code 8..15} read the waiting bytes.
     *
     * @param player the trigger-owner index, any value
     * @return the pending trigger result byte of the player
     * @throws UnsupportedOperationException if the memory of the byte is not represented
     */
    public int getPlayerResult(int player) {
        MemoryLayout layout = this.remasteredMemory.getLayout();

        return this.remasteredMemory.readByte(layout.getElementAddress(layout.getPlayerResultsAddress(), player, Byte.BYTES));
    }

    /**
     * @param player the trigger-owner index
     * @return {@code true} if the active-player walk visited the player when classic trigger players were bound, {@code false} otherwise
     */
    public boolean isInitiallyActive(int player) {
        return this.initiallyActive[player] != 0;
    }

    /**
     * @return {@code true} if the stop byte is set or the session state is {@link #STOPPING_SESSION_STATE}, so the record and action loops stop, {@code false} otherwise
     */
    boolean isEvaluationStopped() {
        return (this.evaluationStopFlags & BYTE_MASK) != 0 || this.decodedSessionState == STOPPING_SESSION_STATE;
    }

    /**
     * Finds the frame the interface shows for a wireframe frame: another installed frame when the triggers changed the picture of the frame through
     * the EUD address space ({@link ClassicAddressSpace#findShownWireframe}).
     *
     * @param sheet the wireframe sheet
     * @param frame the wireframe frame
     * @return the shown frame, the frame itself before the first EUD access
     */
    public int findShownWireframe(ClassicWireframeRegion.@NotNull Sheet sheet, int frame) {
        return this.extendedDeathsOperations instanceof ClassicAddressSpace space ? space.findShownWireframe(sheet, frame) : frame;
    }

    /**
     * @return {@code true} if a trigger accessed an EUD address the address space does not serve, which stops trigger evaluation and ends the game after the frame, {@code false} otherwise
     */
    public boolean hasEudFailure() {
        return this.eudFailed;
    }

    /**
     * @return the classic DWORD address of the trigger access that ended the game, or {@code 0} without an EUD failure
     */
    public int getEudFailureAddress() {
        return this.eudFailureAddress;
    }

    /**
     * Sets the pending trigger result byte of a player at the byte {@link #getPlayerResult} reads.
     *
     * @param player the trigger-owner index, any value
     * @param value  the result byte in the low eight bits
     * @throws UnsupportedOperationException if the memory of the byte is not represented
     */
    void setPlayerResult(int player, int value) {
        MemoryLayout layout = this.remasteredMemory.getLayout();

        this.remasteredMemory.writeByte(layout.getElementAddress(layout.getPlayerResultsAddress(), player, Byte.BYTES), value);
    }

    /**
     * Ends the game for a player as the Victory, Defeat and Draw actions do: Defeat and Draw fail against a pending victory or secured
     * result; otherwise a human or computer player receives the pending result and the victory countdown reloads ({@code 1} while triggers run
     * during the phase gate). The trigger step of the frame then applies the pending results ({@link ScrTriggerSystem}).
     *
     * @param player the trigger-owner index
     * @param result {@link TriggerPlayerResults#VICTORY}, {@link TriggerPlayerResults#DEFEAT} or {@link TriggerPlayerResults#DRAW}
     * @return {@code true} if the game ended for the player, {@code false} if a Defeat or Draw met a victory or secured result
     * @throws IllegalArgumentException      if the result is not victory, defeat or draw
     * @throws IllegalStateException         if players have not been bound
     * @throws UnsupportedOperationException if the player's record or result byte is not represented
     */
    public boolean endGame(int player, int result) {
        if (result != TriggerPlayerResults.VICTORY && result != TriggerPlayerResults.DEFEAT && result != TriggerPlayerResults.DRAW) {
            throw Exceptions.newIllegalArgumentException("A game ends in victory, defeat or a draw, not in the result {0}.", result);
        }

        int pending = this.getPlayerResult(player);

        if (result != TriggerPlayerResults.VICTORY && (pending == TriggerPlayerResults.VICTORY || pending == TriggerPlayerResults.SECURED)) {
            return false;
        }

        int playerType = this.getPlayerType(player);

        if (playerType == PlayerTypes.HUMAN || playerType == PlayerTypes.COMPUTER) {
            this.setPlayerResult(player, result);
        }

        this.victoryCountdown = this.triggersEnabledWhileGated != 0 ? 1 : VICTORY_COUNTDOWN_RELOAD;

        return true;
    }

    /**
     * Returns the deaths of a unit type for a player as the Deaths condition reads them for one player: the loss counter, or in EUD mode
     * ({@link #getExtendedDeathsMode()}) the DWORD of the EUD address space the player and unit type address (the loss counters for the unit
     * groups).
     *
     * @param player   the player slot, any value in EUD mode, below {@code 12} otherwise
     * @param unitType the unit type or unit group (its low WORD is used)
     * @return the deaths, {@code 0} for a unit operand above the unit groups outside EUD mode
     * @throws UnsupportedOperationException if the evaluation controls are missing, or the EUD address space does not represent the DWORD
     */
    public int getDeaths(int player, int unitType) {
        return ExtendedDeathsUtils.readPlayerDeaths(this, player, unitType & WORD_MASK, -1);
    }

    /**
     * Sets the deaths of a unit type for a player as Set Deaths sets them for one player: outside EUD mode the loss counter of a player below
     * {@code 8}, in EUD mode ({@link #getExtendedDeathsMode()}) the loss counter for the unit groups and else the DWORD of the EUD address space.
     *
     * @param player   the player slot
     * @param unitType the unit type or unit group (its low WORD is used)
     * @param modifier {@link TriggerModifiers#SET_TO}, {@link TriggerModifiers#ADD} or {@link TriggerModifiers#SUBTRACT}
     * @param amount   the amount; a subtraction clamps at zero
     * @throws IllegalArgumentException      if the modifier is not set, add or subtract
     * @throws UnsupportedOperationException if the evaluation controls are missing, or the EUD address space does not represent the DWORD
     */
    public void setDeaths(int player, int unitType, int modifier, int amount) {
        requireNumericModifier(modifier);

        ExtendedDeathsUtils.writePlayerDeaths(this, player, unitType & WORD_MASK, modifier, amount, -1, false);
    }

    /**
     * Sets or clears a switch, as Set Switch does with the set and clear states.
     *
     * @param index the switch index from {@code 0} through {@code 255}
     * @param set   {@code true} to set the switch, {@code false} to clear it
     * @throws IllegalArgumentException if the index is not a switch
     */
    public void setSwitch(int index, boolean set) {
        int bit = 1 << (requireSwitch(index) & SWITCH_BIT_MASK);

        if (set) {
            this.switches[index >>> SWITCH_DWORD_SHIFT] |= bit;
        } else {
            this.switches[index >>> SWITCH_DWORD_SHIFT] &= ~bit;
        }
    }

    /**
     * Toggles a switch, as Set Switch does with the toggle state.
     *
     * @param index the switch index from {@code 0} through {@code 255}
     * @throws IllegalArgumentException if the index is not a switch
     */
    public void toggleSwitch(int index) {
        this.switches[requireSwitch(index) >>> SWITCH_DWORD_SHIFT] ^= 1 << (index & SWITCH_BIT_MASK);
    }

    /**
     * @return the countdown timer in seconds, which the Countdown Timer condition compares
     */
    public int getCountdownTimer() {
        return this.countdownTimer;
    }

    /**
     * Sets the countdown timer as Set Countdown Timer does: set, add or subtract (another modifier keeps the value), then the value is clamped to
     * {@code 0} through {@code 359999} seconds.
     *
     * @param modifier {@link TriggerModifiers#SET_TO}, {@link TriggerModifiers#ADD} or {@link TriggerModifiers#SUBTRACT}
     * @param seconds  the seconds
     */
    public void modifyCountdownTimer(int modifier, int seconds) {
        int value = this.countdownTimer;

        switch (modifier) {
            case TriggerModifiers.SET_TO -> value = seconds;
            case TriggerModifiers.ADD -> value += seconds;
            case TriggerModifiers.SUBTRACT -> value -= seconds;
            default -> {
            }
        }

        this.countdownTimer = Math.min(Math.max(value, 0), COUNTDOWN_MAXIMUM);
    }

    /**
     * @return {@code true} if Pause Timer paused the countdown timer, {@code false} otherwise
     */
    public boolean isCountdownPaused() {
        return this.countdownPaused != 0;
    }

    /**
     * Pauses or resumes the countdown timer, as Pause Timer and Unpause Timer do.
     *
     * @param paused {@code true} to pause the countdown, {@code false} to resume it
     */
    public void setCountdownPaused(boolean paused) {
        this.countdownPaused = paused ? 1 : 0;
    }

    /**
     * Sets the mission objectives of a player as Set Mission Objectives does: the string index is stored for players {@code 0} through
     * {@code 11}; for a later player it is written to the player's mission objectives DWORD of the game data through the EUD address
     * space. The objectives show the map string, which may be a registered string ({@link MapStringSection#registerString}).
     *
     * @param player      the player slot
     * @param stringIndex the map string index
     * @throws UnsupportedOperationException if the address space does not represent the DWORD of a player past {@code 11}
     */
    public void setMissionObjectives(int player, int stringIndex) {
        if (Integer.compareUnsigned(player, PlayerTable.PLAYER_SLOTS) < 0) {
            this.setMissionObjectivesStringIndex(player, stringIndex);
        } else {
            ExtendedDeathsUtils.writeGameDataDword(this, MISSION_OBJECTIVES_OFFSET + Integer.BYTES * player, stringIndex);
        }
    }

    /**
     * Shows a leaderboard as the leaderboard actions without a location do: the leaderboard calculation is scheduled for the next frame and the
     * type, unit operand, goal and label are stored. The label is a map string, which may be a registered string
     * ({@link MapStringSection#registerString}).
     * <p>
     * The type is {@link TriggerActionIds#LEADERBOARD_CONTROL}, {@link TriggerActionIds#LEADERBOARD_RESOURCES},
     * {@link TriggerActionIds#LEADERBOARD_KILLS}, {@link TriggerActionIds#LEADERBOARD_POINTS} or one of their goal forms. The operand is the unit
     * type of the control and kills forms, the resource type of the resources forms or the score type of the points forms.
     *
     * @param type        the leaderboard action type
     * @param unitType    the unit, resource or score operand (its low WORD is used)
     * @param goal        the goal of the goal forms
     * @param stringIndex the map string index of the label
     * @throws IllegalArgumentException if the type is not a leaderboard type without a location
     */
    public void showLeaderboard(int type, int unitType, int goal, int stringIndex) {
        switch (type) {
            case TriggerActionIds.LEADERBOARD_CONTROL, TriggerActionIds.LEADERBOARD_RESOURCES, TriggerActionIds.LEADERBOARD_KILLS,
                 TriggerActionIds.LEADERBOARD_POINTS, TriggerActionIds.LEADERBOARD_GOAL_CONTROL, TriggerActionIds.LEADERBOARD_GOAL_RESOURCES,
                 TriggerActionIds.LEADERBOARD_GOAL_KILLS, TriggerActionIds.LEADERBOARD_GOAL_POINTS -> {
                this.storeLeaderboard(type, unitType, goal, stringIndex);
            }
            default -> throw Exceptions.newIllegalArgumentException("Leaderboard type {0} is not a leaderboard without a location.", type);
        }
    }

    /**
     * Shows a leaderboard of the units at a location, as Leaderboard Control At Location and its goal form do with a location.
     *
     * @param type        {@link TriggerActionIds#LEADERBOARD_CONTROL_AT_LOCATION} or {@link TriggerActionIds#LEADERBOARD_GOAL_CONTROL_AT_LOCATION}
     * @param location    the zero-based location index
     * @param unitType    the unit type (its low WORD is used)
     * @param goal        the goal of the goal form
     * @param stringIndex the map string index of the label
     * @throws IllegalArgumentException if the type is not a leaderboard type with a location or the location is not a location index
     */
    public void showLeaderboardAt(int type, int location, int unitType, int goal, int stringIndex) {
        if (type != TriggerActionIds.LEADERBOARD_CONTROL_AT_LOCATION && type != TriggerActionIds.LEADERBOARD_GOAL_CONTROL_AT_LOCATION) {
            throw Exceptions.newIllegalArgumentException("Leaderboard type {0} is not a leaderboard at a location.", type);
        }

        this.leaderboardLocation = requireLocation(location);

        this.storeLeaderboard(type, unitType, goal, stringIndex);
    }

    /**
     * Shows the Greed leaderboard of the minerals and gas of every player, as Leaderboard Greed does.
     *
     * @param goal the resources goal
     */
    public void showGreedLeaderboard(int goal) {
        this.periodicCountdown   = 1;
        this.leaderboardType     = TriggerActionIds.LEADERBOARD_GREED;
        this.leaderboardGoal     = goal;
        this.leaderboardUnitType = TriggerScoreActionsUtils.RESOURCE_BOTH;
    }

    /**
     * @return {@code true} if the leaderboards include computer players, {@code false} otherwise
     */
    public boolean areLeaderboardComputersIncluded() {
        return this.leaderboardComputers != 0;
    }

    /**
     * Includes or excludes computer players in the leaderboards, as Leaderboard Computer Players does with the set and clear states.
     *
     * @param included {@code true} to include computer players, {@code false} to exclude them
     */
    public void setLeaderboardComputersIncluded(boolean included) {
        this.leaderboardComputers = included ? 1 : 0;
    }

    /**
     * Pings the minimap of the local player at a position, as Minimap Ping does at the center of its location; for any other player the call
     * does nothing.
     *
     * @param player    the player whose triggers ping
     * @param positionX the horizontal map position in pixels
     * @param positionY the vertical map position in pixels
     */
    public void pingMinimap(int player, int positionX, int positionY) {
        if (player == this.getLocalPlayer()) {
            this.events.add(TriggerEvents.MINIMAP_PING, positionX, positionY, 0);
        }
    }

    /**
     * Plays a sound file of the map archive for the local player, as Play WAV plays the sound its map string names: nothing while replaying or
     * for any other player. The path is cut at {@link TriggerEvents#SOUND_PATH_LIMIT} bytes.
     *
     * @param player the player whose triggers play the sound
     * @param path   the sound file path in the map archive, as the map strings hold it
     */
    public void playSound(int player, byte @NotNull [] path) {
        this.playSound(player, 0, path);
    }

    /**
     * Plays a sound file for the local player ({@link #playSound(int, byte[])}).
     *
     * @param player      the player whose triggers play the sound
     * @param stringIndex the map string index that named the path, {@code 0} for a path without one
     * @param path        the sound file path
     */
    void playSound(int player, int stringIndex, byte @NotNull [] path) {
        Game world = this.world;

        if (world != null && world.isReplayPlayback() || player != this.getLocalPlayer()) {
            return;
        }

        this.events.addSound(stringIndex, path.length > TriggerEvents.SOUND_PATH_LIMIT ? Arrays.copyOf(path, TriggerEvents.SOUND_PATH_LIMIT) : path);
    }

    /**
     * Shows text for the local player as Display Text Message shows its map string ({@link MessageLines#writeTriggerText(byte[], boolean, int)}):
     * when the subtitle option is on or the display is forced; for any other player the call does nothing.
     *
     * @param player the player whose triggers show the text
     * @param text   the text
     * @param forced whether the display is forced, as the always-display flag of the action
     */
    public void displayText(int player, @NotNull String text, boolean forced) {
        if (player != this.getLocalPlayer()) {
            return;
        }

        this.events.add(TriggerEvents.TEXT, 0, forced ? 1 : 0, 0);

        if (this.world != null) {
            this.world.getInterfaceLink().getMessageLines().writeTriggerText(text.getBytes(StandardCharsets.UTF_8), forced, 0);
        }
    }

    /**
     * Shows the talking portrait of a unit type for the local player, as Talking Portrait does: the portrait talks for the duration like the
     * portrait of a Transmission, and its timer ends the local player's trigger wait as a Transmission's does ({@link #completeTransmission()});
     * for any other player the call does nothing.
     *
     * @param player       the player whose triggers show the portrait
     * @param unitType     the unit type whose portrait talks (its low WORD is used)
     * @param milliseconds the talking duration in milliseconds
     */
    public void showTalkingPortrait(int player, int unitType, int milliseconds) {
        if (player == this.getLocalPlayer()) {
            this.events.add(TriggerEvents.TRANSMISSION, unitType & WORD_MASK, TriggerEvents.NO_POSITION, TriggerEvents.NO_POSITION, milliseconds);
        }
    }

    /**
     * Mutes or unmutes unit speech as Mute Unit Speech and Unmute Unit Speech do: the event reaches the consumer, which applies the local-player
     * test, and the local interface follows at once when the player is the local player.
     *
     * @param player the player whose triggers mute or unmute
     * @param muted  {@code true} to mute unit speech, {@code false} to unmute it
     */
    public void setUnitSpeechMuted(int player, boolean muted) {
        this.events.add(muted ? TriggerEvents.UNIT_SPEECH_MUTE : TriggerEvents.UNIT_SPEECH_UNMUTE, player, 0, 0);

        if (this.world != null && player == this.getLocalPlayer()) {
            this.world.getInterfaceLink().getLocalInterface().setUnitSpeechMuted(muted ? 1 : 0);
        }
    }

    /**
     * Sets the alliance of a player toward a target as Set Alliance Status does for one selected player, then the player's units drop targets
     * that became allied and, for the local player, the local relations and selection circles follow.
     *
     * @param player   the player whose alliance row changes, {@code 0} through {@code 7}
     * @param target   the target player, {@code 0} through {@code 12}; the player itself is never changed
     * @param relation {@link PlayerRelations#ENEMY}, {@link PlayerRelations#ALLIED} or {@link PlayerRelations#ALLIED_VICTORY}
     * @throws IllegalArgumentException      if the player, the target or the relation is outside its values
     * @throws UnsupportedOperationException if the context has no world
     */
    public void setAllianceStatus(int player, int target, int relation) {
        requireTriggerPlayer(player);

        if (target < 0 || target > PlayerTable.PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("Alliance target {0} is not a player 0 through 12.", target);
        }

        if (relation != PlayerRelations.ENEMY && relation != PlayerRelations.ALLIED && relation != PlayerRelations.ALLIED_VICTORY) {
            throw Exceptions.newIllegalArgumentException("Alliance relation {0} is not enemy, allied or allied victory.", relation);
        }

        Game current = ScrTriggerSystem.requireWorld(this, "Set Alliance Status");

        TriggerActionsUtils.setAllianceStatus(this, player, target, relation);

        this.applyAllianceChange(current, player);
    }

    /**
     * Applies the effects of changed alliances of a player: the player's units drop targets that became allied, and for the local player the
     * local relation table and the selection circles follow.
     *
     * @param world  the world
     * @param player the player whose alliance row changed
     */
    void applyAllianceChange(@NotNull Game world, int player) {
        world.getTriggerUnitActions().clearAlliedOrderTargets(player);

        if (player == this.getLocalPlayer()) {
            world.getSelectionImages().updateLocalRelations();
        }
    }

    /**
     * Starts a computer script for a player as Run AI Script does: scripts outside the list human players may start run only for computer
     * players, and the rescue script also for neutral players.
     *
     * @param player the player that runs the script
     * @param script the four-character script ID, its first character in the low byte
     * @return {@code true} if the script started, {@code false} if the player may not run it
     * @throws UnsupportedOperationException if the script runs without the shared computer script pool
     */
    public boolean runAiScript(int player, int script) {
        return TriggerActionsUtils.runScript(this, player, script, null);
    }

    /**
     * Starts a computer script for a player at a location as Run AI Script At Location does, with the owner gate of {@link #runAiScript}.
     *
     * @param player   the player that runs the script
     * @param script   the four-character script ID, its first character in the low byte
     * @param location the zero-based location index whose bounds the script receives
     * @return {@code true} if the script started, {@code false} if the player may not run it
     * @throws IllegalArgumentException      if the location is not a location index
     * @throws UnsupportedOperationException if the script runs without the shared computer script pool
     */
    public boolean runAiScriptAt(int player, int script, int location) {
        TriggerLocation area = this.locations[requireLocation(location)];

        return TriggerActionsUtils.runScript(this, player, script, new int[]{area.getLeft(), area.getTop(), area.getRight(), area.getBottom()});
    }

    /**
     * Returns a score of a player as the Score and Highest Score conditions read it. The score types {@code 0} through {@code 7} are total,
     * units, buildings, units and buildings, kills, razings, kills and razings and custom; a later type reads {@code 0}.
     *
     * @param player    the player slot
     * @param scoreType the score type
     * @return the score
     * @throws UnsupportedOperationException if the evaluation controls are missing
     */
    public int getScore(int player, int scoreType) {
        return TriggerConditions.readPlayerCounter(this, player, scoreType, TriggerConditions.COUNTER_SCORE);
    }

    /**
     * Sets a score of a player as Set Score does for one player: the total score splits the amount into quarters and the combined types into
     * halves over their scores; a subtraction clamps at zero.
     *
     * @param player    the player, {@code 0} through {@code 7}
     * @param scoreType the score type ({@link #getScore}); a later type changes nothing
     * @param modifier  {@link TriggerModifiers#SET_TO}, {@link TriggerModifiers#ADD} or {@link TriggerModifiers#SUBTRACT}
     * @param amount    the amount
     * @throws IllegalArgumentException      if the player is not {@code 0} through {@code 7} or the modifier is not set, add or subtract
     * @throws UnsupportedOperationException if the evaluation controls are missing
     */
    public void setScore(int player, int scoreType, int modifier, int amount) {
        requireTriggerPlayer(player);
        requireNumericModifier(modifier);

        TriggerScoreActionsUtils.modifyScore(this.requireAccounting(), player, scoreType, modifier, amount);
    }

    /**
     * Returns the kills of a unit type by a player as the Kill and Most Kills conditions read them.
     *
     * @param player   the player slot
     * @param unitType the unit type or unit group (its low WORD is used)
     * @return the kills, {@code 0} for a unit operand above the unit groups
     * @throws UnsupportedOperationException if the evaluation controls are missing
     */
    public int getKills(int player, int unitType) {
        return TriggerConditions.readPlayerCounter(this, player, unitType & WORD_MASK, TriggerConditions.COUNTER_KILLS);
    }

    /**
     * Counts the units of a unit type a player commands, as the Command and Command the Most conditions count them.
     * <p>
     * The counts come from the count cache. During the walk of a trigger pass the cache holds the pass's counts, as for the walk's own
     * conditions; outside the walk the cache is reset first, so the count is the current one. Every reset copies all counts again, and the
     * cache is part of the full state hash, not of the shared one.
     *
     * @param player    the player slot; {@code 12} and above count {@code 0}
     * @param unitType  the unit type or unit group (its low WORD is used); above the unit groups counts {@code 0}
     * @param completed {@code true} to count completed units only (every comparison but At Most), {@code false} to count all units
     * @return the unit count
     * @throws UnsupportedOperationException if the evaluation controls are missing
     */
    public int countCommandedUnits(int player, int unitType, boolean completed) {
        this.resetCountCacheOutsidePass();

        TriggerConditions.prepareCommandCounts(this);

        return TriggerConditions.countPlayerUnits(this, player, unitType, completed);
    }

    /**
     * Counts the units of a unit type a player has at a location, as the Bring and Command the Most At conditions count them: the units of the
     * location rectangle that pass its elevation filter and are neither hallucinations nor subunits; completed units also count their loaded
     * units, hangar units and carried powerup.
     * <p>
     * The counts come from the count cache under the rule of {@link #countCommandedUnits}; the cache holds one location at a time, so a count at
     * another location fills it again.
     *
     * @param player    the player slot; {@code 12} and above count {@code 0}
     * @param unitType  the unit type or unit group (its low WORD is used); above the unit groups counts {@code 0}
     * @param location  the zero-based location index
     * @param completed {@code true} to count completed units only (every comparison but At Most), {@code false} to count all units
     * @return the unit count
     * @throws IllegalArgumentException      if the location is not a location index
     * @throws UnsupportedOperationException if the context has no world or the world has no unit spatial index
     */
    public int countUnitsAt(int player, int unitType, int location, boolean completed) {
        requireLocation(location);

        this.resetCountCacheOutsidePass();

        TriggerConditions.prepareLocationCounts(this, location);

        return TriggerConditions.countPlayerUnits(this, player, unitType, completed);
    }

    /**
     * Counts the opponents of a player as the Opponents condition counts them for one player: none for a player from {@code 8} and for
     * rescuable and neutral players; otherwise every active player that is not rescuable or neutral and lacks mutual allied victory with the
     * player or one of its mutual allies.
     *
     * @param player the player slot
     * @return the number of opponents
     */
    public int countOpponents(int player) {
        return TriggerConditions.countOpponents(this, player);
    }

    /**
     * Resets the count cache mode outside the walk of a trigger pass, so the next count fills the cache again.
     */
    private void resetCountCacheOutsidePass() {
        if (!this.passRunning) {
            this.preparationFlag = 0;
        }
    }

    /**
     * Stores the shown leaderboard and schedules its calculation for the next frame.
     *
     * @param type        the leaderboard action type
     * @param unitType    the unit, resource or score operand
     * @param goal        the goal
     * @param stringIndex the map string index of the label
     */
    void storeLeaderboard(int type, int unitType, int goal, int stringIndex) {
        this.periodicCountdown   = 1;
        this.leaderboardType     = type;
        this.leaderboardUnitType = unitType & WORD_MASK;
        this.leaderboardGoal     = goal;
        this.leaderboardString   = stringIndex;
    }

    /**
     * @param player the trigger-owner index
     * @return the number of running records of the player
     * @throws IllegalStateException if players have not been bound
     */
    public int getPlayerRecordCount(int player) {
        if (this.playerRecords == null) {
            throw Exceptions.newIllegalStateException("Classic trigger players have not been initialized.");
        }

        return this.playerRecords[player].length;
    }

    /**
     * Returns the player-type byte of a player's record: an observer slot id names the observer record of its index ({@code 12..15}), any
     * other id the record of that index. Records {@code 0..7} are the trigger players and {@code 8..11} the world's other players; observer
     * records read as {@link PlayerTypes#NONE}.
     *
     * @param player the trigger-owner index, any value
     * @return the player-type byte
     * @throws IllegalStateException         if players have not been bound
     * @throws UnsupportedOperationException if the record lies past the sixteen player records, or is one of records {@code 8..11} while the evaluation runs without a world
     */
    int getPlayerType(int player) {
        int record = PlayerTable.isObserverSlot(player) ? player - PlayerTable.FIRST_OBSERVER_SLOT + PlayerTable.PLAYER_SLOTS : player;

        if (Integer.compareUnsigned(record, PlayerTable.PLAYABLE_PLAYER_SLOTS) < 0) {
            return this.requirePlayer(record).getType() & BYTE_MASK;
        }

        if (Integer.compareUnsigned(record, PlayerTable.PLAYER_SLOTS) < 0) {
            Player other = ScrTriggerSystem.requireWorld(this, "A player record above player 7").getPlayerTable().getPlayer(record);

            return other == null ? PlayerTypes.NONE : other.getType() & BYTE_MASK;
        }

        if (Integer.compareUnsigned(record, PlayerTable.PLAYER_SLOTS + PlayerTable.OBSERVER_SLOTS) < 0) {
            return PlayerTypes.NONE;
        }

        throw Exceptions.newUnsupportedOperationException("The player record of current player 0x{0} lies past the sixteen player records.",
                                                          String.format("%08X", player));
    }

    /**
     * Returns a bound trigger player ({@link #initializeClassicPlayerRecords}), as every evaluation has them.
     *
     * @param player the trigger-owner index
     * @return the player
     * @throws IllegalStateException if players have not been bound
     */
    @NotNull Player requirePlayer(int player) {
        Player[] players = this.players;

        if (players == null) {
            throw Exceptions.newIllegalStateException("Classic trigger players have not been initialized.");
        }

        return players[player];
    }

    /**
     * @return the accounting of the evaluation controls ({@link #initializeEvaluation}), as every evaluation has them
     * @throws UnsupportedOperationException if the evaluation controls have not been supplied
     */
    @NotNull UnitAccounting requireAccounting() {
        UnitAccounting accounting = this.accounting;

        if (accounting == null) {
            throw Exceptions.newUnsupportedOperationException("Trigger evaluation requires its evaluation controls.");
        }

        return accounting;
    }

    /**
     * @return the player relations of the evaluation controls ({@link #initializeEvaluation}), as every evaluation has them
     * @throws UnsupportedOperationException if the evaluation controls have not been supplied
     */
    @NotNull PlayerRelations requireRelations() {
        PlayerRelations relations = this.relations;

        if (relations == null) {
            throw Exceptions.newUnsupportedOperationException("Trigger evaluation requires its evaluation controls.");
        }

        return relations;
    }

    /**
     * @return the current-player DWORD written by the established evaluation iterator
     * @throws IllegalStateException if evaluation has not written the current-player DWORD
     */
    public int getCurrentPlayerIndex() {
        if (!this.currentPlayerInitialized) {
            throw Exceptions.newIllegalStateException("The current trigger player has not been established.");
        }

        return this.currentPlayer;
    }

    /**
     * @return the number of running records of players {@code 0}-{@code 7}, the plain WORD count of the saved trigger part
     */
    public int getSavedRecordCount() {
        int count = 0;

        if (this.playerRecords != null) {
            for (ScrRunningTrigger[] records : this.playerRecords) {
                count += records.length;
            }
        }

        return count;
    }

    /**
     * @return the unit property records of the map's {@code UPRP} section, which Create Unit with Properties reads and a saved game keeps; zero when the map has none
     */
    public byte @NotNull [] getSavedUnitProperties() {
        byte[] properties = new byte[UNIT_PROPERTIES_SIZE];

        if (this.unitProperties != null) {
            System.arraycopy(this.unitProperties, 0, properties, 0, Math.min(this.unitProperties.length, UNIT_PROPERTIES_SIZE));
        }

        return properties;
    }

    /**
     * @return a copy of the initially-active bytes of players {@code 0}-{@code 7}, which a saved game keeps
     */
    public byte @NotNull [] getSavedInitiallyActive() {
        return this.initiallyActive.clone();
    }

    /**
     * @param player the player slot
     * @param index  the record index in evaluation order
     * @return a copy of the retained trigger record
     * @throws IllegalStateException if record storage has not been loaded
     */
    public byte @NotNull [] getPlayerRecord(int player, int index) {
        if (this.playerRecords == null) {
            throw Exceptions.newIllegalStateException("Trigger records have not been loaded.");
        }

        return TriggerRecordCodec.exportRecord(this.playerRecords[player][index]);
    }

    /**
     * @return the retained semantic accounting snapshot, or {@code null} before the first condition update
     */
    public @Nullable UnitAccounting.TriggerSnapshot getAccountingSnapshot() {
        return this.accountingSnapshot;
    }


    /**
     * Returns the outcome screen that the non-replay branch of the last trigger update made due; the next trigger update clears it: when the
     * countdown reaches zero it reloads {@code 45}; a local player's defeat shows the defeat screen and a victory or draw the victory screen; an
     * observing local player sees the victory screen once every initially active player has a victory state.
     *
     * @return {@link #OUTCOME_DEFEAT_SCREEN} for the defeat screen, {@link #OUTCOME_VICTORY_SCREEN} for the victory screen, or {@code 0} when none is due
     */
    public int getOutcomeDisplay() {
        return this.outcomeDisplay;
    }

    /**
     * Applies the Pause command: when the game-paused DWORD is clear it becomes {@code 1}, so the next loop iteration runs commands and triggers but
     * no frame. The trigger pause BYTE is left to the Pause Game action.
     *
     * @return {@code true} if the game was running and the call paused it, {@code false} otherwise
     */
    public boolean pauseGame() {
        if (this.phaseGate != 0) {
            return false;
        }

        this.phaseGate = 1;

        return true;
    }

    /**
     * Applies the Resume command by clearing the game-paused DWORD.
     *
     * @return {@code true} if the game was paused and the call resumed it, {@code false} otherwise
     */
    public boolean resumeGame() {
        if (this.phaseGate == 0) {
            return false;
        }

        this.phaseGate = 0;

        return true;
    }

    /**
     * Requests Pause Game for the next trigger step, as a plugin does without a trigger record. The step runs the action's rule before its
     * triggers, after it advanced its clocks with the frame's paused state ({@link ScrTriggerSystem#update}): nothing in a multiplayer session or
     * while Pause Game already paused the game; otherwise the game is paused, the triggers keep running and the game pause event is raised, until
     * Unpause Game. A request replaces an earlier one of the same step; a step that the Pause command keeps from running drops it.
     */
    public void requestPauseGame() {
        this.pauseRequest = PAUSE_REQUEST;
    }

    /**
     * Requests Unpause Game for the next trigger step, as a plugin does without a trigger record. The step runs the action's rule before its
     * triggers ({@link ScrTriggerSystem#update}): nothing in a multiplayer session or while Pause Game did not pause the game; otherwise the trigger
     * pause and the game-paused DWORD clear and the game pause event is raised. A request replaces an earlier one of the same step.
     */
    public void requestUnpauseGame() {
        this.pauseRequest = UNPAUSE_REQUEST;
    }

    /**
     * Reports that the local Transmission portrait was hidden when its timer expired: outside a multiplayer session it continues into the arrival
     * callback, which ends the local player's trigger wait and sets the trigger cycle WORD to {@code 1}. The portrait timer runs on wall-clock
     * milliseconds, so the consumer of {@link TriggerEvents#TRANSMISSION} reports it between frames; it is not recorded in replays.
     */
    public void completeTransmission() {
        int localPlayer = this.getLocalPlayer();

        if (localPlayer >= 0 && localPlayer < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            this.completeTransmission(localPlayer);
        }
    }

    /**
     * Runs the Transmission arrival callback: ends the player's transmission wait outside a multiplayer session and sets the trigger cycle WORD
     * to {@code 1}.
     *
     * @param player the local player whose transmission wait ended
     * @throws UnsupportedOperationException if the player is not a trigger player
     */
    private void completeTransmission(int player) {
        if (player < 0 || player >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            throw Exceptions.newUnsupportedOperationException("Transmission arrival for local player {0} requires a trigger player.", player);
        }

        if ((this.multiplayerSession & BYTE_MASK) != 0) {
            return;
        }

        this.endWait(player);
    }

    /**
     * Applies the local Escape skip. Outside a multiplayer session and for a campaign mission WORD ({@code 0} in custom games) below the
     * unskippable missions, every running record of the local player with running actions and without disabled wait skipping gets
     * {@link TriggerFlags#EXECUTION_IGNORE_INTERFACE_ACTIONS}, which makes its Wait and Transmission actions finish at once; for each such record
     * the local wait ends, the trigger cycle WORD becomes {@code 1}, the trigger-text message lines are cleared and a
     * {@link TriggerEvents#TRANSMISSION_SKIP} event is added. It is a local input, not recorded in replays.
     *
     * @param campaignMission the campaign mission WORD, {@code 0} outside campaigns
     * @throws UnsupportedOperationException if the local player is not a trigger player
     */
    public void skipTransmissions(int campaignMission) {
        if ((this.multiplayerSession & BYTE_MASK) != 0 || (campaignMission & WORD_MASK) >= UNSKIPPABLE_MISSION || this.playerRecords == null) {
            return;
        }

        int localPlayer = this.getLocalPlayer();

        if (localPlayer < 0 || localPlayer >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            throw Exceptions.newUnsupportedOperationException("Transmission skip for local player {0} requires a trigger player.", localPlayer);
        }

        for (ScrRunningTrigger record : this.playerRecords[localPlayer]) {
            if ((record.executionFlags & TriggerFlags.EXECUTION_ACTIONS_RUNNING) == 0 ||
                (record.executionFlags & TriggerFlags.EXECUTION_WAIT_SKIPPING_DISABLED) != 0) {
                continue;
            }

            record.executionFlags |= TriggerFlags.EXECUTION_IGNORE_INTERFACE_ACTIONS;

            this.endWait(localPlayer);

            if (this.world != null) {
                this.world.getInterfaceLink().getMessageLines().clearTriggerText();
            }

            this.events.add(TriggerEvents.TRANSMISSION_SKIP, 0, 0, 0);
        }
    }

    /**
     * Reports that the local camera reached the target of a waiting Center View, as the scroll arrival callback: the local player's trigger wait ends
     * and the trigger cycle WORD becomes {@code 1}. Without a pending waiting Center View, the call leaves the state unchanged.
     */
    public void completeCenterView() {
        if (!this.centerViewPending) {
            return;
        }

        this.centerViewPending = false;

        int localPlayer = this.getLocalPlayer();

        if (localPlayer >= 0 && localPlayer < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            this.endWait(localPlayer);
        }
    }

    /**
     * Copies an {@code MRGN} payload into the location records, each record as the map's location reads it ({@link MapLocations#readLocation}).
     * Only the short ({@link MapLocations#SHORT_LOCATION_COUNT} records) and the full ({@link #LOCATION_COUNT} records) section sizes are
     * accepted ({@link MapLocations#isSectionSize}).
     *
     * @param payload the complete section payload
     * @throws UnsupportedOperationException if the payload has neither the short nor the full section size
     */
    public void loadLocations(byte @NotNull [] payload) {
        if (!MapLocations.isSectionSize(payload.length)) {
            throw Exceptions.newUnsupportedOperationException("An MRGN section of {0} bytes is neither short nor full.", payload.length);
        }

        for (int index = 0; index < payload.length / LOCATION_RECORD_SIZE; index++) {
            MapLocation record = MapLocations.readLocation(payload, index);
            TriggerLocation location = this.locations[index];

            location.setBounds(record.getLeft(), record.getTop(), record.getRight(), record.getBottom());
            location.setStringIndex(record.getStringIndex());
            location.setElevationFlags(record.getElevationFlags());
        }
    }

    /**
     * Loads the {@code UPRP} section: only a payload of exactly {@link #UNIT_PROPERTIES_SIZE} bytes is copied; other sizes make the map invalid.
     *
     * @param payload the {@code UPRP} payload
     * @throws UnsupportedOperationException if the payload is not {@link #UNIT_PROPERTIES_SIZE} bytes
     */
    public void loadUnitProperties(byte @NotNull [] payload) {
        if (payload.length != UNIT_PROPERTIES_SIZE) {
            throw Exceptions.newUnsupportedOperationException("A UPRP section of {0} bytes does not have the unit property size.", payload.length);
        }

        this.unitProperties = payload.clone();
    }

    /**
     * Sets the mission objectives string index of a player.
     *
     * @param player      the trigger-owner index
     * @param stringIndex the map string index
     */
    void setMissionObjectivesStringIndex(int player, int stringIndex) {
        if (player < this.missionObjectives.length) {
            this.missionObjectives[player] = stringIndex;
        } else {
            this.upperMissionObjectives[player - this.missionObjectives.length] = stringIndex;
        }
    }

    /**
     * Reads a byte of the trigger state by its game-context offset, as the EUD game-data block does.
     *
     * @param contextOffset an offset accepted by {@link #hasGameDataOffset(int)}
     * @return the unsigned byte
     */
    public int readGameDataByte(int contextOffset) {
        int base = getGameDataFieldBase(contextOffset);

        return this.readGameDataField(base) >>> (contextOffset - base) * Byte.SIZE & BYTE_MASK;
    }

    /**
     * Writes a byte of the trigger state by its game-context offset, as an EUD write of the game-data block.
     *
     * @param contextOffset an offset accepted by {@link #hasGameDataOffset(int)}
     * @param value         the byte value
     */
    public void writeGameDataByte(int contextOffset, int value) {
        int base = getGameDataFieldBase(contextOffset);
        int shift = (contextOffset - base) * Byte.SIZE;

        this.writeGameDataField(base, LittleEndianUtils.replaceByte(this.readGameDataField(base), shift, value));
    }

    /**
     * Writes a bound DWORD of a location by its game-context offset, as an EUD DWORD write of the game-data block: the bound changes at once, so
     * the region listeners hear one change with the whole new bound instead of one for each byte.
     *
     * @param contextOffset an offset accepted by {@link #isLocationBoundOffset(int)}
     * @param value         the bound DWORD
     * @throws IllegalArgumentException if the offset does not start a bound of a location
     */
    public void writeLocationBound(int contextOffset, int value) {
        if (!isLocationBoundOffset(contextOffset)) {
            throw Exceptions.newIllegalArgumentException("ScrTriggerContext offset {0} is no location bound.", String.format("0x%X", contextOffset));
        }

        this.writeGameDataField(contextOffset, value);
    }

    /**
     * Reads the trigger state field at a field offset.
     *
     * @param base the game-context offset of the field ({@link #getGameDataFieldBase})
     * @return the field value
     */
    private int readGameDataField(int base) {
        if (base >= LOCATIONS_OFFSET && base < COUNTDOWN_PAUSED_OFFSET) {
            TriggerLocation location = this.locations[(base - LOCATIONS_OFFSET) / LOCATION_RECORD_SIZE];

            return switch ((base - LOCATIONS_OFFSET) % LOCATION_RECORD_SIZE) {
                case LOCATION_LEFT_OFFSET -> location.getLeft();
                case LOCATION_TOP_OFFSET -> location.getTop();
                case LOCATION_RIGHT_OFFSET -> location.getRight();
                case LOCATION_BOTTOM_OFFSET -> location.getBottom();
                case LOCATION_STRING_OFFSET -> location.getStringIndex();
                default -> location.getElevationFlags();
            };
        }

        if (base >= SWITCHES_OFFSET && base < LOCATIONS_OFFSET) {
            return this.switches[(base - SWITCHES_OFFSET) / Integer.BYTES];
        }

        if (base >= MISSION_OBJECTIVES_OFFSET && base < COUNTDOWN_OFFSET) {
            return this.getMissionObjectivesStringIndex((base - MISSION_OBJECTIVES_OFFSET) / Integer.BYTES);
        }

        return switch (base) {
            case GameStructureView.TEAM_LEADERS_OFFSET -> this.teamLeaderSlots;
            case COUNTDOWN_OFFSET -> this.countdownTimer;
            case ELAPSED_OFFSET -> this.elapsedClockTicks;
            case LEADERBOARD_COMPUTERS_OFFSET -> this.leaderboardComputers;
            case LEADERBOARD_TYPE_OFFSET -> this.leaderboardType & BYTE_MASK;
            case LEADERBOARD_LOCATION_OFFSET -> this.leaderboardLocation & BYTE_MASK;
            case LEADERBOARD_UNIT_OFFSET -> this.leaderboardUnitType & WORD_MASK;
            case LEADERBOARD_GOAL_OFFSET -> this.leaderboardGoal;
            case LEADERBOARD_STRING_OFFSET -> this.leaderboardString;
            default -> this.countdownPaused;
        };
    }

    /**
     * Writes the trigger state field at a field offset.
     *
     * @param base  the game-context offset of the field ({@link #getGameDataFieldBase})
     * @param value the field value
     */
    private void writeGameDataField(int base, int value) {
        if (base >= LOCATIONS_OFFSET && base < COUNTDOWN_PAUSED_OFFSET) {
            TriggerLocation location = this.locations[(base - LOCATIONS_OFFSET) / LOCATION_RECORD_SIZE];

            int field = (base - LOCATIONS_OFFSET) % LOCATION_RECORD_SIZE;
            int previous = this.readGameDataField(base);

            switch (field) {
                case LOCATION_LEFT_OFFSET -> location.setLeft(value);
                case LOCATION_TOP_OFFSET -> location.setTop(value);
                case LOCATION_RIGHT_OFFSET -> location.setRight(value);
                case LOCATION_BOTTOM_OFFSET -> location.setBottom(value);
                case LOCATION_STRING_OFFSET -> location.setStringIndex(value);
                default -> location.setElevationFlags(value & WORD_MASK);
            }

            Game current = this.world;

            // A changed bound moves the location.
            if (field < LOCATION_STRING_OFFSET && previous != value && current != null) {
                current.getTriggerLocations().notifyChanged(location);
            }

            return;
        }

        if (base >= SWITCHES_OFFSET && base < LOCATIONS_OFFSET) {
            this.switches[(base - SWITCHES_OFFSET) / Integer.BYTES] = value;

            return;
        }

        if (base >= MISSION_OBJECTIVES_OFFSET && base < COUNTDOWN_OFFSET) {
            this.setMissionObjectivesStringIndex((base - MISSION_OBJECTIVES_OFFSET) / Integer.BYTES, value);

            return;
        }

        switch (base) {
            case GameStructureView.TEAM_LEADERS_OFFSET -> this.teamLeaderSlots = value;
            case COUNTDOWN_OFFSET -> this.countdownTimer = value;
            case ELAPSED_OFFSET -> this.elapsedClockTicks = value;
            case LEADERBOARD_COMPUTERS_OFFSET -> this.leaderboardComputers = value;
            case LEADERBOARD_TYPE_OFFSET -> this.leaderboardType = value & BYTE_MASK;
            case LEADERBOARD_LOCATION_OFFSET -> this.leaderboardLocation = value & BYTE_MASK;
            case LEADERBOARD_UNIT_OFFSET -> this.leaderboardUnitType = value & WORD_MASK;
            case LEADERBOARD_GOAL_OFFSET -> this.leaderboardGoal = value;
            case LEADERBOARD_STRING_OFFSET -> this.leaderboardString = value;
            default -> this.countdownPaused = value;
        }
    }

    /**
     * Starts the wait of a player, as the Wait action does ({@link #setWait}).
     *
     * @param player   the player slot, any value
     * @param duration the unsigned wait DWORD
     * @throws UnsupportedOperationException if the memory of the waiting byte or of the wait DWORD is not represented; nothing is written then
     */
    public void beginWait(int player, int duration) {
        this.setWait(player, true, duration);
    }

    /**
     * Writes the waiting byte and then the wait DWORD of a player. A player past {@code 7} addresses the memory after both tables
     * ({@link RemasteredAddressSpace}).
     *
     * @param player   the player slot, any value
     * @param waiting  whether the player waits: waiting byte {@code 1}, else {@code 0}
     * @param duration the unsigned wait DWORD
     * @throws UnsupportedOperationException if the memory of the waiting byte or of the wait DWORD is not represented; nothing is written then
     */
    void setWait(int player, boolean waiting, int duration) {
        RemasteredAddressSpace memory = this.remasteredMemory;
        MemoryLayout layout = memory.getLayout();
        long waitingAddress = layout.getElementAddress(layout.getWaitingAddress(), player, Byte.BYTES);
        long timerAddress = layout.getElementAddress(layout.getWaitTimersAddress(), player, Integer.BYTES);

        // Refuses a wait DWORD without represented memory before the waiting byte is written.
        memory.requireRegion(timerAddress);

        memory.writeByte(waitingAddress, waiting ? 1 : 0);
        memory.writeDword(timerAddress, duration);
    }

    /**
     * Ends a player's trigger wait: the player stops waiting, its wait timer clears and the trigger cycle WORD becomes {@code 1}.
     *
     * @param player the trigger player whose wait ends
     */
    void endWait(int player) {
        this.waitingPlayers[player] = 0;
        this.waitTimers[player]     = 0;
        this.cycleCountdown         = 1;
    }

    /**
     * Binds the first eight authoritative players and establishes empty classic trigger lists. The reference array is copied; changes to each
     * player's state remain visible to evaluation. The players {@link #getActivePlayers} walks at this call become the initially active players,
     * so a team network game sets its leaders ({@link #setTeamLeaders}) first.
     *
     * @param players the world's players in trigger-owner order
     * @throws IllegalArgumentException if fewer than eight players are supplied or one of the first eight is {@code null}
     */
    public void initializeClassicPlayerRecords(Player @NotNull [] players) {
        if (players.length < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("Classic trigger iteration requires eight players.");
        }

        Player[] selectedPlayers = Arrays.copyOf(players, PlayerTable.PLAYABLE_PLAYER_SLOTS);

        for (Player player : selectedPlayers) {
            if (player == null) {
                throw Exceptions.newIllegalArgumentException("Classic trigger iteration requires eight players.");
            }
        }

        this.players       = selectedPlayers;
        this.playerRecords = createEmptyPlayerRecords();

        Arrays.fill(this.initiallyActive, (byte) 0);

        for (int player : this.getActivePlayers()) {
            this.initiallyActive[player] = 1;
        }
    }

    /**
     * Discards the triggers of a player whose game ended: in EUD mode the classic list of the player is released first, so its triggers stop
     * running, then the running triggers are discarded ({@link #clearPlayerRecords}).
     *
     * @param player the player slot
     */
    public void discardPlayerTriggers(int player) {
        ClassicTriggerMirror mirror = this.extendedDeathsMode != 0 ? ClassicTriggerWalkUtils.getMirror(this) : null;

        if (mirror != null && player >= 0 && player < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            mirror.releaseList(player, (ClassicAddressSpace) ExtendedDeathsUtils.getExtendedDeathsOperations(this));
        }

        this.clearPlayerRecords(player);
    }

    /**
     * Discards a player's running triggers. Players without records are unaffected.
     *
     * @param player the leaving player slot
     */
    public void clearPlayerRecords(int player) {
        if (this.playerRecords != null && player >= 0 && player < this.playerRecords.length) {
            this.playerRecords[player] = new ScrRunningTrigger[0];
        }
    }

    /**
     * Reads the current-player DWORD as the EUD emulation serves it.
     *
     * @return the current-player DWORD, {@code 0} before the first evaluation
     */
    public int readCurrentPlayerDword() {
        return this.currentPlayer;
    }

    /**
     * Replaces the current-player DWORD, as an EUD write of its classic address does. The conditions and actions that follow read it; the
     * evaluation loop sets the next player from its own iterator and {@code 8} after the last one.
     *
     * @param value the new DWORD
     */
    public void writeCurrentPlayerDword(int value) {
        this.currentPlayer            = value;
        this.currentPlayerInitialized = true;
    }

    /**
     * Replaces the classic trigger lists with the records of a trigger resource. Complete records share an immutable definition and retain
     * independent player execution state.
     *
     * @param resource the trigger resource bytes
     * @throws UnsupportedOperationException if player state is absent
     */
    public void loadAllPlayersResource(byte @NotNull [] resource) {
        if (this.players == null) {
            throw Exceptions.newUnsupportedOperationException("Trigger record loading requires bound trigger players.");
        }

        this.playerRecords = createEmptyPlayerRecords();

        this.loadRecords(resource);
    }

    /**
     * Registers every complete {@link TriggerRecordCodec#RECORD_SIZE}-byte record of a trigger resource or map {@code TRIG} section after the
     * retained lists.
     * <p>
     * Each nonzero owner byte registers an independent copy in ascending selector order, so a record enabled for several matching selectors is
     * registered once per selector. The player selectors register for that player, {@link TriggerPlayerSelectors#ALL_PLAYERS} for every active
     * player and the force selectors for the active players of their force; the other selectors register nothing. Active players follow the
     * active-player iterator. Each execution is bound to this context and the player whose list holds it ({@link ScrRunningTrigger#bind}).
     *
     * @param records the record bytes
     * @throws UnsupportedOperationException if player state is absent
     */
    public void loadRecords(byte @NotNull [] records) {
        if (this.players == null || this.playerRecords == null) {
            throw Exceptions.newUnsupportedOperationException("Trigger record loading requires bound trigger players.");
        }

        for (int offset = 0; offset <= records.length - TriggerRecordCodec.RECORD_SIZE; offset += TriggerRecordCodec.RECORD_SIZE) {
            this.extendedDeathsMode |= TriggerRecordCodec.scanExtendedDeaths(records, offset);

            TriggerDefinition definition = null;

            for (int selector = 0; selector < TriggerPlayerSelectors.COUNT; selector++) {
                if (TriggerRecordCodec.readOwnerSelector(records, offset, selector) == 0) {
                    continue;
                }

                if (selector >= PlayerTable.PLAYABLE_PLAYER_SLOTS && selector != TriggerPlayerSelectors.ALL_PLAYERS &&
                    (selector < TriggerPlayerSelectors.FORCE_1 || selector > TriggerPlayerSelectors.FORCE_4)) {
                    continue;
                }

                for (int player : this.getActivePlayers()) {
                    if (selector < PlayerTable.PLAYABLE_PLAYER_SLOTS
                        ? player != selector
                        : selector != TriggerPlayerSelectors.ALL_PLAYERS &&
                          (this.players[player].getTeam() & BYTE_MASK) != selector - TriggerPlayersUtils.FORCE_BASE) {
                        continue;
                    }

                    int count = this.playerRecords[player].length;

                    this.playerRecords[player] = Arrays.copyOf(this.playerRecords[player], count + 1);

                    if (definition == null) {
                        definition = TriggerRecordCodec.decodeDefinition(records, offset);
                    }

                    ScrRunningTrigger execution = TriggerRecordCodec.createExecution(definition, records, offset);

                    execution.bind(this, player);

                    this.playerRecords[player][count] = execution;
                }
            }
        }
    }

    /**
     * Builds the trigger section of a saved game: the eight initially-active bytes, the eight WORD record counts of players {@code 0}-{@code 7},
     * then every running record of players {@code 0}-{@code 7} in player and evaluation order as its {@link TriggerRecordCodec#RECORD_SIZE}
     * classic bytes (the definition with this execution's flags and cursor).
     *
     * @return the section bytes
     */
    public byte @NotNull [] writeSaveRecords() {
        ByteBuffer section = ByteBuffer.allocate(SAVED_RECORDS_HEADER_SIZE + this.getSavedRecordCount() * TriggerRecordCodec.RECORD_SIZE)
                                       .order(ByteOrder.LITTLE_ENDIAN);

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            section.put(player, this.initiallyActive[player]);
        }

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            section.putShort(SAVED_RECORD_COUNTS + player * Short.BYTES,
                             (short) (this.playerRecords == null ? 0 : this.playerRecords[player].length));
        }

        section.position(SAVED_RECORDS_HEADER_SIZE);

        if (this.playerRecords != null) {
            for (ScrRunningTrigger[] records : this.playerRecords) {
                for (ScrRunningTrigger record : records) {
                    section.put(TriggerRecordCodec.exportRecord(record));
                }
            }
        }

        return section.array();
    }

    /**
     * Replaces the running records with the trigger section of a saved game, each record a new execution bound to this context and the player
     * whose list holds it ({@link ScrRunningTrigger#bind}). Records with equal definition bytes share one decoded definition.
     *
     * @param section the section bytes ({@link #writeSaveRecords})
     * @throws IllegalStateException if the classic players have not been bound
     */
    public void readSaveRecords(byte @NotNull [] section) {
        ByteBuffer buffer = ByteBuffer.wrap(section).order(ByteOrder.LITTLE_ENDIAN);
        int offset = SAVED_RECORDS_HEADER_SIZE;

        if (this.players == null) {
            throw Exceptions.newIllegalStateException("Classic trigger players have not been initialized.");
        }

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            this.initiallyActive[player] = buffer.get(player);
        }

        this.playerRecords = new ScrRunningTrigger[PlayerTable.PLAYABLE_PLAYER_SLOTS][];

        SharedTriggerDefinitions definitions = new SharedTriggerDefinitions();

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            int count = buffer.getShort(SAVED_RECORD_COUNTS + player * Short.BYTES) & WORD_MASK;

            this.playerRecords[player] = this.decodeSavedRecords(player, section, offset, count, definitions);

            offset += count * TriggerRecordCodec.RECORD_SIZE;
        }
    }

    /**
     * Replaces the initially-active bytes of players {@code 0}-{@code 7} with those of a saved game ({@link #getSavedInitiallyActive}).
     *
     * @param initiallyActive the eight initially-active bytes
     * @throws IllegalArgumentException if the bytes are not eight
     */
    public void restoreSavedInitiallyActive(byte @NotNull [] initiallyActive) {
        if (initiallyActive.length != PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("The {0} saved initially-active bytes are not {1}.",
                                                         initiallyActive.length, PlayerTable.PLAYABLE_PLAYER_SLOTS);
        }

        System.arraycopy(initiallyActive, 0, this.initiallyActive, 0, PlayerTable.PLAYABLE_PLAYER_SLOTS);
    }

    /**
     * Replaces the unit property records with those of a saved game.
     *
     * @param properties the {@link #UNIT_PROPERTIES_SIZE} bytes of the records
     */
    public void restoreSavedUnitProperties(byte @NotNull [] properties) {
        this.unitProperties = properties.clone();
    }

    /**
     * Appends saved running records to a trigger player's running records, each complete {@link TriggerRecordCodec#RECORD_SIZE}-byte record a
     * new execution bound to this context and the player ({@link ScrRunningTrigger#bind}). Appended records with equal definition bytes share one
     * decoded definition.
     *
     * @param player  the trigger player
     * @param records the classic bytes of the records in evaluation order ({@link #getPlayerRecord})
     * @throws IllegalArgumentException if the player is not {@code 0} through {@code 7}
     * @throws IllegalStateException    if the classic players have not been bound
     */
    public void appendSavedPlayerRecords(int player, byte @NotNull [] records) {
        requireTriggerPlayer(player);

        if (this.players == null || this.playerRecords == null) {
            throw Exceptions.newIllegalStateException("Classic trigger players have not been initialized.");
        }

        ScrRunningTrigger[] current = this.playerRecords[player];
        ScrRunningTrigger[] appended = this.decodeSavedRecords(player, records, 0, records.length / TriggerRecordCodec.RECORD_SIZE,
                                                               new SharedTriggerDefinitions());
        ScrRunningTrigger[] combined = Arrays.copyOf(current, current.length + appended.length);

        System.arraycopy(appended, 0, combined, current.length, appended.length);

        this.playerRecords[player] = combined;
    }

    /**
     * Decodes saved running records, each a new execution bound to this context and a trigger player, with the shared definition of its
     * definition bytes.
     *
     * @param player      the trigger player
     * @param records     the bytes holding the records
     * @param offset      the offset of the first record
     * @param count       the number of records
     * @param definitions the definitions of the records decoded so far, shared by equal definition bytes
     * @return the executions in record order
     */
    private @NotNull ScrRunningTrigger @NotNull [] decodeSavedRecords(int player, byte @NotNull [] records, int offset, int count,
                                                                      @NotNull SharedTriggerDefinitions definitions) {
        ScrRunningTrigger[] executions = new ScrRunningTrigger[count];

        for (int index = 0; index < count; index++) {
            int recordOffset = offset + index * TriggerRecordCodec.RECORD_SIZE;

            this.extendedDeathsMode |= TriggerRecordCodec.scanExtendedDeaths(records, recordOffset);

            ScrRunningTrigger execution = TriggerRecordCodec.createExecution(definitions.decode(records, recordOffset), records, recordOffset);

            execution.bind(this, player);

            executions[index] = execution;
        }

        return executions;
    }

    /**
     * Supplies an independent control snapshot consumed by nonempty classic trigger evaluation. Later changes to the input array do not alter this
     * context; call this method again to replace the snapshot.
     * <p>
     * Sets the local player of the player IDs of the local machine ({@link #setLocalPlayerIds}). If it is the replay player
     * ({@link #setReplayPlayer}), the session uses these player IDs from now on.
     *
     * @param accounting the retained accounting source
     * @param relations  the retained original alliance BYTEs
     * @param controls   the stop byte, the decoded session state, the multiplayer session BYTE, the cheat result flags and the local player DWORD, at the {@code CONTROL_*} indices
     * @throws IllegalArgumentException if the controls are not {@link #CONTROL_COUNT} values
     */
    public void initializeEvaluation(@NotNull UnitAccounting accounting, @NotNull PlayerRelations relations, int @NotNull [] controls) {
        if (controls.length != CONTROL_COUNT) {
            throw Exceptions.newIllegalArgumentException("Trigger evaluation requires {0} controls.", CONTROL_COUNT);
        }

        this.accounting                    = accounting;
        this.relations                     = relations;
        this.evaluationStopFlags           = controls[CONTROL_STOP_FLAGS];
        this.decodedSessionState           = controls[CONTROL_SESSION_STATE];
        this.multiplayerSession            = controls[CONTROL_MULTIPLAYER_SESSION];
        this.resultFlags                   = controls[CONTROL_RESULT_FLAGS];
        this.evaluationControlsInitialized = true;

        this.localPlayerIds.setLocalPlayer(controls[CONTROL_LOCAL_PLAYER]);

        if (this.getSessionPlayer() == this.getLocalPlayer()) {
            this.replayPlayerIds = null;
        }
    }

    /**
     * Creates a {@link UnitAccounting.TriggerSnapshot} instance for the trigger count cache, whose all-units type counts are followed by the
     * count-cache state, the gap bytes and the leaderboard pairs of this context, as in the game context.
     *
     * @return the created {@link UnitAccounting.TriggerSnapshot} instance
     */
    UnitAccounting.@NotNull TriggerSnapshot createAccountingSnapshot() {
        return new UnitAccounting.TriggerSnapshot(new CountCacheTail());
    }

    /**
     * Writes the trigger state a later update reads: the waits and the countdowns, the evaluation state, the running records of every trigger
     * player ({@link ScrRunningTrigger#writeSnapshot}), the player IDs of the replay player, the evaluation controls, the switches, the mission
     * objectives, the unit properties, the locations ({@link TriggerLocation#writeSnapshot}), the count cache
     * ({@link UnitAccounting.TriggerSnapshot#writeSnapshot}), the EUD state, the leaderboard, the EUD emulation ({@link #writeEmulationSnapshot})
     * and the stored memory of the program ({@link RemasteredAddressSpace#writeSnapshot}); the values that follow the local player are in the
     * local section ({@link #writeLocalSnapshot}). The bound players and tables are the game's; the decoded record and walk caches, the condition
     * operands and the trigger events are rebuilt or filled by each update.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBytes(this.waitingPlayers);
        writer.writeInts(this.waitTimers);
        writer.writeInt(this.waitFrameDuration);
        writer.writeInt(this.cycleCountdown);
        writer.writeInt(this.periodicCountdown);
        writer.writeInt(this.clockCountdown);
        writer.writeInt(this.elapsedClockTicks);
        writer.writeInt(this.countdownTimer);
        writer.writeInt(this.countdownPaused);
        writer.writeInt(this.countdownDisplay);
        writer.writeInt(this.victoryCountdown);

        writer.writeLong(this.playerEvaluationFlags);
        writer.writeBytes(this.fallbackRecord);
        writer.writeInt(this.preparationFlag);
        writer.writeBoolean(this.passRunning);
        writer.writeBoolean(this.evaluationStateInitialized);
        writer.writeBoolean(this.evaluationControlsInitialized);
        writer.writeInt(this.evaluationStopFlags);
        writer.writeInt(this.currentPlayer);

        writer.writeInt(this.teamLeaderSlots);
        writer.writeBoolean(this.teamWalk);
        writer.writeBoolean(this.currentPlayerInitialized);
        this.writeRecordSnapshot(writer);
        writer.writeInt(this.currentRecordPlayer);
        writer.writeInt(this.currentRecordIndex);
        writer.writeBoolean(this.currentRecordInitialized);
        writer.writeInt(this.phaseGate);
        writer.writeInt(this.triggersEnabledWhileGated);
        writer.writeInt(this.pauseRequest);
        writer.writeInt(this.instructionLimit);

        if (writer.writePresence(this.replayPlayerIds)) {
            this.replayPlayerIds.writeLocalSnapshot(writer);
        }

        writer.writeBytes(this.initiallyActive);
        writer.writeInt(this.decodedSessionState);
        writer.writeInt(this.multiplayerSession);
        writer.writeInt(this.resultFlags);

        writer.writeInts(this.switches);
        writer.writeInts(this.missionObjectives);
        writer.writeInts(this.upperMissionObjectives);

        if (writer.writePresence(this.unitProperties)) {
            writer.writeBytes(this.unitProperties);
        }

        for (TriggerLocation location : this.locations) {
            location.writeSnapshot(writer);
        }

        writer.writeInt(this.preparedLocation);
        writer.writeInts(this.countCacheGap);

        if (writer.writePresence(this.accountingSnapshot)) {
            this.accountingSnapshot.writeSnapshot(writer);
        }

        writer.writeInt(this.extendedDeathsMode);
        writer.writeBoolean(this.eudFailed);
        writer.writeInt(this.eudFailureAddress);

        writer.writeInt(this.leaderboardType);
        writer.writeInt(this.leaderboardLocation);
        writer.writeInt(this.leaderboardUnitType);
        writer.writeInt(this.leaderboardGoal);
        writer.writeInt(this.leaderboardString);
        writer.writeInts(this.leaderboardPlayerIndices);
        writer.writeInts(this.leaderboardValues);
        writer.writeInt(this.leaderboardComputers);

        this.writeEmulationSnapshot(writer);
        this.remasteredMemory.writeSnapshot(writer);
    }

    /**
     * Reads the values written by {@link #writeSnapshot} back, replacing the current values. A running record list of the written length keeps
     * its executions, which read their values in place; a list of another length is created again from the written records.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds tables of another size, an invalid record count or EUD emulation state that does not fit
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readBytes(this.waitingPlayers);
        reader.readInts(this.waitTimers);
        this.waitFrameDuration = reader.readInt();
        this.cycleCountdown    = reader.readInt();
        this.periodicCountdown = reader.readInt();
        this.clockCountdown    = reader.readInt();
        this.elapsedClockTicks = reader.readInt();
        this.countdownTimer    = reader.readInt();
        this.countdownPaused   = reader.readInt();
        this.countdownDisplay  = reader.readInt();
        this.victoryCountdown  = reader.readInt();

        this.playerEvaluationFlags = reader.readLong();
        reader.readBytes(this.fallbackRecord);
        this.preparationFlag               = reader.readInt();
        this.passRunning                   = reader.readBoolean();
        this.evaluationStateInitialized    = reader.readBoolean();
        this.evaluationControlsInitialized = reader.readBoolean();
        this.evaluationStopFlags           = reader.readInt();
        this.currentPlayer                 = reader.readInt();
        this.teamLeaderSlots               = reader.readInt();
        this.teamWalk                      = reader.readBoolean();
        this.currentPlayerInitialized      = reader.readBoolean();
        this.readRecordSnapshot(reader);
        this.currentRecordPlayer       = reader.readInt();
        this.currentRecordIndex        = reader.readInt();
        this.currentRecordInitialized  = reader.readBoolean();
        this.phaseGate                 = reader.readInt();
        this.triggersEnabledWhileGated = reader.readInt();
        this.pauseRequest              = reader.readInt();
        this.instructionLimit          = reader.readInt();

        if (reader.readBoolean()) {
            if (this.replayPlayerIds == null) {
                this.replayPlayerIds = new LocalPlayerIds(LocalPlayerIds.NONE, LocalPlayerIds.NONE);
            }

            this.replayPlayerIds.readLocalSnapshot(reader);
        } else {
            this.replayPlayerIds = null;
        }

        reader.readBytes(this.initiallyActive);
        this.decodedSessionState = reader.readInt();
        this.multiplayerSession  = reader.readInt();
        this.resultFlags         = reader.readInt();

        reader.readInts(this.switches);
        reader.readInts(this.missionObjectives);
        reader.readInts(this.upperMissionObjectives);

        byte[] properties = reader.readBoolean() ? reader.readByteArray() : null;

        if (properties != null && properties.length > UNIT_PROPERTIES_SIZE) {
            throw Exceptions.newIOException("Invalid unit property length {0} in the state snapshot.", properties.length);
        }

        this.unitProperties = properties;

        for (TriggerLocation location : this.locations) {
            location.readSnapshot(reader);
        }

        this.preparedLocation = reader.readInt();
        reader.readInts(this.countCacheGap);
        this.readAccountingSnapshot(reader);

        this.extendedDeathsMode = reader.readInt();
        this.eudFailed          = reader.readBoolean();
        this.eudFailureAddress  = reader.readInt();

        this.leaderboardType     = reader.readInt();
        this.leaderboardLocation = reader.readInt();
        this.leaderboardUnitType = reader.readInt();
        this.leaderboardGoal     = reader.readInt();
        this.leaderboardString   = reader.readInt();
        reader.readInts(this.leaderboardPlayerIndices);
        reader.readInts(this.leaderboardValues);
        this.leaderboardComputers = reader.readInt();

        this.readEmulationSnapshot(reader);
        this.remasteredMemory.readSnapshot(reader);
    }

    /**
     * Writes the values that follow the local player into the local section of a state snapshot: the outcome screen due for the local player and
     * whether a waiting Center View waits for the camera.
     *
     * @param writer the writer of the snapshot
     */
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.outcomeDisplay);
        writer.writeBoolean(this.centerViewPending);
    }

    /**
     * Reads the values written by {@link #writeLocalSnapshot} back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early
     */
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.outcomeDisplay    = reader.readInt();
        this.centerViewPending = reader.readBoolean();
    }

    /**
     * Writes whether the trigger players have record lists, then the record count and the records of each list.
     *
     * @param writer the writer of the snapshot
     */
    private void writeRecordSnapshot(@NotNull StateSnapshotWriter writer) {
        ScrRunningTrigger[][] records = this.playerRecords;

        if (!writer.writePresence(records)) {
            return;
        }

        for (ScrRunningTrigger[] playerList : records) {
            writer.writeInt(playerList.length);

            for (ScrRunningTrigger record : playerList) {
                record.writeSnapshot(writer);
            }
        }
    }

    /**
     * Reads the record lists written by {@link #writeRecordSnapshot}, each execution bound to this context and the player whose list holds it.
     * A record count is limited only by the bytes left in the snapshot; the records read with equal definition bytes share one definition.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds a record count its bytes cannot hold
     */
    private void readRecordSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        if (!reader.readBoolean()) {
            this.playerRecords = null;

            return;
        }

        if (this.playerRecords == null) {
            this.playerRecords = createEmptyPlayerRecords();
        }

        byte[] scratch = new byte[TriggerRecordCodec.RECORD_SIZE];
        SharedTriggerDefinitions definitions = new SharedTriggerDefinitions();

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            int count = reader.readCount(TriggerRecordCodec.RECORD_SIZE);

            ScrRunningTrigger[] playerList = this.playerRecords[player];

            if (playerList.length != count) {
                playerList = new ScrRunningTrigger[count];

                for (int index = 0; index < count; index++) {
                    playerList[index] = this.createRecordExecution(player);
                }

                this.playerRecords[player] = playerList;
            }

            for (ScrRunningTrigger record : playerList) {
                record.readSnapshot(reader, scratch, definitions);
            }
        }
    }

    /**
     * Returns the fallback record the classic trigger walk runs for a link outside every region, decoded from {@link #fallbackRecord}.
     *
     * @return the fallback record
     */
    @NotNull ScrRunningTrigger requireFallbackTrigger() {
        if (this.emptyTrigger == null) {
            byte[] bytes = Arrays.copyOfRange(this.fallbackRecord, UNUSED_GLOBALS_SIZE, this.fallbackRecord.length);

            this.emptyTrigger = TriggerRecordCodec.createExecution(TriggerRecordCodec.decodeDefinition(bytes, 0), bytes, 0);
        }

        return this.emptyTrigger;
    }


    /**
     * Calls the plugins that observe the triggers for a trigger that the evaluation reaches ({@link ScrTriggerPlugin#onTriggerReached}).
     *
     * @param player       the slot of the player whose triggers are evaluated
     * @param triggerIndex the position of the trigger in the evaluation of the player's triggers
     * @param address      the address of the trigger's conditions in the classic memory, or {@code 0} without one
     */
    void notifyTriggerReached(int player, int triggerIndex, int address) {
        for (ScrTriggerPlugin plugin : this.triggerPlugins) {
            plugin.onTriggerReached(this.players[player], triggerIndex, address);
        }
    }

    /**
     * Calls the plugins that observe the triggers for an executed action of the last reached trigger ({@link ScrTriggerPlugin#onActionExecuted}).
     *
     * @param actionIndex the index of the action in the trigger
     * @param actionType  the type of the action
     */
    void notifyActionExecuted(int actionIndex, int actionType) {
        for (ScrTriggerPlugin plugin : this.triggerPlugins) {
            plugin.onActionExecuted(actionIndex, actionType);
        }
    }


    /**
     * Creates a {@link ScrRunningTrigger} instance of a zeroed record, bound to this context and a player, which a snapshot read fills
     * ({@link ScrRunningTrigger#readSnapshot}).
     *
     * @param player the player whose list holds the execution
     * @return the created {@link ScrRunningTrigger} instance
     */
    @NotNull ScrRunningTrigger createRecordExecution(int player) {
        byte[] empty = new byte[TriggerRecordCodec.RECORD_SIZE];
        ScrRunningTrigger execution = TriggerRecordCodec.createExecution(TriggerRecordCodec.decodeDefinition(empty, 0), empty, 0);

        execution.bind(this, player);

        return execution;
    }

    /**
     * Reads the count cache written by {@link #writeSnapshot}: into the cache, created if the context has none yet, or the cache is dropped to
     * be created at its next use.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds tables of another size
     */
    private void readAccountingSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        if (!reader.readBoolean()) {
            this.accountingSnapshot = null;

            return;
        }

        UnitAccounting.TriggerSnapshot snapshot = this.accountingSnapshot;

        if (snapshot == null) {
            snapshot = this.createAccountingSnapshot();

            this.accountingSnapshot = snapshot;
        }

        snapshot.readSnapshot(reader);
    }

    /**
     * Writes the state of the EUD emulation: whether the context has the classic address space, then its trigger lists
     * ({@link ClassicTriggerMirror#writeSnapshot}) and its regions ({@link ClassicAddressSpace#writeSnapshot}), then whether the fallback record
     * of the classic trigger walk has an execution, and its state ({@link ScrRunningTrigger#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    private void writeEmulationSnapshot(@NotNull StateSnapshotWriter writer) {
        ClassicAddressSpace space = this.extendedDeathsOperations instanceof ClassicAddressSpace classic ? classic : null;

        if (writer.writePresence(space)) {
            if (writer.writePresence(this.triggerMirror)) {
                this.triggerMirror.writeSnapshot(writer, this);
            }

            space.writeSnapshot(writer);
        }

        if (writer.writePresence(this.emptyTrigger)) {
            this.emptyTrigger.writeSnapshot(writer);
        }
    }

    /**
     * Reads the EUD emulation state written by {@link #writeEmulationSnapshot}. A snapshot with the classic address space restores it
     * ({@link #readAddressSpaceSnapshot}); a snapshot without it drops the context's address space and trigger lists, which are created again at
     * their next use, and restores the default status panel table. The fallback record execution is restored or dropped the same way, and the
     * walk caches are cleared.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds an address space where the context uses other operations or values that do not fit
     */
    private void readEmulationSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (WalkCache cache : this.walkCaches) {
            cache.clear();
        }

        if (reader.readBoolean()) {
            this.readAddressSpaceSnapshot(reader);
        } else if (this.extendedDeathsOperations instanceof ClassicAddressSpace) {
            this.extendedDeathsOperations = null;
            this.triggerMirror            = null;

            // Only the address space changes the status panel table and writes it in snapshots.
            if (this.world != null) {
                this.world.getGameContext().getHostStatusTable().reset();
            }
        }

        if (reader.readBoolean()) {
            this.requireFallbackTrigger().readSnapshot(reader, new byte[TriggerRecordCodec.RECORD_SIZE], new SharedTriggerDefinitions());
        } else {
            this.emptyTrigger = null;
        }
    }

    /**
     * Reads the classic address space and its trigger lists written by {@link #writeEmulationSnapshot}. A context without an address space reads
     * the trigger lists first and creates the address space around them ({@link ExtendedDeathsUtils#getExtendedDeathsOperations}), so the
     * regions allocated after the trigger nodes take the addresses of the written game.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds an address space where the context uses other operations or values that do not fit
     */
    private void readAddressSpaceSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        ClassicAddressSpace space;

        if (this.extendedDeathsOperations == null) {
            this.triggerMirror = reader.readBoolean() ? ClassicTriggerMirror.createFromSnapshot(reader, this) : null;

            try {
                space = (ClassicAddressSpace) ExtendedDeathsUtils.getExtendedDeathsOperations(this);
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "The state snapshot holds classic trigger nodes that overlap other regions.");
            }
        } else if (this.extendedDeathsOperations instanceof ClassicAddressSpace classic) {
            space = classic;

            if (reader.readPresence(this.triggerMirror, "classic trigger lists")) {
                this.triggerMirror.readSnapshot(reader, this, space);
            }
        } else {
            throw Exceptions.newIOException("The state snapshot holds the classic EUD address space where the context uses other operations.");
        }

        space.readSnapshot(reader);
    }

    /**
     * Mixes the retained scheduling, evaluation, map trigger and EUD state, the state of the EUD emulation, the fallback record of the classic
     * trigger walk and the changed memory of the program into the state hash, one part after the other in the order of the parts of
     * {@link #contributeStateHashParts}.
     * <p>
     * The state of the classic address space that each machine fills from its own local player or game information is machine state, which only the
     * full pass mixes ({@link ClassicAddressSpace#contributeStateHash}).
     * <p>
     * No pass mixes the state that follows the local player or the playback: the local player, the multiplayer session flag, which a network game
     * sets and its replay playback clears, the victory countdown, the outcome display and the pending Center View. Every pass also leaves out the
     * wait frame duration and the instruction limit, which the caller of an update supplies, the pass flag, which is {@code false} between updates,
     * the pause request, which an update takes, and the countdown display, which is presentation.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     * @throws NullPointerException if the bound trigger players have no record lists
     */
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        for (StateHashPart part : this.stateHashParts) {
            part.contributeStateHash(hash, scope);
        }
    }

    /**
     * Adds the parts of the state {@link #contributeStateHash} adds to a breakdown under construction, each hashed alone: {@code scheduling},
     * {@code leaderboard}, {@code evaluation}, {@code players}, {@code records <player>} per record list, {@code controls}, {@code objectives},
     * {@code locations} and {@code extended deaths}, then with the classic address space {@code mirror} and its parts
     * ({@link ClassicAddressSpace#contributeStateHashParts}), then {@code empty trigger}, then with changed memory of the program
     * {@code remastered memory}. In a full breakdown the parts of the address space also hold its state that follows the machine. Hashing the
     * {@code players} part throws a {@link NullPointerException} if the bound trigger players have no record lists.
     *
     * @param parts the parts of the breakdown
     */
    public void contributeStateHashParts(@NotNull StateHashParts parts) {
        for (StateHashPart part : this.stateHashParts) {
            part.contributeStateHashParts(parts);
        }
    }

    /**
     * Mixes the countdowns into the state hash.
     *
     * @param hash the hash being computed
     */
    private void contributeSchedulingStateHash(@NotNull StateHash hash) {
        hash.mix(this.cycleCountdown);
        hash.mix(this.periodicCountdown);
        hash.mix(this.clockCountdown);
        hash.mix(this.elapsedClockTicks);
        hash.mix(this.countdownTimer);
        hash.mix(this.countdownPaused);
    }

    /**
     * Mixes the leaderboard state into the state hash.
     *
     * @param hash the hash being computed
     */
    private void contributeLeaderboardStateHash(@NotNull StateHash hash) {
        hash.mix(this.leaderboardType);
        hash.mix(this.leaderboardLocation);
        hash.mix(this.leaderboardUnitType);
        hash.mix(this.leaderboardGoal);
        hash.mix(this.leaderboardString);
        hash.mix(this.leaderboardComputers);

        hash.mixArray(this.leaderboardPlayerIndices);
        hash.mixArray(this.leaderboardValues);
    }

    /**
     * Mixes the evaluation state into the state hash.
     *
     * @param hash the hash being computed
     */
    private void contributeEvaluationStateHash(@NotNull StateHash hash) {
        hash.mixBoolean(this.evaluationStateInitialized);

        if (this.evaluationStateInitialized) {
            hash.mixLong(this.playerEvaluationFlags);
            hash.mixBytes(this.fallbackRecord, 0, this.fallbackRecord.length);
            hash.mix(this.preparationFlag);
        }

        hash.mixBoolean(this.currentPlayerInitialized);

        if (this.currentPlayerInitialized) {
            hash.mix(this.currentPlayer);
        }

        hash.mixBoolean(this.teamWalk);

        if (this.teamWalk) {
            hash.mix(this.teamLeaderSlots);
        }
    }

    /**
     * Mixes the bound players and the record counts of their lists into the state hash.
     *
     * @param hash the hash being computed
     * @throws NullPointerException if the bound trigger players have no record lists
     */
    private void contributePlayerStateHash(@NotNull StateHash hash) {
        hash.mixBoolean(this.players != null);

        if (this.players != null) {
            ScrRunningTrigger[][] records = this.playerRecords;

            if (records == null) {
                throw Exceptions.newNullPointerException("Bound trigger players have no record lists.");
            }

            for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
                hash.mix(this.players[player].getType() & BYTE_MASK);
                hash.mix(this.players[player].getVictoryState());
                hash.mix(records[player].length);
            }
        }

        hash.mixBoolean(this.playerRecords != null);
    }

    /**
     * Mixes the running records of one trigger player into the state hash.
     *
     * @param hash   the hash being computed
     * @param player the trigger player
     */
    private void contributeRecordStateHash(@NotNull StateHash hash, int player) {
        ScrRunningTrigger[][] records = this.playerRecords;

        if (records == null) {
            return;
        }

        for (ScrRunningTrigger record : records[player]) {
            record.contributeStateHash(hash);
        }
    }

    /**
     * Mixes the evaluation controls, the count cache, the current record and the waits into the state hash.
     *
     * @param hash the hash being computed
     */
    private void contributeControlStateHash(@NotNull StateHash hash) {
        hash.mixBoolean(this.evaluationControlsInitialized);

        if (this.evaluationControlsInitialized) {
            hash.mix(this.evaluationStopFlags);
            hash.mix(this.decodedSessionState);
            hash.mix(this.resultFlags);
        }

        hash.mixBoolean(this.accountingSnapshot != null);

        if (this.accountingSnapshot != null) {
            this.accountingSnapshot.contributeStateHash(hash);
        }

        hash.mix(this.preparedLocation);

        hash.mixArray(this.countCacheGap);

        hash.mixBoolean(this.currentRecordInitialized);

        if (this.currentRecordInitialized) {
            hash.mix(this.currentRecordPlayer);
            hash.mix(this.currentRecordIndex);
        }

        hash.mix(this.phaseGate);
        hash.mix(this.triggersEnabledWhileGated);

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            hash.mix(this.waitingPlayers[player] & BYTE_MASK);
            hash.mix(this.waitTimers[player]);
            hash.mix(this.initiallyActive[player] & BYTE_MASK);
        }
    }

    /**
     * Mixes the switches, mission objectives, next scenario and unit properties into the state hash.
     *
     * @param hash the hash being computed
     */
    private void contributeObjectiveStateHash(@NotNull StateHash hash) {
        hash.mixArray(this.switches);

        for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
            hash.mix(this.getMissionObjectivesStringIndex(player));
        }

        hash.mixBoolean(this.unitProperties != null);

        if (this.unitProperties != null) {
            hash.mixBytes(this.unitProperties, 0, this.unitProperties.length);
        }
    }

    /**
     * Mixes the locations into the state hash.
     *
     * @param hash the hash being computed
     */
    private void contributeLocationStateHash(@NotNull StateHash hash) {
        for (TriggerLocation location : this.locations) {
            hash.mix(location.getLeft());
            hash.mix(location.getTop());
            hash.mix(location.getRight());
            hash.mix(location.getBottom());
        }

        for (TriggerLocation location : this.locations) {
            hash.mix(location.getStringIndex());
            hash.mix(location.getElevationFlags());
        }
    }

    /**
     * Mixes the extended Deaths mode and the EUD failure state into the state hash.
     *
     * @param hash the hash being computed
     */
    private void contributeExtendedDeathsStateHash(@NotNull StateHash hash) {
        hash.mix(this.extendedDeathsMode);
        hash.mixBoolean(this.eudFailed);
        hash.mix(this.eudFailureAddress);
    }
}
