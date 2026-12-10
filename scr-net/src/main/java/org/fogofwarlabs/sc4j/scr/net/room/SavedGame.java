package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameInformation;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameSession;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A multiplayer saved game that a game room loads: the file, its identity ({@link SaveGameInformation}) and the lobby the saved game started
 * from, resolved again with its seed.
 * <p>
 * The host creates the room from its file; a joiner finds its own file by the advertised save ID ({@link #find}). Every machine starts the game
 * from its own file.
 */
public final class SavedGame {
    private static final @NotNull Logger LOGGER = Logger.of(SavedGame.class);

    /**
     * Creates a {@link SavedGame} instance from a multiplayer saved game file.
     *
     * @param file the saved game file
     * @return the created {@link SavedGame} instance
     * @throws IOException if the file cannot be parsed as a multiplayer saved game
     */
    public static @NotNull SavedGame read(@NotNull Path file) throws IOException {
        SaveGameFile saved = SaveGameFile.parse(Files.readAllBytes(file));
        SaveGameInformation information = SaveGameInformation.read(saved);
        SaveGameSession session = SaveGameSession.read(saved);
        MeleeGameSetup setup = session.getSetup();

        if (!setup.isNetwork()) {
            throw Exceptions.newIOException("The saved game {0} is not a network game.", file.getFileName());
        }

        MeleeGameSetup.PlayerRecord[] records = setup.resolve(session.getSeed(), new int[PlayerTable.PLAYABLE_PLAYER_SLOTS]);

        return new SavedGame(file, information, setup, records);
    }

    /**
     * Finds the saved game of a save ID among a folder's files of a save format ({@link #list}), in name order. Unreadable files are skipped.
     *
     * @param directory  the saved game folder
     * @param format     the multiplayer save format of the client's product ({@code mlx} or {@code mlt} files)
     * @param saveGameId the save ID
     * @return the saved game, or {@code null} when no readable file has the save ID
     */
    public static @Nullable SavedGame find(@NotNull Path directory, @NotNull GameFileFormat<?> format, int saveGameId) {
        for (Path candidate : list(directory, format)) {
            try {
                SaveGameInformation information = SaveGameInformation.read(Files.readAllBytes(candidate));

                if (information.getSaveGameId() == saveGameId) {
                    return read(candidate);
                }
            } catch (IOException | RuntimeException exception) {
                LOGGER.info("LAN SAVED GAME SKIPPED: " + candidate.getFileName() + ": " + exception.getMessage());
            }
        }

        return null;
    }

    /**
     * Lists a folder's saved games of a save format, the files of its file name extension, in name order, ignoring case.
     *
     * @param directory the saved game folder
     * @param format    the save format
     * @return the files, empty when the folder does not exist
     */
    public static @NotNull List<Path> list(@NotNull Path directory, @NotNull GameFileFormat<?> format) {
        List<Path> files = new ArrayList<>();

        if (!Files.isDirectory(directory)) {
            return files;
        }

        String suffix = ("." + format.getFileExtension()).toLowerCase(Locale.ROOT);

        try (DirectoryStream<Path> children = Files.newDirectoryStream(directory)) {
            for (Path child : children) {
                Path name = child.getFileName();

                if (name != null && Files.isRegularFile(child) && name.toString().toLowerCase(Locale.ROOT).endsWith(suffix)) {
                    files.add(child);
                }
            }
        } catch (IOException exception) {
            LOGGER.warning("LAN SAVED GAMES UNREADABLE: " + directory + ": " + exception.getMessage());
        }

        files.sort((first, second) -> String.valueOf(first.getFileName()).compareToIgnoreCase(String.valueOf(second.getFileName())));

        return files;
    }


    private final @NotNull Path file;
    private final @NotNull SaveGameInformation information;

    private final @NotNull MeleeGameSetup setup;
    private final MeleeGameSetup.@NotNull PlayerRecord @NotNull [] records;

    private SavedGame(@NotNull Path file, @NotNull SaveGameInformation information,
                      @NotNull MeleeGameSetup setup, MeleeGameSetup.@NotNull PlayerRecord @NotNull [] records) {
        this.file        = file;
        this.information = information;

        this.setup   = setup;
        this.records = records;
    }

    /**
     * @return the saved game file
     */
    public @NotNull Path getFile() {
        return this.file;
    }

    /**
     * @return the saved game's identity
     */
    public @NotNull SaveGameInformation getInformation() {
        return this.information;
    }

    /**
     * @return the lobby the saved game started from
     */
    public @NotNull MeleeGameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the saved game's options, the {@code 32} bytes its template holds
     */
    public @NotNull RoomGameOptions getOptions() {
        return RoomGameOptions.parse(this.setup.getTemplate().encode());
    }

    /**
     * @return the saved game's twelve records at its start, resolved with its seed; a new array
     */
    public MeleeGameSetup.@NotNull PlayerRecord @NotNull [] getRecords() {
        return this.records.clone();
    }
}
