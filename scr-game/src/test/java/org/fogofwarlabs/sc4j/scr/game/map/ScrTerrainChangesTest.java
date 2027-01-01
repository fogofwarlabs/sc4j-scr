package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.*;
import org.fogofwarlabs.sc4j.scr.game.test.*;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Checks that {@link ScrTerrainChanges} applies tile changes to the map of a live melee game with the terrain that follows them and moves ground
 * units off unwalkable tiles.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ScrTerrainChangesTest {
    /**
     * The installed two-player map, relative to the installation, and the lobby of the live game.
     */
    private static final @NotNull String MAP_PATH = "Maps/(2)Bottleneck.scm";
    private static final @NotNull String PLAYER_NAME = "tester";
    private static final @NotNull String HUMAN_RACE = "terran";
    private static final @NotNull String COMPUTER_RACE = "zerg";
    private static final int HUMAN_SLOT = 0;
    private static final int GAME_SEED = 0x2F6A11;

    /**
     * The frames the game runs before the Marine is created.
     */
    private static final int START_FRAMES = 8;
    /**
     * The distance of the Marine from the human's Command Center toward the map center, on each axis.
     */
    private static final int MARINE_DISTANCE = 160;
    /**
     * The tiles around the unit's tile on each side that become unwalkable.
     */
    private static final int BLOCK_RADIUS = 1;
    /**
     * The tiles around the unit's tile on each side that become unwalkable in an area wider than the default placement search.
     */
    private static final int WIDE_BLOCK_RADIUS = 4;
    private static final int STEPPED_FRAMES = 48;

    private static final int HALF_TILE = TerrainTileset.TILE_SIZE / 2;
    private static final int MAXIMUM_TILE_ID = 0xFFFF;
    private static final int TILES_PER_GROUP = 16;

    /**
     * Finds a tile of the map that is unwalkable, not partially walkable and unbuildable.
     */
    private static int findUnwalkableTile(@NotNull Game game) throws IOException {
        GameMap map = game.getMap();
        TerrainTileset terrain = game.requireGameData().getTerrainTileset(map.getTileset());

        for (int tileIndex = 0; tileIndex < map.getTileCount(); tileIndex++) {
            int tileId = map.getTerrainTileId(tileIndex);
            int flags = terrain.expandTileFlags(new int[]{tileId})[0];

            if ((flags & (MapTileFlags.WALKABLE | MapTileFlags.PARTIALLY_WALKABLE | MapTileFlags.HAS_CREEP)) == 0 &&
                (flags & MapTileFlags.UNBUILDABLE) != 0) {
                return tileId;
            }
        }

        return Assertions.fail("The map has no unwalkable tile.");
    }

    private static int findCreepTile(@NotNull GameMap map) {
        for (int tileIndex = 0; tileIndex < map.getTileCount(); tileIndex++) {
            if (map.getOverlayTileId(tileIndex) != 0) {
                return tileIndex;
            }
        }

        return Assertions.fail("The map has no creep.");
    }

    private static @NotNull Path getMap() {
        return ExternalInput.INSTALLATION.getPath().resolve(MAP_PATH);
    }

    private static @NotNull LiveGame createLive() throws IOException {
        return new LiveGame(MeleeGameSetup.load(LocalFile.of(getMap()), PLAYER_NAME, HUMAN_RACE, COMPUTER_RACE, HUMAN_SLOT, GameSpeed.FASTEST),
                            GAME_SEED);
    }

    /**
     * Starts the live game and runs its first frames.
     */
    private static @NotNull ReplayRuntime start(@NotNull GameData gameData, @NotNull LiveGame live) throws IOException {
        ReplayRuntime runtime = LiveMapGameScenario.startLive(gameData, live, getMap());

        for (int frame = 0; frame < START_FRAMES; frame++) {
            LiveMapGameScenario.stepFrame(runtime, live);
        }

        return runtime;
    }

    /**
     * Creates a Marine of the human player a little toward the map center from the human's Command Center.
     */
    private static @NotNull Unit createMarine(@NotNull ReplayRuntime runtime) {
        Game game = runtime.getGame();
        UnitPool pool = game.getUnitSystem().getUnitPool();
        Sprite center = null;

        Assertions.assertNotNull(pool);

        for (int poolIndex = pool.getFirstCreatedIndex(true); poolIndex != 0 && center == null; poolIndex = pool.getNextCreatedIndex(poolIndex)) {
            Unit unit = pool.getUnit(poolIndex);

            if (unit.getUnitId() == ScrUnitIds.TERRAN_COMMAND_CENTER && unit.getOwnerIndex() == HUMAN_SLOT) {
                center = unit.requireSprite();
            }
        }

        Assertions.assertNotNull(center, "the human has a Command Center");

        int directionX = center.getX() < game.getMap().getWidth() * TerrainTileset.TILE_SIZE / 2 ? 1 : -1;
        int directionY = center.getY() < game.getMap().getHeight() * TerrainTileset.TILE_SIZE / 2 ? 1 : -1;
        int positionX = center.getX() + MARINE_DISTANCE * directionX;
        int positionY = center.getY() + MARINE_DISTANCE * directionY;
        Unit[] created = new Unit[1];

        RunningGameScenario.runInCommandDispatch(runtime, () -> created[0] = RunningGameScenario.createUnit(game, ScrUnitIds.TERRAN_MARINE,
                                                                                                            positionX, positionY, HUMAN_SLOT));

        return created[0];
    }

    /**
     * Applies the changes inside a command dispatch of the game, as a frame start does.
     */
    private static void apply(@NotNull ReplayRuntime runtime, @NotNull ScrTerrainChanges changes) {
        RunningGameScenario.runInCommandDispatch(runtime, changes::apply);
    }

    /**
     * Blocks the tiles around a unit's tile with a tile.
     */
    private static void blockAround(@NotNull ScrTerrainChanges changes, @NotNull Unit unit, int tileId, int radius) {
        Sprite sprite = unit.requireSprite();
        int tileX = sprite.getX() / TerrainTileset.TILE_SIZE;
        int tileY = sprite.getY() / TerrainTileset.TILE_SIZE;

        for (int row = tileY - radius; row <= tileY + radius; row++) {
            for (int column = tileX - radius; column <= tileX + radius; column++) {
                changes.setTile(column, row, tileId);
            }
        }
    }

    /**
     * Runs the game with a Marine whose surrounding tiles become unwalkable, then some frames more.
     *
     * @return the state hash at the end
     */
    private static long runBlockedMarine(@NotNull GameData gameData) throws IOException {
        LiveGame live = createLive();
        ReplayRuntime runtime = start(gameData, live);
        Game game = runtime.getGame();
        ScrTerrainChanges changes = new ScrTerrainChanges(game);
        Unit marine = createMarine(runtime);

        blockAround(changes, marine, findUnwalkableTile(game), BLOCK_RADIUS);
        apply(runtime, changes);

        for (int frame = 0; frame < STEPPED_FRAMES; frame++) {
            LiveMapGameScenario.stepFrame(runtime, live);
        }

        return game.getEngineGame().computeStateHash();
    }


    @Test
    void apply_should_give_the_tiles_their_terrain_and_move_the_unit_off_them(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = start(resources.getGameData(), createLive());
        Game game = runtime.getGame();
        GameMap map = game.getMap();
        ScrTerrainChanges changes = new ScrTerrainChanges(game);
        Unit marine = createMarine(runtime);
        Sprite sprite = marine.requireSprite();
        int tileX = sprite.getX() / TerrainTileset.TILE_SIZE;
        int tileY = sprite.getY() / TerrainTileset.TILE_SIZE;
        int tileIndex = tileY * map.getWidth() + tileX;
        int centerX = tileX * TerrainTileset.TILE_SIZE + HALF_TILE;
        int centerY = tileY * TerrainTileset.TILE_SIZE + HALF_TILE;
        int previousTile = map.getTerrainTileId(tileIndex);
        int unwalkableTile = findUnwalkableTile(game);
        TerrainContours startContours = game.getPathSystem().requireTerrainContours();

        Assertions.assertNotEquals(previousTile, unwalkableTile);
        Assertions.assertNotEquals(TerrainRegions.BLOCKED_TERRAIN,
                                   startContours.getRegions().getTerrainType(TerrainRegionLookupUtils.lookup(startContours.getRegions(),
                                                                                                             centerX, centerY)));

        blockAround(changes, marine, unwalkableTile, BLOCK_RADIUS);

        Assertions.assertTrue(changes.hasChanges());
        Assertions.assertEquals(unwalkableTile, changes.getTile(tileX, tileY));
        Assertions.assertEquals(previousTile, map.getTerrainTileId(tileIndex), "the change is not applied yet");

        apply(runtime, changes);

        TerrainContours contours = game.getPathSystem().requireTerrainContours();

        Assertions.assertFalse(changes.hasChanges());
        Assertions.assertEquals(unwalkableTile, map.getTerrainTileId(tileIndex));
        Assertions.assertEquals(MapTileFlags.UNWALKABLE, map.getTileFlags(tileIndex) & (MapTileFlags.WALKABLE | MapTileFlags.UNWALKABLE));
        Assertions.assertFalse(game.getTerrain().isBuildable(tileX, tileY));
        Assertions.assertFalse(game.getTerrain().isWalkable(tileX * TerrainTileset.MINI_TILES_PER_ROW, tileY * TerrainTileset.MINI_TILES_PER_ROW));
        Assertions.assertNotSame(startContours, contours);
        Assertions.assertSame(startContours, game.getPathSystem().getStartTerrainContours(), "the computer players keep the start regions");
        Assertions.assertEquals(TerrainRegions.BLOCKED_TERRAIN,
                                contours.getRegions().getTerrainType(TerrainRegionLookupUtils.lookup(contours.getRegions(), centerX, centerY)));

        int movedTileX = sprite.getX() / TerrainTileset.TILE_SIZE;
        int movedTileY = sprite.getY() / TerrainTileset.TILE_SIZE;

        Assertions.assertTrue(Math.abs(movedTileX - tileX) > BLOCK_RADIUS || Math.abs(movedTileY - tileY) > BLOCK_RADIUS,
                              "the marine left the unwalkable tiles");
        Assertions.assertTrue(game.getUnitPositioning().isTerrainPlacementWalkable(marine.getUnitId(), sprite.getX(), sprite.getY()));
    }

    @Test
    void apply_should_move_a_unit_out_of_a_wide_area_and_start_its_order_again(@NotNull InstallationTestResources resources) throws IOException {
        LiveGame live = createLive();
        ReplayRuntime runtime = start(resources.getGameData(), live);
        Game game = runtime.getGame();
        ScrTerrainChanges changes = new ScrTerrainChanges(game);
        Unit marine = createMarine(runtime);
        Sprite sprite = marine.requireSprite();
        int targetX = game.getMap().getWidth() * TerrainTileset.TILE_SIZE / 2;
        int targetY = game.getMap().getHeight() * TerrainTileset.TILE_SIZE / 2;

        RunningGameScenario.runInCommandDispatch(runtime, () -> game.getOrders().issue(marine, ScrOrderIds.MOVE, null, targetX, targetY,
                                                                                       ScrUnitIds.NONE, false,
                                                                                       game.requireFrame().getInstructionLimit()));
        LiveMapGameScenario.stepFrame(runtime, live);

        int tileX = sprite.getX() / TerrainTileset.TILE_SIZE;
        int tileY = sprite.getY() / TerrainTileset.TILE_SIZE;

        Assertions.assertEquals(ScrOrderIds.MOVE, marine.getPrimaryOrder());
        Assertions.assertNotEquals(0, marine.getPrimaryOrderState(), "the order runs");

        blockAround(changes, marine, findUnwalkableTile(game), WIDE_BLOCK_RADIUS);
        apply(runtime, changes);

        int movedTileX = sprite.getX() / TerrainTileset.TILE_SIZE;
        int movedTileY = sprite.getY() / TerrainTileset.TILE_SIZE;

        Assertions.assertTrue(Math.abs(movedTileX - tileX) > WIDE_BLOCK_RADIUS || Math.abs(movedTileY - tileY) > WIDE_BLOCK_RADIUS,
                              "the marine left the unwalkable tiles");
        Assertions.assertTrue(game.getUnitPositioning().isTerrainPlacementWalkable(marine.getUnitId(), sprite.getX(), sprite.getY()));
        Assertions.assertEquals(ScrOrderIds.MOVE, marine.getPrimaryOrder(), "the marine keeps its order");
        Assertions.assertEquals(0, marine.getPrimaryOrderState(), "the order starts again");
        Assertions.assertEquals(targetX, (short) marine.getOrderTargetX());
        Assertions.assertEquals(targetY, (short) marine.getOrderTargetY());
    }

    @Test
    void apply_should_keep_the_creep_and_retain_the_new_tile_below_it(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = start(resources.getGameData(), createLive());
        Game game = runtime.getGame();
        GameMap map = game.getMap();
        ScrTerrainChanges changes = new ScrTerrainChanges(game);
        int tileIndex = findCreepTile(map);
        int creepTile = map.getTileId(tileIndex);
        int unwalkableTile = findUnwalkableTile(game);

        changes.setTile(tileIndex % map.getWidth(), tileIndex / map.getWidth(), unwalkableTile);
        apply(runtime, changes);

        Assertions.assertEquals(creepTile, map.getTileId(tileIndex));
        Assertions.assertNotEquals(0, map.getTileFlags(tileIndex) & MapTileFlags.HAS_CREEP);
        Assertions.assertEquals(unwalkableTile, map.getTerrainTileId(tileIndex));
    }

    @Test
    void apply_should_use_the_last_tile_of_a_position_and_start_empty_again(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = start(resources.getGameData(), createLive());
        Game game = runtime.getGame();
        GameMap map = game.getMap();
        ScrTerrainChanges changes = new ScrTerrainChanges(game);
        int previousTile = map.getTerrainTileId(0);
        int unwalkableTile = findUnwalkableTile(game);
        TerrainContours startContours = game.getPathSystem().requireTerrainContours();

        apply(runtime, changes);

        Assertions.assertSame(startContours, game.getPathSystem().requireTerrainContours(), "nothing happens without a change");

        changes.setTile(0, 0, previousTile);
        changes.setTile(0, 0, unwalkableTile);
        apply(runtime, changes);

        TerrainContours contours = game.getPathSystem().requireTerrainContours();

        Assertions.assertNotSame(startContours, contours);
        Assertions.assertEquals(unwalkableTile, map.getTerrainTileId(0));

        apply(runtime, changes);

        Assertions.assertSame(contours, game.getPathSystem().requireTerrainContours(), "the changes are applied once");
    }

    @Test
    void set_tile_should_take_positions_of_the_changed_map_size(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = start(resources.getGameData(), createLive());
        Game game = runtime.getGame();
        GameMap map = game.getMap();
        ScrTerrainChanges changes = new ScrTerrainChanges(game);
        int unwalkableTile = findUnwalkableTile(game);
        int width = map.getWidth() - 1;

        changes.setTile(0, 0, unwalkableTile);
        map.setSize(width, GameMap.MAXIMUM_DIMENSION * 2);
        changes.setTile(1, 1, unwalkableTile);

        Assertions.assertThrows(IndexOutOfBoundsException.class,
                                () -> changes.setTile(0, GameMap.MAXIMUM_TILE_COUNT / width + 1, unwalkableTile));

        apply(runtime, changes);

        Assertions.assertFalse(changes.hasChanges());
        Assertions.assertEquals(unwalkableTile, map.getTerrainTileId(0));
        Assertions.assertEquals(unwalkableTile, map.getTerrainTileId(width + 1));
    }

    @Test
    void read_snapshot_should_give_the_tiles_of_the_written_changes(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = start(resources.getGameData(), createLive());
        Game game = runtime.getGame();
        ScrTerrainChanges changes = new ScrTerrainChanges(game);
        ScrTerrainChanges read = new ScrTerrainChanges(game);
        int previousTile = game.getMap().getTerrainTileId(1);
        int unwalkableTile = findUnwalkableTile(game);

        changes.setTile(0, 0, unwalkableTile);
        read.setTile(1, 0, unwalkableTile);
        SystemSnapshotScenario.copySnapshot(changes, read);

        Assertions.assertTrue(read.hasChanges());
        Assertions.assertEquals(unwalkableTile, read.getTile(0, 0));
        Assertions.assertEquals(previousTile, read.getTile(1, 0), "the snapshot replaces the current changes");

        apply(runtime, read);

        Assertions.assertFalse(read.hasChanges());
        Assertions.assertEquals(unwalkableTile, game.getMap().getTerrainTileId(0));

        SystemSnapshotScenario.copySnapshot(read, changes);

        Assertions.assertFalse(changes.hasChanges());
    }

    @Test
    void the_same_tile_changes_give_the_same_state_in_two_runs(@NotNull InstallationTestResources resources) throws IOException {
        long first = runBlockedMarine(resources.getGameData());
        long second = runBlockedMarine(resources.getGameData());

        Assertions.assertEquals(first, second);
    }

    @Test
    void set_tile_should_refuse_positions_and_tiles_that_do_not_exist(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime runtime = start(resources.getGameData(), createLive());
        Game game = runtime.getGame();
        ScrTerrainChanges changes = new ScrTerrainChanges(game);
        int width = game.getMap().getWidth();
        int height = game.getMap().getHeight();
        int tile = game.getMap().getTerrainTileId(0);
        int firstMissingGroupTile = game.requireGameData().getTerrainTileset(game.getMap().getTileset()).getGroupCount() * TILES_PER_GROUP;

        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> changes.setTile(-1, 0, tile));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> changes.setTile(width, 0, tile));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> changes.setTile(0, height, tile));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> changes.getTile(0, height));
        Assertions.assertThrows(IllegalArgumentException.class, () -> changes.setTile(0, 0, MAXIMUM_TILE_ID + 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> changes.setTile(0, 0, firstMissingGroupTile));
        Assertions.assertThrows(IllegalArgumentException.class, () -> changes.setTile(0, 0, -1));
        Assertions.assertFalse(changes.hasChanges());
    }
}
