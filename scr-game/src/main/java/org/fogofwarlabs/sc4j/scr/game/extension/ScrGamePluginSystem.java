package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContextSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds the plugins of the game extensions in one SC:R game ({@link Game#getGamePlugins()}), which it creates when it attaches and closes with the
 * engine game.
 * <p>
 * The system is the part of the game snapshot the game plugins have: in the shared part the state of every plugin that is also a
 * {@link SnapshotContributor}, and in the local section the state of every plugin that is also a {@link LocalSnapshotContributor}, each in
 * extension order ({@link ScrGamePlugin}). The state hash covers none of it.
 * <p>
 * The SC:R game creates this system with itself, and the engine game registers that instance under {@link #KEY} after the systems of the
 * simulation state and the simulation plugins ({@link Game#register}, {@link ScrSimulationPluginSystem}). So a plugin is created after the
 * simulation plugins and closes before them, and reads its state after the rest of the game is restored, the EUD address space of the trigger
 * context included ({@link ScrTriggerContextSystem}).
 */
public final class ScrGamePluginSystem implements GameSystem, SnapshotContributor, LocalSnapshotContributor, AutoCloseable {
    /**
     * The key of the game plugin system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrGamePluginSystem> KEY = SystemKey.of("scr-game-plugins", ScrGamePluginSystem.class);

    /**
     * Returns the part of the game snapshot a game plugin writes and reads.
     *
     * @param plugin the plugin
     * @return the plugin if it writes its state with the snapshot, {@code null} otherwise
     */
    private static @Nullable SnapshotContributor findSnapshotPart(@NotNull ScrGamePlugin plugin) {
        return plugin instanceof SnapshotContributor contributor ? contributor : null;
    }

    /**
     * Returns the part of the local section of the game snapshot a game plugin writes and reads.
     *
     * @param plugin the plugin
     * @return the plugin if it writes local state with the snapshot, {@code null} otherwise
     */
    private static @Nullable LocalSnapshotContributor findLocalSnapshotPart(@NotNull ScrGamePlugin plugin) {
        return plugin instanceof LocalSnapshotContributor contributor ? contributor : null;
    }


    private final @NotNull Game game;

    private @NotNull ScrGamePlugins plugins;

    /**
     * Creates a {@link ScrGamePluginSystem} instance without plugins, which the system creates when it attaches.
     *
     * @param game the SC:R game
     */
    public ScrGamePluginSystem(@NotNull Game game) {
        this.game = game;

        this.plugins = ScrGamePlugins.NONE;
    }

    /**
     * @return the plugins, none if no extension created one, before the system attaches and after it closes
     */
    public @NotNull ScrGamePlugins getPlugins() {
        return this.plugins;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Creates the plugins of the game extensions ({@link ScrGameExtensionUtils#createPlugins}), and registers this system as a part of the game's
     * state under the name of its key.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.plugins = ScrGameExtensionUtils.createPlugins(this.game);

        game.addStateContributor(KEY.getName(), this, StateScope.SHARED);
    }

    /**
     * Tests whether this part can write and read its state in its game. If any part returns {@code false}, the game takes no snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.game.Game#canSnapshot()}). A part made of other contributors answers for them too. The answer does not
     * change once the game's systems are attached.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        for (ScrGamePlugin plugin : this.plugins.getPlugins()) {
            SnapshotContributor contributor = findSnapshotPart(plugin);

            if (contributor != null && !contributor.canSnapshot()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes only state that no other part's
     * {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same values on any thread. It never
     * runs while the game runs a tick or while the same part writes its state for another capture. A part made of other contributors answers for them
     * too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written alone, after every part before it and
     * before every part after it, as a single writer writes it.
     * <p>
     * Every plugin must be ready ({@link SnapshotContributor#isConcurrentCaptureReady}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        for (ScrGamePlugin plugin : this.plugins.getPlugins()) {
            if (!SnapshotContributor.isConcurrentCaptureReady(plugin)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the number of plugins, then in extension order whether each plugin writes its state and its state.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.plugins.getPlugins().length);

        for (ScrGamePlugin plugin : this.plugins.getPlugins()) {
            SnapshotContributor contributor = findSnapshotPart(plugin);

            if (writer.writePresence(contributor)) {
                contributor.writeSnapshot(writer);
            }
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.plugins.getPlugins().length);

        for (ScrGamePlugin plugin : this.plugins.getPlugins()) {
            SnapshotContributor contributor = findSnapshotPart(plugin);

            if (reader.readPresence(contributor, "game plugin state")) {
                contributor.readSnapshot(reader);
            }
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the number of plugins, then in extension order whether each plugin writes local state and its local state.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.plugins.getPlugins().length);

        for (ScrGamePlugin plugin : this.plugins.getPlugins()) {
            LocalSnapshotContributor contributor = findLocalSnapshotPart(plugin);

            if (writer.writePresence(contributor)) {
                contributor.writeLocalSnapshot(writer);
            }
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.plugins.getPlugins().length);

        for (ScrGamePlugin plugin : this.plugins.getPlugins()) {
            LocalSnapshotContributor contributor = findLocalSnapshotPart(plugin);

            if (reader.readPresence(contributor, "game plugin local state")) {
                contributor.readLocalSnapshot(reader);
            }
        }
    }


    /**
     * Closes this resource, relinquishing any underlying resources.
     * <p>
     * Closes every plugin ({@link ScrGamePlugin#close()}) in reverse extension order; a plugin whose close fails does not keep the others from
     * closing. The game has no game plugins afterwards, so a second call does nothing.
     *
     * @throws RuntimeException if a plugin's close fails: the first failure, with the later ones suppressed
     */
    @Override
    public void close() {
        List<ScrGamePlugin> closed = List.of(this.plugins.getPlugins());

        this.plugins = ScrGamePlugins.NONE;

        ScrPluginUtils.closeAll(closed, ScrGamePlugin::close);
    }
}
