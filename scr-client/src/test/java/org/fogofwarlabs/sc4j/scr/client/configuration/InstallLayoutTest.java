package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Verifies the client's folders in the mod's files and the data-directory resolution.
 */
final class InstallLayoutTest {
    private static final @NotNull String DEFAULT_SOURCE = "default";

    /**
     * Restores a system property to its value before a test.
     *
     * @param name     the property name
     * @param previous the value before the test, or {@code null} if the property was not set
     */
    private static void restoreProperty(@NotNull String name, @Nullable String previous) {
        if (previous == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, previous);
        }
    }

    @Test
    void install_layout_names_the_client_folders_in_the_mod_storage() {
        Path root = Path.of("install").toAbsolutePath();
        InstallLayout layout = ClientLaunchScenario.createLayout(root);

        Assertions.assertEquals(LocalFolder.of(root), layout.getRoot());
        Assertions.assertEquals(LocalFolder.of(root.resolve("data")), layout.getDefaultDataDirectory());
        Assertions.assertEquals(LocalFolder.of(root.resolve("maps")), layout.getMapDirectory());
        Assertions.assertEquals(LocalFolder.of(root.resolve("maps").resolve("Replays")), layout.getReplayDirectory());
        Assertions.assertEquals(LocalFolder.of(root.resolve("maps").resolve("Save")), layout.getSaveDirectory());
        Assertions.assertEquals(LocalFolder.of(root.resolve("desyncs")), layout.getDesyncDirectory());
        Assertions.assertEquals(LocalFolder.of(root.resolve("characters")), layout.getCharacterDirectory());
        Assertions.assertEquals(LocalFile.of(root.resolve("recent-maps.txt")), layout.getRecentMapsFile());
    }

    @Test
    void resolve_data_directory_should_prefer_argument_then_property_then_default() {
        Path root = Path.of("install").toAbsolutePath();
        InstallLayout layout = ClientLaunchScenario.createLayout(root);

        Assertions.assertEquals(LocalFolder.of(root.resolve("games").resolve("SC")), layout.resolveDataDirectory("games/SC").getPath());

        Path absolute = Path.of("elsewhere", "StarCraft").toAbsolutePath();

        Assertions.assertEquals(LocalFolder.of(absolute), layout.resolveDataDirectory(absolute.toString()).getPath());

        String previous = System.getProperty(InstallLayout.DATA_PROPERTY);

        try {
            System.clearProperty(InstallLayout.DATA_PROPERTY);

            InstallLayout.DataDirectory fallback = layout.resolveDataDirectory(null);

            Assertions.assertEquals(LocalFolder.of(root.resolve("data")), fallback.getPath());
            Assertions.assertEquals(DEFAULT_SOURCE, fallback.getSource());

            System.setProperty(InstallLayout.DATA_PROPERTY, absolute.toString());

            Assertions.assertEquals(LocalFolder.of(absolute), layout.resolveDataDirectory(null).getPath());
            Assertions.assertEquals(LocalFolder.of(root.resolve("games").resolve("SC")), layout.resolveDataDirectory("games/SC").getPath());
        } finally {
            restoreProperty(InstallLayout.DATA_PROPERTY, previous);
        }
    }

    @Test
    void data_directory_recognizes_data_pack_and_describes_missing_one(@TempDir @NotNull Path root) throws IOException {
        Path data = root.resolve("data");
        InstallLayout.DataDirectory directory = new InstallLayout.DataDirectory(LocalFolder.of(data), DEFAULT_SOURCE);

        Assertions.assertFalse(directory.isPresent());

        String message = directory.describeMissing();

        Assertions.assertTrue(message.contains(data.toAbsolutePath().toString()), message);
        Assertions.assertTrue(message.contains("--data") && message.contains("paths.data"), message);

        Files.createDirectories(data.resolve("Data").resolve("data"));
        Files.writeString(data.resolve(".build.info"), "Branch!STRING:0\n");

        Assertions.assertTrue(directory.isPresent());
        Assertions.assertFalse(InstallLayout.isDataDirectory(LocalFolder.of(data.resolve("Data"))), "the Data folder in it is no installation");
    }

    @Test
    void resolve_data_directory_should_resolve_relative_property_under_root() {
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of("chosen root"));
        String previous = System.getProperty(InstallLayout.DATA_PROPERTY);

        try {
            System.setProperty(InstallLayout.DATA_PROPERTY, "game data/../StarCraft");

            Assertions.assertEquals(layout.getRoot().getFolder("StarCraft"), layout.resolveDataDirectory(null).getPath());
        } finally {
            restoreProperty(InstallLayout.DATA_PROPERTY, previous);
        }
    }

    @Test
    void resolve_user_path_should_normalize_relative_input_and_preserve_absolute_input() {
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of("chosen root"));
        Path absolute = Path.of("outside", "..", "chosen file.rep").toAbsolutePath();

        Assertions.assertEquals(layout.getRoot().getFile("game.rep"), layout.resolveUserPath("replays/../game.rep"));
        Assertions.assertEquals(LocalFile.of(absolute), layout.resolveUserPath(absolute.toString()));
    }
}
