package org.fogofwarlabs.sc4j.scr.game.modifier;

import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUpgradeIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUpgrades;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;

/**
 * Adds the armor upgrades to the armor of a unit type ({@link Stat#ARMOR}, with eight fraction bits): the level of the unit type's armor
 * upgrade and, in the expansion, the Chitinous Plating of an Ultralisk or Torrasque, which a hero has without the upgrade. The levels are read
 * through the game's {@link PlayerUpgrades}, so an owner past the player slots or an armor upgrade past the upgrade table reads the game-context
 * byte the level layout addresses.
 */
public final class ScrArmorModifier extends ScrStatModifier {
    /**
     * The fraction bits of an armor value.
     */
    private static final int FIXED_POINT_FRACTION_BITS = 8;
    /**
     * The armor that Chitinous Plating adds to an Ultralisk or Torrasque.
     */
    private static final int CHITINOUS_PLATING_ARMOR = 2;
    /**
     * The mask of an unsigned byte, the width of the added armor.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Returns the armor that the upgrades add to a unit type: the level of its armor upgrade and, with the expansion on, Chitinous Plating for an
     * Ultralisk or Torrasque that is a hero or whose owner has the upgrade.
     *
     * @param gameData the game data
     * @param upgrades the upgrade levels and the expansion BYTE
     * @param player   the player DWORD of the owner
     * @param unitType the units.dat entry of the unit type
     * @return the added armor in whole points, an unsigned byte
     */
    public static int getArmorBonus(@NotNull GameData gameData, @NotNull PlayerUpgrades upgrades, int player, int unitType) {
        ScrUnitTypeView unitTypes = gameData.getUnitTypes();
        int baseType = gameData.getBaseType(unitType);
        int bonus = upgrades.getLevel(player, unitTypes.getArmorUpgrade(unitType));

        if (upgrades.isExpansionEnabled() &&
            (baseType == ScrUnitIds.ZERG_ULTRALISK || baseType == ScrUnitIds.HERO_TORRASQUE) &&
            ((unitTypes.getFlags(unitType) & UnitTypeFlags.HERO) != 0 || upgrades.getLevel(player, ScrUpgradeIds.CHITINOUS_PLATING) != 0)) {
            bonus += CHITINOUS_PLATING_ARMOR;
        }

        return bonus & BYTE_MASK;
    }


    private final @NotNull Game game;

    /**
     * Creates a {@link ScrArmorModifier} instance for one game.
     *
     * @param game the game whose upgrade levels and unit types the modifier reads
     */
    public ScrArmorModifier(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Applies this modifier to a value, on the native values.
     *
     * @param player          the player DWORD of the owner, its slot index or any value EUD wrote
     * @param unitTypeIndex   the units.dat entry of the unit type
     * @param weaponTypeIndex unused, {@link TypeRegistry#NO_INDEX}
     * @param value           the armor of the unit type with eight fraction bits
     * @return the armor with the upgrades
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the player upgrade levels are missing
     */
    @Override
    public int applyNative(int player, int unitTypeIndex, int weaponTypeIndex, int value) {
        PlayerUpgrades upgrades = this.game.getPlayerTable().requirePlayerUpgrades();

        return value + (getArmorBonus(this.game.requireGameData(), upgrades, player, unitTypeIndex) << FIXED_POINT_FRACTION_BITS);
    }
}
