package org.fogofwarlabs.sc4j.scr.client.ui.minimap;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.client.ui.PlayerColorUtils;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTable;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.data.color.NearestColor;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerColorRows;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * Starts melee games with computer players and checks that each player's minimap dots show the minimap colour of the colour slot its units use, and
 * how the SD and HD graphics draw the fog and the dots.
 */
@RequiresInstallation
final class MinimapPlayerColorTest {
    private static final @NotNull String MAP_NAME = "(4)Blood Bath.scm";
    private static final @NotNull String SCENARIO = "staredit\\scenario.chk";
    private static final @NotNull String HOST_NAME = "host";
    private static final int SEED = 0x2468ACE;
    private static final int HOST_SLOT = 0;
    private static final int HOST_PLAYER = 0;
    private static final int START_SLOTS = 4;
    private static final int MELEE_FORCE = 1;
    /**
     * A local player that matches no slot.
     */
    private static final int NO_LOCAL_PLAYER = -1;
    private static final int TILE_SIZE = 32;
    /**
     * Halves a placement box size to its center offset.
     */
    private static final int CENTER_DIVISOR = 2;
    /**
     * The mask of the byte-sized placement sizes of {@code units.dat}.
     */
    private static final int PLACEMENT_SIZE_MASK = 0xFF;
    private static final int CHANNEL_MASK = 0xFF;
    private static final int ALPHA_SHIFT = 24;
    /**
     * The shift of the blue channel in a palette entry of the colour tables.
     */
    private static final int BLUE_SHIFT = 16;
    private static final int OPAQUE_BLACK = 0xFF000000;
    /**
     * The fog of an explored tile that is not visible in the HD graphics.
     */
    private static final int EXPLORED_FOG = 0xAA000000;
    private static final int PALETTE_ENTRIES = 256;
    /**
     * The palette entry that a map writes as the entry nearest to black.
     */
    private static final int WRITTEN_ENTRY = 0x6F;
    /**
     * The tile states that a player has not explored, has explored and sees.
     */
    private static final int UNEXPLORED = 0;
    private static final int EXPLORED = 1;
    private static final int VISIBLE = 2;
    private static final int FOG_STATES = 3;
    /**
     * The visibility bits of a tile in each state for every player.
     */
    private static final int @NotNull [] FOG_FLAGS = {MapTileFlags.NOT_VISIBLE_OR_EXPLORED, MapTileFlags.NOT_VISIBLE, 0};
    private static final LobbyResolution.@NotNull Options FIXED_START_MELEE = new LobbyResolution.Options(true, false, 0, true, false);

    /**
     * Starts a live game with every player's vision.
     */
    private static @NotNull Game start(@NotNull LiveGame live, @NotNull GameData gameData, boolean network) throws IOException {
        ReplayRuntime runtime = ReplayRuntime.createLiveGame(live.getReplay(), ChkFile.parseTolerant(live.getSetup().getMapData()), gameData,
                                                             live.getLocalPlayer(), network,
                                                             RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                             RunningGameScenario.INSTRUCTION_LIMIT);

        runtime.start(0);

        Assertions.assertNull(runtime.getFailure());

        Game game = runtime.getGame();

        game.getLocalVision().setComparisonMask(LocalVision.ALL_PLAYERS);

        return game;
    }

    /**
     * Returns a palette colour packed {@code 0xRRGGBBAA} as the minimap layers hold it, packed {@code 0xAARRGGBB}.
     */
    private static int toArgb(int rgba) {
        return (rgba & CHANNEL_MASK) << ALPHA_SHIFT | rgba >>> Byte.SIZE;
    }

    /**
     * Gives every tile a fog state for all players.
     */
    private static void setFog(@NotNull GameMap map, @NotNull IntUnaryOperator states) {
        for (int tile = 0; tile < map.getWidth() * map.getHeight(); tile++) {
            map.setTileVisibility(tile % map.getWidth(), tile / map.getWidth(), FOG_FLAGS[states.applyAsInt(tile)]);
        }
    }

    /**
     * Returns the starting town hall of a player, or {@code null}.
     */
    private static @Nullable Unit findTownHall(@NotNull Game game, int player) {
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (!pool.isAllocated(index)) {
                continue;
            }

            Unit unit = pool.getUnit(index);
            int type = unit.getUnitId();

            if (unit.getOwnerIndex() == player &&
                (type == ScrUnitIds.TERRAN_COMMAND_CENTER || type == ScrUnitIds.ZERG_HATCHERY || type == ScrUnitIds.PROTOSS_NEXUS)) {
                return unit;
            }
        }

        return null;
    }

    /**
     * Draws the minimap of the game with every player's dots in its own colour.
     */
    private static @NotNull MinimapImage draw(@NotNull Game game, @NotNull InterfaceAssets assets) {
        return MinimapImage.build(new ScrGameView(game), assets, NO_LOCAL_PLAYER, true);
    }

    /**
     * Returns the dot colour inside the top left corner of each player's town hall, {@code 0} for a player without one.
     */
    private static int @NotNull [] readDotColors(@NotNull Game game, @NotNull MinimapImage image) {
        ScrUnitTypeView units = game.requireGameData().getUnitTypes();
        int[] dots = image.getDotLayer();
        int[] colors = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        Assertions.assertNotNull(dots);

        for (int player = 0; player < colors.length; player++) {
            Unit townHall = findTownHall(game, player);

            if (townHall == null) {
                continue;
            }

            Sprite sprite = townHall.requireSprite();
            int left = sprite.getX() - (units.getPlacementWidth(townHall.getUnitId()) & PLACEMENT_SIZE_MASK) / CENTER_DIVISOR;
            int top = sprite.getY() - (units.getPlacementHeight(townHall.getUnitId()) & PLACEMENT_SIZE_MASK) / CENTER_DIVISOR;
            int x = image.toBitmap(left) / TILE_SIZE;
            int y = image.toBitmap(top) / TILE_SIZE;

            colors[player] = dots[y * image.getTextureWidth() + x];
        }

        return colors;
    }

    private static @NotNull LocalFile getMapPath() {
        return LocalFile.of(ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP_NAME));
    }

    private static @NotNull InterfaceAssets loadAssets(@NotNull CascStorage storage, @NotNull Game game) throws IOException {
        return InterfaceAssets.load(ScrResourceProvider.borrow(storage), game.getMap().getTileset());
    }

    /**
     * Creates the lobby table of a network melee game: the host in slot 0 and computers in the other start slots, none with a lobby colour.
     */
    private static LobbyResolution.@NotNull Table createNetworkTable() {
        LobbyResolution.Table table = new LobbyResolution.Table();

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            table.type[slot]         = slot < START_SLOTS ? MeleeGameSetup.TYPE_COMPUTER : LobbyResolution.TYPE_CLOSED;
            table.templateType[slot] = LobbyResolution.TYPE_OPEN;
            table.savedType[slot]    = LobbyResolution.TYPE_OPEN;
            table.race[slot]         = ScrRaceIds.ZERG;
            table.templateRace[slot] = ScrRaceIds.ZERG;
            table.team[slot]         = MELEE_FORCE;
            table.templateTeam[slot] = MELEE_FORCE;
        }

        table.playerId[HOST_SLOT] = HOST_PLAYER;
        table.type[HOST_SLOT]     = MeleeGameSetup.TYPE_HUMAN;
        table.race[HOST_SLOT]     = ScrRaceIds.TERRAN;
        table.name[HOST_SLOT]     = HOST_NAME;

        return table;
    }

    @Test
    void computers_show_on_the_minimap_in_the_minimap_color_of_their_units_color() throws IOException {
        MeleeGameSetup setup = MeleeGameSetup.load(getMapPath(), HOST_NAME, "terran", "zerg,protoss,terran", HOST_SLOT, GameSpeed.FASTEST);
        LiveGame live = new LiveGame(setup, SEED);

        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = start(live, gameData, false);
            InterfaceAssets assets = loadAssets(storage, game);
            PlayerColorRows rows = game.getPlayerTable().getPlayerColorRows();
            int[][] tables = gameData.getPlayerColorTables();
            MinimapImage image = draw(game, assets);
            int[] dots = readDotColors(game, image);
            int computers = 0;

            Assertions.assertNotNull(rows);
            Assertions.assertFalse(rows.isCustomColorsActive(), "a single-player game keeps no custom colors");

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                Player player = game.getPlayerTable().getPlayer(slot);

                if (player == null || findTownHall(game, slot) == null) {
                    continue;
                }

                int color = player.getColor();

                Assertions.assertEquals(tables[color][0], rows.getUnitColor(slot, 0), "slot " + slot + " units use the row of its color");
                Assertions.assertEquals(toArgb(assets.getPaletteColor(tables[color][PlayerColorRows.UNIT_ROW])), dots[slot],
                                        "slot " + slot + " dots use the minimap color of the same color");

                computers += slot == live.getLocalPlayer() ? 0 : 1;
            }

            Assertions.assertEquals(START_SLOTS - 1, computers, "every computer has a town hall");
        }
    }

    @Test
    void the_sd_graphics_draw_the_fog_into_the_terrain_and_the_hd_graphics_over_it() throws IOException {
        MeleeGameSetup setup = MeleeGameSetup.load(getMapPath(), HOST_NAME, "terran", "zerg,protoss,terran", HOST_SLOT, GameSpeed.FASTEST);

        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = start(new LiveGame(setup, SEED), gameData, false);
            GameMap map = game.getMap();
            InterfaceAssets assets = loadAssets(storage, game);
            ColorTables colors = assets.getColorTables();

            // Every palette entry has its index as its colour, so that the low byte of a texel is the drawn entry.
            for (int entry = 0; entry < PALETTE_ENTRIES; entry++) {
                colors.setPaletteDword(entry, entry << BLUE_SHIFT);
            }

            colors.writeByte(ColorTable.NEAREST, NearestColor.BLACK.ordinal(), WRITTEN_ENTRY);

            setFog(map, tile -> VISIBLE);

            int[] visible = draw(game, assets).getTerrainLayer();

            setFog(map, tile -> tile % FOG_STATES);

            MinimapImage image = draw(game, assets);
            int[] fogged = image.getTerrainLayer();

            Assertions.assertNotNull(visible);
            Assertions.assertNotNull(fogged);
            Assertions.assertNull(image.getFogLayer());
            Assertions.assertEquals(image.getWidth(), image.getTextureWidth());
            Assertions.assertEquals(image.getHeight(), image.getTextureHeight());

            for (int pixel = 0; pixel < fogged.length; pixel++) {
                int column = pixel % image.getWidth() / image.toBitmap(1);
                int row = pixel / image.getWidth() / image.toBitmap(1);
                int index = visible[pixel] & CHANNEL_MASK;
                int expected = switch ((row * map.getWidth() + column) % FOG_STATES) {
                    case UNEXPLORED -> WRITTEN_ENTRY;
                    case EXPLORED -> assets.getMinimapFogIndex(index);
                    default -> index;
                };

                Assertions.assertEquals(OPAQUE_BLACK | expected, fogged[pixel], "pixel " + pixel);
            }

            assets.setAssetSet(AssetResolver.AssetSet.HD);

            int[] fog = draw(game, assets).getFogLayer();

            Assertions.assertNotNull(fog);

            for (int tile = 0; tile < fog.length; tile++) {
                int expected = switch (tile % FOG_STATES) {
                    case UNEXPLORED -> OPAQUE_BLACK;
                    case EXPLORED -> EXPLORED_FOG;
                    default -> 0;
                };

                Assertions.assertEquals(expected, fog[tile], "tile " + tile);
            }
        }
    }

    @Test
    void only_the_hd_graphics_draw_a_border_around_the_dots() throws IOException {
        MeleeGameSetup setup = MeleeGameSetup.load(getMapPath(), HOST_NAME, "terran", "zerg,protoss,terran", HOST_SLOT, GameSpeed.FASTEST);

        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = start(new LiveGame(setup, SEED), gameData, false);
            InterfaceAssets assets = loadAssets(storage, game);
            int[] sdDots = draw(game, assets).getDotLayer();

            assets.setAssetSet(AssetResolver.AssetSet.HD);

            int[] hdDots = draw(game, assets).getDotLayer();

            Assertions.assertNotNull(sdDots);
            Assertions.assertNotNull(hdDots);
            Assertions.assertTrue(Arrays.stream(sdDots).noneMatch(color -> color == OPAQUE_BLACK));
            Assertions.assertTrue(Arrays.stream(hdDots).anyMatch(color -> color == OPAQUE_BLACK));
        }
    }

    @Test
    void computers_show_on_the_minimap_in_their_custom_color_when_the_game_keeps_custom_colors() throws IOException {
        byte[] mapData = MpqArchive.open(getMapPath()).readFile(SCENARIO);
        MeleeGameSetup setup = MeleeGameSetup.createNetwork(mapData, HOST_NAME, createNetworkTable(), FIXED_START_MELEE, GameTemplate.MELEE,
                                                            GameSpeed.FASTEST, true);
        LiveGame live = new LiveGame(setup, SEED, HOST_PLAYER);

        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = start(live, gameData, true);
            InterfaceAssets assets = loadAssets(storage, game);
            PlayerColorRows rows = game.getPlayerTable().getPlayerColorRows();
            MinimapImage image = draw(game, assets);
            int[] dots = readDotColors(game, image);
            List<Integer> checked = new ArrayList<>();

            Assertions.assertNotNull(rows);
            Assertions.assertTrue(rows.isCustomColorsActive(), "a network melee game keeps its custom colors");

            for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                if (findTownHall(game, slot) == null) {
                    continue;
                }

                // The dots take the slot's custom colour.
                Assertions.assertEquals(toArgb(rows.getPlayerColor(slot, assets::getPaletteColor)), dots[slot], "slot " + slot);
                Assertions.assertEquals(toArgb(rows.getCustomColor(slot)), dots[slot], "slot " + slot);

                // The leaderboard box takes the minimap index of the row.
                Assertions.assertEquals(assets.getPaletteColor(rows.getMinimapColor(slot)),
                                        PlayerColorUtils.getMinimapIndexColor(game.getPlayerTable(), assets, slot), "slot " + slot);

                checked.add(slot);
            }

            Assertions.assertEquals(START_SLOTS, checked.size(), "every player has a town hall");

            // The slots past the playable ones take their empty custom entries.
            for (int slot = PlayerTable.PLAYABLE_PLAYER_SLOTS; slot < PlayerTable.PLAYER_SLOTS; slot++) {
                Assertions.assertEquals(0, rows.getMinimapPlayerColor(slot, assets::getPaletteColor), "slot " + slot);
            }

            int resourceColor = toArgb(assets.getColorTables().getNearestColor(NearestColor.CYAN));
            int[] layer = image.getDotLayer();

            Assertions.assertNotNull(layer);
            Assertions.assertTrue(Arrays.stream(layer).anyMatch(color -> color == resourceColor), "the neutral resources keep their dots");
        }
    }
}
