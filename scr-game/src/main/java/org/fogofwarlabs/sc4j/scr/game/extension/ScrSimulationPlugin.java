package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationDecision;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationEvent;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameUtils;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * The per-game state of a {@link ScrSimulationExtension} that takes part in the simulation. A plugin reads and changes the game through the
 * {@link Game} it was created for.
 * <ul>
 *     <li>Scope: the one game it was created for.</li>
 *     <li>Lifetime: from the creation of the game until the owner of the game closes it ({@link #close()}).</li>
 *     <li>Thread: the thread that runs the game, inside the routines that call the methods, in the same order on every machine and in every
 *     replay of the game; {@link #close()} runs on the thread of the game's owner.</li>
 *     <li>Several extensions: the plugins are called in extension order and closed in reverse order. A decision goes through every plugin, each on
 *     the values the previous one left; a save and a replay need the permission of every plugin.</li>
 * </ul>
 * <p>
 * A plugin keeps the simulation deterministic: it draws no numbers from the game's random generator and keeps its own generator, seeded from the
 * game's seed, for its own draws. Its state reaches a saved game only through the parts a saved-game layout adds
 * ({@link SaveLayout#createModParts}); a plugin whose game must not be saved or whose game's replay must not be recorded returns {@code false}
 * ({@link #allowsSave()}, {@link #allowsReplay()}).
 * <p>
 * A plugin with state between frames writes and reads it with the game snapshot by also being a {@link SnapshotContributor}; a plugin without
 * such state still implements {@link SnapshotContributor} and writes and reads nothing. Every other plugin, and a contributor whose state has no
 * snapshot form in its game ({@link SnapshotContributor#canSnapshot()}), makes the game unable to snapshot
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}): the game runs forward only, its replays seek back by a restart and nothing
 * restores it without the plugin's state. A plugin reads exactly what it wrote, into the plugin its extension created for the game the snapshot is
 * restored into. It reads after the rest of the game's simulation state is restored, the EUD address space included, and before the state of the
 * game plugins ({@link ScrSimulationPluginSystem}). The state hash covers the state of a plugin that is also a {@link StateHashContributor},
 * which mixes the state that is the same on every machine; it covers no state of any other plugin.
 * <p>
 * Decisions ({@link #decide}) run inside the routine that offers them, which continues with the values the plugin leaves in the decision
 * object; a plugin changes only the decision object there. Events ({@link #onEvent}) are reported while their routine runs, so a plugin that
 * changes the game in answer to an event keeps the event and acts on it later, at the next frame start ({@link #onFrameStarted}).
 * <p>
 * The values of a unit, such as its weapon range or its maximum hit points, are changed by the stat modifiers of the extension
 * ({@link ScrSimulationExtension#extendDefinition}).
 */
public interface ScrSimulationPlugin {
    /**
     * Called once per frame when the frame's trigger step runs, before the triggers, with the random generator enabled as for the triggers; the
     * trigger step also runs while the game is paused, with the number of the last frame that ran.
     *
     * @param frame the number of the frame, the game's current frame
     */
    default void onFrameStarted(int frame) {
    }

    /**
     * Called when something happens in the simulation, from inside the routine where it happens.
     *
     * @param event the event; its kind is its class
     */
    default void onEvent(@NotNull SimulationEvent event) {
    }

    /**
     * Called at a decision point of a simulation routine, which continues with the values the plugins leave in the decision; the plugins decide
     * in extension order, each on the values the previous one left.
     *
     * @param decision the decision; its kind is its class
     */
    default void decide(@NotNull SimulationDecision decision) {
    }

    /**
     * Called when a mod command of a player runs, at its place in the command stream of the frame. The player is the record the command's issuer
     * resolved to, the issuing player's own record also in a team game, where the other commands of every member act for the team's leader. A
     * live game queues the mod commands of the local player through the game's mod command submitter
     * ({@link ScrLocalClient#getModCommandSubmitter()}).
     *
     * @param player the issuing player's record
     * @param data   the command data, which every plugin of the game receives; the plugin does not change it
     */
    default void onModCommand(@NotNull Player player, byte @NotNull [] data) {
    }

    /**
     * Returns whether the game can be saved while this plugin runs it; a game is saved only when every plugin allows it
     * ({@link Game#isSaveAllowed()}), so a plugin whose state a saved game would lose returns {@code false}. A plugin's state can go into a saved
     * game through the parts a saved-game layout adds ({@link SaveLayout#createModParts}). The SC:R mod calls the method when it offers a save, when
     * it sends a save command, when it writes a saved game and when it loads one ({@link SaveGameUtils#read}).
     *
     * @return {@code true} if the game can be saved, {@code false} otherwise
     */
    default boolean allowsSave() {
        return true;
    }

    /**
     * Returns whether the replay of the live game is recorded while this plugin runs it; a replay is recorded only when every plugin allows it
     * ({@link Game#isReplayAllowed()}), so a plugin whose game a replay would not play back returns {@code false}. The SC:R mod calls the method when
     * it writes the replay of a live game.
     *
     * @return {@code true} if the replay is recorded, {@code false} otherwise
     */
    default boolean allowsReplay() {
        return true;
    }

    /**
     * Called at most once, when the owner of the game closes the engine game ({@link org.fogofwarlabs.sc4j.engine.game.Game#close()}): the client
     * replaced the game with another one, dropped it or closed; an engine replay player replaced the game by a restart or was closed
     * ({@link ReplayPlayer#close()}); or the creation of the game failed after the plugin was created. The plugin releases what it holds; no other
     * method is called afterwards. An owner that never closes the game, such as an engine replay player that is never closed, never calls it.
     * <p>
     * Called outside the simulation, on the thread of the game's owner, after the game's last frame; not in the same order on every machine. The
     * plugin changes no game state here.
     */
    default void close() {
    }
}
