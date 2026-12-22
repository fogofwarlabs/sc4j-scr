package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Decides whether a following unit uses its target, for example by entering it or recharging at it. The Follow order asks its hooks in a fixed
 * order until one uses the target ({@link org.fogofwarlabs.sc4j.scr.game.movement.UnitFollowMovement}).
 */
@FunctionalInterface
public interface FollowTargetHook {
    /**
     * Checks whether a following unit uses its target. A hook that returns {@code true} has given the unit the order that uses the target.
     *
     * @param unit   the following unit
     * @param target the followed unit
     * @return {@code true} if the unit uses its target, {@code false} if this hook does not decide
     */
    boolean useTarget(@NotNull Unit unit, @NotNull Unit target);
}
