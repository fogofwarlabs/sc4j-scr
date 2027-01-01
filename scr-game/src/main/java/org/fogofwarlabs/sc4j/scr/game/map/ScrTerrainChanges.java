package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.creep.CreepField;
import org.fogofwarlabs.sc4j.scr.game.path.PathPool;
import org.fogofwarlabs.sc4j.scr.game.path.PathSystem;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainContours;
import org.fogofwarlabs.sc4j.scr.game.unit.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Changes tiles of the map of a running game. The game continues as on a map that had the new tiles from the start, as far as its routines allow.
 * <p>
 * {@link #setTile} collects the new tiles and {@link #apply} applies them together; the last tile set at a position is the one applied. Applying
 * the changes:
 * <ul>
 * <li>replaces each changed tile ({@link GameMap#replaceTerrain}) with the terrain flags the map loader gives it (the tileset's walkability,
 * heights, sight blocking, buildability and creep bits, the bottom border rule), keeping the per-player visibility, the building occupancy and
 * the creep; a tile below creep keeps the creep and retains the new tile below it; the graphics cache of a tile without creep gets the new
 * tile's megatile;</li>
 * <li>builds the terrain contours and regions of the whole map again from the terrain without creep, through the loader's
 * {@link TerrainContours#create}, keeps the footprint controls of the previous contours, and makes every unit that follows a path search a
 * new one;</li>
 * <li>moves each ground unit that cannot stand on its new terrain to the nearest free walkable position, searched in growing rectangles
 * around it over the whole map ({@link UnitRelocation#displace(Unit, int, int, int, int)}), in the order of the unit list, and restarts the
 * current order of a moved completed unit whose order can be interrupted (the order's first state); the queued orders stay.</li>
 * </ul>
 * The computer players and the resource areas keep the regions the game started with ({@link PathSystem#getStartTerrainContours}).
 * <p>
 * The changes are part of the simulation: every machine and every replay of a game applies the same tiles at the same place of the same frame, such
 * as the frame start of a simulation plugin ({@link org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin}). Tiles that are set and not
 * applied yet are in no state hash, state snapshot or saved game of the game. A caller that keeps tiles over a frame writes and reads them with its
 * own state ({@link #writeSnapshot}, {@link #readSnapshot}).
 */
public final class ScrTerrainChanges implements SnapshotContributor {
    /**
     * The value of a tile without a change.
     */
    private static final int NO_CHANGE = -1;

    /**
     * Creates the map the loader builds contours from: the map's terrain without creep in the loaded size ({@link GameMap#getLoadedWidth}), its
     * expanded terrain flags with the bottom border rule and empty overlays.
     */
    private static @NotNull GameMap createLoadedMap(@NotNull GameMap map, @NotNull TerrainTileset terrain) {
        int[] tileIds = new int[map.getLoadedWidth() * map.getLoadedHeight()];

        for (int tileIndex = 0; tileIndex < tileIds.length; tileIndex++) {
            tileIds[tileIndex] = map.getTerrainTileId(tileIndex);
        }

        GameMap loaded = new GameMap(map.getLoadedWidth(), map.getLoadedHeight(), map.getTileset(), tileIds, terrain.expandTileFlags(tileIds));

        loaded.initializeTerrainBorders();
        loaded.initializeOverlayTiles();

        return loaded;
    }


    private final @NotNull Game game;

    private int @Nullable [] changedTiles;
    private int changeCount;

    /**
     * Creates a {@link ScrTerrainChanges} instance without changes.
     *
     * @param game the game whose map changes
     */
    public ScrTerrainChanges(@NotNull Game game) {
        this.game = game;

        this.changedTiles = null;
        this.changeCount  = 0;
    }

    /**
     * @return {@code true} if a tile is set that {@link #apply} did not apply yet, {@code false} otherwise
     */
    public boolean hasChanges() {
        return this.changeCount > 0;
    }

    /**
     * Returns the tile that a position of the map has after {@link #apply}: the tile that is set, otherwise the tile of the map, for a tile with
     * creep the tile retained below it.
     *
     * @param tileX the horizontal coordinate in tiles
     * @param tileY the vertical coordinate in tiles
     * @return the tile WORD, the CV5 group shifted left by {@code 4} plus the tile's index in the group
     * @throws IndexOutOfBoundsException if the coordinates are outside the map
     */
    public int getTile(int tileX, int tileY) {
        int tileIndex = this.toTileIndex(tileX, tileY);
        int[] changed = this.changedTiles;

        if (changed != null && changed[tileIndex] != NO_CHANGE) {
            return changed[tileIndex];
        }

        return this.game.getMap().getTerrainTileId(tileIndex);
    }

    private int toTileIndex(int tileX, int tileY) {
        GameMap map = this.game.getMap();

        if (tileX < 0 || tileX >= map.getWidth() || tileY < 0 || tileY >= map.getHeight()) {
            throw Exceptions.newIndexOutOfBoundsException("The tile {0}, {1} is outside the map.", tileX, tileY);
        }

        int tileIndex = tileY * map.getWidth() + tileX;

        if (tileIndex >= map.getStoredTileCount()) {
            throw Exceptions.newIndexOutOfBoundsException("The tile {0}, {1} is outside the tile arrays of the map.", tileX, tileY);
        }

        return tileIndex;
    }

    /**
     * @return an array for the changed tiles without a change, which has a place for every tile index of the map in any size ({@link GameMap#setSize})
     */
    private int @NotNull [] createChangedTiles() {
        int[] changed = new int[Math.max(this.game.getMap().getStoredTileCount(), GameMap.MAXIMUM_TILE_COUNT)];

        Arrays.fill(changed, NO_CHANGE);

        return changed;
    }


    /**
     * Sets the new tile of a position of the map, which {@link #apply} applies.
     *
     * @param tileX  the horizontal coordinate in tiles
     * @param tileY  the vertical coordinate in tiles
     * @param tileId the new tile WORD, the CV5 group shifted left by {@code 4} plus the tile's index in the group
     * @throws IndexOutOfBoundsException if the coordinates are outside the map
     * @throws IllegalArgumentException  if the tile WORD names no tile of the map's tileset ({@link TerrainTileset#hasTile})
     * @throws IllegalStateException     if the map has no expanded terrain flags or overlays, or the tileset cannot be loaded
     */
    public void setTile(int tileX, int tileY, int tileId) {
        int tileIndex = this.toTileIndex(tileX, tileY);
        GameMap map = this.game.getMap();

        if (!map.hasTileFlags() || !map.hasOverlayTiles()) {
            throw Exceptions.newIllegalStateException("The map tiles of a game without terrain flags do not change.");
        }

        if (!this.requireTileset().hasTile(tileId)) {
            throw Exceptions.newIllegalArgumentException("The tile {0} is not a tile of the tileset of the map.", tileId);
        }

        int[] changed = this.changedTiles;

        if (changed == null) {
            changed = this.createChangedTiles();

            this.changedTiles = changed;
        }

        if (changed[tileIndex] == NO_CHANGE) {
            this.changeCount++;
        }

        changed[tileIndex] = tileId;
    }

    /**
     * Applies the changes: the tiles, then the contours and regions of the whole map, the paths and the ground units on terrain that no longer
     * carries them. No change is left afterwards. Nothing happens without a change.
     *
     * @throws IllegalStateException         if the tileset cannot be loaded
     * @throws UnsupportedOperationException if the contours of the changed map cannot be built
     */
    public void apply() {
        int[] changed = this.changedTiles;

        if (changed == null || this.changeCount == 0) {
            return;
        }

        GameMap map = this.game.getMap();
        TerrainTileset terrain = this.requireTileset();

        this.replaceTiles(changed, map, terrain);

        this.changeCount = 0;

        PathSystem paths = this.game.getPathSystem();
        TerrainContours previous = paths.getTerrainContours();

        if (previous == null) {
            return;
        }

        TerrainContours contours = TerrainContours.create(createLoadedMap(map, terrain), terrain);

        contours.copyFootprintControls(previous);
        paths.replaceTerrainContours(contours);
        this.updateUnits();
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the tiles that are set and not applied yet.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        int[] changed = this.changedTiles;

        if (writer.writePresence(this.changeCount > 0 ? changed : null)) {
            writer.writeInts(changed);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads the tiles that are set and not applied yet.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.changedTiles = null;
        this.changeCount  = 0;

        if (!reader.readBoolean()) {
            return;
        }

        int[] changed = this.createChangedTiles();

        reader.readInts(changed);

        for (int tileId : changed) {
            if (tileId != NO_CHANGE) {
                this.changeCount++;
            }
        }

        this.changedTiles = changed;
    }

    private void replaceTiles(int @NotNull [] changed, @NotNull GameMap map, @NotNull TerrainTileset terrain) {
        CreepField creep = this.game.getCreepField();
        int[] tile = new int[1];

        for (int tileIndex = 0; tileIndex < changed.length; tileIndex++) {
            int tileId = changed[tileIndex];

            if (tileId == NO_CHANGE) {
                continue;
            }

            changed[tileIndex] = NO_CHANGE;
            tile[0]            = map.getTerrainTileId(tileIndex);

            int previousFlags = map.applyTerrainBorder(tileIndex, terrain.expandTileFlags(tile)[0]);

            tile[0] = tileId;

            int flags = map.applyTerrainBorder(tileIndex, terrain.expandTileFlags(tile)[0]);
            boolean underCreep = map.getOverlayTileId(tileIndex) != 0;

            map.replaceTerrain(tileIndex, tileId, previousFlags, flags);

            if (creep != null && !underCreep) {
                int graphicsCache = terrain.getMegatileId(tileId) | tileId & CreepField.GRAPHICS_REFRESH_FLAG;

                creep.updateGraphicsCache(tileIndex, graphicsCache);
            }
        }
    }

    /**
     * Makes every unit that follows a path search a new one, then moves the ground units that the terrain no longer carries, in the order of the
     * unit list, to the nearest free walkable position on the map, and restarts the interruptible current order of a moved completed unit.
     */
    private void updateUnits() {
        UnitPool pool = this.game.getUnitSystem().getUnitPool();

        if (pool == null) {
            return;
        }

        PathPool paths = this.game.getPathSystem().getPathPool();

        for (int poolIndex = pool.getFirstCreatedIndex(true); poolIndex != 0; poolIndex = pool.getNextCreatedIndex(poolIndex)) {
            Unit unit = pool.getUnit(poolIndex);

            if (paths != null && unit.getPathIndex() >= 0) {
                paths.setFlags(unit.getPathIndex(), paths.getFlags(unit.getPathIndex()) | PathPool.FLAG_NEW_MOVE_TARGET);
            }
        }

        ScrUnitTypeView units = this.game.requireGameData().getUnitTypes();
        List<Unit> displaced = new ArrayList<>();

        for (int poolIndex = pool.getFirstCreatedIndex(true); poolIndex != 0; poolIndex = pool.getNextCreatedIndex(poolIndex)) {
            Unit unit = pool.getUnit(poolIndex);

            if (this.isDisplaced(unit, units)) {
                displaced.add(unit);
            }
        }

        GameMap map = this.game.getMap();
        int right = map.getPixelWidth() - 1;
        int bottom = map.getPixelHeight() - 1;

        for (Unit unit : displaced) {
            if (this.game.getUnitRelocation().displace(unit, 0, 0, right, bottom) &&
                (unit.getStatus() & (UnitStatusFlags.COMPLETED | UnitStatusFlags.ORDER_NOT_INTERRUPTIBLE)) == UnitStatusFlags.COMPLETED) {
                unit.setPrimaryOrderState(0);
            }
        }
    }

    /**
     * Checks whether the terrain under a unit no longer carries it: a shown, living, non-building ground unit that is not a subunit, whose
     * placement the terrain refuses.
     */
    private boolean isDisplaced(@NotNull Unit unit, @NotNull ScrUnitTypeView units) {
        Sprite sprite = unit.getSpriteOrNull();

        if (sprite == null || (sprite.getFlags() & Sprite.FLAG_HIDDEN) != 0 || (unit.getStatus() & UnitStatusFlags.FLYING) != 0 ||
            unit.getPrimaryOrder() == ScrOrderIds.DIE || UnitQueries.isGroundedBuilding(unit) ||
            (units.getFlags(unit.getUnitId()) & UnitTypeFlags.SUBUNIT) != 0) {
            return false;
        }

        return !this.game.getUnitPositioning().isTerrainPlacementWalkable(unit.getUnitId(), sprite.getX(), sprite.getY());
    }

    private @NotNull TerrainTileset requireTileset() {
        try {
            return this.game.requireGameData().getTerrainTileset(this.game.getMap().getTileset());
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "The tileset of the map cannot be loaded.");
        }
    }
}
