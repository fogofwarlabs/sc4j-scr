package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the palette cycles of a game, their timers, colour ranges and optional source colours. The cycles change the shown palette of the game's
 * {@link ColorTables}.
 * <p>
 * The timers and phases are local state, which the local section of the game's snapshot holds ({@link #writeLocalSnapshot}).
 */
public final class PaletteAnimation implements LocalSnapshotContributor {
    /**
     * The number of palette cycles.
     */
    private static final int CYCLE_COUNT = 8;
    /**
     * The highest first colour of a cycle that the first update pass handles.
     */
    private static final int FIRST_PASS_COLOR_LIMIT = 128;
    /**
     * The period and countdown of a tileset cycle at creation.
     */
    private static final int INITIAL_CYCLE_PERIOD = 8;
    /**
     * The activation flag of an enabled cycle.
     */
    private static final int CYCLE_ENABLED = 1;
    /**
     * The number of values of one colour range: its first and its last colour.
     */
    private static final int RANGE_VALUE_COUNT = 2;
    /**
     * The palette redraw flag after an update.
     */
    private static final int PALETTE_DIRTY = 1;

    private final byte @NotNull [] enabled;
    private final byte @NotNull [] periods;
    private final byte @NotNull [] countdowns;
    private final byte @NotNull [] firstColors;
    private final byte @NotNull [] phases;
    private final byte @NotNull [] lastColors;
    private final byte @NotNull [] sourceColorCounts;
    private final int @NotNull [] @Nullable [] frameColors;

    private final @NotNull ColorTables colors;
    private int dirty;

    /**
     * Creates a {@link PaletteAnimation} instance with initially disabled palette cycles.
     *
     * @param colors the colours whose shown palette the cycles change
     * @param dirty  the initial redraw flag
     */
    public PaletteAnimation(@NotNull ColorTables colors, int dirty) {
        this.enabled           = new byte[CYCLE_COUNT];
        this.periods           = new byte[CYCLE_COUNT];
        this.countdowns        = new byte[CYCLE_COUNT];
        this.firstColors       = new byte[CYCLE_COUNT];
        this.phases            = new byte[CYCLE_COUNT];
        this.lastColors        = new byte[CYCLE_COUNT];
        this.sourceColorCounts = new byte[CYCLE_COUNT];
        this.frameColors       = new int[CYCLE_COUNT][];

        this.colors = colors;
        this.dirty  = dirty;
    }

    /**
     * @return the palette redraw flag
     */
    public int getDirty() {
        return this.dirty;
    }

    /**
     * @param index the cycle index
     * @return the unsigned cycle activation flag
     */
    int getEnabled(int index) {
        return Byte.toUnsignedInt(this.enabled[index]);
    }

    /**
     * @param index the cycle index
     * @return the unsigned cycle period
     */
    int getPeriod(int index) {
        return Byte.toUnsignedInt(this.periods[index]);
    }

    /**
     * @param index the cycle index
     * @return the unsigned remaining update count
     */
    int getCountdown(int index) {
        return Byte.toUnsignedInt(this.countdowns[index]);
    }

    /**
     * @param index the cycle index
     * @return the first destination palette index
     */
    int getFirstColor(int index) {
        return Byte.toUnsignedInt(this.firstColors[index]);
    }

    /**
     * @param index the cycle index
     * @return the unsigned source phase
     */
    int getPhase(int index) {
        return Byte.toUnsignedInt(this.phases[index]);
    }

    /**
     * @param index the cycle index
     * @return the inclusive last destination palette index
     */
    int getLastColor(int index) {
        return Byte.toUnsignedInt(this.lastColors[index]);
    }

    /**
     * @param index the cycle index
     * @return the unsigned source cycle length
     */
    int getSourceColorCount(int index) {
        return Byte.toUnsignedInt(this.sourceColorCounts[index]);
    }

    /**
     * Sets one cycle, retaining unsigned eight-bit counters and copying its optional source colours. The colour range is not validated here; a
     * malformed range fails in {@link #update()}.
     *
     * @param index            the cycle index from {@code 0} through {@code 7}
     * @param enabled          the low eight bits of the activation flag
     * @param period           the unsigned cycle period
     * @param countdown        the remaining update count, including {@code 0} before wraparound
     * @param firstColor       the first destination palette index
     * @param lastColor        the inclusive last destination palette index
     * @param phase            the current source phase
     * @param sourceColorCount the unsigned source cycle length
     * @param sourceColors     the source colours, or {@code null} to rotate the range of the shown palette
     */
    public void setCycle(int index,
                         int enabled,
                         int period, int countdown,
                         int firstColor, int lastColor,
                         int phase,
                         int sourceColorCount, int @Nullable [] sourceColors) {
        this.enabled[index]           = (byte) enabled;
        this.periods[index]           = (byte) period;
        this.countdowns[index]        = (byte) countdown;
        this.firstColors[index]       = (byte) firstColor;
        this.phases[index]            = (byte) phase;
        this.lastColors[index]        = (byte) lastColor;
        this.sourceColorCounts[index] = (byte) sourceColorCount;
        this.frameColors[index]       = sourceColors == null ? null : sourceColors.clone();
    }

    /**
     * Replaces every cycle by the palette cycles of a tileset ({@link ColorTables#getCyclingRanges}).
     *
     * @param tileset the tileset index
     * @throws UnsupportedOperationException if {@code tileset} is not one of the eight tilesets
     */
    public void setTilesetCycles(int tileset) {
        int[] ranges = ColorTables.getCyclingRanges(tileset);

        for (int index = 0; index < CYCLE_COUNT; index++) {
            int range = index * RANGE_VALUE_COUNT;

            if (range < ranges.length) {
                this.setCycle(index, CYCLE_ENABLED, INITIAL_CYCLE_PERIOD, INITIAL_CYCLE_PERIOD, ranges[range], ranges[range + 1], 0, 0, null);
            } else {
                this.setCycle(index, 0, 0, 0, 0, 0, 0, 0, null);
            }
        }
    }


    /**
     * Advances the enabled cycles by one update and sets the redraw flag. A cycle whose countdown runs out restarts it and rotates its range
     * of the shown palette by one colour, or writes its source colours from the next phase. Cycles run in index order up to the first cycle with
     * period {@code 0}.
     */
    public void update() {
        int index = this.updateRange(0, FIRST_PASS_COLOR_LIMIT);

        if (index < CYCLE_COUNT) {
            this.updateRange(index, ColorTables.PALETTE_ENTRIES);
        }

        this.dirty = PALETTE_DIRTY;
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the redraw flag and the countdown and phase of every cycle.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.dirty);
        writer.writeByteRange(this.countdowns, 0, CYCLE_COUNT);
        writer.writeByteRange(this.phases, 0, CYCLE_COUNT);
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.dirty = reader.readInt();

        reader.readByteRange(this.countdowns, 0, CYCLE_COUNT);
        reader.readByteRange(this.phases, 0, CYCLE_COUNT);
    }

    private int updateRange(int index, int limit) {
        while (index < CYCLE_COUNT) {
            int period = Byte.toUnsignedInt(this.periods[index]);

            if (period == 0 || Byte.toUnsignedInt(this.firstColors[index]) > limit) {
                break;
            }

            if (this.enabled[index] != 0 && --this.countdowns[index] == 0) {
                this.countdowns[index] = (byte) period;

                int firstColor = Byte.toUnsignedInt(this.firstColors[index]);
                int lastColor = Byte.toUnsignedInt(this.lastColors[index]);
                int[] source = this.frameColors[index];

                if (source != null) {
                    int phase = Byte.toUnsignedInt(++this.phases[index]);
                    int count = Byte.toUnsignedInt(this.sourceColorCounts[index]);

                    if (phase == count) {
                        phase              = 0;
                        this.phases[index] = 0;
                    }

                    for (int color = firstColor; color <= lastColor; color++) {
                        this.colors.setShownPaletteDword(color, source[phase]);

                        if (++phase == count) {
                            phase = 0;
                        }
                    }
                } else {
                    int lastValue = this.colors.getShownPaletteDword(lastColor);

                    for (int color = lastColor; color > firstColor; color--) {
                        this.colors.setShownPaletteDword(color, this.colors.getShownPaletteDword(color - 1));
                    }

                    this.colors.setShownPaletteDword(firstColor, lastValue);
                }
            }

            index++;
        }

        return index;
    }
}
