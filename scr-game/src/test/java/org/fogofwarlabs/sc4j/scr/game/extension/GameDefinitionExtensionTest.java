package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.UnitColumnExtension;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPoolScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the unit column that a simulation extension adds to the game definition: a new unit in a reused slot has the default value, and the
 * shared state hash holds the column.
 */
final class GameDefinitionExtensionTest {
    private static final int CHANGED_VALUE = 7;

    /**
     * The allocations of a unit slot after which its five-bit generation has the same value again.
     */
    private static final int GENERATION_COUNT = 32;

    private static final int POSITION_X = 1000;
    private static final int POSITION_Y = 1000;

    /**
     * Creates a game without game data whose unit pool has one slot.
     */
    private static @NotNull Game createGame() {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), 0);

        game.getUnitSystem().initializeUnitPool(1);

        return game;
    }


    @Test
    void extension_column_is_reset_for_a_reused_unit_slot() {
        Game game = createGame();
        UnitPool pool = game.getUnitSystem().requireUnitPool();
        IntColumn column = UnitColumnExtension.getColumn(game);
        int slot = UnitPoolScenario.allocate(pool);
        int handle = pool.getHandle(slot);

        Assertions.assertEquals(UnitColumnExtension.DEFAULT_VALUE, column.get(slot));

        column.set(slot, CHANGED_VALUE);

        for (int allocation = 0; allocation < GENERATION_COUNT; allocation++) {
            pool.recycleFinalized(slot);
            UnitPoolScenario.allocate(pool);
        }

        Assertions.assertEquals(handle, pool.getHandle(slot));
        Assertions.assertEquals(UnitColumnExtension.DEFAULT_VALUE, column.get(slot));
    }

    @Test
    void extension_column_is_in_the_shared_state_hash() {
        Game game = createGame();
        int slot = UnitPoolScenario.allocate(game.getUnitSystem().requireUnitPool());
        long hash = game.getEngineGame().computeSharedStateHash();

        UnitColumnExtension.getColumn(game).set(slot, CHANGED_VALUE);

        Assertions.assertNotEquals(hash, game.getEngineGame().computeSharedStateHash());
    }

    @RequiresInstallation
    @Test
    void games_of_installed_data_have_the_extension_column() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(gameData);
            Unit[] created = new Unit[1];

            RunningGameScenario.runInCommandDispatch(runtime, () -> created[0] = RunningGameScenario.createUnit(runtime.getGame(),
                                                                                                                ScrUnitIds.TERRAN_MARINE,
                                                                                                                POSITION_X, POSITION_Y,
                                                                                                                RunningGameScenario.HUMAN));

            Assertions.assertEquals(UnitColumnExtension.DEFAULT_VALUE,
                                    UnitColumnExtension.getColumn(runtime.getGame()).get(created[0].getIndex()));
        }
    }
}
