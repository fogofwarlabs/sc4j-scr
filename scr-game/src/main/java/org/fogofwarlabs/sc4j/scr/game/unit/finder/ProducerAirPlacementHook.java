package org.fogofwarlabs.sc4j.scr.game.unit.finder;

import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Answers the SC:R branch of the placement blocking rule ({@link PlacementExemptingEvent}): a Starport blocks the placement of a Wraith,
 * Dropship, Science Vessel, Battlecruiser or Valkyrie, a Robotics Facility that of a Shuttle or Observer and a Stargate that of a Scout, Carrier,
 * Arbiter or Corsair, although they fly. Every other pair keeps the value of the layer rule. A unit of an added type is placed as a unit of its
 * base type ({@link Game#getBaseType(Unit)}). The listener holds no state of its own.
 */
public final class ProducerAirPlacementHook {
    private final @NotNull Game game;

    /**
     * Creates a {@link ProducerAirPlacementHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public ProducerAirPlacementHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called when another unit may block a unit being put down. The rule asks before its layer rule decides, after it found that both units
     * collide at all.
     * <p>
     * The producer of the unit's air type blocks it.
     *
     * @param event the event
     */
    public void onPlacementExempting(@NotNull PlacementExemptingEvent event) {
        int incomingType = this.game.getBaseType(event.getUnit());
        int candidateType = event.getOtherUnit().getUnitId();

        if (candidateType == ScrUnitIds.TERRAN_STARPORT &&
            (incomingType == ScrUnitIds.TERRAN_WRAITH || incomingType == ScrUnitIds.TERRAN_DROPSHIP ||
             incomingType == ScrUnitIds.TERRAN_SCIENCE_VESSEL || incomingType == ScrUnitIds.TERRAN_BATTLECRUISER ||
             incomingType == ScrUnitIds.TERRAN_VALKYRIE)) {
            event.setBlocking(true);

            return;
        }

        if (candidateType == ScrUnitIds.PROTOSS_ROBOTICS_FACILITY &&
            (incomingType == ScrUnitIds.PROTOSS_SHUTTLE || incomingType == ScrUnitIds.PROTOSS_OBSERVER)) {
            event.setBlocking(true);

            return;
        }

        if (candidateType == ScrUnitIds.PROTOSS_STARGATE &&
            (incomingType == ScrUnitIds.PROTOSS_SCOUT || incomingType == ScrUnitIds.PROTOSS_CARRIER ||
             incomingType == ScrUnitIds.PROTOSS_ARBITER || incomingType == ScrUnitIds.PROTOSS_CORSAIR)) {
            event.setBlocking(true);
        }
    }
}
