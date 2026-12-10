package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUpgradeIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the replay production records of the units of the replay owners.
 * <p>
 * The registry starts without owners and populates them after the map units are created ({@link #populateReplayOwners}). It flags the
 * subscriber effects that are not delivered ({@link #hasPendingSubscriberEffects}).
 */
public final class UnitRegistry {
    /**
     * The unit types below {@code 32} that the registry skips: the Goliath turret, the Siege Tank turret, the sieged
     * Siege Tank and its turret.
     */
    private static final int SKIPPED_TYPES = 0xC0000050;
    /**
     * The last unit type that {@link #SKIPPED_TYPES} covers.
     */
    private static final int SKIPPED_TYPES_LAST = 31;

    /**
     * The bus node of the replay subscriber.
     */
    private static final int REPLAY_BUS_NODE = 1;
    /**
     * The record flag that enables the bound replay subscriber.
     */
    private static final int SUBSCRIBER_ENABLED_FLAG = 0x80;
    /**
     * The mask of the decoded record ID and type WORDs.
     */
    private static final int WORD_MASK = 0xFFFF;

    /**
     * The multiplier of the state hash.
     */
    private static final int HASH_MULTIPLIER = 31;
    /**
     * The number of values a production event is written as in the state snapshot.
     */
    private static final int EVENT_VALUES = 5;

    /**
     * Holds the numeric fields of a production event ({@code OnBuildingUnitUpdated}).
     * <p>
     * The event keeps its durations in frames; the millisecond durations are the frames times the registry's frame duration.
     */
    public static final class ProductionEvent {
        private final int handle;
        private final int owner;
        private final int unitType;

        private final int totalFrames;
        private final int remainingFrames;
        private final int frameDuration;

        private ProductionEvent(int handle, int owner, int unitType, int totalFrames, int remainingFrames, int frameDuration) {
            this.handle   = handle;
            this.owner    = owner;
            this.unitType = unitType;

            this.totalFrames     = totalFrames;
            this.remainingFrames = remainingFrames;
            this.frameDuration   = frameDuration;
        }

        /**
         * @return the unit handle
         */
        public int getHandle() {
            return this.handle;
        }

        /**
         * @return the owning player
         */
        public int getOwner() {
            return this.owner;
        }

        /**
         * @return the produced unit type
         */
        public int getUnitType() {
            return this.unitType;
        }

        /**
         * @return {@code true} if the event is completed, which every retained event is, {@code false} otherwise
         */
        public boolean isDone() {
            return true;
        }

        /**
         * @return the signed total duration in milliseconds: the build time in frames times the frame duration
         */
        public int getTotalMilliseconds() {
            return this.totalFrames * this.frameDuration;
        }

        /**
         * @return the signed remaining duration in milliseconds: the remaining build time in frames times the frame duration
         */
        public int getRemainingMilliseconds() {
            return this.remainingFrames * this.frameDuration;
        }
    }


    /**
     * Encodes production events as {@link #EVENT_VALUES} values each: handle, owner, unit type, total and remaining build time in frames.
     *
     * @param events the events
     * @return the encoded values
     */
    private static int @NotNull [] encodeEvents(@NotNull List<@NotNull ProductionEvent> events) {
        int[] values = new int[events.size() * EVENT_VALUES];

        for (int index = 0; index < events.size(); index++) {
            ProductionEvent event = events.get(index);
            int offset = index * EVENT_VALUES;

            values[offset]     = event.handle;
            values[offset + 1] = event.owner;
            values[offset + 2] = event.unitType;
            values[offset + 3] = event.totalFrames;
            values[offset + 4] = event.remainingFrames;
        }

        return values;
    }

    /**
     * Decodes production events encoded by {@link #encodeEvents}, replacing the events of a list.
     *
     * @param values        the encoded values
     * @param frameDuration the frame duration of the decoded events
     * @param events        receives the events
     * @throws IOException if the values are no whole number of events
     */
    private static void decodeEvents(int @NotNull [] values, int frameDuration, @NotNull List<@NotNull ProductionEvent> events) throws IOException {
        if (values.length % EVENT_VALUES != 0) {
            throw Exceptions.newIOException("The state snapshot holds a production event list of {0} values.", values.length);
        }

        events.clear();

        for (int offset = 0; offset < values.length; offset += EVENT_VALUES) {
            events.add(new ProductionEvent(values[offset], values[offset + 1], values[offset + 2], values[offset + 3], values[offset + 4], frameDuration));
        }
    }


    private final @NotNull UnitPool unitPool;

    private @Nullable ScrUnitTypeView units;
    private int frameDuration;

    private boolean initializationActive;
    private boolean replayOwnersInitialized;
    private final boolean @NotNull [] owners;

    private final @NotNull List<@NotNull List<@NotNull ProductionEvent>> pendingUnits;
    private final @NotNull List<@NotNull ProductionEvent> productionEvents;

    private boolean pendingSubscriberEffects;
    private boolean replaySubscriberBound;
    private int subscriberRecordFlags;
    private int subscriberRecordType;

    /**
     * Creates a {@link UnitRegistry} instance without owners, in its initialization phase.
     *
     * @param unitPool the unit pool of the game
     */
    public UnitRegistry(@NotNull UnitPool unitPool) {
        this.unitPool = unitPool;

        this.units         = null;
        this.frameDuration = 0;

        this.initializationActive    = true;
        this.replayOwnersInitialized = false;
        this.owners                  = new boolean[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        this.pendingUnits     = new ArrayList<>();
        this.productionEvents = new ArrayList<>();

        this.pendingSubscriberEffects = false;
        this.replaySubscriberBound    = false;
        this.subscriberRecordFlags    = 0;
        this.subscriberRecordType     = 0;

        for (int owner = 0; owner < PlayerTable.PLAYABLE_PLAYER_SLOTS; owner++) {
            this.pendingUnits.add(new ArrayList<>());
        }
    }

    /**
     * @return {@code true} if the initialization phase is active, {@code false} otherwise
     */
    public boolean isInitializationActive() {
        return this.initializationActive;
    }

    /**
     * @return {@code true} if the replay owner records have been populated, {@code false} otherwise
     */
    public boolean hasReplayOwners() {
        return this.replayOwnersInitialized;
    }

    /**
     * @param owner the player ID
     * @return the number of pending production records
     */
    public int getPendingProductionCount(int owner) {
        return this.pendingUnits.get(owner).size();
    }

    /**
     * @return the number of stored completed production events
     */
    public int getProductionEventCount() {
        return this.productionEvents.size();
    }

    /**
     * @param index the event sequence index
     * @return the stored production event
     */
    public @NotNull ProductionEvent getProductionEvent(int index) {
        return this.productionEvents.get(index);
    }

    /**
     * @return {@code true} if the replay subscriber has a decoded UI record, {@code false} otherwise
     */
    public boolean isReplaySubscriberBound() {
        return this.replaySubscriberBound;
    }

    /**
     * @return the bound UI record flags with the enable flag set
     * @throws IllegalStateException if no UI record is bound
     */
    public int getSubscriberRecordFlags() {
        if (!this.replaySubscriberBound) {
            throw Exceptions.newIllegalStateException("The replay subscriber has no bound UI record.");
        }

        return this.subscriberRecordFlags;
    }

    /**
     * @return the bound UI record type that selects the dispatched events
     * @throws IllegalStateException if no UI record is bound
     */
    public int getSubscriberRecordType() {
        if (!this.replaySubscriberBound) {
            throw Exceptions.newIllegalStateException("The replay subscriber has no bound UI record.");
        }

        return this.subscriberRecordType;
    }

    /**
     * @return {@code true} if subscriber initialization, name resolution or delivery remains pending, {@code false} otherwise
     */
    public boolean hasPendingSubscriberEffects() {
        return this.pendingSubscriberEffects;
    }


    /**
     * Ends the initialization phase, after which the registry accepts units only once its owners are populated.
     */
    public void finishInitialization() {
        this.initializationActive = false;
    }

    /**
     * Registers a stored unit of a replay owner as a pending production record.
     *
     * @param unit             the stored unit
     * @param includeCompleted whether a completed unit is registered too
     * @throws IllegalStateException    if the owners were not populated after the initialization phase ended
     * @throws IllegalArgumentException if the unit does not belong to the registry's pool
     */
    public void registerStoredUnit(@NotNull Unit unit, boolean includeCompleted) {
        if (!this.initializationActive && !this.replayOwnersInitialized) {
            throw Exceptions.newIllegalStateException("The game start populates the registry owners before the first frame.");
        }

        if ((unit.getStatus() & UnitStatusFlags.COMPLETED) != 0 && !includeCompleted) {
            return;
        }

        if (this.unitPool.getUnit(unit.getIndex()) != unit) {
            throw Exceptions.newIllegalArgumentException("The unit does not belong to the registry's unit pool.");
        }

        int handle = this.unitPool.getHandle(unit.getIndex());
        int owner = unit.getOwnerIndex();

        if (!this.replayOwnersInitialized || owner >= this.owners.length || !this.owners[owner]) {
            return;
        }

        ScrUnitTypeView units = this.units;

        if (units == null) {
            throw Exceptions.newIllegalStateException("The replay owners are populated together with the unit type table.");
        }

        int unitType = UnitQueries.getDisplayedType(units, unit);

        if (units.isEgg(unitType)) {
            unitType = UnitQueries.getQueuedType(unit);
        }

        if (unitType <= SKIPPED_TYPES_LAST && (SKIPPED_TYPES & 1 << unitType) != 0) {
            return;
        }

        this.pendingUnits.get(owner).add(new ProductionEvent(handle, owner, unitType,
                                                             UnitQueries.getBuildTime(units, unit), unit.getRemainingBuildTime(),
                                                             this.frameDuration));
    }

    /**
     * Moves a matching pending production record to the completed event sequence.
     *
     * @param unit the completed unit
     * @throws IllegalStateException    if the owners were not populated after the initialization phase ended
     * @throws IllegalArgumentException if the unit does not belong to the registry's pool
     */
    public void completeUnit(@NotNull Unit unit) {
        if (!this.initializationActive && !this.replayOwnersInitialized) {
            throw Exceptions.newIllegalStateException("The game start populates the registry owners before the first frame.");
        }

        if (this.unitPool.getUnit(unit.getIndex()) != unit) {
            throw Exceptions.newIllegalArgumentException("The unit does not belong to the registry's unit pool.");
        }

        int handle = this.unitPool.getHandle(unit.getIndex());
        int owner = unit.getOwnerIndex();

        if (!this.replayOwnersInitialized || owner >= this.owners.length || !this.owners[owner]) {
            return;
        }

        List<ProductionEvent> pending = this.pendingUnits.get(owner);

        for (int recordIndex = 0; recordIndex < pending.size(); recordIndex++) {
            if (pending.get(recordIndex).handle != handle) {
                continue;
            }

            this.productionEvents.add(pending.remove(recordIndex));

            this.pendingSubscriberEffects = true;

            return;
        }
    }

    /**
     * Initializes replay owner records from the completed initial world before the first frame.
     * <p>
     * The registry must still be in its initialization phase and use the game's unit pool. Research, upgrades,
     * construction, repair and training must not have started.
     *
     * @param game          the game containing the initial player records and created units
     * @param frameDuration the duration of one simulation frame
     * @throws IllegalStateException if the registry is already initialized, uses a different unit pool, or research, upgrades, construction, repair or training is active
     * @throws NullPointerException  if the world was built without game data
     */
    public void populateReplayOwners(@NotNull Game game, int frameDuration) {
        if (!this.initializationActive || this.replayOwnersInitialized || game.getUnitSystem().getUnitPool() != this.unitPool) {
            throw Exceptions.newIllegalStateException("Replay owner population requires the initialization phase and the game's unit pool.");
        }

        int unitIndex = this.unitPool.getFirstCreatedIndex(true);

        while (unitIndex != 0) {
            Unit unit = this.unitPool.getUnit(unitIndex);

            if (UnitQueries.isGroundedBuilding(unit) &&
                (unit.getResearchType() != ScrTechIds.NONE || unit.getUpgradeType() != ScrUpgradeIds.NONE)) {
                throw Exceptions.newIllegalStateException("No research or upgrade runs before the first frame.");
            }

            int primary = unit.getPrimaryOrder();
            int secondary = unit.getSecondaryOrder();

            if ((primary == ScrOrderIds.PLACE_BUILDING || primary == ScrOrderIds.CONSTRUCTING_BUILDING ||
                 primary == ScrOrderIds.REPAIR ||
                 primary == ScrOrderIds.PLACE_PROTOSS_BUILDING && UnitQueries.isGroundedBuilding(unit)) &&
                unit.hasOrderTarget()) {
                throw Exceptions.newIllegalStateException("No construction or repair runs before the first frame.");
            }

            if ((secondary == ScrOrderIds.TRAIN || secondary == ScrOrderIds.TRAIN_FIGHTER ||
                 secondary == ScrOrderIds.BUILD_ADDON && UnitQueries.isGroundedBuilding(unit)) &&
                unit.hasCurrentBuildUnit()) {
                throw Exceptions.newIllegalStateException("No training runs before the first frame.");
            }

            unitIndex = this.unitPool.getNextCreatedIndex(unitIndex);
        }

        for (int owner = 0; owner < this.owners.length; owner++) {
            Player player = game.getPlayerTable().getPlayer(owner);

            this.owners[owner] = player != null && (player.getType() == PlayerTypes.COMPUTER || player.getType() == PlayerTypes.HUMAN);
        }

        this.units                    = game.requireGameData().getUnitTypes();
        this.frameDuration            = frameDuration;
        this.replayOwnersInitialized  = true;
        this.initializationActive     = false;
        this.pendingSubscriberEffects = true;
    }

    /**
     * Binds the replay bus node to its decoded BroadcastObserver UI record.
     * <p>
     * The binding registers node {@code 1}, matches the record ID WORD and sets the record's enable flag. The caller decodes the record.
     *
     * @param recordId    the decoded record ID WORD
     * @param recordType  the decoded record type WORD
     * @param recordFlags the decoded record flags DWORD
     * @throws IllegalStateException    if the owners are not populated or the bus node is already bound
     * @throws IllegalArgumentException if the record does not match bus node {@code 1}
     */
    public void bindReplaySubscriber(int recordId, int recordType, int recordFlags) {
        if (!this.replayOwnersInitialized || this.replaySubscriberBound) {
            throw Exceptions.newIllegalStateException("Replay subscriber binding requires populated owners and an unbound bus node.");
        }

        if ((recordId & WORD_MASK) != REPLAY_BUS_NODE) {
            throw Exceptions.newIllegalArgumentException("The decoded BroadcastObserver record does not match replay bus node {0}.", REPLAY_BUS_NODE);
        }

        this.subscriberRecordFlags    = recordFlags | SUBSCRIBER_ENABLED_FLAG;
        this.subscriberRecordType     = recordType & WORD_MASK;
        this.replaySubscriberBound    = true;
        this.pendingSubscriberEffects = !this.productionEvents.isEmpty();
    }

    /**
     * Writes the registry state: whether the unit types are bound, the frame duration, the registry phase, the owner flags, the pending and the
     * completed production events and the subscriber state.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writePresence(this.units);
        writer.writeInt(this.frameDuration);

        writer.writeBoolean(this.initializationActive);
        writer.writeBoolean(this.replayOwnersInitialized);
        writer.writeBooleans(this.owners);

        for (List<ProductionEvent> pending : this.pendingUnits) {
            writer.writeInts(encodeEvents(pending));
        }

        writer.writeInts(encodeEvents(this.productionEvents));

        writer.writeBoolean(this.pendingSubscriberEffects);
        writer.writeBoolean(this.replaySubscriberBound);
        writer.writeInt(this.subscriberRecordFlags);
        writer.writeInt(this.subscriberRecordType);
    }

    /**
     * Reads the registry state written by {@link #writeSnapshot} back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @param units  the unit type table of the game, bound again if the snapshot holds bound unit types, or {@code null} if the game has none
     * @throws IOException if the snapshot ends, holds bound unit types without a unit type table or holds a malformed production event list
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader, @Nullable ScrUnitTypeView units) throws IOException {
        boolean unitsBound = reader.readBoolean();

        if (unitsBound && units == null) {
            throw Exceptions.newIOException("The state snapshot holds bound unit types, which the game does not have.");
        }

        this.units         = unitsBound ? units : null;
        this.frameDuration = reader.readInt();

        this.initializationActive    = reader.readBoolean();
        this.replayOwnersInitialized = reader.readBoolean();
        reader.readBooleans(this.owners);

        for (List<ProductionEvent> pending : this.pendingUnits) {
            decodeEvents(reader.readIntArray(), this.frameDuration, pending);
        }

        decodeEvents(reader.readIntArray(), this.frameDuration, this.productionEvents);

        this.pendingSubscriberEffects = reader.readBoolean();
        this.replaySubscriberBound    = reader.readBoolean();
        this.subscriberRecordFlags    = reader.readInt();
        this.subscriberRecordType     = reader.readInt();
    }

    /**
     * Mixes the registry phase, the subscriber state, the owner flags and the production records into a state hash.
     * <p>
     * The records are mixed with their build times in frames. The frame duration, which depends on the game speed or the playback speed, stays
     * out.
     *
     * @param hash the preceding simulation hash
     * @return the hash including the registry state
     */
    public int computeStateHash(int hash) {
        hash = HASH_MULTIPLIER * (HASH_MULTIPLIER * (HASH_MULTIPLIER * hash)) + (this.initializationActive ? 1 : 0);
        hash = HASH_MULTIPLIER * hash + (this.replayOwnersInitialized ? 1 : 0);
        hash = HASH_MULTIPLIER * hash + (this.pendingSubscriberEffects ? 1 : 0);
        hash = HASH_MULTIPLIER * hash + (this.replaySubscriberBound ? 1 : 0);
        hash = HASH_MULTIPLIER * hash + this.subscriberRecordFlags;
        hash = HASH_MULTIPLIER * hash + this.subscriberRecordType;

        for (int owner = 0; owner < this.owners.length; owner++) {
            hash = HASH_MULTIPLIER * hash + (this.owners[owner] ? 1 : 0);
            hash = HASH_MULTIPLIER * hash + this.pendingUnits.get(owner).size();

            for (ProductionEvent pending : this.pendingUnits.get(owner)) {
                hash = HASH_MULTIPLIER * hash + pending.handle;
                hash = HASH_MULTIPLIER * hash + pending.totalFrames;
                hash = HASH_MULTIPLIER * hash + pending.remainingFrames;
                hash = HASH_MULTIPLIER * hash + pending.unitType;
            }
        }

        for (ProductionEvent event : this.productionEvents) {
            hash = HASH_MULTIPLIER * hash + event.handle;
            hash = HASH_MULTIPLIER * hash + event.owner;
            hash = HASH_MULTIPLIER * hash + event.unitType;
            hash = HASH_MULTIPLIER * hash + event.totalFrames;
            hash = HASH_MULTIPLIER * hash + event.remainingFrames;
        }

        return hash;
    }
}
