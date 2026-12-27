package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Turns a Follow of a Nydus Canal the unit can enter ({@link UnitNydus#canEnter}) into EnterNydusCanal: the follow target hook the Follow order
 * asks first. The hook holds no state of its own.
 */
public final class NydusFollowHook implements FollowTargetHook {
    private final @NotNull Game game;

    /**
     * Creates a {@link NydusFollowHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public NydusFollowHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Checks whether a following unit uses its target. A hook that returns {@code true} has given the unit the order that uses the target.
     * <p>
     * Gives the unit the EnterNydusCanal order on a Nydus Canal target the unit can enter.
     *
     * @param unit   the following unit
     * @param target the followed unit
     * @return {@code true} if the unit uses its target, {@code false} if this hook does not decide
     * @throws UnsupportedOperationException if the unit enters the canal and the frame contexts are not initialized
     */
    @Override
    public boolean useTarget(@NotNull Unit unit, @NotNull Unit target) {
        if (target.getUnitId() != ScrUnitIds.ZERG_NYDUS_CANAL) {
            return false;
        }

        if (!this.game.getUnitNydus().canEnter(unit, target)) {
            return false;
        }

        this.game.getOrders().issue(unit, ScrOrderIds.ENTER_NYDUS_CANAL, target, 0, 0, ScrUnitIds.NONE, false,
                                    this.game.requireFrame().getInstructionLimit());

        return true;
    }
}
