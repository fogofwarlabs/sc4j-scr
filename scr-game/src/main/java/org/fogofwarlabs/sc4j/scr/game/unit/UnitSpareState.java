package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the spare fields of a unit as unit pool columns ({@link #COLUMNS}): the spare WORD after the unit type and the unused classic byte,
 * which EUD and the saved games read and write, and the skin WORD, which the saved games keep; no game rule reads them. Every column keeps its
 * value when its slot is allocated again ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized; {@link Unit} reads
 * and writes the columns through its accessors.
 */
public final class UnitSpareState {
    /**
     * The spare WORD after the unit type ({@link Unit#getSpareWord()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SPARE_WORD_COLUMN = ColumnKey.ofInt("spareWord", 0, ColumnReset.KEEP);
    /**
     * The unused classic BYTE ({@link Unit#getClassicUnusedByte()}).
     */
    public static final @NotNull ColumnKey<IntColumn> CLASSIC_UNUSED_BYTE_COLUMN = ColumnKey.ofInt("classicUnusedByte", 0, ColumnReset.KEEP);
    /**
     * The skin WORD of the {@code SKIN} trailer section of a saved game ({@link Unit#getSkin()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SKIN_COLUMN = ColumnKey.ofInt("skin", 0, ColumnReset.KEEP);
    /**
     * The unit pool columns of the spare fields, which the SC:R unit hash leaves out ({@link Unit#computeStateHash(long)}).
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            SPARE_WORD_COLUMN, CLASSIC_UNUSED_BYTE_COLUMN, SKIN_COLUMN
    );

    private UnitSpareState() {
    }
}
