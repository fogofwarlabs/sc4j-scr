package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.ScrUnitOwnerChangedEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Puts down the Flag a worker carries when the worker passes to the Flag's owner or to a player slot of {@code 8} or higher; other carried
 * powerups stay with the worker: the SC:R listener of {@link ScrUnitOwnerChangedEvent}. The listener holds no state of its own.
 */
public final class FlagDropHook {
    private final @NotNull Game game;

    /**
     * Creates a {@link FlagDropHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public FlagDropHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called when the owner change of a unit is finished.
     * <p>
     * A worker carrying a Flag puts it down when its new owner owns the Flag or is a player slot of {@code 8} or higher.
     *
     * @param event the event
     */
    public void onUnitOwnerChanged(@NotNull ScrUnitOwnerChangedEvent event) {
        Unit worker = event.getUnit();

        if (this.game.getUnitQueries().isCarryingFlag(worker)) {
            Unit flag = worker.getCarriedPowerup();
            int owner = worker.getOwnerIndex();

            if (owner == flag.getOwnerIndex() || owner >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                this.game.getUnitPowerups().drop(worker, event.getInstructionLimit());
            }
        }
    }
}
