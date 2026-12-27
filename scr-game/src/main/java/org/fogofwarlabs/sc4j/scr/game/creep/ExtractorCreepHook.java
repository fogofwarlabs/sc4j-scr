package org.fogofwarlabs.sc4j.scr.game.creep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitRemainingEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Removes the creep of a dying Extractor before its geyser is restored ({@link CreepField#removeExtractorCreep}): the first SC:R listener of
 * {@link UnitRemainingEvent}. It keeps no unit; the geyser restore that follows does. The listener holds no state of its own.
 */
public final class ExtractorCreepHook {
    private final @NotNull Game game;

    /**
     * Creates an {@link ExtractorCreepHook} instance for one game.
     *
     * @param game the SC:R game
     */
    public ExtractorCreepHook(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Called while a unit in the world dies, after it left its owner. A unit an earlier listener kept is left as it is.
     * <p>
     * A dying Extractor releases its creep at its sprite position; the listener never keeps the unit.
     *
     * @param event the event
     * @throws IllegalStateException         if the Extractor has no sprite
     * @throws UnsupportedOperationException if an Extractor dies without creep storage
     */
    public void onUnitRemaining(@NotNull UnitRemainingEvent event) {
        if (event.isCancelled()) {
            return;
        }

        Unit unit = event.getUnit();

        if (unit.getUnitId() != ScrUnitIds.ZERG_EXTRACTOR) {
            return;
        }

        CreepField creep = this.game.getCreepField();

        if (creep == null) {
            throw Exceptions.newUnsupportedOperationException("Extractor death requires creep storage.");
        }

        Sprite sprite = unit.requireSprite();

        creep.removeExtractorCreep(this.game, ScrUnitIds.ZERG_EXTRACTOR, sprite.getX(), sprite.getY(), true);
    }
}
