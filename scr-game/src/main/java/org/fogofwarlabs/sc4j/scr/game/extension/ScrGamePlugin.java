package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalDisplay;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.jetbrains.annotations.NotNull;

/**
 * The per-game state of a {@link ScrGameExtension}. A plugin reads the game and keeps presentation state of its own; it changes no simulation
 * state, so the state hash, saved games, replays and network games are the same with or without it.
 * <ul>
 *     <li>Scope: the one game it was created for.</li>
 *     <li>Lifetime: from the creation of the game until the owner of the game closes it ({@link #close()}).</li>
 *     <li>Thread: the thread that runs and draws the game; {@link #close()} runs on the thread of the game's owner.</li>
 *     <li>Several extensions: the plugins are called in extension order and closed in reverse order. The interface of each role states
 *     how several plugins of the role work together.</li>
 * </ul>
 * <p>
 * This interface holds what every plugin receives. What a plugin does for the game is a role, an interface of its own: the local input
 * ({@link ScrInputPlugin}), the graphics of sprite images ({@link ScrImagePlugin}), the terrain ({@link ScrTerrainPlugin}), the console
 * ({@link ScrConsolePlugin}), the drawings over the game ({@link ScrOverlayPlugin}), the sound files ({@link ScrSoundPlugin}), the game messages
 * ({@link ScrMessagePlugin}), the waiting-for-players dialog ({@link ScrWaitDialogPlugin}) and the observation of the map's triggers
 * ({@link ScrTriggerPlugin}). A plugin with several roles is one object that implements several of the interfaces; its extension returns it once
 * ({@link ScrGameExtension#createPlugin}).
 * <p>
 * A plugin whose state follows the game, the same on every machine, such as state it keeps from the game's EUD writes, writes and reads it with
 * the shared part of the game snapshot by also being a {@link SnapshotContributor} ({@link ScrGamePluginSystem}), so a restore, a replay seek and
 * a rollback leave it the state of the restored frame; the state hash covers none of it. That part holds no state of this machine alone. A plugin
 * whose state depends on this machine, such as state it keeps from local input or the local view, writes and reads that state in the snapshot's
 * local section by also being a {@link LocalSnapshotContributor}: a restore on this machine brings it back, a restore of the shared part only
 * leaves it as it is, and a snapshot that goes to another machine leaves it out.
 * <p>
 * A plugin reads exactly what it wrote, into the plugin its extension created for the game the snapshot is restored into, after the rest of the
 * game: a restore that creates the game's EUD address space has called {@link #onAddressSpaceCreated} before, and the memory holds its restored
 * bytes. Every other plugin keeps its state over a restore, and a contributor whose state has no snapshot form
 * ({@link SnapshotContributor#canSnapshot()}) makes the game unable to snapshot.
 * <p>
 * A plugin reads the local side of its game through the game's local client ({@link Game#getLocalClient()}), such as the local view with the
 * screen position of the last frame ({@link LocalView}) and the game screen the client last drew ({@link LocalDisplay}). It centers the local view
 * as the Center View trigger action of a network game does ({@link LocalView#centerScreen}); the client applies the move after the input method or
 * the frame that called it.
 */
public interface ScrGamePlugin {
    /**
     * Called when the game's EUD address space is created, on the first EUD access of the game's triggers, and again when a restore of the game
     * drops the address space and a later access or restore creates a new one; the plugin may observe writes and read memory through the view
     * from then on.
     *
     * @param memory the read-only view of the address space
     */
    default void onAddressSpaceCreated(@NotNull ClassicMemoryView memory) {
    }

    /**
     * Called on the local machine after each game frame the client plays, live or replayed, at every playback speed and for a single step of a
     * paused replay; not for the frames a replay seek runs. The local view and interface state are those the client supplied for the frame, and
     * the client applies a camera move of the plugin ({@link LocalView#moveScreen}) before it draws the frame.
     *
     * @param frame the number of the frame that ran, the game's current frame
     */
    default void onFramePlayed(int frame) {
    }

    /**
     * Called at most once, when the owner of the game closes the engine game ({@link org.fogofwarlabs.sc4j.engine.game.Game#close()}): the client
     * replaced the game with another one, dropped it or closed; an engine replay player replaced the game by a restart or was closed
     * ({@link ReplayPlayer#close()}); or the creation of the game failed after the plugin was created. The plugin releases what it holds; no other
     * method is called afterwards. An owner that never closes the game, such as an engine replay player that is never closed, never calls it.
     * <p>
     * The game plugins close before the simulation plugins of the game.
     */
    default void close() {
    }
}
