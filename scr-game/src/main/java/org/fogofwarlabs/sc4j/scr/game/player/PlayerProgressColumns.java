package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the SC:R per-player properties of the unit types, upgrades and techs in the engine per-player tables
 * ({@link org.fogofwarlabs.sc4j.engine.content.table.PlayerTable}): the game-context values the engine per-player properties do not hold.
 * Every column is indexed player-major ({@code player * typeCount + typeIndex}).
 * <p>
 * The engine properties hold the upgrade levels and maximum levels, and the native unit counts and completed unit counts
 * ({@link PlayerProperties#UNIT_COUNT}, {@link PlayerProperties#COMPLETED_UNIT_COUNT}): SC:R games keep no lifecycle counts
 * ({@code GameDefinition.Builder#setCountingUnits}), as native accounting keeps negative counts and EUD writes them. The native availability and
 * researched bytes keep any byte value (map settings and EUD write and read them as bytes), so their bytes are SC:R properties and the engine
 * booleans ({@link PlayerProperties#UNIT_AVAILABLE}, {@link PlayerProperties#TECH_AVAILABLE}, {@link PlayerProperties#TECH_RESEARCHED}) hold
 * whether each byte is nonzero; {@link PlayerTechnology} and {@link PlayerUnitAvailability} write both in one store. The upgrading and
 * researching bit sets and their legacy rows have no engine concept: each byte of a player's bit set is the entry
 * {@code player * typeCount + byteIndex} of its column. The death and kill tables are trigger memory of the SC:R mod (Deaths, Kill, Set Deaths
 * and the EUD variables they hold), not a generic progress value. A byte column holds the unsigned byte.
 */
public final class PlayerProgressColumns {
    /**
     * The availability byte of each player and unit type ({@code PUNI}); the engine availability holds whether it is nonzero.
     */
    public static final @NotNull IntProperty UNIT_AVAILABLE = new IntProperty("scr.available", PlayerUnitAvailability.ALLOWED);
    /**
     * The death count of each player and unit type.
     */
    public static final @NotNull IntProperty DEATHS = new IntProperty("scr.deaths");
    /**
     * The kill count of each player and unit type.
     */
    public static final @NotNull IntProperty KILLS = new IntProperty("scr.kills");

    /**
     * The bytes of each player's upgrading bit set, one bit per upgrade.
     */
    public static final @NotNull IntProperty UPGRADING = new IntProperty("scr.upgrading");
    /**
     * The bytes of each player's legacy classic upgrading bit set.
     */
    public static final @NotNull IntProperty LEGACY_UPGRADING = new IntProperty("scr.legacyUpgrading");

    /**
     * The availability byte of each player and tech; the engine availability holds whether it is nonzero.
     */
    public static final @NotNull IntProperty TECH_AVAILABLE = new IntProperty("scr.available", PlayerTechnology.AVAILABLE);
    /**
     * The researched byte of each player and tech; the engine researched state holds whether it is nonzero.
     */
    public static final @NotNull IntProperty TECH_RESEARCHED = new IntProperty("scr.researched");
    /**
     * The bytes of each player's researching bit set, one bit per tech.
     */
    public static final @NotNull IntProperty RESEARCHING = new IntProperty("scr.researching");
    /**
     * The bytes of each player's legacy classic researching bit set.
     */
    public static final @NotNull IntProperty LEGACY_RESEARCHING = new IntProperty("scr.legacyResearching");

    /**
     * Registers the per-player properties on an open content registry, after the engine per-player properties; every column starts at the
     * property's default.
     *
     * @param content the content registry
     * @throws IllegalStateException if the registry is closed
     */
    public static void register(@NotNull ContentRegistry content) {
        content.addPlayerProperty(UnitType.KIND, UNIT_AVAILABLE);
        content.addPlayerProperty(UnitType.KIND, DEATHS);
        content.addPlayerProperty(UnitType.KIND, KILLS);
        content.addPlayerProperty(UpgradeType.KIND, UPGRADING);
        content.addPlayerProperty(UpgradeType.KIND, LEGACY_UPGRADING);
        content.addPlayerProperty(TechType.KIND, TECH_AVAILABLE);
        content.addPlayerProperty(TechType.KIND, TECH_RESEARCHED);
        content.addPlayerProperty(TechType.KIND, RESEARCHING);
        content.addPlayerProperty(TechType.KIND, LEGACY_RESEARCHING);
    }


    private PlayerProgressColumns() {
    }
}
