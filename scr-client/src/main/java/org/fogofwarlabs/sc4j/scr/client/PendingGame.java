package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameSession;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.room.SavedGame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Names a requested game that is not loaded yet: a file (a replay or a map), the game of the launch options or a game that the menus requested. A
 * campaign mission has no file.
 */
final class PendingGame {
    /**
     * Creates a {@link PendingGame} instance for a file.
     *
     * @param file the replay or map
     * @return the created {@link PendingGame} instance
     */
    static @NotNull PendingGame ofFile(@NotNull LocalFile file) {
        return new PendingGame(file.getName(), file, null);
    }

    /**
     * Creates a {@link PendingGame} instance for the game of the launch options.
     *
     * @param melee the game creation options
     * @return the created {@link PendingGame} instance
     */
    static @NotNull PendingGame ofLaunch(ClientOptions.@NotNull Melee melee) {
        LocalFile map = melee.getMap();

        return map != null ? ofFile(map) : new PendingGame(String.valueOf(melee.getCampaign()), null, null);
    }

    /**
     * Creates a {@link PendingGame} instance for a game that the menus requested.
     *
     * @param request the request of the menus
     * @return the created {@link PendingGame} instance
     */
    static @NotNull PendingGame ofRequest(@NotNull GlueGameRequest request) {
        LocalFile path = request.getPath();

        return new PendingGame(path != null ? path.getName() : "campaign-" + request.getCampaignMission(), path, request);
    }

    /**
     * Finds the map that the saved game of a request names.
     *
     * @param request the request of the menus
     * @param files   the files of the mod
     * @return the map file, or {@code null} for another game, a saved game that names no map and one that cannot be read, whose load fails
     */
    private static @Nullable LocalFile findSavedMap(@NotNull GlueGameRequest request, @NotNull ModFiles files) {
        LanClient client = request.getLanClient();

        if (client != null) {
            SavedGame saved = client.getSavedGame();

            return saved == null ? null : saved.findMapFile();
        }

        LocalFile file = request.getPath();

        if (request.getKind() != GlueGameRequest.Kind.SAVED_GAME || file == null) {
            return null;
        }

        try {
            return SavedGame.findMapFile(SaveGameSession.read(SaveGameFile.parse(file.readAllBytes())).getSetup(), files);
        } catch (IOException | RuntimeException exception) {
            return null;
        }
    }


    private final @NotNull String name;
    private final @Nullable LocalFile file;
    private final @Nullable GlueGameRequest request;

    private PendingGame(@NotNull String name, @Nullable LocalFile file, @Nullable GlueGameRequest request) {
        this.name    = name;
        this.file    = file;
        this.request = request;
    }

    /**
     * @return the name of the file or the mission
     */
    @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the replay, map or saved game, or {@code null} for a campaign mission
     */
    @Nullable LocalFile findFile() {
        return this.file;
    }

    /**
     * @return the request of the menus, which holds the setup of the game, or {@code null} for a file or the game of the launch options
     */
    @Nullable GlueGameRequest findRequest() {
        return this.request;
    }


    /**
     * Finds the files that the load reads: the file of the game and, for a saved game, the map it names.
     *
     * @param files the files of the mod
     * @return the files, which need not exist
     */
    @NotNull List<@NotNull LocalFile> findFiles(@NotNull ModFiles files) {
        List<LocalFile> found = new ArrayList<>();
        LocalFile map = this.request == null ? null : findSavedMap(this.request, files);

        if (this.file != null) {
            found.add(this.file);
        }

        if (map != null) {
            found.add(map);
        }

        return found;
    }

    /**
     * @return the file, or the name of the mission, for a log
     */
    @Override
    public @NotNull String toString() {
        return this.file == null ? this.name : this.file.toString();
    }
}
