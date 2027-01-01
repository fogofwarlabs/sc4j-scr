package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.jetbrains.annotations.Nullable;

/**
 * A game plugin that replaces how the terrain of its game is drawn: the pictures of the megatiles in the SD and in the HD graphics, and the
 * brightness of the explored tiles that are not visible. The tiles, the flags and the vision of the simulation stay the same.
 * <p>
 * Several extensions: each method is called on the plugins in extension order until one returns an answer.
 */
public interface ScrTerrainPlugin extends ScrGamePlugin {
    /**
     * Finds the picture a terrain megatile draws instead of its installed one: {@value TerrainTileset#TILE_SIZE} by
     * {@value TerrainTileset#TILE_SIZE} palette indices, rows from the top. The same array is returned while the picture is unchanged.
     *
     * @param megatile the megatile index of a drawn tile
     * @return the palette indices, or {@code null} for the installed picture
     */
    default byte @Nullable [] findTerrainTile(int megatile) {
        return null;
    }

    /**
     * Finds the picture a terrain megatile draws instead of its installed one in the HD and HD2 graphics: a picture of any size, stretched over
     * the tile with linear filtering and drawn with its alpha over the installed HD tile, in place of the picture of {@link #findTerrainTile}. The
     * SD graphics keep {@link #findTerrainTile}. The same instance is returned while the picture is unchanged.
     *
     * @param megatile the megatile index of a drawn tile
     * @return the picture, or {@code null} for the picture of {@link #findTerrainTile} or the installed one
     */
    default @Nullable Picture findTerrainTilePicture(int megatile) {
        return null;
    }

    /**
     * Finds the fog level the world view draws explored tiles that are not visible at, in place of the native level, half of the visible level
     * ({@link GameContext#getVisibleFogLevel()}): {@code 0} draws them black as unexplored tiles, and the visible level draws them as visible
     * tiles. Only the world view changes: the tile flags, the vision, the minimap and the game state stay the same. The client reads the level
     * each drawn frame.
     *
     * @return the level, {@code 0} to {@code 255}, or {@code -1} for the native level
     */
    default int findExploredFogLevel() {
        return -1;
    }
}
