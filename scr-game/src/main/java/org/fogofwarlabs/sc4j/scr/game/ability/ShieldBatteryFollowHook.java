package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitGroupFlags;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;

/**
 * Turns a Follow of a Shield Battery the unit can recharge at into RechargeShieldsUnit: the follow target hook the Follow order asks after
 * {@link NydusFollowHook}. The hook holds no state of its own.
 */
public final class ShieldBatteryFollowHook implements FollowTargetHook {
    /**
     * The fixed-point scale of shield points (eight fraction bits).
     */
    private static final int SHIELD_POINT_SCALE = 256;

    private final @NotNull Game game;

    /**
     * Creates a {@link ShieldBatteryFollowHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public ShieldBatteryFollowHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Checks whether a following unit uses its target. A hook that returns {@code true} has given the unit the order that uses the target.
     * <p>
     * A Protoss unit whose shields are below their maximum uses a working Shield Battery of its owner that has energy: it gets the
     * RechargeShieldsUnit order on it.
     *
     * @param unit   the following unit
     * @param target the followed unit
     * @return {@code true} if the unit uses its target, {@code false} if this hook does not decide
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the unit recharges and the frame contexts are not initialized
     */
    @Override
    public boolean useTarget(@NotNull Unit unit, @NotNull Unit target) {
        if (!this.canUseShieldBattery(this.game, unit, target)) {
            return false;
        }

        this.game.getOrders().issue(unit, ScrOrderIds.RECHARGE_SHIELDS_UNIT, target, 0, 0, target.getUnitId(), false,
                                    this.game.requireFrame().getInstructionLimit());

        return true;
    }

    private boolean canUseShieldBattery(@NotNull Game attached, @NotNull Unit unit, @NotNull Unit target) {
        if (target.getUnitId() != ScrUnitIds.PROTOSS_SHIELD_BATTERY) {
            return false;
        }

        ScrUnitTypeView unitTypes = attached.requireGameData().getUnitTypes();

        return (target.getStatus() & UnitStatusFlags.COMPLETED) != 0 && (unit.getStatus() & UnitStatusFlags.COMPLETED) != 0 &&
               (unit.getStatus() & UnitStatusFlags.CAN_MOVE) != 0 &&
               !UnitQueries.isGroundedBuilding(unit) && unit.getOwnerIndex() == target.getOwnerIndex() &&
               (unitTypes.getGroupFlags(unit.getUnitId()) & UnitGroupFlags.PROTOSS) != 0 &&
               unitTypes.getShieldEnabled(unit.getUnitId()) != 0 &&
               unit.getShieldPoints() < unitTypes.getShieldAmount(unit.getUnitId()) * SHIELD_POINT_SCALE && target.getEnergy() != 0 &&
               (target.getStatus() & UnitStatusFlags.DISABLED) == 0 && target.getLockdownTimer() == 0 && target.getStasisTimer() == 0 &&
               target.getMaelstromTimer() == 0 && attached.getBaseType(unit) != ScrUnitIds.PROTOSS_INTERCEPTOR &&
               attached.getBaseType(unit) != ScrUnitIds.PROTOSS_SCARAB;
    }
}
