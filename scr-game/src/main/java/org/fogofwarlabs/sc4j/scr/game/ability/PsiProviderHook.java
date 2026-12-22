package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitDeathStartedEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Removes a dying Pylon from the psi providers ({@link UnitPsi#removeProvider}): the SC:R listener of {@link UnitDeathStartedEvent}. The
 * listener holds no state of its own.
 */
public final class PsiProviderHook {
    private final @NotNull Game game;

    /**
     * Creates a {@link PsiProviderHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public PsiProviderHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called while a unit dies.
     * <p>
     * A Pylon leaves the psi providers with its psi field sprite.
     *
     * @param event the event
     */
    public void onUnitDeathStarted(@NotNull UnitDeathStartedEvent event) {
        Unit unit = event.getUnit();

        if (unit.getUnitId() == ScrUnitIds.PROTOSS_PYLON) {
            this.game.getPsi().removeProvider(unit);
        }
    }
}
