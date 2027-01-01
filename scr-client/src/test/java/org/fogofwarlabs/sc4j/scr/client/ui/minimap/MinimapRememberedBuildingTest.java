package org.fogofwarlabs.sc4j.scr.client.ui.minimap;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.client.ClientReplayScenario;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.ClientSessionScenario;
import org.fogofwarlabs.sc4j.scr.client.ScrInstallation;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.color.NearestColor;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.SpriteIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameKind;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffect;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteEffectPool;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceAssets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies that the minimap shows the remembered buildings of a game, also after a saved game is loaded and after a seek back of a replay.
 */
@RequiresInstallation
final class MinimapRememberedBuildingTest {
    private static final @NotNull String MELEE_MAP = "(2)Bottleneck.scm";
    private static final @NotNull String PLAYER_NAME = "tester";
    private static final @NotNull String PLAYER_RACE = "protoss";
    private static final @NotNull String COMPUTER_RACE = "zerg";
    private static final @NotNull String SAVE_NAME = "remembered";

    /**
     * The frames a melee game runs before its player sees the computer's Hatchery, and the most frames its Save Game command takes.
     */
    private static final int MELEE_FRAMES = 20;
    private static final int SAVE_WAIT_FRAMES = 4;

    /**
     * The frame at which the viewer of the replay hides every player but the first, before the first snapshot of the replay player; the frame of the
     * seek back, at which the first player has left resources behind, and the frame the viewer seeks back from.
     */
    private static final int VISION_FRAME = 100;
    private static final int SEEK_BACK_FRAME = 4500;
    private static final int SEEK_FROM_FRAME = 5200;

    private static final int LOCAL_PLAYER = 0;
    private static final int LOCAL_PLAYER_MASK = 1 << LOCAL_PLAYER;

    private static final int TILE_SIZE = 32;
    /**
     * Halves a placement box size to its center offset.
     */
    private static final int CENTER_DIVISOR = 2;

    /**
     * Lists the remembered buildings of a game in list order.
     */
    private static @NotNull List<SpriteEffect> listRememberedBuildings(@NotNull Game game) {
        GameFrame frame = game.getFrame();

        Assertions.assertNotNull(frame);

        SpriteEffectPool pool = frame.getSecondarySpriteEffects();
        List<SpriteEffect> remembered = new ArrayList<>();

        for (int index = pool.getFirstActiveIndex(); index >= 0; index = pool.getNextIndex(index)) {
            remembered.add(pool.getSpriteEffect(index));
        }

        return remembered;
    }

    private static @NotNull InterfaceAssets loadAssets(@NotNull CascStorage storage, @NotNull Game game) throws IOException {
        return InterfaceAssets.load(ScrResourceProvider.borrow(storage), game.getMap().getTileset());
    }

    /**
     * Draws the minimap of a game without its terrain.
     */
    private static @NotNull MinimapImage draw(@NotNull Game game, @NotNull InterfaceAssets assets) {
        return MinimapImage.build(new ScrGameView(game), assets, LOCAL_PLAYER, false);
    }

    /**
     * Returns the dot colour inside the top left corner of a building's placement box, {@code 0} without a dot.
     */
    private static int readDot(@NotNull Game game, @NotNull MinimapImage image, int type, @NotNull Sprite sprite) {
        ScrUnitTypeView units = game.requireGameData().getUnitTypes();
        int[] dots = image.getDotLayer();
        int texelsPerTile = image.getTextureWidth() / game.getMap().getWidth();
        int x = (sprite.getX() - units.getPlacementWidth(type) / CENTER_DIVISOR) * texelsPerTile / TILE_SIZE + 1;
        int y = (sprite.getY() - units.getPlacementHeight(type) / CENTER_DIVISOR) * texelsPerTile / TILE_SIZE + 1;

        Assertions.assertNotNull(dots);

        return dots[y * image.getTextureWidth() + x];
    }

    /**
     * Finds the Hatchery of a player whose vision the local view does not show.
     */
    private static @NotNull Unit findHiddenHatchery(@NotNull Game game) {
        int viewMask = game.getLocalVision().getViewMask();

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            List<Unit> hatcheries = ClientReplayScenario.findCompletedUnits(game, player, ScrUnitIds.ZERG_HATCHERY);

            if ((viewMask >> player & 1) == 0 && !hatcheries.isEmpty()) {
                return hatcheries.getFirst();
            }
        }

        throw Exceptions.newAssertionError("No player outside the local view has a Hatchery.");
    }

    /**
     * Counts the remembered resources that the minimap shows in the resource colour.
     */
    private static int countResourceDots(@NotNull Game game, @NotNull MinimapImage image, @NotNull InterfaceAssets assets) {
        // The dot layer holds the colours packed 0xAARRGGBB, the colour tables 0xRRGGBBAA.
        int resourceColor = Integer.rotateRight(assets.getColorTables().getNearestColor(NearestColor.CYAN), Byte.SIZE);
        int count = 0;

        for (SpriteEffect remembered : listRememberedBuildings(game)) {
            int spriteType = remembered.getSprite().getSpriteTypeId();
            boolean resource = spriteType == SpriteIds.VESPENE_GEYSER ||
                               spriteType >= SpriteIds.MINERAL_FIELD_TYPE1 && spriteType <= SpriteIds.MINERAL_FIELD_TYPE3;

            if (resource && readDot(game, image, remembered.getRememberedUnitTypeId(), remembered.getSprite()) == resourceColor) {
                count++;
            }
        }

        return count;
    }

    /**
     * Steps a session to a frame without sounds.
     */
    private static void advanceToFrame(@NotNull ClientSession session, int frame) {
        while (session.getLastCompletedFrame() < frame) {
            Assertions.assertTrue(session.stepFrame(false), session.getStatus());
        }
    }

    /**
     * Saves a live game through its Save Game command.
     */
    private static void save(@NotNull ClientSession session, @NotNull Path file) {
        session.getSaves().requestSave(SAVE_NAME.getBytes(StandardCharsets.UTF_8), 0);

        for (int frame = 0; frame < SAVE_WAIT_FRAMES && !Files.isRegularFile(file); frame++) {
            Assertions.assertTrue(session.stepFrame(false), session.getStatus());
        }

        Assertions.assertTrue(Files.isRegularFile(file), "the Save Game command wrote the file");
        Assertions.assertNull(session.getSaves().takeFailure());
    }


    @Test
    void remembered_building_stays_on_the_minimap_after_a_saved_game_is_loaded(@TempDir @NotNull Path folder) throws IOException {
        LocalFolder gameDirectory = LocalFolder.of(ExternalInput.INSTALLATION.getPath());
        LocalFile map = LocalFile.of(ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MELEE_MAP));
        MeleeGameSetup setup = MeleeGameSetup.load(map, PLAYER_NAME, PLAYER_RACE, COMPUTER_RACE, LOCAL_PLAYER, GameSpeed.FASTEST);
        Path file = folder.resolve(SAVE_NAME + SaveGameKind.of(setup.isExpansion(), false).getExtension());

        try (ScrInstallation installation = ScrInstallation.open(gameDirectory, TestWorkUtils.getCompute());
             CascStorage storage = CascStorage.open(gameDirectory, TestWorkUtils.getCompute())) {
            int expected;

            try (ClientSession live = ClientSession.startMelee(TestWorkUtils.getScope(), gameDirectory, installation, map, setup,
                                                               ClientSessionScenario.GAME_SEED, null)) {
                live.getSaves().setDirectory(LocalFolder.of(folder));
                live.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
                live.startReplay();
                advanceToFrame(live, MELEE_FRAMES);

                Game game = live.getGame();
                InterfaceAssets assets = loadAssets(storage, game);
                Unit hatchery = findHiddenHatchery(game);
                Sprite sprite = hatchery.requireSprite();

                Assertions.assertEquals(0, readDot(game, draw(game, assets), hatchery.getUnitId(), sprite), "the player has not seen the Hatchery");

                ClientReplayScenario.rememberBuilding(game, hatchery);

                expected = readDot(game, draw(game, assets), hatchery.getUnitId(), sprite);

                Assertions.assertNotEquals(0, expected, "the Hatchery is remembered");

                save(live, file);
            }

            try (ClientSession loaded = ClientSession.startSavedGame(TestWorkUtils.getScope(), gameDirectory, installation, LocalFile.of(file),
                                                                     TestModAccess.createAllowing(folder).getFiles(), null)) {
                loaded.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
                loaded.startReplay();

                Game game = loaded.getGame();
                Unit hatchery = findHiddenHatchery(game);
                MinimapImage image = draw(game, loadAssets(storage, game));

                Assertions.assertEquals(expected, readDot(game, image, hatchery.getUnitId(), hatchery.requireSprite()));
            }
        }
    }

    @Test
    void remembered_resources_stay_on_the_minimap_after_a_seek_back() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_ZVZ_HEARTBREAK_RIDGE, VISION_FRAME);
             CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = session.getGame();
            InterfaceAssets assets = loadAssets(storage, game);

            game.getLocalVision().acceptDialog(LOCAL_PLAYER_MASK, false);
            advanceToFrame(session, SEEK_BACK_FRAME);

            MinimapImage played = draw(game, assets);

            Assertions.assertTrue(countResourceDots(game, played, assets) > 0, "the first player remembers resources");

            advanceToFrame(session, SEEK_FROM_FRAME);
            session.requestSeek(SEEK_BACK_FRAME);

            while (session.isSeeking() && session.updateSeek() > 0) {
                // Run the seek to its frame.
            }

            Assertions.assertEquals(SEEK_BACK_FRAME, session.getLastCompletedFrame(), session.getStatus());
            Assertions.assertArrayEquals(played.getDotLayer(), draw(session.getGame(), assets).getDotLayer());
        }
    }

    @Test
    void replay_view_leaves_out_remembered_buildings_on_unexplored_tiles() throws IOException {
        try (ClientSession session = ClientReplayScenario.start(GameTestResources.REPLAY_ZVZ_HEARTBREAK_RIDGE, VISION_FRAME);
             CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = session.getGame();

            game.getLocalVision().acceptDialog(LOCAL_PLAYER_MASK, false);

            Unit hatchery = findHiddenHatchery(game);
            Sprite sprite = hatchery.requireSprite();

            ClientReplayScenario.rememberBuilding(game, hatchery);

            Assertions.assertTrue(listRememberedBuildings(game).stream().anyMatch(entry -> entry.getSprite().getX() == sprite.getX() &&
                                                                                           entry.getSprite().getY() == sprite.getY()));
            Assertions.assertEquals(0, readDot(game, draw(game, loadAssets(storage, game)), hatchery.getUnitId(), sprite));
        }
    }
}
