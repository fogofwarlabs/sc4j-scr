package org.fogofwarlabs.sc4j.scr.game.creep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitGroupFlags;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.TerrainReleasingEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;

/**
 * Removes a dying grounded Zerg building from the creep providers ({@link CreepField#removeProvider}): the SC:R listener of
 * {@link TerrainReleasingEvent}. The listener holds no state of its own.
 */
public final class CreepProviderHook {
    private final @NotNull Game game;

    /**
     * Creates a {@link CreepProviderHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public CreepProviderHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called while a unit dies, where it stops changing the terrain around it.
     * <p>
     * A grounded Zerg building stops providing creep: a morphing building (Lair, Hive, Greater Spire, Sunken or Spore Colony at the queue head)
     * is marked completed first, so it releases its full creep area. When the recession records run out, the removal must be retried, and the
     * event is no longer released.
     *
     * @param event the event
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if a grounded Zerg building dies without the creep field
     */
    public void onTerrainReleasing(@NotNull TerrainReleasingEvent event) {
        Unit unit = event.getUnit();
        ScrUnitTypeView units = this.game.requireGameData().getUnitTypes();
        int type = unit.getUnitId();

        if (!UnitQueries.isGroundedBuilding(unit) || (units.getGroupFlags(type) & UnitGroupFlags.ZERG) == 0) {
            return;
        }

        if (UnitQueries.isBuildingMorph(units, unit)) {
            unit.setStatus(unit.getStatus() | UnitStatusFlags.COMPLETED);
        }

        CreepField creep = this.game.getCreepField();

        if (creep == null) {
            throw Exceptions.newUnsupportedOperationException("Zerg building death requires the creep field.");
        }

        boolean removed = creep.removeProvider(this.game, type, unit.getPositionX(), unit.getPositionY(),
                                               (unit.getStatus() & UnitStatusFlags.COMPLETED) != 0);

        event.setReleased(event.isReleased() && removed);
    }
}
