package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.player.StartLocation;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the start screen of a game fills the saved screens of the local player.
 */
final class StartScreenUtilsTest {
    private static final int MAP_SIZE = 128;
    private static final int TILESET = 0;
    private static final int RANDOM_SEED = 1;

    private static final int PLAYER = 0;
    private static final int START_X = 60 * TerrainTileset.TILE_SIZE;
    private static final int START_Y = 70 * TerrainTileset.TILE_SIZE;

    @Test
    void place_start_screen_should_save_the_screen_in_every_slot() {
        Game game = Game.create(null, new GameMap(MAP_SIZE, MAP_SIZE, TILESET, new int[MAP_SIZE * MAP_SIZE]), RANDOM_SEED);
        GameContext context = game.getGameContext();
        LocalView view = game.getInterfaceLink().getLocalView();

        game.getPlayerTable().getStartLocations().add(new StartLocation(PLAYER, START_X, START_Y));

        Assertions.assertTrue(StartScreenUtils.placeStartScreen(game, PLAYER,
                                                                StartScreenUtils.DEFAULT_SCREEN_WIDTH, StartScreenUtils.DEFAULT_SCREEN_HEIGHT));
        Assertions.assertNotEquals(0, view.getScreenX());
        Assertions.assertNotEquals(0, view.getScreenY());

        for (int slot = 0; slot < GameContext.SAVED_SCREEN_COUNT; slot++) {
            Assertions.assertEquals(view.getScreenX(), context.getSavedScreenX(slot));
            Assertions.assertEquals(view.getScreenY(), context.getSavedScreenY(slot));
        }
    }
}
