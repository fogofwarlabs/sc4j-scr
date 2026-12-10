package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;

/**
 * A simulation extension of the tests, named by the service file of the tests, whose plugin changes nothing and has no snapshot form: while a
 * thread runs with it ({@link #run}) every game the thread creates has the plugin and cannot snapshot. Otherwise it creates no plugin.
 */
public final class SnapshotlessSimulationExtension implements ScrSimulationExtension {
    /**
     * Whether the current thread runs with the extension's plugin.
     */
    private static final @NotNull ThreadLocal<@NotNull Boolean> RUNNING = ThreadLocal.withInitial(() -> false);

    /**
     * Runs an action with this extension's plugin in every game the current thread creates.
     *
     * @param action the action
     * @throws Throwable if the action fails
     */
    public static void run(@NotNull Executable action) throws Throwable {
        RUNNING.set(true);

        try {
            action.execute();
        } finally {
            RUNNING.remove();
        }
    }

    /**
     * Creates a {@link SnapshotlessSimulationExtension} instance.
     */
    public SnapshotlessSimulationExtension() {
    }

    /**
     * Creates a plugin while the current thread runs with the extension.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} while the thread does not run with the extension
     */
    @Override
    public @Nullable ScrSimulationPlugin createPlugin(@NotNull Game game) {
        if (!RUNNING.get()) {
            return null;
        }

        return new ScrSimulationPlugin() {
        };
    }
}
