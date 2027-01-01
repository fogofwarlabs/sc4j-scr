package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.file.RecentItems;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the map files a client hosted last, newest first, for the map drop-down of the create game page: a {@link RecentItems} list that names
 * each map by its path relative to the map folder, the names of its folders and its file joined by {@code /}.
 * <p>
 * The listed files are the names that resolve to a map file below the map folder, each file once. A name with a root (an absolute path), a
 * name that leads out of the map folder and a name whose file is gone or is no map are not listed.
 */
final class RecentMapFiles {
    /**
     * Reads the list from its file.
     *
     * @param file         the list file; a file that does not exist or cannot be read is an empty list
     * @param mapDirectory the map folder, the root of the map browser
     * @return the read list, kept in the file
     */
    static @NotNull RecentMapFiles read(@NotNull LocalFile file, @NotNull LocalFolder mapDirectory) {
        return new RecentMapFiles(RecentItems.read(file), mapDirectory);
    }

    private final @NotNull RecentItems maps;
    private final @NotNull LocalFolder mapDirectory;

    private RecentMapFiles(@NotNull RecentItems maps, @NotNull LocalFolder mapDirectory) {
        this.maps         = maps;
        this.mapDirectory = mapDirectory;
    }

    /**
     * Lists the map files of the names, newest first, each file once: the map folder resolved by the name, as the map browser lists the file.
     *
     * @return the files in a new list
     */
    @NotNull List<@NotNull LocalFile> getFiles() {
        List<LocalFile> files = new ArrayList<>();

        for (String name : this.maps.getItems()) {
            LocalFile file = this.resolve(name);

            if (file != null && !files.contains(file)) {
                files.add(file);
            }
        }

        return files;
    }

    /**
     * Names map files for the map drop-down: a file by its file name, a file whose file name another of the files has by its name relative to
     * the map folder (a file outside the map folder by its file name).
     *
     * @param files the map files, as the map browser lists them
     * @return the names in the order of the files, in a new list
     */
    @NotNull List<@NotNull String> getLabels(@NotNull List<@NotNull LocalFile> files) {
        Map<String, Integer> counts = new HashMap<>();
        List<String> labels = new ArrayList<>();

        for (LocalFile file : files) {
            counts.merge(file.getName(), 1, Integer::sum);
        }

        for (LocalFile file : files) {
            String fileName = file.getName();
            String name = counts.get(fileName) > 1 ? this.findName(file) : null;

            labels.add(name == null ? fileName : name);
        }

        return labels;
    }


    /**
     * Puts a hosted map file first under its name relative to the map folder and writes the list; a file outside the map folder is not kept.
     *
     * @param file the hosted map file, as the map browser lists it
     */
    void add(@NotNull LocalFile file) {
        String name = this.findName(file);

        if (name != null) {
            this.maps.add(name);
        }
    }

    /**
     * @param file a map file, as the map browser lists it
     * @return the file's name relative to the map folder, or {@code null} if the file is not below the map folder
     */
    private @Nullable String findName(@NotNull LocalFile file) {
        return this.mapDirectory.findRelativePath(file);
    }

    /**
     * @param name a map's name relative to the map folder
     * @return the map file the name names below the map folder, or {@code null} if it names none
     */
    private @Nullable LocalFile resolve(@NotNull String name) {
        LocalFile file = this.mapDirectory.findFile(name);

        return file != null && FileBrowserScreen.isMapFile(file) ? file : null;
    }
}
