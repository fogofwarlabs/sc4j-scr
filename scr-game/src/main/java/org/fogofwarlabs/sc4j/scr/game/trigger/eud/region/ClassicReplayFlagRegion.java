package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;

/**
 * The classic replay flag, a four-byte host region over the game's replay DWORD ({@link Game#getReplayFlag()}): {@code 1} while a replay plays,
 * {@code 0} otherwise. A nonzero write makes the game's rules take a live game for a replay ({@link Game#isReplayPlayback()}).
 */
public final class ClassicReplayFlagRegion implements ClassicRegion {
    /**
     * The classic address of the replay flag.
     */
    public static final int BASE = 0x6D0F14;
    /**
     * The classic address of the game header.
     */
    public static final int GAME_HEADER_ADDRESS = 0x6D0F30;


    private final @NotNull Game world;


    /**
     * Creates a {@link ClassicReplayFlagRegion} instance.
     *
     * @param world the game whose playback mode the flag shows
     */
    public ClassicReplayFlagRegion(@NotNull Game world) {
        this.world = world;
    }


    /**
     * @return the classic base address
     */
    @Override
    public int getBase() {
        return BASE;
    }

    /**
     * @return the size in bytes
     */
    @Override
    public int getSize() {
        return Integer.BYTES;
    }


    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    @Override
    public int readByte(int offset) {
        return this.world.getReplayFlag() >>> offset * Byte.SIZE & BYTE_MASK;
    }

    /**
     * Stores one byte, changing the domain state that holds it.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        int shift = offset * Byte.SIZE;

        this.world.setReplayFlag(this.world.getReplayFlag() & ~(BYTE_MASK << shift) | (value & BYTE_MASK) << shift);
    }
}
