package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Extends running games of the SC:R mod with game plugins, per-game state that observes the game and changes how it is shown
 * ({@link ScrGamePlugin}). A mod built from the SC:R mod's sources adds an implementation with a public no-argument constructor and names it in
 * the resource {@code META-INF/services/org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension} of its jar. The SC:R mod itself names none.
 * <p>
 * A mod whose extensions of running games are all game extensions plays with SC:R players and SC:R replays; what takes part in the simulation
 * belongs in a {@link ScrSimulationExtension}.
 * <ul>
 *     <li>Scope: every game of the mod, live, replay or loaded saved game, and the worlds of image script previews.</li>
 *     <li>Lifetime: one instance per loaded mod ({@link ScrExtensionUtils#load}), which is called when a run of the mod opens, starts its client
 *     and closes ({@link ScrRunListener}). It keeps what the games of the run share.</li>
 *     <li>Thread: the thread that creates the game. Several threads can create games at the same time.</li>
 *     <li>Several extensions: each creates its own plugin, in extension order.</li>
 * </ul>
 */
public interface ScrGameExtension extends ScrRunListener {
    /**
     * Creates the extension's plugin of a game, once, when the game is created; the plugin lives as long as the game, so every new game, live,
     * replay or loaded saved game, starts with a new plugin. The simulation plugins of the game exist ({@link Game#findSimulationPlugin}).
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} if the game needs none
     */
    @Nullable ScrGamePlugin createPlugin(@NotNull Game game);
}
