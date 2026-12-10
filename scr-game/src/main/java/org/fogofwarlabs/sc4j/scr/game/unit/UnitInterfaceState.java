package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.ColumnScope;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the local interface bytes of a unit as local unit pool columns ({@link #COLUMNS}): the under-attack area mark and the local event bytes,
 * which follow the local player. The pool leaves its local columns out of its state hash and the shared part of its snapshot. The under-attack
 * area mark is a restored local column ({@link ColumnScope#RESTORED_LOCAL}): the local section of the snapshot carries it and a restore reads it
 * back; a read of a snapshot keeps the values of the local event bytes. Every column keeps its value when its slot is allocated again
 * ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized; {@link Unit} reads and writes the columns through its
 * accessors.
 */
public final class UnitInterfaceState {
    /**
     * The under-attack area mark BYTE ({@link Unit#getAlertMark()}).
     */
    public static final @NotNull ColumnKey<IntColumn> ALERT_MARK_COLUMN = ColumnKey.ofInt("alertMark", 0, ColumnReset.KEEP)
                                                                                   .withScope(ColumnScope.RESTORED_LOCAL);
    /**
     * The local event bytes of the classic unit as a little-endian WORD ({@link Unit#getLocalEventBytes()}).
     */
    public static final @NotNull ColumnKey<IntColumn> LOCAL_EVENT_BYTES_COLUMN = ColumnKey.ofInt("localEventBytes", 0, ColumnReset.KEEP)
                                                                                          .withScope(ColumnScope.LOCAL);
    /**
     * The local unit pool columns of the local interface bytes.
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            ALERT_MARK_COLUMN, LOCAL_EVENT_BYTES_COLUMN
    );

    private UnitInterfaceState() {
    }
}
