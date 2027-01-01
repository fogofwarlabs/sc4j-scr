package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.ability.TwoUnitGameScenario;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the remaining time of the front queue entry of the SC:R production system.
 */
@RequiresInstallation
final class ScrProductionSystemTest {
    /**
     * The remaining build time of the unit in training.
     */
    private static final int REMAINING_TIME = 100;
    /**
     * The remaining build time that the production system sets.
     */
    private static final int CHANGED_REMAINING_TIME = 40;
    /**
     * A remaining build time above the WORD of the native field.
     */
    private static final int REMAINING_TIME_ABOVE_WORD = 0x10000;

    @Test
    void set_queue_remaining_time_should_change_only_a_started_front_entry() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.TERRAN_COMMAND_CENTER, ScrUnitIds.TERRAN_SCV);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit commandCenter = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit scv = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ProductionSystem production = game.getEngineGame().getSystem(ProductionSystem.KEY);

            for (int slot = 0; slot < Unit.BUILD_QUEUE_SLOTS; slot++) {
                commandCenter.setBuildQueueUnitType(slot, ScrUnitIds.NONE);
            }

            commandCenter.setBuildQueueIndex(0);
            commandCenter.setBuildQueueUnitType(0, ScrUnitIds.TERRAN_SCV);
            scv.setRemainingBuildTime(REMAINING_TIME);
            production.setQueueRemainingTime(commandCenter, CHANGED_REMAINING_TIME);

            Assertions.assertEquals(REMAINING_TIME, scv.getRemainingBuildTime(), "a front entry that has not started");

            commandCenter.setCurrentBuildUnit(scv);
            production.setQueueRemainingTime(commandCenter, CHANGED_REMAINING_TIME);

            Assertions.assertEquals(CHANGED_REMAINING_TIME, production.getQueueRemainingTime(commandCenter));
            Assertions.assertThrows(IllegalArgumentException.class, () -> production.setQueueRemainingTime(commandCenter, -1));
            Assertions.assertThrows(IllegalArgumentException.class, () -> production.setQueueRemainingTime(commandCenter, REMAINING_TIME_ABOVE_WORD));

            production.setQueueRemainingTime(commandCenter, 0);

            Assertions.assertEquals(0, scv.getRemainingBuildTime());
        }
    }
}
