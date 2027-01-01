package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Signals that the memory of a game refused a write ({@link Game#writeMemory}).
 */
public final class ClassicMemoryRefusalException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    private final @NotNull ClassicMemoryRefusal refusal;
    private final int address;

    /**
     * Creates a {@link ClassicMemoryRefusalException} instance with the message of the reason.
     *
     * @param refusal the reason
     * @param address the classic address of the first byte that was not written
     */
    ClassicMemoryRefusalException(@NotNull ClassicMemoryRefusal refusal, int address) {
        this(refusal, address, refusal.createMessage(address));
    }

    /**
     * Creates a {@link ClassicMemoryRefusalException} instance with the given message.
     *
     * @param refusal the reason
     * @param address the classic address of the first byte that was not written
     * @param message the message
     */
    public ClassicMemoryRefusalException(@NotNull ClassicMemoryRefusal refusal, int address, @NotNull String message) {
        super(message);

        this.refusal = refusal;
        this.address = address;
    }

    /**
     * Creates a {@link ClassicMemoryRefusalException} instance with the message of its cause.
     *
     * @param refusal the reason
     * @param address the classic address of the first byte that was not written
     * @param cause   the exception that the memory threw
     */
    ClassicMemoryRefusalException(@NotNull ClassicMemoryRefusal refusal, int address, @NotNull RuntimeException cause) {
        super(cause.getMessage(), cause);

        this.refusal = refusal;
        this.address = address;
    }

    /**
     * @return the reason
     */
    public @NotNull ClassicMemoryRefusal getRefusal() {
        return this.refusal;
    }

    /**
     * @return the classic address of the first byte that was not written
     */
    public int getAddress() {
        return this.address;
    }
}
