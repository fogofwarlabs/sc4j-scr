package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.DrawnSpriteRows;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads and writes the classic StarCraft memory layout of a game.
 * <p>
 * A read ({@link #getView()}) uses the address space of the game ({@link ScrTriggerContext#findAddressSpace()}), or a temporary space while the game
 * has not created one. A write ({@link #write}) uses only the space of the game and creates it if it is missing.
 * <p>
 * The temporary space is not part of the game's state, and neither its creation nor its reads change the game. It has the regions of the game's
 * space over the same live state, with these differences:
 * <ul>
 * <li>The game context bytes that are not the state of a simulation object are copies. The player colour rows are copies if the game has not
 * created them.</li>
 * <li>The trigger nodes are missing, and in a game with extended Deaths triggers also the Storm archives after them.</li>
 * <li>The game's memory sources ({@link ClassicMemorySource}) and plugins are not called for the space. In a game with memory sources, the
 * regions of the emulation's own storage, which a source may replace, are missing.</li>
 * <li>The rows of the drawn sprites ({@link DrawnSpriteRows}) are {@code 0}, as they are counted only for the game's space.</li>
 * </ul>
 * A read of an address in a missing region is refused as {@link ClassicMemoryRefusal#UNSUPPORTED}.
 */
public final class ClassicMemoryAccess {
    /**
     * Finds the first byte of a range that a write cannot change.
     *
     * @param space   the address space
     * @param address the classic address of the first byte
     * @param length  the number of bytes
     * @return the refusal of the byte, or {@code null} if a write can change every byte
     */
    private static @Nullable ClassicMemoryRefusalException findWriteRefusal(@NotNull ClassicAddressSpace space, int address, int length) {
        ClassicMemoryReader reader = new ClassicMemoryReader(space);

        for (int index = 0; index < length; index++) {
            int current = address + index;

            if (index == 0 || (current & ClassicRegion.DWORD_OFFSET_MASK) == 0) {
                ClassicMemoryRefusal refusal = reader.findRefusal(current);

                if (refusal != null) {
                    return new ClassicMemoryRefusalException(refusal, current);
                }
            }

            if (space.isWriteIgnored(current)) {
                return new ClassicMemoryRefusalException(ClassicMemoryRefusal.READ_ONLY, current);
            }
        }

        return null;
    }

    /**
     * Stores bytes by aligned DWORD in ascending order. A DWORD that is written in part keeps its other bytes.
     *
     * @param space   the address space
     * @param address the classic address of the first byte
     * @param bytes   the bytes
     * @throws ClassicMemoryRefusalException if a region refuses a value; the DWORDs before it stay written
     */
    private static void store(@NotNull ClassicAddressSpace space, int address, byte @NotNull [] bytes) {
        int index = 0;

        while (index < bytes.length) {
            int current = address + index;
            int aligned = current & ~ClassicRegion.DWORD_OFFSET_MASK;
            int position = current - aligned;
            int count = Math.min(Integer.BYTES - position, bytes.length - index);

            try {
                int value = count == Integer.BYTES ? 0 : space.readStateDword(aligned);

                for (int part = 0; part < count; part++) {
                    value = LittleEndianUtils.replaceByte(value, (position + part) * Byte.SIZE, bytes[index + part]);
                }

                space.writeStateDword(aligned, value);
            } catch (ClassicAccessFailure failure) {
                throw new ClassicMemoryRefusalException(ClassicMemoryRefusal.EUD_FAILURE, current, failure);
            } catch (UnsupportedOperationException exception) {
                throw new ClassicMemoryRefusalException(ClassicMemoryRefusal.UNSUPPORTED, current, exception);
            }

            index += count;
        }
    }


    private final @NotNull Game world;

    /**
     * The temporary space of the last view, or {@code null}.
     */
    private @Nullable ClassicTemporarySpace temporarySpace;

    /**
     * Creates a {@link ClassicMemoryAccess} instance for a game.
     *
     * @param world the game
     */
    public ClassicMemoryAccess(@NotNull Game world) {
        this.world = world;

        this.temporarySpace = null;
    }

    /**
     * Returns a read-only view of the game's memory. Call it on the thread that runs the game. The view is valid until the next tick.
     *
     * @return the read-only view
     * @throws UnsupportedOperationException if the game has no unit accounting or a player colour lies outside the remapping tables
     * @throws NullPointerException          if the game was built without game data
     */
    public @NotNull ClassicMemoryReader getView() {
        ScrTriggerContext triggers = this.world.getTriggerContext();
        ClassicAddressSpace space = triggers == null ? null : triggers.findAddressSpace();

        if (space != null) {
            this.temporarySpace = null;

            return new ClassicMemoryReader(space);
        }

        ClassicTemporarySpace temporary = this.temporarySpace;

        if (temporary == null) {
            temporary = new ClassicTemporarySpace(this.world);

            // Keep the space only after the world initialization, which adds parts of the game that the space reads.
            if (this.world.hasInitializedWorldState()) {
                this.temporarySpace = temporary;
            }
        } else {
            temporary.refresh();
        }

        return new ClassicMemoryReader(temporary.getSpace());
    }


    /**
     * Writes bytes between two ticks with the effect of Set Deaths actions of an EUD trigger on the aligned DWORDs that hold them, and applies the
     * modified regions ({@link ClassicAddressSpace#commitModifiedRegions}). Call it on the thread that runs the game.
     * <p>
     * All addresses are checked before the first byte is stored. If a region then refuses a value, the write ends there, and the bytes before it
     * stay written.
     * <p>
     * The write changes only the game of this machine. The games of a network game stay equal only if every machine does the same write at the same
     * tick. Restoring an earlier state of the game also removes the writes after that state.
     *
     * @param address the classic address of the first byte
     * @param bytes   the bytes; an empty array writes nothing
     * @throws ClassicMemoryRefusalException if the game cannot be written now, a write cannot change one of the bytes or a region refuses a value
     * @throws UnsupportedOperationException if SC4J cannot provide the memory of the game, or cannot apply a modified region after the bytes are stored
     * @throws NullPointerException          if the game was built without game data
     */
    public void write(int address, byte @NotNull [] bytes) {
        ScrTriggerContext triggers = this.world.getTriggerContext();

        if (triggers == null || !this.isWritable()) {
            throw new ClassicMemoryRefusalException(ClassicMemoryRefusal.GAME_NOT_WRITABLE, address);
        }

        if (bytes.length == 0) {
            return;
        }

        ClassicAddressSpace space = this.requireSpace(triggers, address, bytes.length);
        ClassicMemoryRefusalException refusal = findWriteRefusal(space, address, bytes.length);

        if (refusal != null) {
            throw refusal;
        }

        try {
            store(space, address, bytes);
        } finally {
            space.commitModifiedRegions(this.world);
        }
    }

    /**
     * Returns the address space of the game. If it is missing, the write is first checked in the temporary space, and the space of the game is
     * created only if that check does not refuse the write. A refusal as {@link ClassicMemoryRefusal#UNSUPPORTED} does not count in a game with
     * extended Deaths triggers or memory sources, since the address can be in a region that the temporary space does not have.
     *
     * @param triggers the trigger context
     * @param address  the classic address of the first byte to write
     * @param length   the number of bytes to write
     * @return the address space
     * @throws ClassicMemoryRefusalException if the space is missing and the check in the temporary space refuses the write
     * @throws UnsupportedOperationException if SC4J cannot provide the memory of the game
     */
    private @NotNull ClassicAddressSpace requireSpace(@NotNull ScrTriggerContext triggers, int address, int length) {
        if (triggers.findAddressSpace() == null) {
            ClassicMemoryRefusalException refusal = findWriteRefusal(this.getView().getSpace(), address, length);
            boolean complete = triggers.getExtendedDeathsMode() == 0 && this.world.getMemorySources().length == 0;

            // A region that is missing in the temporary space may hold an unsupported address.
            if (refusal != null && (complete || refusal.getRefusal() != ClassicMemoryRefusal.UNSUPPORTED)) {
                throw refusal;
            }
        }

        return triggers.requireAddressSpace();
    }

    private boolean isWritable() {
        return this.world.hasInitializedWorldState() && !this.world.isReplayGame() && !this.world.getEngineGame().getLocalActions().isRunning();
    }


    /**
     * Removes the temporary space. The next view creates a new one if the game has no address space.
     */
    public void reset() {
        this.temporarySpace = null;
    }
}
