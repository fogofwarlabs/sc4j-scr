package org.fogofwarlabs.sc4j.scr.game.visibility;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.ScrUnitCompletedEvent;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;

/**
 * Cloaks a completed trap ({@link org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView#isTrap}) undetected, with its visibility updated in
 * the next frame: the SC:R listener of {@link ScrUnitCompletedEvent}. The listener holds no state of its own.
 */
public final class TrapCompletionHook {
    private final @NotNull Game game;

    /**
     * Creates a {@link TrapCompletionHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public TrapCompletionHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called when a unit is completed.
     * <p>
     * A trap requires a detector, is cloaked and undetected, and updates its visibility in the next frame.
     *
     * @param event the event
     * @throws NullPointerException if the world was built without game data
     */
    public void onUnitCompleted(@NotNull ScrUnitCompletedEvent event) {
        Unit unit = event.getUnit();

        if (this.game.requireGameData().getUnitTypes().isTrap(unit.getUnitId())) {
            unit.setStatus(unit.getStatus() | (UnitStatusFlags.REQUIRES_DETECTOR | UnitStatusFlags.CLOAKED));
            unit.setDetectionFlags(Unit.DETECTION_FLAGS_UNDETECTED);
            unit.setVisibilityUpdateCountdown(0);
        }
    }
}
