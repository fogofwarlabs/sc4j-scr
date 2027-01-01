package org.fogofwarlabs.sc4j.scr.game.save.section;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.path.PathSystem;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.save.SaveFileReader;
import org.fogofwarlabs.sc4j.scr.game.save.SaveFileWriter;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameContext;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainContours;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainRegions;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.LiveMapGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;

/**
 * Checks that the extension block holds the start terrain contours of a game whose contours were replaced, and restores them on read.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ExtensionBlockSectionTest {
    private static final @NotNull String HUMAN_NAME = "tester";
    private static final int SEED = 0x6AB9B92E;

    /**
     * The tag of a block this section does not know.
     */
    private static final int FOREIGN_TAG = 'X' | 'X' << Byte.SIZE | 'X' << Short.SIZE | 'X' << (Integer.SIZE - Byte.SIZE);

    /**
     * The size of a block with a foreign tag: the tag and one DWORD.
     */
    private static final int FOREIGN_BLOCK_SIZE = Integer.BYTES * 2;

    /**
     * Starts a live game on the computer test map.
     *
     * @param gameData the installed game data
     * @return the started game
     * @throws IOException if the map cannot be read
     */
    private static @NotNull ReplayRuntime startGame(@NotNull GameData gameData) throws IOException {
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);
        LiveGame live = new LiveGame(MeleeGameSetup.loadUseMapSettings(LocalFile.of(map), HUMAN_NAME, "terran", 0, GameSpeed.FASTEST), SEED);

        return LiveMapGameScenario.startLive(gameData, live, map);
    }

    /**
     * Encodes the regions and the contours as the saved data of the extension block.
     *
     * @param contours the terrain contours
     * @return the saved regions followed by the saved contours
     */
    private static byte @NotNull [] encode(@NotNull TerrainContours contours) {
        ByteBuffer data = ByteBuffer.allocate(TerrainRegions.SAVED_SIZE + contours.getSavedSize()).order(ByteOrder.LITTLE_ENDIAN);

        contours.getRegions().writeSaveData(data.slice(0, TerrainRegions.SAVED_SIZE).order(ByteOrder.LITTLE_ENDIAN));
        contours.writeSaveData(data.slice(TerrainRegions.SAVED_SIZE, contours.getSavedSize()).order(ByteOrder.LITTLE_ENDIAN));

        return data.array();
    }

    /**
     * Writes the extension block of a game and reads it into another game.
     *
     * @param written the written game
     * @param read    the game that reads the block
     * @return the written bytes
     */
    private static byte @NotNull [] writeAndRead(@NotNull ReplayRuntime written, @NotNull ReplayRuntime read) {
        SaveFileWriter output = new SaveFileWriter();

        new ExtensionBlockSection().write(new SaveGameContext(written, null), output);

        byte[] bytes = output.toByteArray();

        new ExtensionBlockSection().read(new SaveGameContext(read, null), new SaveFileReader(bytes, 0));

        return bytes;
    }


    @Test
    void read_should_restore_the_start_contours_of_a_game_whose_contours_were_replaced(@NotNull InstallationTestResources resources) throws IOException {
        GameData gameData = resources.getGameData();
        ReplayRuntime saved = startGame(gameData);
        ReplayRuntime loaded = startGame(gameData);
        PathSystem savedPaths = saved.getGame().getPathSystem();
        TerrainContours startContours = savedPaths.requireTerrainContours();
        byte[] startData = encode(startContours);
        ByteBuffer startBuffer = ByteBuffer.wrap(startData);
        ByteBuffer regionData = startBuffer.slice(0, TerrainRegions.SAVED_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer contourData = startBuffer.slice(TerrainRegions.SAVED_SIZE, startContours.getSavedSize()).order(ByteOrder.LITTLE_ENDIAN);

        savedPaths.replaceTerrainContours(TerrainContours.createSaved(regionData, contourData));

        PathSystem loadedPaths = loaded.getGame().getPathSystem();
        TerrainContours loadedContours = loadedPaths.requireTerrainContours();

        writeAndRead(saved, loaded);

        TerrainContours restored = loadedPaths.getStartTerrainContours();

        Assertions.assertNotNull(restored);
        Assertions.assertNotSame(loadedContours, restored, "the start contours are kept apart from the current ones");
        Assertions.assertSame(loadedContours, loadedPaths.getTerrainContours(), "the current contours stay");
        Assertions.assertArrayEquals(startData, encode(restored));
    }

    @Test
    void write_should_write_an_empty_block_for_unchanged_contours(@NotNull InstallationTestResources resources) throws IOException {
        GameData gameData = resources.getGameData();
        ReplayRuntime saved = startGame(gameData);
        ReplayRuntime loaded = startGame(gameData);
        PathSystem loadedPaths = loaded.getGame().getPathSystem();

        byte[] bytes = writeAndRead(saved, loaded);

        Assertions.assertArrayEquals(new byte[Integer.BYTES], bytes);
        Assertions.assertSame(loadedPaths.getTerrainContours(), loadedPaths.getStartTerrainContours());
    }

    @Test
    void read_should_discard_a_block_with_another_tag(@NotNull InstallationTestResources resources) throws IOException {
        ReplayRuntime loaded = startGame(resources.getGameData());
        PathSystem loadedPaths = loaded.getGame().getPathSystem();
        ByteBuffer block = ByteBuffer.allocate(FOREIGN_BLOCK_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        SaveFileWriter output = new SaveFileWriter();

        block.putInt(FOREIGN_TAG);
        output.writeDword(FOREIGN_BLOCK_SIZE);
        output.writeSection(block.array());

        SaveFileReader input = new SaveFileReader(output.toByteArray(), 0);

        new ExtensionBlockSection().read(new SaveGameContext(loaded, null), input);

        Assertions.assertSame(loadedPaths.getTerrainContours(), loadedPaths.getStartTerrainContours());
        Assertions.assertEquals(output.toByteArray().length, input.getPosition(), "the block is read to its end");
    }
}
