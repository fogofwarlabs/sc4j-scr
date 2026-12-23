package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.order.QueuedOrder;
import org.fogofwarlabs.sc4j.scr.game.production.UnitTypeIdUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads one order of a unit's native order queue for the {@link ScrOrderSystem}: its order type, target point and target unit, and its target
 * unit type as the operand. Only the order system creates queued orders; readers get them as {@link QueuedOrder}s
 * ({@link ScrOrderSystem#getQueuedOrders}).
 */
final class ScrQueuedOrder implements QueuedOrder {
    private final @NotNull OrderPool.Order order;
    private final @NotNull OrderType type;

    private final @NotNull TypeRegistry<UnitType> unitTypes;

    /**
     * Creates a {@link ScrQueuedOrder} instance for one order of a queue.
     *
     * @param order     the order of the order pool
     * @param type      the order type of the order
     * @param unitTypes the unit types of the content, which name the operand
     */
    ScrQueuedOrder(@NotNull OrderPool.Order order, @NotNull OrderType type, @NotNull TypeRegistry<UnitType> unitTypes) {
        this.order = order;
        this.type  = type;

        this.unitTypes = unitTypes;
    }

    /**
     * @return the order type
     */
    @Override
    public @NotNull OrderType getType() {
        return this.type;
    }

    /**
     * @return the x coordinate of the target point
     */
    @Override
    public int getTargetX() {
        return this.order.getTargetX();
    }

    /**
     * @return the y coordinate of the target point
     */
    @Override
    public int getTargetY() {
        return this.order.getTargetY();
    }

    /**
     * @return the target unit, or {@code null} for a point target
     */
    @Override
    public @Nullable org.fogofwarlabs.sc4j.engine.entity.Unit findTargetUnit() {
        return this.order.getTargetUnit();
    }

    /**
     * @return the target unit type of the order, or {@code null} for a value that names no unit type of the content
     */
    @Override
    public @Nullable ContentType findOperand() {
        return UnitTypeIdUtils.findUnitType(this.unitTypes, this.order.getUnitType());
    }
}
