package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the EUD address space of a game ({@link ClassicMemoryReader}) and adds observers of its writes, for the plugins of the game
 * ({@link ScrGamePlugin#onAddressSpaceCreated}).
 */
public final class ClassicMemoryView extends ClassicMemoryReader {
    /**
     * Creates a {@link ClassicMemoryView} instance over an address space.
     *
     * @param space the address space
     */
    public ClassicMemoryView(@NotNull ClassicAddressSpace space) {
        super(space);
    }

    /**
     * Adds an observer of the writes to a range ({@link ClassicWriteObserver}); observers of one write are called in the order they were added.
     *
     * @param base     the classic address of the range
     * @param size     the size of the range in bytes, at least {@code 1}
     * @param observer the observer
     * @throws IllegalArgumentException if the size is not positive
     */
    public void observeWrites(int base, int size, @NotNull ClassicWriteObserver observer) {
        this.getSpace().addWriteObserver(base, size, observer);
    }
}
