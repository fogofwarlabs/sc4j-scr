package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Resolves the client's folders in the mod's files ({@link ModFiles}): the map folder of the mod's storage folder with the replays and the
 * saved games in it, the client's own folders and files in the storage folder (single player IDs, desync dumps, the recent maps), user paths
 * relative to the storage folder, and the data directory used when none is given explicitly.
 * <p>
 * The replay and saved game folders lie in the map folder: {@code Replays}, and {@code Save} with the saved games of network games and one
 * folder per single player ID for the saved games of single player games.
 */
public final class InstallLayout {
    /**
     * The default data directory name.
     */
    public static final @NotNull String DATA_FOLDER = "data";
    /**
     * The folder of the desync dumps a network game writes at its first desync.
     */
    public static final @NotNull String DESYNC_FOLDER = "desyncs";
    /**
     * The folder of the single player IDs.
     */
    public static final @NotNull String CHARACTER_FOLDER = "characters";
    /**
     * The replay folder in the map folder.
     */
    public static final @NotNull String REPLAY_FOLDER = "Replays";
    /**
     * The saved game folder in the map folder: the saved games of network games and a folder per single player ID.
     */
    public static final @NotNull String SAVE_FOLDER = "Save";
    /**
     * The file of the maps this client hosted last.
     */
    public static final @NotNull String RECENT_MAPS_FILE = "recent-maps.txt";

    /**
     * The JVM property that names the data directory for development runs and tests.
     */
    public static final @NotNull String DATA_PROPERTY = "sc4j.data";

    private static final @NotNull String BUILD_INFO_FILE = ".build.info";

    private static final @NotNull String DEFAULT_SOURCE = "default";
    private static final @NotNull String OPTION_SOURCE = "option paths.data";
    private static final @NotNull String PROPERTY_SOURCE_PREFIX = "-D";

    /**
     * A StarCraft: Remastered data directory and the setting it came from.
     */
    public static final class DataDirectory {
        private final @NotNull LocalFolder path;
        private final @NotNull String source;

        /**
         * Creates a {@link DataDirectory} instance.
         *
         * @param path   the data directory
         * @param source the configuration source of the directory
         */
        public DataDirectory(@NotNull LocalFolder path, @NotNull String source) {
            this.path   = path;
            this.source = source;
        }

        /**
         * @return the directory
         */
        public @NotNull LocalFolder getPath() {
            return this.path;
        }

        /**
         * @return where the directory was configured
         */
        public @NotNull String getSource() {
            return this.source;
        }

        /**
         * @return {@code true} if the directory holds a StarCraft: Remastered installation ({@link InstallLayout#isDataDirectory}), {@code false}
         *         otherwise
         */
        public boolean isPresent() {
            return isDataDirectory(this.path);
        }

        /**
         * Describes the missing installation and how to set its directory.
         *
         * @return the message shown when the installation is missing: the path tried, its source and how to set it
         */
        public @NotNull String describeMissing() {
            return "StarCraft: Remastered data not found at " + this.path.getLocation() + " (" + this.source + "). " +
                   "Copy the game's data (the folder holding .build.info and Data) to " +
                   (this.source.equals(DEFAULT_SOURCE) ? "that folder" : "the default folder next to the executable") +
                   ", or point to it with --data <folder> or the option paths.data.";
        }
    }

    /**
     * Checks whether a directory holds a StarCraft: Remastered installation.
     *
     * @param directory a candidate data directory
     * @return {@code true} if {@code .build.info} is in it (with its {@code Data} folder), {@code false} otherwise
     */
    public static boolean isDataDirectory(@NotNull LocalFolder directory) {
        return directory.getFile(BUILD_INFO_FILE).exists();
    }

    /**
     * Creates a {@link InstallLayout} instance over the files of the mod.
     *
     * @param files the mod's files
     * @return the created {@link InstallLayout} instance
     */
    public static @NotNull InstallLayout of(@NotNull ModFiles files) {
        return new InstallLayout(files);
    }


    private final @NotNull ModFiles files;

    /**
     * Creates a {@link InstallLayout} instance.
     *
     * @param files the mod's files
     */
    private InstallLayout(@NotNull ModFiles files) {
        this.files = files;
    }

    /**
     * @return the files of the mod
     */
    public @NotNull ModFiles getFiles() {
        return this.files;
    }

    /**
     * @return the mod's storage folder, the root of relative user paths
     */
    public @NotNull LocalFolder getRoot() {
        return this.files.getStorageFolder();
    }

    /**
     * @return {@code <storage>/data}, the data directory used when none is given explicitly
     */
    public @NotNull LocalFolder getDefaultDataDirectory() {
        return this.files.getFolder(DATA_FOLDER);
    }

    /**
     * Returns the mod's map folder ({@link ModFiles#getMapsFolder}), the only folder the map browser lists and the only folder a network
     * joiner searches for a map or a saved game, with all its subfolders, the replay and saved game folders among them.
     *
     * @return the mod's map folder
     */
    public @NotNull LocalFolder getMapDirectory() {
        return this.files.getMapsFolder();
    }

    /**
     * @return {@code <maps>/Replays}, the folder of the replays the client writes and lists
     */
    public @NotNull LocalFolder getReplayDirectory() {
        return this.getMapDirectory().getFolder(REPLAY_FOLDER);
    }

    /**
     * @return {@code <storage>/desyncs}
     */
    public @NotNull LocalFolder getDesyncDirectory() {
        return this.files.getFolder(DESYNC_FOLDER);
    }

    /**
     * @return {@code <maps>/Save}, the folder of the saved games of network games and of the single player IDs' saved game folders
     */
    public @NotNull LocalFolder getSaveDirectory() {
        return this.getMapDirectory().getFolder(SAVE_FOLDER);
    }

    /**
     * @return {@code <storage>/characters}
     */
    public @NotNull LocalFolder getCharacterDirectory() {
        return this.files.getFolder(CHARACTER_FOLDER);
    }

    /**
     * @return {@code <storage>/recent-maps.txt}
     */
    public @NotNull LocalFile getRecentMapsFile() {
        return this.files.getFile(RECENT_MAPS_FILE);
    }

    /**
     * Resolves a relative user path under the storage folder and preserves an absolute user path.
     *
     * @param path the input or output path
     * @return the file in the storage folder, or the file of the absolute path
     * @throws IllegalArgumentException if the text names no file, or a relative path leaves the storage folder
     */
    public @NotNull LocalFile resolveUserPath(@NotNull String path) {
        return this.files.getFile(path);
    }

    /**
     * Resolves the path of a user's folder as {@link #resolveUserPath} does.
     *
     * @param path the path
     * @return the folder in the storage folder, or the folder of the absolute path
     * @throws IllegalArgumentException if the text names no folder, or a relative path leaves the storage folder
     */
    public @NotNull LocalFolder resolveUserFolder(@NotNull String path) {
        return this.files.getFolder(path);
    }

    /**
     * Resolves the data directory from the option value, else the JVM property {@value #DATA_PROPERTY}, else {@code <storage>/data}. Relative
     * option and property values resolve under the storage folder. {@code --data} takes precedence over all of them and is handled by the launch
     * options.
     *
     * @param configured the option {@code paths.data}, or {@code null}
     * @return the data directory and where it came from
     */
    public @NotNull DataDirectory resolveDataDirectory(@Nullable String configured) {
        if (configured != null) {
            return new DataDirectory(this.resolveUserFolder(configured), OPTION_SOURCE);
        }

        String property = System.getProperty(DATA_PROPERTY, "");

        if (!property.isBlank()) {
            return new DataDirectory(this.resolveUserFolder(property), PROPERTY_SOURCE_PREFIX + DATA_PROPERTY);
        }

        return new DataDirectory(this.getDefaultDataDirectory(), DEFAULT_SOURCE);
    }
}
