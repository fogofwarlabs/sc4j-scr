package org.fogofwarlabs.sc4j.scr.game.ai;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Thrown before an opcode of a computer script when the end of the running tick was requested ({@link TickRunner#isStopRequested()}).
 */
public final class StalledComputerScriptException extends StalledTickException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link StalledComputerScriptException} instance.
     *
     * @param runner the runner of the tick, whose end was requested
     * @param player the slot of the player whose script ran
     * @return the created {@link StalledComputerScriptException} instance
     */
    static @NotNull StalledComputerScriptException create(@NotNull TickRunner runner, int player) {
        String message = Exceptions.format("Tick {0} did not end within its time limit. A computer script of player slot {1} ran.",
                                           runner.getRunningTick(), player);

        return new StalledComputerScriptException(runner, player, message);
    }


    private final int player;

    private StalledComputerScriptException(@NotNull TickRunner runner, int player, @NotNull String message) {
        super(runner, message);

        this.player = player;
    }

    /**
     * @return the slot of the player whose script ran
     */
    public int getPlayer() {
        return this.player;
    }
}
