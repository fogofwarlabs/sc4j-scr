package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Thrown before a trigger of an EUD map when the end of the running tick was requested ({@link TickRunner#isStopRequested()}). If the triggers of
 * the list form a cycle, the trigger is one of the cycle.
 */
public final class StalledTriggerException extends StalledTickException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link StalledTriggerException} instance.
     *
     * @param runner  the runner of the tick, whose end was requested
     * @param player  the slot of the player whose triggers ran
     * @param address the classic address of the record of the next trigger
     * @return the created {@link StalledTriggerException} instance
     */
    static @NotNull StalledTriggerException create(@NotNull TickRunner runner, int player, int address) {
        String message = Exceptions.format("Tick {0} did not end within its time limit. The triggers of player slot {1} ran. Next trigger: 0x{2}",
                                           runner.getRunningTick(), player, String.format("%08X", address));

        return new StalledTriggerException(runner, player, address, message);
    }


    private final int player;
    private final int address;

    private StalledTriggerException(@NotNull TickRunner runner, int player, int address, @NotNull String message) {
        super(runner, message);

        this.player  = player;
        this.address = address;
    }

    /**
     * @return the slot of the player whose triggers ran
     */
    public int getPlayer() {
        return this.player;
    }

    /**
     * @return the classic address of the record of the next trigger, {@code 8} bytes after the start of its list node
     */
    public int getAddress() {
        return this.address;
    }
}
