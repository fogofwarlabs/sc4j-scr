package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the links of a unit to the sprites, sprite effects and orders of its game as unit pool columns ({@link #COLUMNS}): each holds the
 * entity index of the linked object in the pool of its kind, {@link #NONE} for none, so a link names a slot as a native pointer does and reads the
 * slot's current object after the linked object was freed or replaced. The unit pool resolves the indices through the pools it is bound to
 * ({@link UnitPool#bindSprites}, {@link UnitPool#bindSpriteEffects}, {@link UnitPool#bindOrders}). The links are the sprite, the psi field sprite
 * of a psi provider, the nuclear target dot of a Ghost and the first and last order of the order queue. Every column keeps its value when its slot
 * is allocated again ({@link ColumnReset#KEEP}), as a native unit keeps its fields until it is initialized; {@link Unit} reads and writes the
 * columns through its accessors.
 */
public final class UnitObjectLinks {
    /**
     * The value of a link to no object.
     */
    public static final int NONE = -1;

    /**
     * The entity index of the unit's sprite ({@link Unit#getSpriteOrNull()}).
     */
    public static final @NotNull ColumnKey<IntColumn> SPRITE_COLUMN = ColumnKey.ofInt("sprite", NONE, ColumnReset.KEEP);
    /**
     * The entity index of the psi field sprite of a psi provider ({@link Unit#getPsiFieldSprite()}).
     */
    public static final @NotNull ColumnKey<IntColumn> PSI_FIELD_SPRITE_COLUMN = ColumnKey.ofInt("psiFieldSprite", NONE, ColumnReset.KEEP);
    /**
     * The entity index of the nuclear target dot of a Ghost, a sprite effect ({@link Unit#getNukeDot()}).
     */
    public static final @NotNull ColumnKey<IntColumn> NUKE_DOT_COLUMN = ColumnKey.ofInt("nukeDot", NONE, ColumnReset.KEEP);
    /**
     * The entity index of the first order of the queue ({@link Unit#getFirstOrder()}).
     */
    public static final @NotNull ColumnKey<IntColumn> FIRST_ORDER_COLUMN = ColumnKey.ofInt("firstOrder", NONE, ColumnReset.KEEP);
    /**
     * The entity index of the last order of the queue ({@link Unit#getLastOrder()}).
     */
    public static final @NotNull ColumnKey<IntColumn> LAST_ORDER_COLUMN = ColumnKey.ofInt("lastOrder", NONE, ColumnReset.KEEP);
    /**
     * The unit pool columns of the links, in the order the SC:R unit hash mixes them ({@link Unit#computeStateHash(long)}).
     */
    public static final @NotNull List<@NotNull ColumnKey<?>> COLUMNS = List.of(
            PSI_FIELD_SPRITE_COLUMN, NUKE_DOT_COLUMN, SPRITE_COLUMN, FIRST_ORDER_COLUMN, LAST_ORDER_COLUMN
    );

    private UnitObjectLinks() {
    }
}
