package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionStatus;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Verifies the files a pending game names before its load: its own file and, for a saved game, the map outside the map folders.
 */
final class PendingGameTest {
    private static final @NotNull String PLAYER_NAME = "player";
    private static final @NotNull String MISSION_NAME = "campaign-1";
    private static final @NotNull String MAP_EXTENSION = ".scm";

    private static @NotNull GlueGameRequest createSavedGame(@NotNull LocalFile file) {
        return GlueGameRequest.createSavedGame(file, PLAYER_NAME, true, 0);
    }

    private static @NotNull String getSavedMapPath(@NotNull LocalFile saved) throws IOException {
        return SaveGameFile.parse(saved.readAllBytes()).getDescription().getMapPath();
    }

    private static void replaceMapPath(@NotNull LocalFile saved, @NotNull String mapPath) throws IOException {
        String contents = new String(saved.readAllBytes(), StandardCharsets.ISO_8859_1);

        saved.write(contents.replace(getSavedMapPath(saved), mapPath).getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void find_files_should_name_the_map_of_a_saved_game_which_the_user_may_refuse(@TempDir @NotNull Path storage) throws IOException {
        TestModAccess access = TestModAccess.createAsking(storage);

        Files.copy(GameTestResources.getPath(GameTestResources.SAVE_SINGLE_PLAYER_WITH_COMPUTER), storage.resolve("game.snx"));

        LocalFile saved = access.getFiles().getFile("game.snx");
        // The saved game holds offsets, so the path of this system is as long as the saved one.
        String root = storage.getRoot().toString();
        String mapPath = root + "m".repeat(getSavedMapPath(saved).length() - root.length() - MAP_EXTENSION.length()) + MAP_EXTENSION;

        replaceMapPath(saved, mapPath);

        PendingGame game = PendingGame.ofRequest(createSavedGame(saved));
        List<LocalFile> files = game.findFiles(access.getFiles());

        Assertions.assertEquals("game.snx", game.getName());
        Assertions.assertEquals(List.of(saved, LocalFile.of(Path.of(mapPath))), files);
        Assertions.assertEquals(List.of(), access.getQuestions(), "naming the files asks nothing");

        Permission reading = Permission.ofReadFile(files.getLast().getLocation());

        access.getPermissions().request(Permission.ofReadFile(saved.getLocation()), reading);

        Assertions.assertEquals(List.of(reading), access.getQuestions(), "only the map outside the storage folder is asked for");

        access.answer(false);

        Assertions.assertEquals(PermissionStatus.DENIED, access.getPermissions().getStatus(reading));
        Assertions.assertFalse(files.getLast().exists());
    }

    @Test
    void find_files_should_name_only_the_file_of_a_game_whose_saved_game_cannot_be_read(@TempDir @NotNull Path storage) throws IOException {
        TestModAccess access = TestModAccess.createAsking(storage);

        Files.write(storage.resolve("game.snx"), new byte[]{0});

        LocalFile saved = access.getFiles().getFile("game.snx");

        Assertions.assertEquals(List.of(saved), PendingGame.ofRequest(createSavedGame(saved)).findFiles(access.getFiles()));
        Assertions.assertEquals(List.of(saved), PendingGame.ofFile(saved).findFiles(access.getFiles()));
    }

    @Test
    void find_files_should_be_empty_for_a_campaign_mission(@TempDir @NotNull Path storage) {
        PendingGame game = PendingGame.ofRequest(GlueGameRequest.createCampaign(PLAYER_NAME, true, 1));

        Assertions.assertEquals(MISSION_NAME, game.getName());
        Assertions.assertNull(game.findFile());
        Assertions.assertEquals(List.of(), game.findFiles(TestModAccess.createAsking(storage).getFiles()));
    }
}
