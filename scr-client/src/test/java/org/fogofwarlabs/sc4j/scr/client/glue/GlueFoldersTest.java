package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFileMatch;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.client.ClientPlayer;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueSavePopup;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameKind;
import org.fogofwarlabs.sc4j.scr.net.lan.LanMapTransfer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

/**
 * Verifies the glue folders: the save folder in the map folder for network games and the player's folder in it for single-player games, which
 * saved games and folders belong to each kind, and the map folders a LAN client gets: only the install root's {@code maps} folder, with
 * downloads in its {@code Download} subfolder, and never the {@code Maps} folder of a StarCraft: Remastered installation.
 */
final class GlueFoldersTest {
    private static final @NotNull Path TEST_OUTPUT = Path.of("build", "test-output", "glue-folders");
    private static final int MAP_SIZE = 1000;
    private static final long MAP_SEED = 5;
    private static final @NotNull String INSTALL_FOLDER = "install";
    private static final @NotNull String MAP_FOLDER = "maps";
    private static final @NotNull String DOWNLOAD_FOLDER = "Download";
    private static final @NotNull String MAP_FILE = "(2)Map.scm";
    private static final @NotNull String REPLAY_FOLDER = "Replays";
    private static final @NotNull String SAVE_FOLDER = "Save";
    private static final @NotNull String LOCAL_ID_NAME = "Raynor";
    private static final @NotNull String NETWORK_SAVE_NAME = "melee";
    private static final @NotNull String NETWORK_SAVED_GAME = NETWORK_SAVE_NAME + SaveGameKind.MULTIPLAYER.getExtension();
    private static final @NotNull String SINGLE_PLAYER_SAVE_NAME = "mission";
    private static final @NotNull String SINGLE_PLAYER_SAVED_GAME = SINGLE_PLAYER_SAVE_NAME + SaveGameKind.SINGLE_PLAYER.getExtension();

    private static void deleteFolder(@NotNull Path folder) throws IOException {
        List<Path> paths;

        try (Stream<Path> walk = Files.walk(folder)) {
            paths = walk.sorted(Comparator.reverseOrder()).toList();
        }

        for (Path path : paths) {
            Files.delete(path);
        }
    }


    @Test
    void save_directories_are_the_save_folder_of_the_map_folder_and_its_player_folders() {
        Path root = Path.of(INSTALL_FOLDER).toAbsolutePath();
        GlueFolders folders = GlueFolders.of(ClientLaunchScenario.createLayout(root));
        ClientPlayer guest = ClientPlayer.of(null);
        Path saves = root.resolve(MAP_FOLDER).resolve(SAVE_FOLDER);

        Assertions.assertEquals(LocalFolder.of(saves), folders.getNetworkSaveDirectory());
        Assertions.assertEquals(LocalFolder.of(saves.resolve(ClientPlayer.LOCAL_ID_FOLDER).resolve(LOCAL_ID_NAME)),
                                folders.getSaveDirectory(ClientPlayer.ofLocalId(LOCAL_ID_NAME, LOCAL_ID_NAME)));
        Assertions.assertEquals(LocalFolder.of(saves.resolve(guest.getFolderName())), folders.getSaveDirectory(guest));
    }

    @Test
    void is_network_saved_game_should_take_only_network_saves_of_the_edition_in_the_save_folder() {
        Path root = Path.of(INSTALL_FOLDER).toAbsolutePath();
        GlueFolders folders = GlueFolders.of(ClientLaunchScenario.createLayout(root));
        Path maps = root.resolve(MAP_FOLDER);
        Path saves = maps.resolve(SAVE_FOLDER);
        LocalFolder playerSaves = folders.getSaveDirectory(ClientPlayer.of(null));
        SaveGameKind kind = SaveGameKind.MULTIPLAYER;
        SaveGameKind originalKind = SaveGameKind.MULTIPLAYER_ORIGINAL;

        Assertions.assertTrue(folders.isNetworkSavedGame(LocalFile.of(saves.resolve(NETWORK_SAVED_GAME)), kind));
        Assertions.assertFalse(folders.isNetworkSavedGame(LocalFile.of(saves.resolve(NETWORK_SAVED_GAME)), originalKind),
                               "another edition's extension");
        Assertions.assertFalse(folders.isNetworkSavedGame(LocalFile.of(saves.resolve(SINGLE_PLAYER_SAVED_GAME)), kind), "a single player saved game");
        Assertions.assertFalse(folders.isNetworkSavedGame(playerSaves.getFile(NETWORK_SAVED_GAME), kind), "a file in a player's folder");
        Assertions.assertFalse(folders.isNetworkSavedGame(LocalFile.of(maps.resolve(NETWORK_SAVED_GAME)), kind), "a file in the map folder");
        Assertions.assertFalse(folders.isNetworkSavedGame(LocalFile.of(maps.resolve(REPLAY_FOLDER).resolve(NETWORK_SAVED_GAME)), kind),
                               "a file in the replays");
    }

    @Test
    void is_single_player_save_directory_should_take_only_the_folders_in_the_save_folder() {
        Path root = Path.of(INSTALL_FOLDER).toAbsolutePath();
        GlueFolders folders = GlueFolders.of(ClientLaunchScenario.createLayout(root));
        Path maps = root.resolve(MAP_FOLDER);
        Path saves = maps.resolve(SAVE_FOLDER);

        Assertions.assertTrue(folders.isSinglePlayerSaveDirectory(folders.getSaveDirectory(ClientPlayer.of(null))));
        Assertions.assertTrue(folders.isSinglePlayerSaveDirectory(LocalFolder.of(saves.resolve(ClientPlayer.LOCAL_ID_FOLDER))));
        Assertions.assertFalse(folders.isSinglePlayerSaveDirectory(LocalFolder.of(saves)), "the save folder itself");
        Assertions.assertFalse(folders.isSinglePlayerSaveDirectory(LocalFolder.of(maps.resolve(REPLAY_FOLDER))), "the replay folder");
        Assertions.assertFalse(folders.isSinglePlayerSaveDirectory(LocalFolder.of(maps.resolve(DOWNLOAD_FOLDER))), "the download folder");
    }

    @Test
    void save_folders_keep_single_player_and_network_saved_games_apart() throws IOException {
        Path root = Files.createTempDirectory(Files.createDirectories(TEST_OUTPUT), "root").toAbsolutePath();

        try {
            GlueFolders folders = GlueFolders.of(ClientLaunchScenario.createLayout(root));
            LocalFolder saves = folders.getNetworkSaveDirectory();
            LocalFolder playerSaves = folders.getSaveDirectory(ClientPlayer.ofLocalId(LOCAL_ID_NAME, LOCAL_ID_NAME));
            String singlePlayerExtension = SaveGameKind.SINGLE_PLAYER.getExtension();
            String networkExtension = SaveGameKind.MULTIPLAYER.getExtension();

            saves.getFile(NETWORK_SAVED_GAME).write(new byte[]{0});
            playerSaves.getFile(SINGLE_PLAYER_SAVED_GAME).write(new byte[]{0});

            Assertions.assertEquals(List.of(SINGLE_PLAYER_SAVE_NAME), GlueSavePopup.listNames(playerSaves, singlePlayerExtension));
            Assertions.assertEquals(List.of(), GlueSavePopup.listNames(playerSaves, networkExtension));
            Assertions.assertEquals(List.of(NETWORK_SAVE_NAME), GlueSavePopup.listNames(saves, networkExtension));
            Assertions.assertEquals(List.of(), GlueSavePopup.listNames(saves, singlePlayerExtension));

            CharacterFile.createNamed(folders.getLocalIdDirectory(), LOCAL_ID_NAME.getBytes(StandardCharsets.UTF_8)).delete(playerSaves);

            Assertions.assertFalse(playerSaves.exists(), "the deleted ID's saved games are deleted");
            Assertions.assertTrue(saves.getFile(NETWORK_SAVED_GAME).exists(), "the saved games of network games are kept");
        } finally {
            deleteFolder(root);
        }
    }

    @Test
    void get_lan_map_folders_should_search_only_the_install_root_maps_folder() throws IOException {
        Path root = Files.createTempDirectory(Files.createDirectories(TEST_OUTPUT), "root").toAbsolutePath();

        try {
            InstallLayout layout = ClientLaunchScenario.createLayout(root);
            GlueFolders folders = GlueFolders.of(layout);
            MapFolders lanFolders = folders.getLanMapFolders();

            Assertions.assertEquals(List.of(LocalFolder.of(root.resolve(MAP_FOLDER))), lanFolders.getReadFolders());
            Assertions.assertEquals(LocalFolder.of(root.resolve(MAP_FOLDER).resolve(DOWNLOAD_FOLDER)), lanFolders.findSaveFolder());

            byte[] contents = new byte[MAP_SIZE];

            new Random(MAP_SEED).nextBytes(contents);

            MapFileMatch match = LanMapTransfer.createFileMatch(contents.length, LanMapTransfer.calculateChecksum(contents, contents.length));
            LocalFolder installation = layout.getDefaultDataDirectory();

            installation.getFile(".build.info").write("Branch!STRING:0\n".getBytes(StandardCharsets.UTF_8));
            installation.getFolder(ExternalInput.MAPS_FOLDER).getFile(MAP_FILE).write(contents);

            Assertions.assertNull(lanFolders.findFile(match), "the installation's Maps folder is not searched");

            Path copy = Files.write(Files.createDirectories(root.resolve(MAP_FOLDER).resolve(DOWNLOAD_FOLDER)).resolve(MAP_FILE), contents);

            Assertions.assertEquals(LocalFile.of(copy), lanFolders.findFile(match));
        } finally {
            deleteFolder(root);
        }
    }
}
