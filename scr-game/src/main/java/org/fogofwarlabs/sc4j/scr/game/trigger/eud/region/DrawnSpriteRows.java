package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.engine.state.snapshot.MachineInputSource;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.session.SyncChecksumUtils;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpritePool;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds the visibility of the sprites the local view last collected for drawing: one byte per tile row, the local comparison mask combined by XOR
 * once for every collected sprite of a counted type in the row. Rows outside the drawn view are {@code 0}. The client's draw collection clears and
 * fills the rows; without a client they stay {@code 0} until an EUD write.
 * <p>
 * The rows are a local value of the machine, which the state hash does not cover. They are a per-frame machine input of the game
 * ({@link #writeMachineInputs}): a rerun of a frame reads the rows its first run read.
 */
public final class DrawnSpriteRows implements MachineInputSource {
    /**
     * The classic address of the rows.
     */
    public static final int ADDRESS = 0x629C90;
    /**
     * The number of rows.
     */
    public static final int SIZE = GameMap.MAXIMUM_DIMENSION;


    private final byte @NotNull [] rows;

    /**
     * One flag per sprite type that is counted, or {@code null} while the rows are not read and nothing is counted.
     */
    private boolean @Nullable [] countedTypes;


    /**
     * Creates a {@link DrawnSpriteRows} instance whose rows are {@code 0} and that counts nothing yet.
     */
    public DrawnSpriteRows() {
        this.rows = new byte[SIZE];

        this.countedTypes = null;
    }


    /**
     * @return the row bytes, retained: a write changes the rows
     */
    public byte @NotNull [] getRows() {
        return this.rows;
    }


    /**
     * Starts counting the collected sprites.
     *
     * @param countedTypes one flag per sprite type that is counted ({@link SyncChecksumUtils#createCheckedSpriteTypes}), retained
     */
    public void startCounting(boolean @NotNull [] countedTypes) {
        this.countedTypes = countedTypes;
    }

    /**
     * Clears the rows at the start of a draw collection. Does nothing while nothing is counted.
     */
    public void clear() {
        if (this.countedTypes != null) {
            Arrays.fill(this.rows, (byte) 0);
        }
    }

    /**
     * Counts a collected sprite in the row of its position ({@link SpritePool#decodeRow}). Does nothing for a sprite of another type and while
     * nothing is counted.
     *
     * @param sprite         the sprite
     * @param mapHeight      the map height in tiles
     * @param comparisonMask the local comparison mask
     */
    public void add(@NotNull Sprite sprite, int mapHeight, int comparisonMask) {
        boolean[] counted = this.countedTypes;
        int type = sprite.getSpriteTypeId();

        if (counted == null || type < 0 || type >= counted.length || !counted[type]) {
            return;
        }

        this.rows[SpritePool.decodeRow(sprite.getY(), mapHeight)] ^= (byte) comparisonMask;
    }

    /**
     * Writes the current values that the next tick reads.
     * <p>
     * Writes whether sprites are counted and then the rows.
     *
     * @param writer the writer of the values
     */
    @Override
    public void writeMachineInputs(@NotNull StateSnapshotWriter writer) {
        if (writer.writePresence(this.countedTypes)) {
            writer.writeBytes(this.rows);
        }
    }

    /**
     * Reads values that {@link #writeMachineInputs} wrote and sets them as the values the next tick reads.
     * <p>
     * Values written while nothing was counted clear the rows; the counted types stay as they are.
     *
     * @param reader the reader of the values
     * @throws IOException if the values end early or do not fit this source
     */
    @Override
    public void readMachineInputs(@NotNull StateSnapshotReader reader) throws IOException {
        if (reader.readBoolean()) {
            reader.readBytes(this.rows);
        } else {
            Arrays.fill(this.rows, (byte) 0);
        }
    }
}
