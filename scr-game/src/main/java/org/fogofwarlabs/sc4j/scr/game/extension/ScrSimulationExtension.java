package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatModifier;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.scr.content.ScrStats;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.save.NativeSaveLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameUtils;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.session.NativePauseRule;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Extends the games of the SC:R mod with what takes part in the simulation: the engine definition of the games, such as the columns the extension
 * keeps for each unit ({@link #extendDefinition}); simulation plugins, per-game state that receives the frames, the events and the mod commands
 * of the game and decides at the decision points of its routines ({@link ScrSimulationPlugin}); memory sources, EUD memory that the triggers of the
 * game read and write ({@link ClassicMemorySource}); the rule of the Pause and Resume commands of a live game ({@link #createPauseRule}); the player
 * slots that may hold computers ({@link #allowsComputersInHumanSlots()}); and saved-game layouts other than the native layout
 * ({@link #createSaveLayout}, {@link #findSaveLayout}). A mod built from the SC:R mod's sources adds an implementation with a public no-argument
 * constructor and names it in the resource
 * {@code META-INF/services/org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension} of its jar. The SC:R mod itself names none.
 * <p>
 * A mod with a simulation extension runs games the SC:R mod does not run, so it needs a game identity of its own: its own LAN join version,
 * without which its LAN lobby does not open, besides its own mod identity for rooms and replays.
 * <ul>
 *     <li>Scope: every game of the mod, live, replay or loaded saved game, and the worlds of image script previews; the pause rule and the
 *     player slots apply to live games.</li>
 *     <li>Lifetime: one instance per loaded mod ({@link ScrExtensionUtils#load}), which is called when a run of the mod opens, starts its client
 *     and closes ({@link ScrRunListener}). It keeps what the games of the run share.</li>
 *     <li>Thread: the thread that creates, runs, saves or loads the game, or that shows its lobby. Several threads can create games at the same
 *     time.</li>
 *     <li>Several extensions: each extends the definition and creates its own plugin and memory source, in extension order. The first pause rule
 *     and the first saved-game layout in extension order apply. One extension is enough to allow computers in the slots of humans.</li>
 * </ul>
 */
public interface ScrSimulationExtension extends ScrRunListener {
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
     *
     * @param definition the open definition builder
     */
    default void extendDefinition(GameDefinition.@NotNull Builder definition) {
    }

    /**
     * Creates the extension's memory source of a game, once, when the game is created, before the simulation plugins. The source provides its
     * regions when the game's EUD address space is created.
     *
     * @param game the game, attached and not yet initialized
     * @return the created memory source, or {@code null} if the game needs none
     */
    default @Nullable ClassicMemorySource createMemorySource(@NotNull Game game) {
        return null;
    }

    /**
     * Creates the extension's simulation plugin of a game, once, when the game is created; the plugin lives as long as the game, so every new
     * game, live, replay or loaded save, starts with a new plugin.
     * <p>
     * At this point the game offers its creation inputs ({@link Game#getSetup()}): the game data, the map, the players, the game options and the
     * scenario the map was built from ({@link GameSetup#getScenario()}; for a loaded save, the scenario built from the save; {@code null} for a
     * game without one), so an extension can return {@code null} for maps it does not handle. A live game started from a map file also offers the
     * map's MPQ archive ({@link GameSetup#getMapArchive()}), a replay played back offers the mod sections a game of the mod stored in it
     * ({@link GameSetup#readReplaySection}, {@link Game#setReplaySection}), and a game loaded from a saved game offers the saved game
     * ({@link GameSetup#getSavedGameStart()}). The map objects and units are not created, the trigger locations are not loaded and the map model
     * is not set yet.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} if the game needs none
     */
    default @Nullable ScrSimulationPlugin createPlugin(@NotNull Game game) {
        return null;
    }

    /**
     * Creates the rule that decides the Pause and Resume commands of a live game instead of the native rule ({@link NativePauseRule}), once,
     * when the game's session starts; the first extension in extension order that creates a rule decides. The rule's decisions take part in the
     * simulation ({@link PauseRule}).
     *
     * @param setup the creation inputs of the game: the game data, the map, the players, the game options and, for a game started from a map
     *              file, the map's MPQ archive ({@link GameSetup#getMapArchive()})
     * @return the created rule, or {@code null} for the next extension's rule or the native rule
     */
    default @Nullable PauseRule createPauseRule(@NotNull GameSetup setup) {
        return null;
    }

    /**
     * Returns whether a computer may take the player slots a Use Map Settings map leaves to humans: the single-player create screen offers
     * computers for the other slots of humans, and the host of a network lobby may give a computer such a slot. A computer there takes the slot's
     * map race, or the chosen race where the player chooses the race. The answer is the same each time. If no extension allows them, those slots
     * stay as in the SC:R mod.
     *
     * @return {@code true} if a computer may take those slots, {@code false} otherwise
     */
    default boolean allowsComputersInHumanSlots() {
        return false;
    }

    /**
     * Creates the layout a running game is saved in instead of the native layout ({@link NativeSaveLayout}), each time the game is saved
     * ({@link SaveGameUtils#write}); the first extension in extension order that creates a layout decides. A layout's format mark differs from
     * the native mark, and the extension finds the layout again by that mark ({@link #findSaveLayout}) so that its files load.
     *
     * @param game the running game, after the save was allowed ({@link Game#isSaveAllowed()})
     * @return the created layout, or {@code null} for the next extension's layout or the native layout
     */
    default @Nullable SaveLayout createSaveLayout(@NotNull Game game) {
        return null;
    }

    /**
     * Finds the layout of the saved-game files whose format mark is not the native mark, when a file is read ({@link SaveGameFile#parse}); the
     * first extension in extension order that finds a layout decides.
     *
     * @param formatMark the plain DWORD after the file's banner
     * @return the layout of the files with the mark, or {@code null} if the extension has none
     */
    default @Nullable SaveLayout findSaveLayout(int formatMark) {
        return null;
    }
}
