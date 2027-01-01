package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The live game information block ({@link GameContext#getGameInformation()}): the game header section from its game settings up to the player
 * records. A written game option takes effect in the running game: its settings ({@link Game#getGameSettings()}), the cheat option, the team size of
 * the selections and the team walk of the triggers follow it. The turn rate DWORD is the one of the multiplayer timing
 * ({@link GameSpeed#getTurnRate()}). The game reads the other bytes (game name, map size, map name, resources, ...) only at its start or for a saved
 * game; they keep what EUD writes.
 * <p>
 * The region holds no state of its own: the game context hashes and saves the block, and the systems that follow it their values.
 */
public final class ClassicGameInfoRegion implements ClassicRegion {
    /**
     * The classic address of the block.
     */
    public static final int BASE = 0x5967F8;

    /**
     * The offset of the block in the game header.
     */
    private static final int HEADER_OFFSET = GameContext.GAME_INFORMATION_OFFSET;
    /**
     * The size of the block, up to the player records of the game header.
     */
    private static final int SIZE = ReplayHeaderBuilder.PLAYERS_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the turn rate DWORD.
     */
    private static final int TURN_RATE = ReplayHeaderBuilder.TURN_RATE_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the game options, which run to the end of the block.
     */
    private static final int OPTIONS = ReplayHeaderBuilder.GAME_OPTIONS_OFFSET - HEADER_OFFSET;


    /**
     * Returns whether a byte of the block belongs to the turn rate DWORD.
     *
     * @param offset the byte offset, below {@link #SIZE}
     * @return {@code true} if the byte belongs to the turn rate DWORD, {@code false} otherwise
     */
    private static boolean isTurnRateOffset(int offset) {
        return offset >= TURN_RATE && offset < TURN_RATE + Integer.BYTES;
    }


    private final byte @NotNull [] bytes;

    private final @NotNull Game game;
    private final @Nullable ScrTriggerContext triggers;

    /**
     * Creates a {@link ClassicGameInfoRegion} instance over the live block of a game.
     *
     * @param information the block ({@link GameContext#getGameInformation()}), retained
     * @param game        the game of the block, which follows the writes
     * @param triggers    the triggers of the game, or {@code null} for none
     */
    public ClassicGameInfoRegion(byte @NotNull [] information, @NotNull Game game, @Nullable ScrTriggerContext triggers) {
        this.bytes = information;

        this.game     = game;
        this.triggers = triggers;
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
        return SIZE;
    }


    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    @Override
    public int readByte(int offset) {
        GameSpeed timing = isTurnRateOffset(offset) ? this.getMultiplayerTiming() : null;

        if (timing != null) {
            return timing.getTurnRate() >>> (offset - TURN_RATE) * Byte.SIZE & BYTE_MASK;
        }

        return this.bytes[offset] & BYTE_MASK;
    }

    /**
     * Stores one byte, changing the domain state that holds it.
     * <p>
     * A changed game option takes effect at once; a changed turn rate fills the timeouts at the next fill.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        GameSpeed timing = isTurnRateOffset(offset) ? this.getMultiplayerTiming() : null;
        boolean changed = this.bytes[offset] != (byte) value;

        this.bytes[offset] = (byte) value;

        if (timing != null) {
            int shift = (offset - TURN_RATE) * Byte.SIZE;

            timing.storeTurnRate(timing.getTurnRate() & ~(BYTE_MASK << shift) | (value & BYTE_MASK) << shift);
        }

        if (changed && offset >= OPTIONS) {
            this.game.applyGameOptions();
        }
    }

    /**
     * Finds the timing whose turn rate the block shows: the one of a multiplayer session.
     *
     * @return the timing, or {@code null} outside a multiplayer session
     */
    private @Nullable GameSpeed getMultiplayerTiming() {
        GameSpeed timing = this.triggers == null ? null : this.triggers.getFrameTiming();

        return timing == null || timing.getMultiplayerSession() == 0 ? null : timing;
    }
}
