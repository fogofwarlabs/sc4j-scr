package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.PoolLayout;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.scr.game.order.OrderPool.Order;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;

/**
 * Lays out the engine order pool of each SC:R game ({@link Order#KIND}): its slots are the game's orders, zero-based as the native order table, and
 * its slot policy keeps the native free list and the unit queues in the pool's links ({@link OrderSlotPolicy}). The order storage of the game
 * ({@link OrderPool}) is created with the pool's factory, because every order names it, and is bound to the created pool. The pool starts empty and
 * grows only when asked: to the order limit when the game's order storage is established ({@link Game#initializeOrderPool}), and by the entries the
 * EUD emulation adds to the free list. When the setup has its limits, the storage is established at once.
 */
public final class OrderPoolLayout implements PoolLayout<Order> {
    /**
     * The layout of the order pool of every SC:R game; it keeps no state.
     */
    public static final @NotNull OrderPoolLayout INSTANCE = new OrderPoolLayout();

    private OrderPoolLayout() {
    }

    /**
     * Returns the index of the first slot's entity of the pool: the entity indices run from it up to it plus the capacity minus one.
     *
     * @return {@code 0}, the native index of the first order
     */
    @Override
    public int getIndexBase() {
        return OrderPool.INDEX_BASE;
    }

    /**
     * Creates the entity factory of the pool of one game: the factory of the game's order storage, which this call creates.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the factory of the order of each slot
     * @throws IllegalStateException if the game has no SC:R game system or its order storage already exists
     */
    @Override
    public @NotNull EntityFactory<? extends Order> createFactory(@NotNull SystemContext context) {
        OrderPool storage = new OrderPool();

        context.require(Game.SYSTEM_KEY).setOrderStorage(storage);

        return storage.createFactory();
    }

    /**
     * Creates the slot policy of the pool of one game: the policy of the order storage that {@link #createFactory} created, which the game calls
     * first.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the native order policy of the game's order storage, used by this game's pool only
     * @throws IllegalStateException if the game has no SC:R game system or no order storage yet
     */
    @Override
    public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
        return context.require(Game.SYSTEM_KEY).requireOrderStorage().getSlotPolicy();
    }

    /**
     * Creates how the pool of one game grows while the game runs; the pool capacity of the setup or the definition is the capacity the pool starts
     * with.
     *
     * @param context the setup, the map and the systems of the new game
     * @return {@link PoolGrowth#ON_REQUEST}: the order storage grows the pool to its capacity and by the entries of the free-list commits
     */
    @Override
    public @NotNull PoolGrowth createGrowth(@NotNull SystemContext context) {
        return PoolGrowth.ON_REQUEST;
    }

    /**
     * Called when the pool of one game is created, before any system is attached: binds the game's order storage to the allocator and establishes
     * it with the setup's order limit when the setup has limits.
     *
     * @param context   the setup, the map and the systems of the new game
     * @param allocator the allocator of the created pool
     * @throws IllegalStateException if the game has no SC:R game system or no order storage
     */
    @Override
    public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<Order> allocator) {
        Game game = context.require(Game.SYSTEM_KEY);
        int[] limits = game.getSetup().getLimits();

        game.requireOrderStorage().bind(allocator);

        if (limits != null) {
            game.initializeOrderPool(limits[GameSetup.ORDER_LIMIT]);
        }
    }
}
