package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatModifier;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.scr.content.ScrStats;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;

/**
 * A simulation extension of the tests, named by the service files of the tests, that adds an {@code int} column to the unit pool of every game,
 * with the value {@value #DEFAULT_VALUE} for a new unit.
 */
public final class UnitColumnExtension implements ScrSimulationExtension {
    /**
     * The value of the column for a new unit.
     */
    public static final int DEFAULT_VALUE = 100;
    /**
     * The key of the column.
     */
    public static final @NotNull ColumnKey<IntColumn> KEY = ColumnKey.ofInt("scr-test.unit-value", DEFAULT_VALUE, ColumnReset.ON_ALLOCATE);

    /**
     * Returns the column of this extension.
     *
     * @param game the SC:R game
     * @return the column of the unit pool of the game
     */
    public static @NotNull IntColumn getColumn(@NotNull Game game) {
        return game.getEngineGame().getPool(Unit.KIND).getColumn(KEY);
    }

    /**
     * Creates a {@link UnitColumnExtension} instance.
     */
    public UnitColumnExtension() {
    }

    /**
     * Extends the engine definition of the games of the mod, after the SC:R simulation and the content of the installed data are registered in it
     * ({@link Game#register}, {@link GameData#registerContent}). Called once for each definition, when the mod loads, before the run opens
     * ({@link #onRunOpened}). A test or a tool that opens the installed data without a run creates a definition of its own, and so does a game
     * without game data, whose definition has no unit, weapon or graphics types.
     * <p>
     * An extension keeps a value for each unit in a column of the unit pool ({@link GameDefinition.Builder#addColumn}). The engine writes the
     * column to the state hash and to the game snapshot. The unit pool resets a column of {@link ColumnReset#ON_ALLOCATE} when it commits the
     * slot of a new unit, after the unit is initialized. While a unit is initialized its slot is not allocated and the column holds the values of
     * the previous unit in the slot, so the extension reads the column only of an allocated slot and of a retired one, which is the slot of a dying
     * unit. A saved game in the native layout does not hold the column; a layout of the extension writes and reads it ({@link #createSaveLayout}).
     * <p>
     * The systems, tick phases and pools of the SC:R simulation stay as registered; the extension adds its own. Two games of the same definition
     * run the same simulation, so what the extension adds is the same in every run of the mod.
     * <p>
     * An extension changes a value of the units with a stat modifier ({@link ContentRegistry#addModifier}, {@link StatModifier}), which runs after
     * the native rules of the value. The SC:R simulation evaluates these stats:
     * <ul>
     *     <li>{@link Stat#HIT_POINTS}: the maximum hit points in {@code 1/256} points, wherever the game reads the maximum of a unit.</li>
     *     <li>{@link Stat#TOP_SPEED}: a speed in {@code 1/256} pixels per frame after the speed upgrades, Stim Packs and Ensnare. It is the
     *     {@code flingy.dat} top speed when the movement fields of the unit are recalculated, and the speed each iscript {@code move} instruction
     *     gives a unit that its iscript moves, which also makes the top speed sampled from its Walking animation.</li>
     *     <li>{@link Stat#ACCELERATION}: the {@code flingy.dat} acceleration after the same effects, a WORD, when the movement fields of the unit are
     *     recalculated.</li>
     *     <li>{@link Stat#WEAPON_RANGE}: the maximum range in pixels after the bonuses of the Bunker, the heroes and the range upgrades, compared
     *     unsigned.</li>
     *     <li>{@link Stat#ARMOR} and {@link ScrStats#SHIELD_ARMOR} in {@code 1/256} points, {@link Stat#SIGHT_RANGE} and
     *     {@link Stat#TARGET_ACQUISITION_RANGE} in tiles, {@link ScrStats#MAXIMUM_ENERGY} in {@code 1/256} points except for a hero, and
     *     {@link ScrStats#HANGAR_CAPACITY} for a type with a hangar.</li>
     *     <li>{@link ScrStats#SPEED_UPGRADE} and {@link ScrStats#COOLDOWN_UPGRADE}: a result above {@code 0} gives the unit the native speed or
     *     cooldown upgrade. They are evaluated for the unit types that have a speed upgrade or always move at their upgraded speed.</li>
     *     <li>{@link Stat#WEAPON_DAMAGE}: the damage of a weapon for its owner, in whole points. The query names no unit and no unit type.</li>
     * </ul>
     * A modifier of any other engine stat, such as {@link Stat#WEAPON_COOLDOWN}, has no effect.
     * <p>
     * The query names the unit ({@link StatQuery#findUnit()}), except for the weapon damage. For a unit whose type or weapon the engine content does
     * not have, or whose owner is no player of the game, which EUD triggers can write, the query names no unit type, a unit stat also no subject,
     * and for such an owner the neutral player. A modifier runs several times a frame, and the interface also reads the maximum hit points for its
     * display: it changes no state, allocates nothing and queries no other stat.
     * <p>
     * Adds the column of this extension to the unit pool.
     *
     * @param definition the open definition builder
     */
    @Override
    public void extendDefinition(GameDefinition.@NotNull Builder definition) {
        definition.addColumn(Unit.KIND, KEY);
    }
}
