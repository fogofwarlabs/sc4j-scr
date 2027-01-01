package org.fogofwarlabs.sc4j.scr.client.ui.status;

import org.fogofwarlabs.sc4j.scr.client.ui.command.InterfaceSelection;
import org.fogofwarlabs.sc4j.scr.client.ui.command.SelectedUnits;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.presentation.HostStatusTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.StatusFunction;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitRacesUtils;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/**
 * Holds the values of the displayed units that the status panel recorded when it was built, and finds the changes for which it is built again.
 * The hit points are in the status panel cache of the local interface state ({@link LocalInterfaceState#getStatusPanelCacheEntry}).
 * <p>
 * Each view records only its own values, and each check function of the status panel table ({@link HostStatusTable}) compares only its own: a
 * value that a view did not record stays from the views before it. A change of any other value, such as the kills, shows with the next panel that
 * is built.
 */
final class StatusPanelCache {
    /**
     * The status panel cache entry of a single unit's hit points.
     */
    private static final int UNIT_ENTRY = 0;
    /**
     * The status panel cache entry of the first cargo slot's hit points.
     */
    private static final int FIRST_CARGO_ENTRY = 1;

    private static final int BYTE_MASK = 0xFF;
    private static final int WORD_MASK = 0xFFFF;

    /**
     * The scale of the shown remaining lifetime.
     */
    private static final int LIFETIME_SCALE = 10;

    private final @NotNull ScrGameView view;
    private final @NotNull InterfaceLink link;

    private int shieldPoints;
    private int energy;
    private boolean busy;

    /**
     * The values of the special line: the available supply, the resources or the hangar count in the low WORD, the used supply or the remaining
     * lifetime in the high WORD.
     */
    private int special;

    private final int @NotNull [] cargoHandles;
    private final int @NotNull [] groupTypes;

    /**
     * Creates a {@link StatusPanelCache} instance that recorded no values.
     *
     * @param view the game view of the displayed units
     * @param link the interface link of the game, whose local interface state holds the recorded hit points
     */
    StatusPanelCache(@NotNull ScrGameView view, @NotNull InterfaceLink link) {
        this.view = view;
        this.link = link;

        this.shieldPoints = 0;
        this.energy       = 0;
        this.busy         = false;

        this.special = 0;

        this.cargoHandles = new int[Unit.LOADED_UNIT_SLOTS];
        this.groupTypes   = new int[InterfaceSelection.CAPACITY];

        Arrays.fill(this.groupTypes, ScrUnitIds.NONE);
    }


    private @NotNull ScrUnitTypeView getUnitTypes() {
        return this.view.requireGameData().getUnitTypes();
    }

    private int getRecordedHitPoints(int entry) {
        return this.link.getLocalInterface().getStatusPanelCacheEntry(entry);
    }

    private static int getCargoHandle(@NotNull Unit transport, int slot) {
        int extension = transport.getLoadedUnitHandleExtensionBits() >>> slot * Unit.LOADED_HANDLE_EXTENSION_BITS & Unit.LOADED_HANDLE_EXTENSION_MASK;

        return extension << Short.SIZE | transport.getLoadedUnitHandle(slot);
    }

    /**
     * Returns the index of the supply counters of a unit's owner and display race.
     *
     * @param unit the unit
     * @return the index of the counters
     */
    int getSupplyCounter(@NotNull Unit unit) {
        int race = UnitRacesUtils.getDisplayRace(this.getUnitTypes(), unit.getUnitId());

        // Supply counters are indexed by race (Zerg 0, Terran 12, Protoss 24) plus the player.
        return Math.clamp(race, 0, ScrRaceIds.PLAYABLE_COUNT - 1) * PlayerTable.PLAYER_SLOTS + unit.getOwnerIndex();
    }

    private int getAvailableSupply(@NotNull Unit unit) {
        UnitAccounting accounting = this.view.getPlayerTable().getUnitAccounting();

        return accounting == null ? 0 : accounting.getSupplyAvailable(this.getSupplyCounter(unit));
    }

    private int getUsedSupply(@NotNull Unit unit) {
        UnitAccounting accounting = this.view.getPlayerTable().getUnitAccounting();

        return accounting == null ? 0 : accounting.getSupplyUsed(this.getSupplyCounter(unit));
    }

    /**
     * Counts the fighters of a Carrier or the Scarabs of a Reaver.
     *
     * @param unit the unit
     * @return the number of units, or {@code -1} for a type without a hangar
     */
    private int getHangarCount(@NotNull Unit unit) {
        ScrUnitTypeView units = this.getUnitTypes();

        if (units.isCarrier(unit.getUnitId())) {
            return unit.getHangarCount(false) + unit.getHangarCount(true) & BYTE_MASK;
        }

        return units.isReaver(unit.getUnitId()) ? unit.getHangarCount(false) & BYTE_MASK : -1;
    }

    private static boolean hasTimedLife(@NotNull Unit unit) {
        return (unit.getStatus() & UnitStatusFlags.HALLUCINATION) != 0 || unit.getUnitId() == ScrUnitIds.ZERG_BROODLING;
    }

    /**
     * Tests whether a unit builds, trains, researches or upgrades, so that its panel shows a progress.
     */
    private boolean isBusy(@NotNull Unit unit, boolean owned) {
        if (!owned) {
            return false;
        }

        if ((unit.getStatus() & UnitStatusFlags.COMPLETED) == 0) {
            return true;
        }

        if (this.view.getUnitQueries().isTransport(unit)) {
            return false;
        }

        return UnitQueries.isProducing(unit) ||
               UnitQueries.isGroundedBuilding(unit) && (UnitQueries.isResearching(unit) || UnitQueries.isUpgrading(unit));
    }


    /**
     * Tests whether a value that the check function of a single unit's type compares changed since it was recorded.
     *
     * @param unit  the displayed unit
     * @param owned whether the local player owns the unit or replay viewing is active
     * @return {@code true} if the panel has to be built again, {@code false} otherwise
     */
    boolean isUnitChanged(@NotNull Unit unit, boolean owned) {
        int row = ScrUnitIds.requireValidOrAdded(unit.getUnitId());
        // A type without a row is checked as a unit.
        StatusFunction function = row == ScrUnitIds.NONE ? StatusFunction.CHECK_UNIT
                                                         : this.view.getGameContext().getHostStatusTable().getCheckFunction(row);

        return switch (function) {
            case CHECK_UNIT -> this.isLifeChanged(unit) || owned && this.areOwnValuesChanged(unit);
            case CHECK_BUILDING -> this.isLifeChanged(unit) ||
                                   owned && (this.isEnergyChanged(unit) || this.isBusy(unit, true) || this.isSpecialChanged(unit) || this.busy);
            case CHECK_HANGAR -> owned && UnitQueries.hasQueuedUnit(this.getUnitTypes(), unit, 0) ||
                                 this.isLifeChanged(unit) || owned && this.areOwnValuesChanged(unit);
            case CHECK_EGG -> owned || this.isLifeChanged(unit);
            case CHECK_ARCHON -> unit.getPrimaryOrder() == ScrOrderIds.COMPLETING_ARCHON_SUMMON ||
                                 this.isLifeChanged(unit) || owned && this.areOwnValuesChanged(unit);
            case CHECK_OVERLORD -> this.isLifeChanged(unit) || owned && this.isOverlordChanged(unit);
            case CHECK_TRANSPORT -> owned && this.isCargoChanged(unit) || this.isLifeChanged(unit) || owned && this.areOwnValuesChanged(unit);
            case CHECK_ITEM -> unit.getHitPoints() != this.getRecordedHitPoints(UNIT_ENTRY);
            // The check of a name compares nothing, and another function checks nothing.
            default -> false;
        };
    }

    /**
     * Tests whether the hit points or the type of a unit in a group changed since they were recorded.
     *
     * @param selection the shown selection
     * @return {@code true} if the panel has to be built again, {@code false} otherwise
     */
    boolean isGroupChanged(@NotNull SelectedUnits selection) {
        for (int slot = 0; slot < InterfaceSelection.CAPACITY; slot++) {
            Unit unit = selection.getUnit(slot);

            if (unit != null && (unit.getHitPoints() != this.getRecordedHitPoints(slot) || unit.getUnitId() != this.groupTypes[slot])) {
                return true;
            }
        }

        return false;
    }

    private boolean isLifeChanged(@NotNull Unit unit) {
        return unit.getHitPoints() != this.getRecordedHitPoints(UNIT_ENTRY) || UnitQueries.getShieldPoints(unit) != this.shieldPoints;
    }

    private boolean isEnergyChanged(@NotNull Unit unit) {
        return UnitQueries.getEnergy(unit) != this.energy;
    }

    private boolean areOwnValuesChanged(@NotNull Unit unit) {
        return this.isEnergyChanged(unit) || this.isSpecialChanged(unit);
    }

    /**
     * Tests the values of the special line. A unit without a line of its own changed as long as a recorded value remains.
     */
    private boolean isSpecialChanged(@NotNull Unit unit) {
        int hangarCount = this.getHangarCount(unit);

        if (hasTimedLife(unit)) {
            return hangarCount >= 0 && hangarCount != (this.special & BYTE_MASK) ||
                   (unit.getRemainingLifetime() / LIFETIME_SCALE & WORD_MASK) != this.special >>> Short.SIZE;
        }

        if (this.getUnitTypes().getSupplyProvided(unit.getUnitId()) != 0) {
            return this.isSupplyChanged(unit);
        }

        if ((this.getUnitTypes().getFlags(unit.getUnitId()) & UnitTypeFlags.RESOURCE_CONTAINER) != 0) {
            return (unit.getResources() & WORD_MASK) != (this.special & WORD_MASK);
        }

        return this.special != 0;
    }

    private boolean isSupplyChanged(@NotNull Unit unit) {
        return (this.getAvailableSupply(unit) & WORD_MASK) != (this.special & WORD_MASK) ||
               (this.getUsedSupply(unit) & WORD_MASK) != this.special >>> Short.SIZE;
    }

    /**
     * Tests the values of an own Overlord besides its hit points and shields: the cargo and the unit's own values while it carries units, else the
     * supply when it provides any.
     */
    private boolean isOverlordChanged(@NotNull Unit unit) {
        if (this.view.getUnitTransport().hasLoadedUnits(unit)) {
            return this.isCargoChanged(unit) || this.areOwnValuesChanged(unit);
        }

        return this.getUnitTypes().getSupplyProvided(unit.getUnitId()) != 0 && this.isSupplyChanged(unit);
    }

    /**
     * Tests the loaded units and their hit points. A transport recorded as busy changed as long as the record remains.
     */
    private boolean isCargoChanged(@NotNull Unit unit) {
        for (int slot = 0; slot < Unit.LOADED_UNIT_SLOTS; slot++) {
            if (getCargoHandle(unit, slot) != this.cargoHandles[slot]) {
                return true;
            }

            Unit loaded = this.view.getUnitTransport().getLoadedUnit(unit, slot);

            if (loaded != null && loaded.getHitPoints() != this.getRecordedHitPoints(FIRST_CARGO_ENTRY + slot)) {
                return true;
            }
        }

        return this.busy;
    }


    /**
     * Records the hit points of a single unit.
     *
     * @param unit the displayed unit
     */
    void recordHitPoints(@NotNull Unit unit) {
        this.link.getLocalInterface().setStatusPanelCacheEntry(UNIT_ENTRY, unit.getHitPoints());
    }

    /**
     * Records the hit points, shields, energy and the hangar count or remaining lifetime of a single unit. The other values of the special line
     * become {@code 0}.
     *
     * @param unit the displayed unit
     */
    void recordUnit(@NotNull Unit unit) {
        this.recordHitPoints(unit);

        this.shieldPoints = UnitQueries.getShieldPoints(unit);
        this.energy       = UnitQueries.getEnergy(unit);

        int hangarCount = this.getHangarCount(unit);

        if (hangarCount >= 0) {
            this.special = this.special & ~BYTE_MASK | hangarCount;
        }

        if (hasTimedLife(unit)) {
            this.special = this.special & WORD_MASK | unit.getRemainingLifetime() / LIFETIME_SCALE << Short.SIZE;
        } else if (hangarCount < 0) {
            this.special = 0;
        }
    }

    /**
     * Records the values of a single unit ({@link #recordUnit}) and whether it is busy.
     *
     * @param unit  the displayed unit
     * @param owned whether the local player owns the unit or replay viewing is active
     */
    void recordProducer(@NotNull Unit unit, boolean owned) {
        this.busy = this.isBusy(unit, owned);

        this.recordUnit(unit);
    }

    /**
     * Records the loaded units of a transport with their hit points, and the transport's own values ({@link #recordProducer}).
     *
     * @param unit the displayed transport, which the local player owns or replay viewing shows
     */
    void recordTransport(@NotNull Unit unit) {
        for (int slot = 0; slot < Unit.LOADED_UNIT_SLOTS; slot++) {
            this.cargoHandles[slot] = getCargoHandle(unit, slot);
        }

        this.link.cacheCargoHitPoints(this.view.getUnitTransport(), unit);

        this.recordProducer(unit, true);
    }

    /**
     * Records the available and the used supply of a unit's owner.
     *
     * @param unit the displayed unit
     */
    void recordSupply(@NotNull Unit unit) {
        this.special = this.getAvailableSupply(unit) & WORD_MASK | this.getUsedSupply(unit) << Short.SIZE;
    }

    /**
     * Records the resources of a unit.
     *
     * @param unit the displayed resource unit
     */
    void recordResources(@NotNull Unit unit) {
        this.special = this.special & ~WORD_MASK | unit.getResources() & WORD_MASK;
    }

    /**
     * Records the hit points and the type of every unit of a group.
     *
     * @param selection the shown selection
     */
    void recordGroup(@NotNull SelectedUnits selection) {
        LocalInterfaceState localInterface = this.link.getLocalInterface();

        for (int slot = 0; slot < InterfaceSelection.CAPACITY; slot++) {
            Unit unit = selection.getUnit(slot);

            this.groupTypes[slot] = unit == null ? ScrUnitIds.NONE : unit.getUnitId();

            localInterface.setStatusPanelCacheEntry(slot, unit == null ? 0 : unit.getHitPoints());
        }
    }
}
