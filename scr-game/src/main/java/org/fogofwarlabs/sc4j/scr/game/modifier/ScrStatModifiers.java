package org.fogofwarlabs.sc4j.scr.game.modifier;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedUnitTypes;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrStats;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.production.UnitTypeIdUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The SC:R upgrade effects of a game's stats and the route of the simulation's stat values to the modifiers of the content.
 * <p>
 * A value of a unit ({@link #apply(Stat, Unit, int)}, {@link #apply(Stat, Unit, int, int)}) goes through the engine rules
 * ({@link ContentRules#apply}) with the unit in the query; the SC:R modifiers of the rules apply the effects ({@link ScrStatModifierUtils}). A unit
 * whose owner is no player slot of the engine game or whose type or weapon entry names no content type (values EUD wrote) gets the effect on the
 * native values ({@link #applyNative}) and then the other modifiers of the content, with a query that names no unit type.
 * <p>
 * A value of a type without a unit ({@link #apply(Stat, int, int, int, int)}) goes through the engine rules for a player slot and entries that name
 * content types; any other value, or a weapon stat with neither weapon nor unit type, gets the effect on the native values alone.
 */
public final class ScrStatModifiers {
    /**
     * Checks whether a stat is a plain stat, which the simulation reads and no SC:R effect changes: the maximum hit points, the top speed and the
     * acceleration.
     *
     * @param stat the stat
     * @return {@code true} if the stat is a plain stat, {@code false} otherwise
     */
    private static boolean isPlain(@NotNull Stat<UnitType> stat) {
        return stat == Stat.HIT_POINTS || stat == Stat.TOP_SPEED || stat == Stat.ACCELERATION;
    }


    private final @NotNull Map<Stat<?>, @NotNull ScrStatModifier> effects;

    private final org.fogofwarlabs.sc4j.engine.game.@NotNull Game engineGame;
    private final @NotNull ContentRules rules;
    private final @NotNull TypeRegistry<UnitType> unitTypes;
    private final @NotNull TypeRegistry<WeaponType> weaponTypes;

    /**
     * Whether the content has a modifier of a plain stat ({@link #isPlain}).
     */
    private final boolean plainStatsModified;

    private final @NotNull StatQuery<UnitType> unitQuery;
    private final @NotNull StatQuery<WeaponType> weaponQuery;

    /**
     * Creates a {@link ScrStatModifiers} instance: the effects of a game over its engine game's content.
     *
     * @param game       the SC:R game whose storages the effects read
     * @param engineGame the engine game of the SC:R game
     */
    public ScrStatModifiers(@NotNull Game game, org.fogofwarlabs.sc4j.engine.game.@NotNull Game engineGame) {
        ContentDefinition content = engineGame.getContentDefinition();

        this.effects = new IdentityHashMap<>();

        this.engineGame  = engineGame;
        this.rules       = content.getRules();
        this.unitTypes   = content.getTypes(UnitType.KIND);
        this.weaponTypes = content.getTypes(WeaponType.KIND);

        this.plainStatsModified = !this.rules.getModifiers(Stat.HIT_POINTS).isEmpty() ||
                                  !this.rules.getModifiers(Stat.TOP_SPEED).isEmpty() ||
                                  !this.rules.getModifiers(Stat.ACCELERATION).isEmpty();

        this.unitQuery   = new StatQuery<>(engineGame);
        this.weaponQuery = new StatQuery<>(engineGame);

        this.effects.put(Stat.ARMOR, new ScrArmorModifier(game));
        this.effects.put(ScrStats.SHIELD_ARMOR, new ScrShieldArmorModifier(game));
        this.effects.put(Stat.WEAPON_DAMAGE, new ScrWeaponDamageModifier(game));
        this.effects.put(Stat.WEAPON_RANGE, new ScrWeaponRangeModifier(game));
        this.effects.put(Stat.TARGET_ACQUISITION_RANGE, new ScrTargetAcquisitionRangeModifier(game));
        this.effects.put(Stat.SIGHT_RANGE, new ScrSightRangeModifier(game));
        this.effects.put(ScrStats.MAXIMUM_ENERGY, new ScrMaximumEnergyModifier(game));
        this.effects.put(ScrStats.HANGAR_CAPACITY, new ScrHangarCapacityModifier(game));
        this.effects.put(ScrStats.SPEED_UPGRADE, new ScrSpeedUpgradeModifier(game));
        this.effects.put(ScrStats.COOLDOWN_UPGRADE, new ScrCooldownUpgradeModifier(game));
    }


    /**
     * Applies the modifiers of a unit stat to a value of a unit, for the owner and the type of the unit.
     *
     * @param stat  the stat
     * @param unit  the unit
     * @param value the value before the modifiers
     * @return the modified value
     */
    public int apply(@NotNull Stat<UnitType> stat, @NotNull Unit unit, int value) {
        if (!this.plainStatsModified && isPlain(stat)) {
            return value;
        }

        int owner = unit.getOwnerIndex();
        int unitTypeIndex = unit.getUnitId();
        UnitType unitType = UnitTypeIdUtils.findUnitType(this.unitTypes, unitTypeIndex);

        if (unitType == null || owner >= this.engineGame.getPlayerCount()) {
            int nativeValue = this.applyNative(stat, owner, unitTypeIndex, TypeRegistry.NO_INDEX, value);

            return this.rules.apply(stat, this.unitQuery.set(this.getQueryPlayer(owner), null, null, unit), nativeValue);
        }

        return this.rules.apply(stat, this.unitQuery.set(this.engineGame.getPlayer(owner), unitType, unitType, unit), value);
    }

    /**
     * Applies the modifiers of a weapon stat to a value of a unit's weapon, for the owner and the type of the unit.
     *
     * @param stat            the stat
     * @param unit            the unit that has the weapon
     * @param weaponTypeIndex the weapons.dat entry of the weapon
     * @param value           the value before the modifiers
     * @return the modified value
     */
    public int apply(@NotNull Stat<WeaponType> stat, @NotNull Unit unit, int weaponTypeIndex, int value) {
        int owner = unit.getOwnerIndex();
        int unitTypeIndex = unit.getUnitId();
        UnitType unitType = UnitTypeIdUtils.findUnitType(this.unitTypes, unitTypeIndex);
        WeaponType weaponType = this.findWeaponType(weaponTypeIndex);

        if (unitType == null || weaponType == null || owner >= this.engineGame.getPlayerCount()) {
            int nativeValue = this.applyNative(stat, owner, unitTypeIndex, weaponTypeIndex, value);

            return this.rules.apply(stat, this.weaponQuery.set(this.getQueryPlayer(owner), weaponType, null, unit), nativeValue);
        }

        return this.rules.apply(stat, this.weaponQuery.set(this.engineGame.getPlayer(owner), weaponType, unitType, unit), value);
    }

    /**
     * Applies the modifiers of a stat to a value of a type without a unit: through the engine rules for a player slot and entries that name content
     * types, a weapon stat without a weapon through the engine rules for its unit type with no subject, otherwise the SC:R effect on the native
     * values ({@link #applyNative}).
     *
     * @param stat            the stat
     * @param player          the player DWORD of the owner
     * @param unitTypeIndex   the units.dat entry of the unit type, or {@link TypeRegistry#NO_INDEX} for a weapon stat without a unit
     * @param weaponTypeIndex the weapons.dat entry of the weapon, or {@link TypeRegistry#NO_INDEX} for a unit stat or a weapon stat without a weapon
     * @param value           the table value
     * @return the modified value
     */
    @SuppressWarnings("unchecked")
    public int apply(@NotNull Stat<?> stat, int player, int unitTypeIndex, int weaponTypeIndex, int value) {
        if (player < 0 || player >= this.engineGame.getPlayerCount()) {
            return this.applyNative(stat, player, unitTypeIndex, weaponTypeIndex, value);
        }

        UnitType unitType = UnitTypeIdUtils.findUnitType(this.unitTypes, unitTypeIndex);

        if (stat.getSubjectKind() == UnitType.KIND) {
            if (unitType == null) {
                return this.applyNative(stat, player, unitTypeIndex, weaponTypeIndex, value);
            }

            // The subject kind names the stat's subject type.
            StatQuery<UnitType> query = this.unitQuery.set(this.engineGame.getPlayer(player), unitType, unitType, null);

            return this.rules.apply((Stat<UnitType>) stat, query, value);
        }

        WeaponType weaponType = this.findWeaponType(weaponTypeIndex);

        if (weaponType == null && (weaponTypeIndex != TypeRegistry.NO_INDEX || unitType == null) ||
            unitType == null && unitTypeIndex != TypeRegistry.NO_INDEX) {
            return this.applyNative(stat, player, unitTypeIndex, weaponTypeIndex, value);
        }

        // Every stat the simulation reads is a unit or a weapon stat; a weapon stat without a weapon has no subject.
        StatQuery<WeaponType> query = this.weaponQuery.set(this.engineGame.getPlayer(player), weaponType, unitType, null);

        return this.rules.apply((Stat<WeaponType>) stat, query, value);
    }

    /**
     * Applies the SC:R effect of a stat to a value on the native values, without the engine rules: the owner and the entries as the native
     * layout addresses them, any of which may lie past its table.
     *
     * @param stat            the stat
     * @param player          the player DWORD of the owner
     * @param unitTypeIndex   the units.dat entry of the unit type, or {@link TypeRegistry#NO_INDEX} for a weapon stat without a unit
     * @param weaponTypeIndex the weapons.dat entry of the weapon, or {@link TypeRegistry#NO_INDEX} for a unit stat or a weapon stat without a weapon
     * @param value           the value before the effect
     * @return the value after the effect, or the value for a stat without an SC:R effect
     */
    public int applyNative(@NotNull Stat<?> stat, int player, int unitTypeIndex, int weaponTypeIndex, int value) {
        ScrStatModifier effect = this.effects.get(stat);

        return effect != null ? effect.applyNative(player, unitTypeIndex, weaponTypeIndex, value) : value;
    }


    /**
     * Returns the player that a query names for an owner.
     *
     * @param owner the native owner BYTE
     * @return the player of the slot, or the neutral player for an owner past the player slots
     */
    private @NotNull Player getQueryPlayer(int owner) {
        return this.engineGame.getPlayer(owner < this.engineGame.getPlayerCount() ? owner : PlayerTable.NEUTRAL_PLAYER_ID);
    }

    /**
     * Finds the content type of a weapons.dat entry: a native entry, or an added weapon's entry from {@link ScrAddedUnitTypes#FIRST_WEAPON_ID}
     * on.
     *
     * @param weaponTypeIndex the weapons.dat entry or any other value
     * @return the content type, or {@code null} for an entry without one
     */
    private @Nullable WeaponType findWeaponType(int weaponTypeIndex) {
        int index = ScrNativeIds.fromNativeWeapon(weaponTypeIndex);

        return index >= 0 && index < this.weaponTypes.getCount() ? this.weaponTypes.get(index) : null;
    }
}
