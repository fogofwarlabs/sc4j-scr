package org.fogofwarlabs.sc4j.scr.game.movement;

import org.fogofwarlabs.sc4j.engine.collision.UnitBlockingEvent;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;

/**
 * Answers the SC:R branches of the movement blocking rule ({@link UnitBlockingEvent}): a Larva is blocked only by grounded buildings, every other
 * unit passes Larvae, and a gathering worker is blocked only by grounded buildings and, while it does not return gas, by gathering workers that
 * wait for gas. Every other pair keeps the value of the event. A unit of an added type answers as a unit of its base type
 * ({@link Game#getBaseType(Unit)}). The listener holds no state of its own.
 */
public final class LarvaAndGatheringBlockingHook {
    private final @NotNull Game game;

    /**
     * Creates a {@link LarvaAndGatheringBlockingHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public LarvaAndGatheringBlockingHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called when another unit may block the movement of a unit, only for units that collide.
     *
     * @param event the event
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     */
    public void onUnitBlocking(@NotNull UnitBlockingEvent event) {
        Unit incoming = Unit.of(event.getUnit());
        Unit candidate = Unit.of(event.getOtherUnit());

        if (this.game.getBaseType(incoming) == ScrUnitIds.ZERG_LARVA) {
            event.setBlocking(UnitQueries.isGroundedBuilding(candidate));

            return;
        }

        if (this.game.getBaseType(candidate) == ScrUnitIds.ZERG_LARVA) {
            event.setBlocking(false);

            return;
        }

        if ((incoming.getStatus() & UnitStatusFlags.GATHERING) == 0 || UnitQueries.isGroundedBuilding(candidate)) {
            return;
        }

        if ((candidate.getStatus() & UnitStatusFlags.GATHERING) == 0 || incoming.getPrimaryOrder() == ScrOrderIds.RETURN_GAS) {
            event.setBlocking(false);

            return;
        }

        event.setBlocking(candidate.getPrimaryOrder() == ScrOrderIds.WAIT_FOR_GAS);
    }
}
