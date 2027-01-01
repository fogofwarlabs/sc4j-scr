package org.fogofwarlabs.sc4j.scr.content;

import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds the stats of the SC:R mod that the engine stats ({@link Stat#getEngineStats()}) do not cover, in the order the mod registers them
 * right after the engine stats.
 */
public final class ScrStats {
    /**
     * The number of units a Carrier or Reaver type builds into its hangar and launches (Interceptors, Scarabs).
     */
    public static final @NotNull Stat<UnitType> HANGAR_CAPACITY = new Stat<>(ScrContentIds.of("hangar capacity"), UnitType.KIND);
    /**
     * The armor of the shields of a unit type, with eight fraction bits: what the shield damage layer takes off a hit before it absorbs the rest.
     */
    public static final @NotNull Stat<UnitType> SHIELD_ARMOR = new Stat<>(ScrContentIds.of("shield armor"), UnitType.KIND);
    /**
     * The maximum energy of a unit type, with eight fraction bits.
     */
    public static final @NotNull Stat<UnitType> MAXIMUM_ENERGY = new Stat<>(ScrContentIds.of("maximum energy"), UnitType.KIND);
    /**
     * The speed upgrade steps of a unit type: a unit with a value above {@code 0} has the speed upgrade.
     */
    public static final @NotNull Stat<UnitType> SPEED_UPGRADE = new Stat<>(ScrContentIds.of("speed upgrade"), UnitType.KIND);
    /**
     * The cooldown upgrade steps of a unit type: a unit with a value above {@code 0} has the cooldown upgrade.
     */
    public static final @NotNull Stat<UnitType> COOLDOWN_UPGRADE = new Stat<>(ScrContentIds.of("cooldown upgrade"), UnitType.KIND);

    private static final @NotNull List<@NotNull Stat<UnitType>> TYPE_LIST = List.of(
            HANGAR_CAPACITY, SHIELD_ARMOR, MAXIMUM_ENERGY, SPEED_UPGRADE, COOLDOWN_UPGRADE
    );

    /**
     * @return every SC:R stat in registration order
     */
    public static @NotNull List<@NotNull Stat<UnitType>> getTypes() {
        return TYPE_LIST;
    }


    private ScrStats() {
    }
}
