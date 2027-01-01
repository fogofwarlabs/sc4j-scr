package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySource;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;

/**
 * A simulation extension of the tests, named by the service file of the tests, that creates a memory source only while a thread runs an action
 * with it ({@link #run}). The source serves one region where no native region is.
 */
public final class ProvidedMemorySource implements ScrSimulationExtension {
    /**
     * The classic address of the provided region, which is outside every native region.
     */
    public static final int BASE = 0x0F000000;
    private static final int SIZE = 0x100;

    /**
     * {@code TRUE} while the current thread runs an action with the memory source ({@link #run}), or {@code null} otherwise.
     */
    private static final @NotNull ThreadLocal<@Nullable Boolean> RUNNING = new ThreadLocal<>();

    /**
     * Runs an action with this extension's memory source in every game the current thread creates.
     *
     * @param action the action
     * @throws Throwable if the action fails
     */
    public static void run(@NotNull Executable action) throws Throwable {
        RUNNING.set(Boolean.TRUE);

        try {
            action.execute();
        } finally {
            RUNNING.remove();
        }
    }

    /**
     * Creates the extension's memory source of a game, once, when the game is created, before the simulation plugins. The source provides its
     * regions when the game's EUD address space is created.
     *
     * @param game the game, attached and not yet initialized
     * @return the created memory source, or {@code null} if the current thread runs no action with it
     */
    @Override
    public @Nullable ClassicMemorySource createMemorySource(@NotNull Game game) {
        return RUNNING.get() == null ? null : sink -> sink.add(new ClassicStorageRegion(BASE, SIZE));
    }
}
