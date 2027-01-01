package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * Computes the state hash of single parts of the simulation state, each alone from the start value of a {@link StateHash}.
 */
public final class StateHashTestUtils {
    /**
     * Computes the hash of a part whose values are the same in every pass.
     *
     * @param part the operation that mixes the values of the part into a hash
     * @return the hash of the part alone, {@link StateHash#OFFSET_BASIS} for a part that mixes nothing
     */
    public static long compute(@NotNull Consumer<@NotNull StateHash> part) {
        StateHash hash = new StateHash();

        part.accept(hash);

        return hash.getValue();
    }

    /**
     * Computes the hash of a part in the pass of a scope.
     *
     * @param part  the contributor of the values of the part
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     * @return the hash of the part alone, {@link StateHash#OFFSET_BASIS} for a part that mixes nothing
     */
    public static long compute(@NotNull StateHashContributor part, @NotNull StateScope scope) {
        StateHash hash = new StateHash();

        part.contributeStateHash(hash, scope);

        return hash.getValue();
    }

    private StateHashTestUtils() {
    }
}
