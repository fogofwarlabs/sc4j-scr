package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Calls the {@link ScrContentExtension} implementations that the jar of the running mod names ({@link ScrExtensionUtils#load}).
 */
public final class ScrContentExtensionUtils {
    private static final @NotNull List<@NotNull ScrContentExtension> EXTENSIONS = ScrExtensionUtils.load(ScrContentExtension.class);

    /**
     * Extends the installed data with every extension in extension order ({@link ScrContentExtension#extendInstalledData}).
     *
     * @param installed the installed data, right after it is loaded
     * @throws IOException if a file an extension reads cannot be read
     */
    public static void extendInstalledData(@NotNull GameData installed) throws IOException {
        for (ScrContentExtension extension : EXTENSIONS) {
            extension.extendInstalledData(installed);
        }
    }

    /**
     * Extends a game's own tables with every extension in extension order ({@link ScrContentExtension#extendGameData}).
     *
     * @param game the game's own data, right after the game is created
     */
    public static void extendGameData(@NotNull GameData game) {
        for (ScrContentExtension extension : EXTENSIONS) {
            extension.extendGameData(game);
        }
    }

    private ScrContentExtensionUtils() {
    }
}
