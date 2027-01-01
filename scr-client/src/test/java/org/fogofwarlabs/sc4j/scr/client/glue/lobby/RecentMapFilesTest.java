package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.file.RecentItems;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Verifies that the recently hosted map files name each map by its path relative to the map folder, list only the names of map files below
 * the map folder, each file once, and label same-named files by their relative paths.
 */
final class RecentMapFilesTest {
    private static final @NotNull String RECENT_MAPS_FILE = "recent-maps.txt";
    private static final @NotNull String MAP_FOLDER = "maps";

    private static @NotNull LocalFile createFile(@NotNull Path file) throws IOException {
        Files.createDirectories(file.getParent());

        return LocalFile.of(Files.write(file, new byte[]{0}));
    }

    @Test
    void add_should_name_a_map_by_its_path_relative_to_the_map_folder(@TempDir @NotNull Path directory) throws IOException {
        Path oldStorage = directory.resolve("old");
        Path newStorage = directory.resolve("new");
        Path oldMaps = oldStorage.resolve(MAP_FOLDER);
        Path newMaps = newStorage.resolve(MAP_FOLDER);
        LocalFile hosted = createFile(oldMaps.resolve("Ladder").resolve("Lost Temple.scm"));
        RecentMapFiles recent = RecentMapFiles.read(LocalFile.of(oldStorage.resolve(RECENT_MAPS_FILE)), LocalFolder.of(oldMaps));

        recent.add(hosted);

        Assertions.assertEquals(List.of("Ladder/Lost Temple.scm"), Files.readAllLines(oldStorage.resolve(RECENT_MAPS_FILE), StandardCharsets.UTF_8));
        Assertions.assertEquals(List.of(hosted), recent.getFiles());

        // The user data is copied to another install; the old install keeps its files.
        LocalFile copied = createFile(newMaps.resolve("Ladder").resolve("Lost Temple.scm"));

        Files.copy(oldStorage.resolve(RECENT_MAPS_FILE), newStorage.resolve(RECENT_MAPS_FILE));

        Assertions.assertEquals(List.of(copied),
                                RecentMapFiles.read(LocalFile.of(newStorage.resolve(RECENT_MAPS_FILE)), LocalFolder.of(newMaps)).getFiles());
    }

    @Test
    void get_files_should_list_only_names_of_map_files_below_the_map_folder(@TempDir @NotNull Path directory) throws IOException {
        Path maps = directory.resolve(MAP_FOLDER);
        LocalFile first = createFile(maps.resolve("First.scx"));
        LocalFile second = createFile(maps.resolve("Sub").resolve("Second.SCM"));
        LocalFile outside = createFile(directory.resolve("Outside.scx"));
        Path file = directory.resolve(RECENT_MAPS_FILE);

        createFile(maps.resolve("Notes.txt"));
        Files.createDirectories(maps.resolve("Folder.scx"));
        Files.write(file, List.of(outside.getLocation(), first.getLocation(), "../Outside.scx", "Missing.scx", "Notes.txt", "Folder.scx",
                                  "First.scx", "Sub/../First.scx", "Sub/Second.SCM"), StandardCharsets.UTF_8);

        Assertions.assertEquals(List.of(first, second), RecentMapFiles.read(LocalFile.of(file), LocalFolder.of(maps)).getFiles());
    }

    @Test
    void get_labels_should_name_files_with_the_same_file_name_by_their_relative_paths(@TempDir @NotNull Path directory) {
        Path maps = directory.resolve(MAP_FOLDER);
        RecentMapFiles recent = RecentMapFiles.read(LocalFile.of(directory.resolve(RECENT_MAPS_FILE)), LocalFolder.of(maps));
        List<LocalFile> files = Stream.of("maps/Ladder/Lost Temple.scm", "maps/Lost Temple.scm", "maps/Ladder/Python.scx", "saves/Python.scx",
                                          "maps/Old/Ladder/Lost Temple.scm", "maps/Jade.scx")
                                      .map(name -> LocalFile.of(directory.resolve(name)))
                                      .toList();

        Assertions.assertEquals(List.of("Ladder/Lost Temple.scm", "Lost Temple.scm", "Ladder/Python.scx", "Python.scx", "Old/Ladder/Lost Temple.scm",
                                        "Jade.scx"), recent.getLabels(files));
    }

    @Test
    void add_should_not_keep_a_file_outside_the_map_folder(@TempDir @NotNull Path directory) throws IOException {
        Path maps = directory.resolve(MAP_FOLDER);
        Path file = directory.resolve(RECENT_MAPS_FILE);
        RecentMapFiles recent = RecentMapFiles.read(LocalFile.of(file), LocalFolder.of(maps));

        recent.add(createFile(directory.resolve("Outside.scx")));
        recent.add(LocalFile.of(maps));

        Assertions.assertEquals(List.of(), RecentItems.read(LocalFile.of(file)).getItems());
        Assertions.assertEquals(List.of(), recent.getFiles());
    }
}
