package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.simulation.TickEffect;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The unit of a notice that a presentation effect of a game loop shows ({@link TickEffect}): its pool index, type and position when the effect
 * is submitted, and the unit itself while its pool slot still holds it, for the unit speech of the effect when it plays.
 */
final class NoticeUnit {
    /**
     * Creates a {@link NoticeUnit} instance for the unit of a pool slot as it is now.
     *
     * @param pool      the unit pool
     * @param poolIndex the one-based pool index of the unit
     * @return the created {@link NoticeUnit} instance
     */
    static @NotNull NoticeUnit of(@NotNull UnitPool pool, int poolIndex) {
        Unit unit = pool.getUnit(poolIndex);

        return new NoticeUnit(pool, unit, pool.getGeneration(poolIndex), unit.getUnitId(), unit.getPositionX(), unit.getPositionY());
    }


    private final @NotNull UnitPool pool;
    private final @NotNull Unit unit;
    private final int generation;

    private final int type;
    private final int positionX;
    private final int positionY;

    /**
     * Creates a {@link NoticeUnit} instance.
     *
     * @param pool       the unit pool
     * @param unit       the unit
     * @param generation the generation of the unit's pool slot
     * @param type       the unit's type
     * @param positionX  the unit's horizontal map position
     * @param positionY  the unit's vertical map position
     */
    private NoticeUnit(@NotNull UnitPool pool, @NotNull Unit unit, int generation, int type, int positionX, int positionY) {
        this.pool       = pool;
        this.unit       = unit;
        this.generation = generation;

        this.type      = type;
        this.positionX = positionX;
        this.positionY = positionY;
    }

    /**
     * @return the one-based pool index of the unit
     */
    int getPoolIndex() {
        return this.unit.getIndex();
    }

    /**
     * @return the unit's type when the notice was taken
     */
    int getType() {
        return this.type;
    }

    /**
     * @return the unit's horizontal map position when the notice was taken
     */
    int getPositionX() {
        return this.positionX;
    }

    /**
     * @return the unit's vertical map position when the notice was taken
     */
    int getPositionY() {
        return this.positionY;
    }


    /**
     * Finds the unit while its pool slot still holds it: the slot's generation is the one it had when the notice was taken.
     *
     * @return the unit, or {@code null} if the slot holds another unit since
     */
    @Nullable Unit findUnit() {
        return this.pool.getGeneration(this.unit.getIndex()) == this.generation ? this.unit : null;
    }
}
