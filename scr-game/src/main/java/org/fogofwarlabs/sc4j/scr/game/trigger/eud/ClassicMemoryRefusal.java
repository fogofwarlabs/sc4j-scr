package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.jetbrains.annotations.NotNull;

/**
 * The reasons that an access to the classic StarCraft memory layout of a game is refused. A read is refused only for {@link #EUD_FAILURE} and
 * {@link #UNSUPPORTED} ({@link ClassicMemoryReader#findRefusal}), a write for each of them ({@link ClassicMemoryRefusalException}).
 */
public enum ClassicMemoryRefusal {
    /**
     * An EUD access to the address fails: a trigger that accesses it stops the game with an EUD error.
     */
    EUD_FAILURE("The address 0x%08X has no memory that an EUD trigger can access."),
    /**
     * SC4J does not provide the memory at the address, or does not support the written value there.
     */
    UNSUPPORTED("SC4J does not support the address 0x%08X."),
    /**
     * The memory at the address ignores writes.
     */
    READ_ONLY("The memory at the address 0x%08X ignores writes."),
    /**
     * The memory of the game cannot be written now: the game is a replay, it is not initialized, or one of its ticks runs. The code that runs the
     * game can refuse a write for further reasons, each with its own message
     * ({@link ClassicMemoryRefusalException#ClassicMemoryRefusalException(ClassicMemoryRefusal, int, String)}).
     */
    GAME_NOT_WRITABLE("The address 0x%08X can be written only between two ticks of a game that is not a replay.");

    private final @NotNull String messageFormat;

    ClassicMemoryRefusal(@NotNull String messageFormat) {
        this.messageFormat = messageFormat;
    }

    /**
     * Creates the message for an address whose access is refused for this reason.
     *
     * @param address the classic address
     * @return the message
     */
    public @NotNull String createMessage(int address) {
        return String.format(this.messageFormat, address);
    }
}
