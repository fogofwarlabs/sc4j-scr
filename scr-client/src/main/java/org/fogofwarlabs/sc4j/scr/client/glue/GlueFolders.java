package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.client.ClientPlayer;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameKind;
import org.fogofwarlabs.sc4j.scr.net.lan.LanMapTransfer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Holds the folders and files of the install layout that the glue screens read and write ({@link InstallLayout}): single-player IDs, maps, replays,
 * saved games and the recently hosted maps. The Beacon.Link block list is the run's account's ignore list
 * ({@link CommunitySession#getIgnored()}).
 */
public final class GlueFolders {
    /**
     * Creates a {@link GlueFolders} instance over the folders of an install layout.
     *
     * @param layout the install layout
     * @return the created {@link GlueFolders} instance
     */
    public static @NotNull GlueFolders of(@NotNull InstallLayout layout) {
        return new GlueFolders(layout.getCharacterDirectory(), layout.getMapDirectory(), layout.getReplayDirectory(), layout.getSaveDirectory(),
                               layout.getRecentMapsFile());
    }

    /**
     * Checks whether a file or folder lies in a folder itself, not in a folder below it.
     *
     * @param path its path relative to the folder with {@code /}, empty for the folder itself, or {@code null} outside the folder
     * @return {@code true} if it lies in the folder itself, {@code false} otherwise
     */
    private static boolean isDirectlyInside(@Nullable String path) {
        return path != null && !path.isEmpty() && path.indexOf('/') < 0;
    }


    private final @NotNull LocalFolder characterDirectory;
    private final @NotNull LocalFolder mapDirectory;
    private final @NotNull LocalFolder replayDirectory;
    private final @NotNull LocalFolder saveDirectory;
    private final @NotNull LocalFile recentMapsFile;

    /**
     * Creates a {@link GlueFolders} instance.
     *
     * @param characterDirectory the single-player ID folder
     * @param mapDirectory       the map folder
     * @param replayDirectory    the replay folder
     * @param saveDirectory      the folder of the saved games of network games and of the IDs' saved-game folders
     * @param recentMapsFile     the file of the recently hosted maps
     */
    private GlueFolders(@NotNull LocalFolder characterDirectory, @NotNull LocalFolder mapDirectory, @NotNull LocalFolder replayDirectory,
                        @NotNull LocalFolder saveDirectory, @NotNull LocalFile recentMapsFile) {
        this.characterDirectory = characterDirectory;
        this.mapDirectory       = mapDirectory;
        this.replayDirectory    = replayDirectory;
        this.saveDirectory      = saveDirectory;
        this.recentMapsFile     = recentMapsFile;
    }

    /**
     * @return the single-player ID folder
     */
    public @NotNull LocalFolder getCharacterDirectory() {
        return this.characterDirectory;
    }

    /**
     * @return the folder of the local IDs: the {@value ClientPlayer#LOCAL_ID_FOLDER} subfolder of the single-player ID folder
     */
    public @NotNull LocalFolder getLocalIdDirectory() {
        return this.characterDirectory.getFolder(ClientPlayer.LOCAL_ID_FOLDER);
    }

    /**
     * @return the map folder
     */
    public @NotNull LocalFolder getMapDirectory() {
        return this.mapDirectory;
    }

    /**
     * @return the map folders a LAN client searches for a lobby's map and saved game: the map folder alone, with downloads in its {@link LanMapTransfer#DOWNLOAD_FOLDER} subfolder
     */
    public @NotNull MapFolders getLanMapFolders() {
        return MapFolders.of(List.of(this.mapDirectory), LanMapTransfer.DOWNLOAD_FOLDER);
    }

    /**
     * @return the replay folder
     */
    public @NotNull LocalFolder getReplayDirectory() {
        return this.replayDirectory;
    }

    /**
     * Returns the saved-game folder of a player's single-player games.
     *
     * @param player the player
     * @return the player's folder in the save folder ({@link ClientPlayer#getSaveDirectory(LocalFolder)})
     */
    public @NotNull LocalFolder getSaveDirectory(@NotNull ClientPlayer player) {
        return player.getSaveDirectory(this.saveDirectory);
    }

    /**
     * Returns the folder of the saved games of network games: the save folder in the map folder, which also holds the players' folders of
     * single-player saved games ({@link #getSaveDirectory(ClientPlayer)}).
     *
     * @return the save folder
     */
    public @NotNull LocalFolder getNetworkSaveDirectory() {
        return this.saveDirectory;
    }

    /**
     * @return the file of the maps this client hosted last
     */
    public @NotNull LocalFile getRecentMapsFile() {
        return this.recentMapsFile;
    }


    /**
     * Checks whether a file is a saved game of network games: a file in the save folder itself with the extension of a saved-game kind,
     * ignoring case.
     *
     * @param file the file
     * @param kind the saved-game kind of the network games
     * @return {@code true} if the file is a saved game of the kind in the save folder, {@code false} otherwise
     */
    public boolean isNetworkSavedGame(@NotNull LocalFile file, @NotNull SaveGameKind kind) {
        return isDirectlyInside(this.saveDirectory.findRelativePath(file)) &&
               file.getName().toLowerCase(Locale.ROOT).endsWith(kind.getExtension());
    }

    /**
     * Checks whether a folder holds single-player saved games: a folder in the save folder, which is a player's folder or the
     * {@value ClientPlayer#LOCAL_ID_FOLDER} folder of the local IDs' folders.
     *
     * @param folder the folder
     * @return {@code true} if the folder lies in the save folder itself, {@code false} otherwise
     */
    public boolean isSinglePlayerSaveDirectory(@NotNull LocalFolder folder) {
        return isDirectlyInside(this.saveDirectory.findRelativePath(folder));
    }
}
