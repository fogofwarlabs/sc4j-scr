package org.fogofwarlabs.sc4j.scr.game.resource;

import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitRemainingEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;

/**
 * Turns a dying Refinery, Extractor or Assimilator back into a neutral completed Vespene Geyser: the SC:R listener of
 * {@link UnitRemainingEvent} that keeps the unit. The unit keeps its slot and sprite, stays outside the dead list, and restarts with the geyser's
 * idle order and full hit points. The listener holds no state of its own.
 */
public final class GeyserRestoreHook {
    private final @NotNull Game game;

    /**
     * Creates a {@link GeyserRestoreHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public GeyserRestoreHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called while a unit in the world dies, after it left its owner. A unit an earlier listener kept is left as it is.
     * <p>
     * A gas structure ({@link ScrUnitTypeView#isGasStructure}) leaves the completed counts, morphs into the Vespene Geyser, takes its idle order
     * with an empty target and its full hit points, passes to the neutral player and counts as a completed geyser; the listener then cancels the
     * death.
     *
     * @param event the event
     * @throws IllegalStateException         if the unit has no sprite
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the unit accounting is not initialized
     */
    public void onUnitRemaining(@NotNull UnitRemainingEvent event) {
        if (event.isCancelled()) {
            return;
        }

        Unit unit = event.getUnit();
        int instructionLimit = event.getInstructionLimit();
        ScrUnitTypeView units = this.game.requireGameData().getUnitTypes();

        if (!units.isGasStructure(unit.getUnitId())) {
            return;
        }

        UnitAccounting accounting = this.game.getPlayerTable().requireUnitAccounting();

        if ((unit.getStatus() & UnitStatusFlags.COMPLETED) != 0) {
            accounting.updateCompleted(unit, units, -1, false, this.game.getPlayerTable().getProductionStatistics());
        }

        unit.setStatus(unit.getStatus() & ~UnitStatusFlags.COMPLETED);
        this.game.getUnitMorphing().morph(unit, ScrUnitIds.RESOURCE_VESPENE_GEYSER, instructionLimit);

        unit.setPrimaryOrder(units.getHumanIdleOrder(ScrUnitIds.RESOURCE_VESPENE_GEYSER));
        unit.setOrderTargetUnit(null);
        unit.setOrderTargetX(0);
        unit.setOrderTargetY(0);
        unit.setPrimaryOrderState(0);
        unit.setOrderTargetUnitType(ScrUnitIds.NONE);
        unit.setHitPoints(this.game.getUnitHealth().getMaximumHitPoints(unit));

        this.game.getUnitOwnership().changeOwner(unit, PlayerTable.NEUTRAL_PLAYER_ID, false, instructionLimit);
        unit.setStatus(unit.getStatus() | UnitStatusFlags.COMPLETED);
        accounting.updateCompleted(unit, units, 1, true, this.game.getPlayerTable().getProductionStatistics());

        event.setCancelled(true);
    }
}
