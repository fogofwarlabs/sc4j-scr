package org.fogofwarlabs.sc4j.scr.game.ability;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.dat.DatTable;
import org.fogofwarlabs.sc4j.scr.data.format.dat.ImagesDat;
import org.fogofwarlabs.sc4j.scr.data.format.dat.UnitsDat;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Verifies which Command Centers a Queen can infest and the construction image that a converted one gets.
 */
@RequiresInstallation
final class UnitInfestationTest {
    private static final int FIXED_POINT_FRACTION_BITS = 8;
    private static final int ONE_HIT_POINT = 1 << FIXED_POINT_FRACTION_BITS;
    private static final int HALF_HIT_POINTS_DIVISOR = 2;

    /**
     * The position of the Command Center and of the Queen.
     */
    private static final int CENTER_X = 3300;
    private static final int CENTER_Y = 2600;
    /**
     * The {@link ScrOrderIds#INFESTED_COMMAND_CENTER} order state that converts the Command Center.
     */
    private static final int INFESTED_STATE_WAITING = 2;
    /**
     * The first image, and bits of a construction image that name no image.
     */
    private static final int FIRST_IMAGE = 0;
    private static final int UNUSED_WORD = 0x10000;

    private static @Nullable GameData gameData;

    @BeforeAll
    static void loadGameData() throws IOException {
        gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
    }

    @AfterAll
    static void closeGameData() {
        if (gameData != null) {
            gameData.close();
        }
    }


    /**
     * Converts a new Command Center into an Infested Command Center of the computer player.
     *
     * @param game the running game
     * @return the converted Command Center
     */
    private static @NotNull Unit infest(@NotNull Game game) {
        Unit center = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_COMMAND_CENTER, CENTER_X, CENTER_Y, RunningGameScenario.HUMAN);
        Unit queen = RunningGameScenario.createUnit(game, ScrUnitIds.ZERG_QUEEN, CENTER_X, CENTER_Y, RunningGameScenario.COMPUTER);

        center.setHitPoints(ONE_HIT_POINT);
        center.setPrimaryOrder(ScrOrderIds.INFESTED_COMMAND_CENTER);
        center.setPrimaryOrderState(INFESTED_STATE_WAITING);
        center.setOrderTargetUnit(queen);
        center.setRemainingBuildTime(0);
        game.getUnitInfestation().updateInfested(center, RunningGameScenario.INSTRUCTION_LIMIT);

        Assertions.assertEquals(ScrUnitIds.ZERG_INFESTED_COMMAND_CENTER, center.getUnitId());
        Assertions.assertEquals(RunningGameScenario.COMPUTER, center.getOwnerIndex());

        return center;
    }

    private static boolean hasImage(@NotNull Unit unit, int imageType) {
        for (SpriteImage image : unit.requireSprite().getImages()) {
            if (image.getImageTypeId() == imageType) {
                return true;
            }
        }

        return false;
    }


    @Test
    void can_be_infested_should_require_completed_command_center_below_half_hit_points() {
        Game game = TwoUnitGameScenario.createGame(gameData, ScrUnitIds.ZERG_QUEEN, ScrUnitIds.TERRAN_COMMAND_CENTER);
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        Unit center = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);

        Assertions.assertNotNull(gameData);

        int maximum = gameData.getUnits().get("Hit Points", ScrUnitIds.TERRAN_COMMAND_CENTER);

        Assertions.assertFalse(game.getUnitInfestation().canBeInfested(center));

        center.setHitPoints(maximum / HALF_HIT_POINTS_DIVISOR);

        Assertions.assertFalse(game.getUnitInfestation().canBeInfested(center));

        center.setHitPoints(maximum / HALF_HIT_POINTS_DIVISOR - ONE_HIT_POINT);

        Assertions.assertTrue(game.getUnitInfestation().canBeInfested(center));

        center.setStatus(center.getStatus() & ~UnitStatusFlags.COMPLETED);

        Assertions.assertFalse(game.getUnitInfestation().canBeInfested(center));
    }

    @Test
    void update_infested_should_add_the_construction_image_that_its_low_word_names() throws IOException {
        Assertions.assertNotNull(gameData);

        ReplayRuntime runtime = RunningGameScenario.start(gameData);
        DatTable units = runtime.getGame().requireGameData().getUnits();
        int constructionImage = units.get(UnitsDat.CONSTRUCTION_IMAGE, ScrUnitIds.ZERG_INFESTED_COMMAND_CENTER);

        try {
            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                Game game = runtime.getGame();

                units.set(UnitsDat.CONSTRUCTION_IMAGE, ScrUnitIds.ZERG_INFESTED_COMMAND_CENTER, UNUSED_WORD | FIRST_IMAGE);

                Assertions.assertTrue(hasImage(infest(game), FIRST_IMAGE));

                units.set(UnitsDat.CONSTRUCTION_IMAGE, ScrUnitIds.ZERG_INFESTED_COMMAND_CENTER, ImagesDat.IMAGE_COUNT);

                Assertions.assertFalse(hasImage(infest(game), ImagesDat.IMAGE_COUNT));
            });
        } finally {
            units.set(UnitsDat.CONSTRUCTION_IMAGE, ScrUnitIds.ZERG_INFESTED_COMMAND_CENTER, constructionImage);
        }
    }
}
