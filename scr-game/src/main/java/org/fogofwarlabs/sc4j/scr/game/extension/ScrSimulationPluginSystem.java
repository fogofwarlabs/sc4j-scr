package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContextSystem;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds what the simulation extensions add to one SC:R game: their memory sources ({@link Game#getMemorySources()}) and their simulation plugins
 * ({@link Game#getSimulationPlugins()}), which it creates when it attaches and closes with the engine game.
 * <p>
 * The system is the part of the game's state the simulation plugins have. The game snapshot holds the state of every plugin in extension order,
 * and the game takes snapshots only if every plugin can write its state. The shared state hash covers the state of the plugins that are also a
 * {@link StateHashContributor}, and nothing for the others.
 * <p>
 * The SC:R game creates this system with itself, and the engine game registers that instance under {@link #KEY} after the systems of the
 * simulation state and before the game plugins ({@link Game#register}, {@link ScrGamePluginSystem}). So a plugin reads its state after the rest
 * of the game's simulation state is restored, the EUD address space of the trigger context included ({@link ScrTriggerContextSystem}).
 */
public final class ScrSimulationPluginSystem implements GameSystem, SnapshotContributor, StateHashContributor, AutoCloseable {
    /**
     * The key of the simulation plugin system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrSimulationPluginSystem> KEY = SystemKey.of("scr-simulation-plugins", ScrSimulationPluginSystem.class);

    private static @NotNull SnapshotContributor requireContributor(@NotNull ScrSimulationPlugin plugin) {
        if (!(plugin instanceof SnapshotContributor contributor)) {
            throw Exceptions.newIllegalStateException("The simulation plugin {0} cannot write or read its state in the game snapshot.", plugin);
        }

        return contributor;
    }


    private final @NotNull Game game;

    private @NotNull ClassicMemorySource @NotNull [] memorySources;
    private @Nullable ScrSimulationPlugins plugins;

    /**
     * Creates a {@link ScrSimulationPluginSystem} instance without plugins and memory sources, which the system creates when it attaches.
     *
     * @param game the SC:R game
     */
    public ScrSimulationPluginSystem(@NotNull Game game) {
        this.game = game;

        this.memorySources = new ClassicMemorySource[0];
        this.plugins       = null;
    }

    /**
     * @return the memory sources in extension order, empty without any and before the system attaches; the array is shared and must not be changed
     */
    public @NotNull ClassicMemorySource @NotNull [] getMemorySources() {
        return this.memorySources;
    }

    /**
     * @return the plugins, or {@code null} if no extension created one, before the system attaches and after it closes
     */
    public @Nullable ScrSimulationPlugins getPlugins() {
        return this.plugins;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Creates the memory sources and the plugins of the simulation extensions ({@link ScrSimulationExtensionUtils}), and registers this system as
     * a part of the game's state under the name of its key.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.memorySources = ScrSimulationExtensionUtils.createMemorySources(this.game);
        this.plugins       = ScrSimulationExtensionUtils.createPlugins(this.game);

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
        ScrSimulationPlugins open = this.plugins;

        if (open == null) {
            return true;
        }

        for (ScrSimulationPlugin plugin : open.getPlugins()) {
            if (!(plugin instanceof SnapshotContributor contributor) || !contributor.canSnapshot()) {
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
        ScrSimulationPlugins open = this.plugins;

        if (open == null) {
            return true;
        }

        for (ScrSimulationPlugin plugin : open.getPlugins()) {
            if (!SnapshotContributor.isConcurrentCaptureReady(plugin)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the game has plugins, then their number and the state of every plugin in extension order.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if a plugin is not a {@link SnapshotContributor}
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        ScrSimulationPlugins open = this.plugins;

        if (!writer.writePresence(open)) {
            return;
        }

        ScrSimulationPlugin[] written = open.getPlugins();

        writer.writeInt(written.length);

        for (ScrSimulationPlugin plugin : written) {
            requireContributor(plugin).writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or its values do not fit this part
     * @throws IllegalStateException if a plugin is not a {@link SnapshotContributor}
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        ScrSimulationPlugins open = this.plugins;

        if (!reader.readPresence(open, "simulation plugins")) {
            return;
        }

        ScrSimulationPlugin[] read = open.getPlugins();

        reader.readLength(read.length);

        for (ScrSimulationPlugin plugin : read) {
            requireContributor(plugin).readSnapshot(reader);
        }
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the state of every plugin that is a {@link StateHashContributor}, in extension order.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        ScrSimulationPlugins open = this.plugins;

        if (open == null) {
            return;
        }

        for (ScrSimulationPlugin plugin : open.getPlugins()) {
            if (plugin instanceof StateHashContributor contributor) {
                contributor.contributeStateHash(hash, scope);
            }
        }
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link org.fogofwarlabs.sc4j.engine.game.Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * Checks every plugin that is a {@link StateHashContributor}.
     *
     * @return {@code true} if this part holds state its shared pass leaves out, {@code false} otherwise
     */
    @Override
    public boolean hasMachineState() {
        ScrSimulationPlugins open = this.plugins;

        if (open == null) {
            return false;
        }

        for (ScrSimulationPlugin plugin : open.getPlugins()) {
            if (plugin instanceof StateHashContributor contributor && contributor.hasMachineState()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Closes this resource, relinquishing any underlying resources.
     * <p>
     * Closes every plugin ({@link ScrSimulationPlugin#close()}) in reverse extension order; a plugin whose close fails does not keep the others
     * from closing. The game has no simulation plugins afterwards, so a second call does nothing.
     *
     * @throws RuntimeException if a plugin's close fails: the first failure, with the later ones suppressed
     */
    @Override
    public void close() {
        ScrSimulationPlugins closed = this.plugins;

        if (closed == null) {
            return;
        }

        this.plugins = null;

        ScrPluginUtils.closeAll(List.of(closed.getPlugins()), ScrSimulationPlugin::close);
    }
}
