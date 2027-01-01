package org.fogofwarlabs.sc4j.scr.client.ui.minimap;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.client.ui.PlayerColorMode;
import org.fogofwarlabs.sc4j.scr.client.ui.PlayerColorUtils;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.data.color.NearestColor;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.SpriteIds;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffect;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffectPool;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.fogofwarlabs.sc4j.scr.render.OverlayPass;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/**
 * Builds minimap and map-preview pixels.
 * The game minimap of the HD graphics has renderer layers of several texels per tile: its terrain samples may be transferred from the previous
 * image, and its fog is a layer of black that is filtered linearly over the terrain.
 * The game minimap of the SD graphics has the texels of the bitmap: its terrain layer holds the fogged terrain, which is filled again for every
 * image, and it has no fog layer.
 * Dots are filled again for every image, and remembered buildings are drawn after live units.
 */
public final class MinimapImage {
    /**
     * The default {@code minimapResolution}.
     */
    public static final int DEFAULT_RESOLUTION = 2;
    /**
     * The default {@code minimapSampler}: the weighted minitile mean.
     */
    public static final int DEFAULT_SAMPLER = 2;

    /**
     * The terrain sampler that takes one pixel of the minitile.
     */
    private static final int SINGLE_PIXEL_SAMPLER = 0;
    /**
     * The terrain sampler that averages every pixel of the minitile.
     */
    private static final int AVERAGE_SAMPLER = 1;
    private static final int ENLARGED_BITMAP_SCALE = 2;
    private static final int REDUCED_BITMAP_DIVISOR = 2;
    private static final int VISIBLE_FOG_INDEX = 2;
    /**
     * The fog table index of an explored tile that is not visible.
     */
    private static final int EXPLORED_FOG_INDEX = 1;
    private static final int MEDIUM_RENDERER_SCALE = 2;
    private static final int MEDIUM_MINITILE_STEP = 2;
    private static final int CHANNEL_MASK = 0xFF;
    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;
    private static final int OPAQUE_ALPHA = (OverlayPass.OPAQUE_ALPHA & CHANNEL_MASK) << ALPHA_SHIFT;
    /**
     * The mask of the byte-sized placement sizes of {@code units.dat}.
     */
    private static final int PLACEMENT_SIZE_MASK = 0xFF;
    /**
     * The divisor of a placement box size that gives the distance from the building position to the box's first edge.
     */
    private static final int PLACEMENT_CENTER_DIVISOR = 2;
    /**
     * The offset of a texel center from its corner, in texels.
     */
    private static final float TEXEL_CENTER = 0.5f;
    /**
     * The width of a dot's border in dot pixels.
     */
    private static final float DOT_BORDER_WIDTH = 0.5f;

    private static final int SMALL_MAP_SIDE = 64;
    private static final int MEDIUM_MAP_SIDE = 96;
    private static final int STANDARD_MAP_SIDE = 128;
    private static final int LARGE_MAP_SIDE = 192;
    private static final int MAXIMUM_MAP_SIDE = 256;
    private static final int MAXIMUM_RENDERER_SCALE = 4;
    private static final int SMALL_MAP_RENDERER_FACTOR = 2;
    private static final int MAXIMUM_RESOLUTION = 2;
    private static final int MINITILE_PIXELS = TerrainTileset.MINI_TILE_SIZE * TerrainTileset.MINI_TILE_SIZE;
    private static final int SINGLE_SAMPLE_PIXEL = 55;
    private static final int WEIGHTED_SAME_TILE_LIMIT = 3;
    private static final int FALLBACK_TILE = 0x20;
    private static final int MINIMUM_DOT_SIZE = 2;
    private static final int MAXIMUM_BUILDING_DOT_SIZE = 4;
    /**
     * The sides of a dot that its border extends: left and right, or top and bottom.
     */
    private static final int BORDER_SIDES = 2;

    /**
     * The renderer's pixels per tile by {@code minimapResolution}.
     */
    private static final int @NotNull [] RESOLUTION_SCALES = {1, 2, 4};
    /**
     * The alphas of the black fog layer of an unexplored tile (in a replay or observer view {@code 0xDA}) and of an explored tile that is not
     * visible.
     */
    private static final int FOG_UNEXPLORED = 0xFF;
    private static final int FOG_UNEXPLORED_OBSERVER = 0xDA;
    private static final int FOG_EXPLORED = 0xAA;
    /**
     * The renderer's dot border colour: opaque black.
     */
    private static final int DOT_BORDER = 0xFF000000;

    /**
     * Weighted pixels of sampler {@code 2}: the pixel and weight pairs of the sampled minitile.
     */
    private static final int @NotNull [][] SAMPLER_OWN = {{46, 1}, {47, 2}, {54, 2}, {55, 4}, {62, 1}, {63, 2}};
    /**
     * The left column (rows {@code 5..7}) of the minitile to the right.
     */
    private static final int @NotNull [][] SAMPLER_RIGHT = {{40, 1}, {48, 2}, {56, 1}};

    /**
     * The colours of the minimap dots.
     */
    private static final @NotNull NearestColor OWN_UNIT_COLOR = NearestColor.GREEN;
    private static final @NotNull NearestColor RESOURCE_COLOR = NearestColor.CYAN;
    private static final @NotNull NearestColor ALLY_COLOR = NearestColor.YELLOW;
    private static final @NotNull NearestColor ENEMY_COLOR = NearestColor.RED;
    /**
     * The colour of preview dots of other owners.
     */
    private static final @NotNull NearestColor PREVIEW_OTHER_COLOR = NearestColor.BLUE;

    /**
     * Creates a {@link MinimapImage} instance whose bitmap dimensions, divisor and zoom follow the longer map side. The bitmap holds at least one
     * dot of the smallest size.
     *
     * @param mapWidth  the map width in tiles
     * @param mapHeight the map height in tiles
     * @param scale     the renderer's pixels per tile
     * @param bitmap    whether the layers have the texels of the bitmap instead of the renderer's
     * @return the created {@link MinimapImage} instance
     */
    private static @NotNull MinimapImage createImage(int mapWidth, int mapHeight, int scale, boolean bitmap) {
        int longer = Math.max(mapWidth, mapHeight);

        if (longer == SMALL_MAP_SIDE) {
            return new MinimapImage(mapWidth, mapHeight, ENLARGED_BITMAP_SCALE * mapWidth, ENLARGED_BITMAP_SCALE * mapHeight, 1, 1, scale, bitmap);
        }

        if (longer == MEDIUM_MAP_SIDE || longer == STANDARD_MAP_SIDE) {
            return new MinimapImage(mapWidth, mapHeight, Math.max(mapWidth, MINIMUM_DOT_SIZE), Math.max(mapHeight, MINIMUM_DOT_SIZE), 1, 0, scale, bitmap);
        }

        if (longer == LARGE_MAP_SIDE || longer == MAXIMUM_MAP_SIDE) {
            return new MinimapImage(mapWidth, mapHeight,
                                    Math.max(mapWidth / REDUCED_BITMAP_DIVISOR, MINIMUM_DOT_SIZE),
                                    Math.max(mapHeight / REDUCED_BITMAP_DIVISOR, MINIMUM_DOT_SIZE),
                                    REDUCED_BITMAP_DIVISOR, 0, scale, bitmap);
        }

        if (longer < SMALL_MAP_SIDE) {
            return new MinimapImage(mapWidth, mapHeight, SMALL_MAP_SIDE, SMALL_MAP_SIDE, 1, 1, scale, bitmap);
        }

        if (longer < STANDARD_MAP_SIDE) {
            return new MinimapImage(mapWidth, mapHeight, STANDARD_MAP_SIDE, STANDARD_MAP_SIDE, 1, 0, scale, bitmap);
        }

        return new MinimapImage(mapWidth, mapHeight, STANDARD_MAP_SIDE, STANDARD_MAP_SIDE, REDUCED_BITMAP_DIVISOR, 0, scale, bitmap);
    }

    /**
     * Returns the renderer scale of the minimap: {@code {1,2,4}[resolution]}, doubled (at most {@code 4}) when the longer map side is {@code 64}
     * tiles or less.
     *
     * @param mapWidth   the map width in tiles
     * @param mapHeight  the map height in tiles
     * @param resolution the {@code minimapResolution} setting from {@code 0} through {@code 2}
     * @return the pixels per tile
     */
    public static int getRendererScale(int mapWidth, int mapHeight, int resolution) {
        int scale = RESOLUTION_SCALES[Math.clamp(resolution, 0, MAXIMUM_RESOLUTION)];

        return Math.max(mapWidth, mapHeight) <= SMALL_MAP_SIDE ? Math.min(SMALL_MAP_RENDERER_FACTOR * scale, MAXIMUM_RENDERER_SCALE) : scale;
    }

    /**
     * Tests whether the players of a replay or observer view have not explored some tile of a remembered building's placement box. A revealed map
     * has no unexplored tile, and tiles outside the map do not count.
     *
     * @param map    the map with tile flags
     * @param units  the unit type definitions
     * @param type   the unit type of the remembered building
     * @param sprite the image of the remembered building
     * @param vision the vision of the local view
     * @return {@code true} if a placement-box tile is unexplored, {@code false} otherwise
     */
    private static boolean hasUnexploredTile(@NotNull GameMap map,
                                             @NotNull ScrUnitTypeView units,
                                             int type,
                                             @NotNull Sprite sprite,
                                             @NotNull LocalVision vision) {
        if (vision.isRevealed()) {
            return false;
        }

        int viewMask = vision.getViewMask();
        int width = (short) units.getPlacementWidth(type);
        int height = (short) units.getPlacementHeight(type);
        int left = ((short) sprite.getX() - width / PLACEMENT_CENTER_DIVISOR) / TerrainTileset.TILE_SIZE;
        int top = ((short) sprite.getY() - height / PLACEMENT_CENTER_DIVISOR) / TerrainTileset.TILE_SIZE;
        int right = Math.min(map.getWidth(), left + (width + TerrainTileset.TILE_SIZE - 1) / TerrainTileset.TILE_SIZE);
        int bottom = Math.min(map.getHeight(), top + (height + TerrainTileset.TILE_SIZE - 1) / TerrainTileset.TILE_SIZE);

        for (int row = Math.max(0, top); row < bottom; row++) {
            for (int column = Math.max(0, left); column < right; column++) {
                int notExplored = map.getTileFlags(row * map.getWidth() + column) >>> MapTileFlags.NOT_EXPLORED_SHIFT;

                if ((~notExplored & viewMask) == 0) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Creates a {@link MinimapImage} instance of the layered game minimap, transferring compatible terrain and dot buffers from the previous image.
     * Live units are drawn before remembered buildings.
     *
     * @param view        the game view, whose local vision ({@link LocalVision}) chooses the players shown
     * @param assets      the tileset interface assets
     * @param localPlayer the local player, whose own units a game draws last
     * @param showTerrain whether terrain and fog are drawn; Tab turns them off and leaves only the dots
     * @return the created {@link MinimapImage} instance
     */
    public static @NotNull MinimapImage build(@NotNull ScrGameView view, @NotNull InterfaceAssets assets, int localPlayer, boolean showTerrain) {
        return build(view, assets, localPlayer, showTerrain, PlayerColorMode.PLAYER_COLORS, new HashMap<>(), false, null);
    }

    /**
     * Creates a {@link MinimapImage} instance of the layered game minimap, transferring compatible terrain and dot buffers from the previous image.
     * Live units are drawn before remembered buildings.
     *
     * @param view        the game view, whose local vision ({@link LocalVision}) chooses the players shown
     * @param assets      the tileset interface assets
     * @param localPlayer the local player, whose own units a game draws last
     * @param showTerrain whether terrain and fog are drawn
     * @param colorMode   the player colour mode ({@link PlayerColorMode#getMode})
     * @param blinks      the blinking units by pool slot: a count and a palette index; each dot pass decrements the count and removes finished entries
     * @param blinkPhase  whether the {@code 200} ms blink phase is on
     * @param previous    the previous image of the same view, whose terrain samples are kept for unchanged tiles, or {@code null}
     * @return the created {@link MinimapImage} instance
     */
    public static @NotNull MinimapImage build(@NotNull ScrGameView view,
                                              @NotNull InterfaceAssets assets,
                                              int localPlayer,
                                              boolean showTerrain,
                                              int colorMode,
                                              @NotNull Map<Integer, int[]> blinks, boolean blinkPhase,
                                              @Nullable MinimapImage previous) {
        GameMap map = view.getMap();
        LocalVision vision = view.getLocalVision();
        boolean replayOrObserver = vision.isReplayOrObserver();
        int mapWidth = view.getShownMapWidth();
        int mapHeight = view.getShownMapHeight();
        int scale = getRendererScale(mapWidth, mapHeight, DEFAULT_RESOLUTION);
        MinimapImage image = createImage(mapWidth, mapHeight, scale, !assets.getAssetSet().isHd());

        image.colorMode   = colorMode;
        image.blinks      = blinks;
        image.blinkPhase  = blinkPhase;
        image.localPlayer = localPlayer;

        boolean sameCanvas = previous != null && previous.bitmap == image.bitmap && previous.scale == image.scale &&
                             previous.mapWidth == image.mapWidth && previous.mapHeight == image.mapHeight;

        // The renderer clears its dot layer and refills it on every refresh; the canvas of the previous image passes to the new image.
        if (sameCanvas && previous.dotLayer != null) {
            image.dotLayer    = previous.dotLayer;
            previous.dotLayer = null;

            // Only the rows the previous pass drew hold dots; they are cleared, and uploaded with this pass's rows.
            if (previous.dotTop <= previous.dotBottom) {
                Arrays.fill(image.dotLayer, previous.dotTop * image.textureWidth, (previous.dotBottom + 1) * image.textureWidth, 0);
            }

            image.clearedTop    = previous.dotTop;
            image.clearedBottom = previous.dotBottom;
        } else {
            image.dotLayer      = new int[image.textureWidth * image.textureHeight];
            image.clearedTop    = 0;
            image.clearedBottom = image.textureHeight - 1;
        }

        // The terrain and creep layers keep their texels while the terrain is not dirty; the fog layer (one texel per tile) and the fogged
        // terrain of the bitmap are filled again on every refresh.
        if (showTerrain && image.bitmap) {
            image.updateFoggedTerrain(view, assets, vision, sameCanvas ? previous : null);
        } else if (showTerrain) {
            image.updateTerrain(view, assets, previous);

            int[] fog = sameCanvas && previous.fogLayer != null ? previous.fogLayer : new int[mapWidth * mapHeight];
            int viewMask = vision.getViewMask();
            boolean revealed = replayOrObserver && vision.isRevealed();
            int unexplored = replayOrObserver ? FOG_UNEXPLORED_OBSERVER : FOG_UNEXPLORED;

            for (int tile = 0; tile < fog.length; tile++) {
                int flags = map.hasTileFlags() ? map.getTileFlags(view.getMapTileIndex(tile)) : 0;
                int index = getFogIndex(flags, replayOrObserver, viewMask, revealed);

                fog[tile] = (index >= VISIBLE_FOG_INDEX ? 0 : index == EXPLORED_FOG_INDEX ? FOG_EXPLORED : unexplored) << ALPHA_SHIFT;
            }

            image.fogLayer = fog;
        } else if (sameCanvas && previous.terrainLayer != null && previous.terrainAssets == assets) {
            // Tab hides the terrain layers without dropping them.
            image.terrainLayer  = previous.terrainLayer;
            image.baseTiles     = previous.baseTiles;
            image.liveTiles     = previous.liveTiles;
            image.terrainAssets = previous.terrainAssets;

            image.terrainPalette       = previous.terrainPalette;
            image.terrainPaletteChange = previous.terrainPaletteChange;

            previous.terrainLayer = null;
        }

        if (previous != null) {
            previous.fogLayer = null;
        }

        image.terrainShown = showTerrain;

        image.drawDots(view, assets, vision, localPlayer);
        image.drawRememberedBuildings(view, assets, vision);

        return image;
    }

    /**
     * Creates a {@link MinimapImage} instance of an opaque map preview, {@link #getTextureWidth} by {@link #getTextureHeight}, using terrain
     * sampler {@code 0} without colour remapping. Invalid tile groups use the fallback tile.
     * <p>
     * A preview needs a longer map side of {@code 64}, {@code 96}, {@code 128}, {@code 192} or {@code 256} tiles.
     *
     * @param mapWidth  the map width in tiles
     * @param mapHeight the map height in tiles
     * @param tileIds   the raw {@code MTXM} tile words, row-major, {@code mapWidth * mapHeight} of them
     * @param units     the preview units of the map-list reader
     * @param unitTypes {@code units.dat}, for the placement boxes
     * @param assets    the interface assets of the map's tileset
     * @return the created {@link MinimapImage} instance, or {@code null} for an unsupported map size
     */
    public static @Nullable MinimapImage buildPreview(int mapWidth, int mapHeight,
                                                      short @NotNull [] tileIds,
                                                      @NotNull List<MinimapPreviewUnit> units,
                                                      @NotNull ScrUnitTypeView unitTypes,
                                                      @NotNull InterfaceAssets assets) {
        int longer = Math.max(mapWidth, mapHeight);

        if (longer != SMALL_MAP_SIDE && longer != MEDIUM_MAP_SIDE && longer != STANDARD_MAP_SIDE && longer != LARGE_MAP_SIDE &&
            longer != MAXIMUM_MAP_SIDE) {
            return null;
        }

        MinimapImage image = createImage(mapWidth, mapHeight, longer > STANDARD_MAP_SIDE ? MEDIUM_RENDERER_SCALE : MAXIMUM_RENDERER_SCALE, false);

        image.dotLayer = new int[image.textureWidth * image.textureHeight];

        int groups = assets.getTileGroupCount();
        int[] tiles = new int[mapWidth * mapHeight];

        for (int tile = 0; tile < tiles.length && tile < tileIds.length; tile++) {
            int word = Short.toUnsignedInt(tileIds[tile]);

            tiles[tile] = TerrainTileset.getGroupIndex(word) >= groups ? FALLBACK_TILE : word;
        }

        int[] terrain = image.createTerrainCanvas(assets, tiles, null, SINGLE_PIXEL_SAMPLER, false);

        for (MinimapPreviewUnit unit : units) {
            int type = unit.getType();
            int color;

            if (unitTypes.isMineralField(type) || type == ScrUnitIds.RESOURCE_VESPENE_GEYSER) {
                color = assets.getColorTables().getNearestColor(RESOURCE_COLOR);
            } else if (unit.getOwner() < PlayerTable.PLAYER_SLOTS) {
                color = assets.getPaletteColor(assets.getMinimapPlayerIndex(unit.getOwner()));
            } else {
                color = assets.getColorTables().getNearestColor(PREVIEW_OTHER_COLOR);
            }

            image.drawRectangle(unit.getX(), unit.getY(), unitTypes, type, true, color);
        }

        image.rgba = new byte[image.textureWidth * image.textureHeight * OverlayPass.RGBA_BYTES];

        image.composeLayers(terrain, null);

        return image;
    }

    /**
     * Computes the fog table index {@code visible * 2 | explored} of a tile. A game sees a tile that every player of the view mask sees and has
     * explored one that every such player explored; a replay or observer view sees a tile that a player of the view mask sees, has explored one that
     * such a player explored, and sees every tile while the map is revealed.
     *
     * @param flags            the tile flags: a bit for each player that does not see the tile, and above it for each that has not explored it
     * @param replayOrObserver whether the view is a replay or an observer view
     * @param viewMask         the players whose vision the view shows ({@link LocalVision#getViewMask})
     * @param revealed         whether the replay reveals the entire map
     * @return the fog table index
     */
    private static int getFogIndex(int flags, boolean replayOrObserver, int viewMask, boolean revealed) {
        if (!replayOrObserver) {
            return ((flags & viewMask) == 0 ? VISIBLE_FOG_INDEX : 0) | ((flags & viewMask << Byte.SIZE) == 0 ? EXPLORED_FOG_INDEX : 0);
        }

        if (revealed) {
            return VISIBLE_FOG_INDEX;
        }

        if ((~flags & viewMask << Byte.SIZE) == 0) {
            return 0;
        }

        return (~flags & viewMask) != 0 ? VISIBLE_FOG_INDEX : EXPLORED_FOG_INDEX;
    }

    /**
     * Samples one terrain colour using a single pixel, an unweighted minitile mean or the weighted pixel tables.
     * The weighted sampler takes its neighboring samples from the next minitile for minitiles below {@code 3}, otherwise from the megatile to the
     * right, and truncates channel averages.
     *
     * @param assets   the tileset interface assets
     * @param sampler  the terrain sampling mode
     * @param remap    whether palette indices are remapped
     * @param megatile the megatile of the sampled tile
     * @param right    the megatile of the tile to the right, or {@code 0}
     * @param minitile the sampled minitile of the megatile
     * @return the packed opaque {@code 0xAARRGGBB} colour
     */
    private static int sampleTerrainColor(@NotNull InterfaceAssets assets, int sampler, boolean remap, int megatile, int right, int minitile) {
        if (sampler == SINGLE_PIXEL_SAMPLER) {
            return getPaletteColor(assets, remap, assets.getMinitilePixel(megatile, minitile, SINGLE_SAMPLE_PIXEL));
        }

        int red = 0;
        int green = 0;
        int blue = 0;
        int weight = 0;

        if (sampler == AVERAGE_SAMPLER) {
            for (int pixel = 0; pixel < MINITILE_PIXELS; pixel++) {
                int color = getPaletteColor(assets, remap, assets.getMinitilePixel(megatile, minitile, pixel));

                red += color >>> RED_SHIFT & CHANNEL_MASK;
                green += color >>> GREEN_SHIFT & CHANNEL_MASK;
                blue += color & CHANNEL_MASK;
            }

            return (red / MINITILE_PIXELS) << RED_SHIFT | (green / MINITILE_PIXELS) << GREEN_SHIFT | blue / MINITILE_PIXELS | OPAQUE_ALPHA;
        }

        for (int[] entry : SAMPLER_OWN) {
            int color = getPaletteColor(assets, remap, assets.getMinitilePixel(megatile, minitile, entry[0]));

            red += (color >>> RED_SHIFT & CHANNEL_MASK) * entry[1];
            green += (color >>> GREEN_SHIFT & CHANNEL_MASK) * entry[1];
            blue += (color & CHANNEL_MASK) * entry[1];
            weight += entry[1];
        }

        int neighbor = minitile < WEIGHTED_SAME_TILE_LIMIT ? megatile : right;
        int neighborMinitile = minitile < WEIGHTED_SAME_TILE_LIMIT ? minitile + 1 : minitile - WEIGHTED_SAME_TILE_LIMIT;

        if (minitile < WEIGHTED_SAME_TILE_LIMIT || right != 0) {
            for (int[] entry : SAMPLER_RIGHT) {
                int color = getPaletteColor(assets, remap, assets.getMinitilePixel(neighbor, neighborMinitile, entry[0]));

                red += (color >>> RED_SHIFT & CHANNEL_MASK) * entry[1];
                green += (color >>> GREEN_SHIFT & CHANNEL_MASK) * entry[1];
                blue += (color & CHANNEL_MASK) * entry[1];
                weight += entry[1];
            }
        }

        return (red / weight) << RED_SHIFT | (green / weight) << GREEN_SHIFT | blue / weight | OPAQUE_ALPHA;
    }

    /**
     * Gets a palette colour after an optional minimap remap.
     *
     * @param assets the tileset interface assets
     * @param remap  whether palette indices are remapped
     * @param index  the palette or storage index
     * @return the palette colour packed {@code 0xAARRGGBB}
     */
    private static int getPaletteColor(@NotNull InterfaceAssets assets, boolean remap, int index) {
        return toArgb(assets.getPaletteColor(remap ? assets.getMinimapRemapIndex(index) : index));
    }

    /**
     * Moves the alpha of a packed colour from the low byte to the high byte.
     *
     * @param rgba the colour packed {@code 0xRRGGBBAA}
     * @return the colour packed {@code 0xAARRGGBB}
     */
    private static int toArgb(int rgba) {
        return Integer.rotateRight(rgba, Byte.SIZE);
    }

    /**
     * Returns the team colour in {@link PlayerColorMode#ALLY_COLORS}, otherwise the colour the player is shown in
     * ({@link PlayerColorUtils#getPlayerColor}).
     *
     * @param view      the game view
     * @param assets    the tileset interface assets
     * @param player    the player slot
     * @param colorMode the player colour mode ({@link PlayerColorMode#getMode})
     * @return the packed {@code 0xRRGGBBAA} colour
     */
    public static int getPlayerColor(@NotNull ScrGameView view, @NotNull InterfaceAssets assets, int player, int colorMode) {
        if (colorMode == PlayerColorMode.ALLY_COLORS) {
            return PlayerColorUtils.getTeamColor(player < PlayerTable.PLAYER_SLOTS ? view.getPlayerTable().getPlayer(player) : null);
        }

        return PlayerColorUtils.getPlayerColor(view.getPlayerTable(), assets, player);
    }

    /**
     * Writes a packed {@code 0xAARRGGBB} colour as four RGBA bytes.
     *
     * @param rgba   the RGBA bytes
     * @param offset the offset of the pixel's first byte
     * @param color  the packed colour
     */
    private static void writeRgba(byte @NotNull [] rgba, int offset, int color) {
        rgba[offset]                          = (byte) (color >>> RED_SHIFT);
        rgba[offset + OverlayPass.RGBA_GREEN] = (byte) (color >>> GREEN_SHIFT);
        rgba[offset + OverlayPass.RGBA_BLUE]  = (byte) color;
        rgba[offset + OverlayPass.RGBA_ALPHA] = (byte) (color >>> ALPHA_SHIFT);
    }


    private final int mapWidth;
    private final int mapHeight;

    private final int width;
    private final int height;
    private final int divisor;
    private final int zoom;

    private final int scale;
    /**
     * Whether the layers have the texels of the bitmap, with the fog drawn into the terrain.
     */
    private final boolean bitmap;
    private final int textureWidth;
    private final int textureHeight;

    private byte @Nullable [] rgba;

    private int @Nullable [] dotLayer;
    /**
     * The canvas rows this pass drew dots in ({@code dotTop > dotBottom}: none).
     */
    private int dotTop;
    private int dotBottom;
    /**
     * The canvas rows cleared from the previous pass ({@code clearedTop > clearedBottom}: none).
     */
    private int clearedTop;
    private int clearedBottom;

    private int @Nullable [] terrainLayer;
    /**
     * Whether {@link #terrainLayer} was sampled again for this image (new or changed tiles).
     */
    private boolean terrainChanged;
    /**
     * The fog layer: one texel per tile, black with the tile's fog alpha, or {@code null} without terrain or with the fog in the terrain.
     */
    private int @Nullable [] fogLayer;
    /**
     * Whether the terrain and fog are drawn (Tab turns them off).
     */
    private boolean terrainShown;

    private int @Nullable [] baseTiles;
    private int @Nullable [] liveTiles;
    private @Nullable InterfaceAssets terrainAssets;
    /**
     * The colours {@link #terrainLayer} was sampled in.
     */
    private @Nullable ColorTables terrainPalette;
    /**
     * The change count of the palette when {@link #terrainLayer} was sampled.
     */
    private long terrainPaletteChange;

    private int colorMode;
    private @NotNull Map<Integer, int[]> blinks;
    private boolean blinkPhase;
    private int localPlayer;

    /**
     * The nearest palette colours of the own-unit and resource dots of the current pass.
     */
    private int ownUnitColor;
    private int resourceColor;

    /**
     * Creates a {@link MinimapImage} instance with its bitmap dimensions and empty renderer layers.
     *
     * @param mapWidth  the map width in tiles
     * @param mapHeight the map height in tiles
     * @param width     the bitmap width
     * @param height    the bitmap height
     * @param divisor   the bitmap reduction divisor
     * @param zoom      the bitmap zoom shift
     * @param scale     the renderer pixels per tile
     * @param bitmap    whether the layers have the texels of the bitmap instead of the renderer's
     */
    private MinimapImage(int mapWidth, int mapHeight, int width, int height, int divisor, int zoom, int scale, boolean bitmap) {
        this.mapWidth  = mapWidth;
        this.mapHeight = mapHeight;

        this.width   = width;
        this.height  = height;
        this.divisor = divisor;
        this.zoom    = zoom;

        this.scale         = scale;
        this.bitmap        = bitmap;
        this.textureWidth  = bitmap ? width : mapWidth * scale;
        this.textureHeight = bitmap ? height : mapHeight * scale;

        this.rgba = null;

        this.dotLayer      = null;
        this.dotTop        = Integer.MAX_VALUE;
        this.dotBottom     = -1;
        this.clearedTop    = Integer.MAX_VALUE;
        this.clearedBottom = -1;

        this.terrainLayer   = null;
        this.terrainChanged = false;
        this.fogLayer       = null;
        this.terrainShown   = false;

        this.baseTiles     = null;
        this.liveTiles     = null;
        this.terrainAssets = null;

        this.terrainPalette       = null;
        this.terrainPaletteChange = 0;

        this.colorMode   = PlayerColorMode.PLAYER_COLORS;
        this.blinks      = new HashMap<>();
        this.blinkPhase  = false;
        this.localPlayer = 0;

        this.ownUnitColor  = 0;
        this.resourceColor = 0;
    }

    /**
     * @return the bitmap width in pixels
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the bitmap height in pixels
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the bitmap reduction divisor
     */
    public int getDivisor() {
        return this.divisor;
    }

    /**
     * @return the bitmap zoom shift
     */
    public int getZoom() {
        return this.zoom;
    }

    /**
     * @return map pixels per minimap pixel: {@code (32 * divisor) >> zoom}
     */
    public int getMapPixelsPerPixel() {
        return (TerrainTileset.TILE_SIZE * this.divisor) >> this.zoom;
    }

    /**
     * @return the RGBA texture pixels ({@link #getTextureWidth()} by {@link #getTextureHeight()}), drawn stretched into the bitmap box
     */
    public byte @NotNull [] getRgba() {
        if (this.rgba == null) {
            // The layers stay apart (drawn by the GPU); the composed image is built on demand.
            this.rgba = new byte[this.textureWidth * this.textureHeight * OverlayPass.RGBA_BYTES];

            this.composeLayers(this.terrainShown ? this.terrainLayer : null, this.fogLayer);
        }

        return this.rgba;
    }

    /**
     * @return the terrain layer (with creep, and with the fog in the SD graphics): the canvas texels as {@code 0xAARRGGBB}, or {@code null} while the terrain is hidden or without a terrain layer
     */
    public int @Nullable [] getTerrainLayer() {
        return this.terrainShown ? this.terrainLayer : null;
    }

    /**
     * @return {@code true} if the terrain layer was sampled again for this image, so that its texture needs an upload, {@code false} otherwise
     */
    public boolean isTerrainChanged() {
        return this.terrainChanged;
    }

    /**
     * Returns the fog layer of the HD graphics: {@link #getMapWidth} by {@link #getMapHeight} texels of black with the fog alpha, as
     * {@code 0xAARRGGBB}, filtered linearly when drawn.
     *
     * @return the fog layer, or {@code null} while the terrain is hidden and in the SD graphics
     */
    public int @Nullable [] getFogLayer() {
        return this.terrainShown ? this.fogLayer : null;
    }

    /**
     * @return the dot layer: the canvas texels as {@code 0xAARRGGBB}, {@code 0} where no dot is, or {@code null} once a later image took the layer over
     */
    public int @Nullable [] getDotLayer() {
        return this.dotLayer;
    }

    /**
     * @return the first canvas row of the dot layer that changed since the previous image (rows drawn now or cleared from it), or {@code -1} when none changed
     */
    public int getChangedDotTop() {
        int top = Math.min(this.dotTop, this.clearedTop);

        return top == Integer.MAX_VALUE ? -1 : top;
    }

    /**
     * @return the last canvas row of the dot layer that changed since the previous image, or {@code -1}
     */
    public int getChangedDotBottom() {
        return Math.max(this.dotBottom, this.clearedBottom);
    }

    /**
     * @return the map width in tiles
     */
    public int getMapWidth() {
        return this.mapWidth;
    }

    /**
     * @return the map height in tiles
     */
    public int getMapHeight() {
        return this.mapHeight;
    }

    /**
     * @return the texture width: {@code mapWidth * scale}, or the bitmap width in the SD graphics
     */
    public int getTextureWidth() {
        return this.textureWidth;
    }

    /**
     * @return the texture height: {@code mapHeight * scale}, or the bitmap height in the SD graphics
     */
    public int getTextureHeight() {
        return this.textureHeight;
    }

    /**
     * @return the renderer's pixels per tile, which the SD graphics do not use
     */
    public int getScale() {
        return this.scale;
    }


    /**
     * Converts a map tile coordinate to a bitmap coordinate: {@code (tile << zoom) / divisor}.
     *
     * @param tiles the tile coordinate or extent
     * @return the bitmap coordinate
     */
    public int toBitmap(int tiles) {
        return (tiles << this.zoom) / this.divisor;
    }

    /**
     * Fills the terrain layer of the bitmap with the fogged terrain, in the previous terrain storage if there is one. A texel shows one pixel of a
     * minitile of the live tile, remapped to a palette index without a colour cycle. An unexplored tile shows the palette colour nearest to black, an
     * explored tile that is not visible the darkened index ({@link InterfaceAssets#getMinimapFogIndex}). Texels outside the map stay empty.
     *
     * @param view     the game view, whose map's tile flags hold the fog of the tiles of its terrain
     * @param assets   the tileset assets
     * @param vision   the vision of the local view
     * @param previous the previous image of the same canvas, or {@code null}
     */
    private void updateFoggedTerrain(@NotNull ScrGameView view, @NotNull InterfaceAssets assets, @NotNull LocalVision vision,
                                     @Nullable MinimapImage previous) {
        GameMap map = view.getMap();
        IntUnaryOperator tileIds = view.createTileReader();
        int[] terrain;

        if (previous != null && previous.terrainLayer != null) {
            terrain               = previous.terrainLayer;
            previous.terrainLayer = null;
        } else {
            terrain = new int[this.textureWidth * this.textureHeight];
        }

        boolean replayOrObserver = vision.isReplayOrObserver();
        int viewMask = vision.getViewMask();
        boolean revealed = replayOrObserver && vision.isRevealed();
        int unexplored = toArgb(assets.getColorTables().getNearestColor(NearestColor.BLACK));
        int columns = Math.min(this.toBitmap(this.mapWidth), this.width);
        int rows = Math.min(this.toBitmap(this.mapHeight), this.height);
        int minitileMask = (1 << this.zoom) - 1;

        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) {
                int tile = (y * this.divisor >> this.zoom) * this.mapWidth + (x * this.divisor >> this.zoom);
                int flags = map.hasTileFlags() ? map.getTileFlags(view.getMapTileIndex(tile)) : 0;
                int fogIndex = getFogIndex(flags, replayOrObserver, viewMask, revealed);
                int color = unexplored;

                if (fogIndex != 0) {
                    int minitile = (y & minitileMask) * TerrainTileset.MINI_TILES_PER_ROW + (x & minitileMask);
                    int megatile = assets.getMegatile(tileIds.applyAsInt(tile));
                    int index = assets.getMinimapRemapIndex(assets.getMinitilePixel(megatile, minitile, SINGLE_SAMPLE_PIXEL));

                    color = toArgb(assets.getPaletteColor(fogIndex == EXPLORED_FOG_INDEX ? assets.getMinimapFogIndex(index) : index));
                }

                terrain[y * this.textureWidth + x] = color;
            }
        }

        this.terrainLayer   = terrain;
        this.terrainChanged = true;
    }

    /**
     * Updates changed terrain samples and transfers compatible previous terrain storage.
     *
     * @param view     the game view, whose map's overlay tiles the samples show first, then the tiles of its terrain
     * @param assets   the tileset assets
     * @param previous the previous image, or {@code null}
     */
    private void updateTerrain(@NotNull ScrGameView view, @NotNull InterfaceAssets assets, @Nullable MinimapImage previous) {
        GameMap map = view.getMap();
        IntUnaryOperator tileIds = view.createTileReader();
        int[] base = new int[this.mapWidth * this.mapHeight];
        int[] live = new int[base.length];

        for (int tile = 0; tile < base.length; tile++) {
            live[tile] = tileIds.applyAsInt(tile);

            int retained = map.hasOverlayTiles() ? map.getOverlayTileId(view.getMapTileIndex(tile)) : 0;

            base[tile] = retained != 0 ? retained : live[tile];
        }

        int[] terrain;
        ColorTables palette = assets.getColorTables();

        if (previous != null && previous.terrainLayer != null && previous.terrainAssets == assets &&
            previous.terrainPalette == palette && previous.terrainPaletteChange == palette.getPaletteChangeCount() &&
            previous.scale == this.scale && previous.mapWidth == this.mapWidth && previous.mapHeight == this.mapHeight) {
            // Only tiles whose own or right neighbor's IDs changed are sampled again. The layer of the previous image passes to the new image.
            terrain               = previous.terrainLayer;
            previous.terrainLayer = null;

            for (int tile = 0; tile < base.length; tile++) {
                int column = tile % this.mapWidth;
                boolean rightChanged = column + 1 < this.mapWidth && base[tile + 1] != previous.baseTiles[tile + 1];

                if (base[tile] != previous.baseTiles[tile] || live[tile] != previous.liveTiles[tile] || rightChanged) {
                    this.sampleTile(assets, base, live, terrain, DEFAULT_SAMPLER, true, column, tile / this.mapWidth);

                    this.terrainChanged = true;
                }
            }
        } else {
            terrain             = this.createTerrainCanvas(assets, base, live, DEFAULT_SAMPLER, true);
            this.terrainChanged = true;
        }

        this.terrainLayer  = terrain;
        this.baseTiles     = base;
        this.liveTiles     = live;
        this.terrainAssets = assets;

        this.terrainPalette       = palette;
        this.terrainPaletteChange = palette.getPaletteChangeCount();
    }

    /**
     * Samples the renderer terrain of every tile at the current pixels-per-tile scale.
     * A live tile whose megatile differs from the base tile (creep) replaces it.
     *
     * @param assets  the tileset interface assets
     * @param base    the base tile IDs
     * @param live    the live tile IDs, or {@code null}
     * @param sampler the terrain sampling mode
     * @param remap   whether palette indices are remapped
     * @return the canvas texels as {@code 0xAARRGGBB}
     */
    private int @NotNull [] createTerrainCanvas(@NotNull InterfaceAssets assets,
                                                int @NotNull [] base, int @Nullable [] live,
                                                int sampler, boolean remap) {
        int[] canvas = new int[this.textureWidth * this.textureHeight];

        for (int tileY = 0; tileY < this.mapHeight; tileY++) {
            for (int tileX = 0; tileX < this.mapWidth; tileX++) {
                this.sampleTile(assets, base, live, canvas, sampler, remap, tileX, tileY);
            }
        }

        return canvas;
    }

    /**
     * Samples one source tile into its scaled destination rectangle.
     *
     * @param assets  the tileset interface assets
     * @param base    the base tile IDs
     * @param live    the live tile IDs, or {@code null}
     * @param canvas  the destination pixels
     * @param sampler the terrain sampling mode
     * @param remap   whether palette indices are remapped
     * @param tileX   the source tile column
     * @param tileY   the source tile row
     */
    private void sampleTile(@NotNull InterfaceAssets assets,
                            int @NotNull [] base, int @Nullable [] live,
                            int @NotNull [] canvas,
                            int sampler, boolean remap,
                            int tileX, int tileY) {
        int tile = tileY * this.mapWidth + tileX;
        int megatile = assets.getMegatile(base[tile]);
        int right = tileX + 1 < this.mapWidth ? assets.getMegatile(base[tile + 1]) : 0;

        if (live != null) {
            int current = assets.getMegatile(live[tile]);

            if (current != megatile) {
                megatile = current;
                right    = 0;
            }
        }

        for (int row = 0; row < this.scale; row++) {
            for (int column = 0; column < this.scale; column++) {
                int minitile = this.scale == MAXIMUM_RENDERER_SCALE
                               ? row * TerrainTileset.MINI_TILES_PER_ROW + column
                               : this.scale == MEDIUM_RENDERER_SCALE
                                 ? row * (MEDIUM_MINITILE_STEP * TerrainTileset.MINI_TILES_PER_ROW) + column * MEDIUM_MINITILE_STEP
                                 : 0;
                int canvasIndex = (tileY * this.scale + row) * this.textureWidth + tileX * this.scale + column;

                canvas[canvasIndex] = sampleTerrainColor(assets, sampler, remap, megatile, right, minitile);
            }
        }
    }

    /**
     * Composes the layers as the final draw stacks them: black, then (unless the terrain is hidden) the terrain and creep and the black fog, then
     * the dots. The fog texture has one texel per tile and is filtered linearly into the canvas (texel centers, clamped edges).
     *
     * @param terrain the terrain layer, or {@code null} while the terrain is hidden
     * @param fog     the fog layer, or {@code null}
     */
    private void composeLayers(int @Nullable [] terrain, int @Nullable [] fog) {
        int[] dots = this.dotLayer;

        for (int y = 0; y < this.textureHeight; y++) {
            float sampleY = (y + TEXEL_CENTER) / this.scale - TEXEL_CENTER;
            int sourceRow = (int) Math.floor(sampleY);
            float fractionY = sampleY - sourceRow;
            int row0 = Math.clamp(sourceRow, 0, this.mapHeight - 1) * this.mapWidth;
            int row1 = Math.clamp(sourceRow + 1, 0, this.mapHeight - 1) * this.mapWidth;

            for (int x = 0; x < this.textureWidth; x++) {
                int pixel = y * this.textureWidth + x;
                int color = DOT_BORDER;

                if (terrain != null) {
                    color = terrain[pixel];

                    if (fog != null) {
                        float sampleX = (x + TEXEL_CENTER) / this.scale - TEXEL_CENTER;
                        int sourceColumn = (int) Math.floor(sampleX);
                        float fractionX = sampleX - sourceColumn;
                        int column0 = Math.clamp(sourceColumn, 0, this.mapWidth - 1);
                        int column1 = Math.clamp(sourceColumn + 1, 0, this.mapWidth - 1);
                        int topLeft = fog[row0 + column0] >>> ALPHA_SHIFT;
                        int topRight = fog[row0 + column1] >>> ALPHA_SHIFT;
                        int bottomLeft = fog[row1 + column0] >>> ALPHA_SHIFT;
                        int bottomRight = fog[row1 + column1] >>> ALPHA_SHIFT;
                        float top = topLeft + (topRight - topLeft) * fractionX;
                        float bottom = bottomLeft + (bottomRight - bottomLeft) * fractionX;
                        float keep = 1 - (top + (bottom - top) * fractionY) / OverlayPass.CHANNEL_MAXIMUM;

                        color = Math.round((color >>> RED_SHIFT & CHANNEL_MASK) * keep) << RED_SHIFT |
                                Math.round((color >>> GREEN_SHIFT & CHANNEL_MASK) * keep) << GREEN_SHIFT |
                                Math.round((color & CHANNEL_MASK) * keep) |
                                OPAQUE_ALPHA;
                    }
                }

                if (dots != null && dots[pixel] != 0) {
                    color = dots[pixel];
                }

                writeRgba(this.rgba, pixel * OverlayPass.RGBA_BYTES, color);
            }
        }
    }

    /**
     * Groups drawable units by owner and draws their dots; a game draws the local player last.
     *
     * @param view        the game view
     * @param assets      the tileset interface assets
     * @param vision      the vision of the local view
     * @param localPlayer the local player slot
     * @throws NullPointerException if the world was built without game data
     */
    private void drawDots(@NotNull ScrGameView view, @NotNull InterfaceAssets assets, @NotNull LocalVision vision, int localPlayer) {
        UnitPool pool = view.getUnitSystem().getUnitPool();
        boolean replay = vision.isReplayOrObserver();
        int viewMask = vision.getViewMask();
        boolean revealed = replay && vision.isRevealed();

        if (pool == null) {
            return;
        }

        ScrUnitTypeView units = view.requireGameData().getUnitTypes();

        // The dot pass draws owner 11 down to 0 and the local player last, each owner's units in pool order: one pass over the pool sorts the
        // drawable units by owner first.
        int[] counts = new int[PlayerTable.PLAYER_SLOTS];
        int[] indices = new int[pool.getCapacity() + 1];
        int[] owners = new int[pool.getCapacity() + 1];
        int drawable = 0;

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (!pool.isAllocated(index)) {
                continue;
            }

            Unit unit = pool.getUnit(index);
            int owner = unit.getOwnerIndex();
            int type = unit.getUnitId();

            if (owner < 0 || owner >= PlayerTable.PLAYER_SLOTS || unit.getSpriteOrNull() == null || !units.hasEntry(type)) {
                continue;
            }

            if ((units.getFlags(type) & UnitTypeFlags.SUBUNIT) != 0 ||
                type >= ScrUnitIds.SPECIAL_FLOOR_MISSILE_TRAP && type <= ScrUnitIds.SPECIAL_RIGHT_WALL_FLAME_TRAP ||
                type == ScrUnitIds.SPELL_DARK_SWARM || type == ScrUnitIds.SPELL_DISRUPTION_WEB) {
                continue;
            }

            indices[drawable]  = index;
            owners[drawable++] = owner;
            counts[owner]++;
        }

        int[] starts = new int[PlayerTable.PLAYER_SLOTS + 1];

        for (int owner = 0; owner < PlayerTable.PLAYER_SLOTS; owner++) {
            starts[owner + 1] = starts[owner] + counts[owner];
        }

        int[] sorted = new int[drawable];
        int[] fill = starts.clone();

        for (int entry = 0; entry < drawable; entry++) {
            sorted[fill[owners[entry]]++] = indices[entry];
        }

        // The fixed dot colours, read once per pass.
        this.ownUnitColor  = assets.getColorTables().getNearestColor(OWN_UNIT_COLOR);
        this.resourceColor = assets.getColorTables().getNearestColor(RESOURCE_COLOR);

        for (int owner = PlayerTable.PLAYER_SLOTS - 1; owner >= 0; owner--) {
            if (!replay && owner == localPlayer) {
                continue;
            }

            this.drawPlayerDots(view, assets, units, pool, sorted, starts[owner], starts[owner + 1], owner, replay, viewMask, revealed, false);
        }

        if (!replay && localPlayer >= 0 && localPlayer < PlayerTable.PLAYER_SLOTS) {
            this.drawPlayerDots(view,
                                assets,
                                units,
                                pool,
                                sorted,
                                starts[localPlayer], starts[localPlayer + 1],
                                localPlayer,
                                false,
                                viewMask,
                                false,
                                true);
        }
    }

    /**
     * Draws one owner range and advances the local blinking counters.
     *
     * @param view       the game view
     * @param assets     the tileset interface assets
     * @param units      the unit type definitions
     * @param pool       the unit pool
     * @param sorted     the owner-sorted pool slots
     * @param from       the first index in the owner range
     * @param to         the index after the owner range
     * @param owner      the owning player
     * @param replay     whether replay vision rules apply
     * @param viewMask   the players whose vision the view shows
     * @param revealed   whether the replay reveals the entire map, which shows every unit
     * @param localBlock whether this is the local-player pass
     * @throws IllegalStateException if the unit has no sprite
     */
    private void drawPlayerDots(@NotNull ScrGameView view,
                                @NotNull InterfaceAssets assets,
                                @NotNull ScrUnitTypeView units,
                                @NotNull UnitPool pool,
                                int @NotNull [] sorted,
                                int from, int to,
                                int owner,
                                boolean replay,
                                int viewMask,
                                boolean revealed,
                                boolean localBlock) {
        int color = 0;
        boolean ownerColorKnown = false;

        for (int entry = from; entry < to; entry++) {
            int index = sorted[entry];
            Unit unit = pool.getUnit(index);
            Sprite sprite = unit.requireSprite();
            int type = unit.getUnitId();
            int seen = sprite.getVisibilityFlags();

            if ((unit.getStatus() & (UnitStatusFlags.REQUIRES_DETECTOR | UnitStatusFlags.CLOAKED)) != 0) {
                seen &= unit.getDetectionFlags();
            }

            if ((seen & viewMask) == 0 && !revealed) {
                continue;
            }

            int dotColor;

            if (localBlock) {
                // The local player's own units; a blinking unit takes its blink colour in the on phase.
                dotColor = this.ownUnitColor;

                int[] blink = this.blinks.get(index);

                if (blink != null) {
                    if (this.blinkPhase) {
                        dotColor = assets.getPaletteColor(blink[1]);
                    }

                    if (--blink[0] <= 0) {
                        this.blinks.remove(index);
                    }
                }
            } else if (owner >= PlayerTable.PLAYABLE_PLAYER_SLOTS && (units.isMineralField(type) || type == ScrUnitIds.RESOURCE_VESPENE_GEYSER)) {
                // Neutral mineral fields and geysers.
                dotColor = this.resourceColor;
            } else {
                if (!ownerColorKnown) {
                    color           = this.getOwnerColor(view, assets, owner, replay);
                    ownerColorKnown = true;
                }

                dotColor = color;
            }

            this.drawRectangle(sprite.getX(), sprite.getY(), units, type, (units.getFlags(type) & UnitTypeFlags.BUILDING) != 0, dotColor);
        }
    }

    /**
     * Draws the remembered buildings after the live unit pass: the entries of {@link GameFrame#getSecondarySpriteEffects} in list order, so a later
     * entry covers an earlier one. A Vespene Geyser or mineral field image takes the resource colour, any other image the colour of its owner.
     * <p>
     * A replay view leaves out a building with a placement-box tile its players have not explored; an observer view does so for a building that is no
     * resource.
     *
     * @param view   the game view
     * @param assets the tileset interface assets
     * @param vision the vision of the local view
     * @throws NullPointerException if the world was built without game data
     */
    private void drawRememberedBuildings(@NotNull ScrGameView view, @NotNull InterfaceAssets assets, @NotNull LocalVision vision) {
        GameFrame frame = view.getGameFrame();

        if (frame == null) {
            return;
        }

        ScrUnitTypeView units = view.requireGameData().getUnitTypes();
        SpriteEffectPool remembered = frame.getSecondarySpriteEffects();
        boolean replay = vision.isReplayOrObserver();
        boolean observer = vision.isObserver();

        for (int index = remembered.getFirstActiveIndex(); index >= 0; index = remembered.getNextIndex(index)) {
            SpriteEffect entry = remembered.getSpriteEffect(index);
            Sprite sprite = entry.getSprite();
            int type = entry.getRememberedUnitTypeId();

            if (type >= ScrUnitIds.SPECIAL_FLOOR_MISSILE_TRAP && type <= ScrUnitIds.SPECIAL_RIGHT_WALL_FLAME_TRAP) {
                continue;
            }

            int spriteType = sprite.getSpriteTypeId();
            boolean resource = spriteType == SpriteIds.VESPENE_GEYSER ||
                               spriteType >= SpriteIds.MINERAL_FIELD_TYPE1 && spriteType <= SpriteIds.MINERAL_FIELD_TYPE3;

            if (replay && !(observer && resource) && hasUnexploredTile(view.getMap(), units, type, sprite, vision)) {
                continue;
            }

            int color = resource ? this.resourceColor : this.getOwnerColor(view, assets, sprite.getOwner(), replay);

            this.drawRectangle(sprite.getX(), sprite.getY(), units, type, true, color);
        }
    }


    /**
     * Chooses the player minimap colour in player mode ({@link PlayerColorRows#getMinimapPlayerColor}), otherwise a team colour in a replay or
     * observer view, or the ally or enemy colour during play.
     *
     * @param view   the game view
     * @param assets the tileset interface assets
     * @param owner  the owning player
     * @param replay whether replay vision rules apply
     * @return the packed {@code 0xRRGGBBAA} colour
     */
    private int getOwnerColor(@NotNull ScrGameView view, @NotNull InterfaceAssets assets, int owner, boolean replay) {
        Player player = owner < PlayerTable.PLAYER_SLOTS ? view.getPlayerTable().getPlayer(owner) : null;

        if (this.colorMode == PlayerColorMode.PLAYER_COLORS) {
            PlayerColorRows rows = owner < PlayerTable.PLAYER_SLOTS ? view.getPlayerTable().getPlayerColorRows() : null;

            if (rows != null) {
                return rows.getMinimapPlayerColor(owner, assets::getPaletteColor);
            }

            return assets.getPaletteColor(assets.getMinimapPlayerIndex(player != null ? player.getColor() : owner));
        }

        if (replay) {
            return PlayerColorUtils.getTeamColor(player);
        }

        PlayerRelations relations = view.getPlayerTable().getPlayerRelations();
        boolean allied = relations != null && owner < PlayerTable.PLAYER_SLOTS && relations.getAlliance(this.localPlayer, owner) != 0;

        return assets.getColorTables().getNearestColor(allied ? ALLY_COLOR : ENEMY_COLOR);
    }


    /**
     * Clips the unit placement rectangle before drawing its minimap dot.
     *
     * @param spriteX  the horizontal position in map pixels
     * @param spriteY  the vertical position in map pixels
     * @param units    the unit type definitions
     * @param type     the unit type ID
     * @param building whether the type is a building
     * @param color    the packed {@code 0xRRGGBBAA} colour
     */
    private void drawRectangle(int spriteX, int spriteY, @NotNull ScrUnitTypeView units, int type, boolean building, int color) {
        int placementWidth = units.getPlacementWidth(type) & PLACEMENT_SIZE_MASK;
        int placementHeight = units.getPlacementHeight(type) & PLACEMENT_SIZE_MASK;
        int halfWidth = placementWidth >> 1;
        int halfHeight = placementHeight >> 1;
        int x = Math.max((short) spriteX, halfWidth);
        int y = Math.max((short) spriteY, halfHeight);
        int firstColumn = ((x - halfWidth) << this.zoom) / this.divisor >> TerrainTileset.TILE_SHIFT;
        int firstRow = ((y - halfHeight) << this.zoom) / this.divisor >> TerrainTileset.TILE_SHIFT;
        int dotWidth = ((placementWidth << this.zoom) / this.divisor) / TerrainTileset.TILE_SIZE;
        int dotHeight = ((placementHeight << this.zoom) / this.divisor) / TerrainTileset.TILE_SIZE;

        dotWidth  = dotWidth < MINIMUM_DOT_SIZE ? MINIMUM_DOT_SIZE : building ? Math.min(dotWidth, MAXIMUM_BUILDING_DOT_SIZE) : MINIMUM_DOT_SIZE;
        dotHeight = dotHeight < MINIMUM_DOT_SIZE ? MINIMUM_DOT_SIZE : building ? Math.min(dotHeight, MAXIMUM_BUILDING_DOT_SIZE) : MINIMUM_DOT_SIZE;

        int lastColumn = firstColumn + dotWidth - 1;
        int lastRow = firstRow + dotHeight - 1;

        firstColumn = firstColumn < 0 ? 0 : Math.min(firstColumn, this.width - MINIMUM_DOT_SIZE);
        lastColumn  = lastColumn < 1 ? 1 : Math.min(lastColumn, this.width - 1);
        firstRow    = firstRow < 0 ? 0 : Math.min(firstRow, this.height - MINIMUM_DOT_SIZE);
        lastRow     = lastRow < 1 ? 1 : Math.min(lastRow, this.height - 1);

        this.drawRendererDot(firstColumn, firstRow, lastColumn - firstColumn + 1, lastRow - firstRow + 1, color);
    }

    /**
     * Scales a clipped bitmap rectangle into the dot canvas.
     * The border of the renderer's dots is drawn first without replacing matching dot-colour pixels, then the dot fills its rectangle.
     *
     * @param x      the left bitmap column
     * @param y      the top bitmap row
     * @param width  the width in bitmap pixels
     * @param height the height in bitmap pixels
     * @param color  the packed {@code 0xRRGGBBAA} colour, stored as {@code 0xAARRGGBB}
     * @throws IllegalStateException if a later image took the dot layer over
     */
    private void drawRendererDot(int x, int y, int width, int height, int color) {
        int[] dots = this.dotLayer;

        if (dots == null) {
            throw Exceptions.newIllegalStateException("The minimap image has no dot layer.");
        }

        int argb = toArgb(color);
        float dotScale = this.bitmap ? 1 : this.scale * ((float) this.mapWidth / this.width);
        int dotX = (int) (x * dotScale);
        int dotY = (int) (y * dotScale);
        int dotWidth = (int) (width * dotScale);
        int dotHeight = (int) (height * dotScale);

        if (!this.bitmap && this.scale > 1) {
            int border = (int) (dotScale * DOT_BORDER_WIDTH);
            int borderX = dotX - border;
            int borderY = dotY - border;
            int borderWidth = dotWidth + BORDER_SIDES * border;
            int borderHeight = dotHeight + BORDER_SIDES * border;

            if (borderX < 0) {
                borderX = 0;
                borderWidth -= border;
            }

            if (borderY < 0) {
                borderY = dotY;
                borderHeight -= border;
            }

            int right = Math.min(borderX + borderWidth - 1, this.textureWidth - 1);
            int bottom = Math.min(borderY + borderHeight - 1, this.textureHeight - 1);

            this.updateDotRows(borderY, bottom);

            for (int row = borderY; row <= bottom; row++) {
                for (int column = borderX; column <= right; column++) {
                    int pixel = row * this.textureWidth + column;

                    if (dots[pixel] != argb) {
                        dots[pixel] = DOT_BORDER;
                    }
                }
            }
        }

        int right = Math.min(dotX + dotWidth - 1, this.textureWidth - 1);
        int bottom = Math.min(dotY + dotHeight - 1, this.textureHeight - 1);

        this.updateDotRows(Math.max(0, dotY), bottom);

        for (int row = Math.max(0, dotY); row <= bottom; row++) {
            for (int column = Math.max(0, dotX); column <= right; column++) {
                dots[row * this.textureWidth + column] = argb;
            }
        }
    }

    /**
     * Accumulates the clipped canvas rows changed by the dot pass.
     *
     * @param top    the first changed row
     * @param bottom the last changed row
     */
    private void updateDotRows(int top, int bottom) {
        if (top > bottom) {
            return;
        }

        this.dotTop    = Math.min(this.dotTop, Math.max(0, top));
        this.dotBottom = Math.max(this.dotBottom, bottom);
    }
}
