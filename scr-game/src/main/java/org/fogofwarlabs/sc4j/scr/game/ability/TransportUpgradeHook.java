package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.content.ScrUpgradeIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUpgrades;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the transport capacity of a unit at {@code 0} while its owner lacks the transport upgrade of its type
 * ({@link ScrUnitTypeView#getTransportUpgrade}, Ventral Sacs for the Overlord): the SC:R listener of {@link TransportSizingEvent}. The listener
 * holds no state of its own.
 */
public final class TransportUpgradeHook {
    private final @NotNull Game game;

    /**
     * Creates a {@link TransportUpgradeHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public TransportUpgradeHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called when the transport capacity of a unit is asked.
     * <p>
     * A type with a transport upgrade keeps its capacity only once its owner has the upgrade; otherwise the capacity becomes {@code 0}.
     *
     * @param event the event
     * @throws UnsupportedOperationException if the type needs a transport upgrade and the player upgrade levels are not loaded
     * @throws NullPointerException          if the world was built without game data
     */
    public void onTransportSizing(@NotNull TransportSizingEvent event) {
        Unit unit = event.getUnit();
        int upgrade = this.game.requireGameData().getUnitTypes().getTransportUpgrade(unit.getUnitId());

        if (upgrade == ScrUpgradeIds.NONE) {
            return;
        }

        PlayerUpgrades upgrades = this.game.getPlayerTable().getPlayerUpgrades();

        if (upgrades == null) {
            throw Exceptions.newUnsupportedOperationException("Transport space of an upgraded transport requires player upgrade levels.");
        }

        if (upgrades.getLevel(unit.getOwnerIndex(), upgrade) == 0) {
            event.setCapacity(0);
        }
    }
}
