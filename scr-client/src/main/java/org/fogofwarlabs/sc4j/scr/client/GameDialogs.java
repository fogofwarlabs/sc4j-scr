package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueLoadPopup;
import org.fogofwarlabs.sc4j.scr.client.glue.popup.GlueSavePopup;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.jetbrains.annotations.NotNull;

/**
 * Opens the popups of the menus over the loaded game, the options, the save dialog and the load dialog, and determines whether a dialog is open
 * over the game and holds it.
 */
final class GameDialogs {
    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull GlueState glueState;

    /**
     * Creates a {@link GameDialogs} instance.
     *
     * @param client    the engine client, whose scene time dates the saves
     * @param games     the client's loaded game
     * @param glueState the menus, which show the popups
     */
    GameDialogs(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull GlueState glueState) {
        this.client    = client;
        this.games     = games;
        this.glueState = glueState;
    }

    /**
     * Returns whether a dialog is open over the game: a popup of the game ({@link ClientGames#isPopupOpen}), a popup of the menus
     * ({@link GlueState#isPopupOverGame}), a console dialog ({@link ConsoleView#isDialogOpen}) or the waiting dialog
     * ({@link ClientGames#isWaitDialogOpen}).
     *
     * @return {@code true} if a dialog is open over the game, {@code false} otherwise
     */
    boolean isOpen() {
        ConsoleView console = this.games.findConsoleView();

        return this.games.isPopupOpen() || this.glueState.isPopupOverGame() || console != null && console.isDialogOpen() ||
               this.games.isWaitDialogOpen();
    }

    /**
     * @return {@code true} if an open dialog ({@link #isOpen}) holds a live single-player game, {@code false} otherwise
     */
    boolean isSinglePlayerPaused() {
        return this.games.isLiveSession() && !this.games.requireSession().isNetworkGame() && this.isOpen();
    }


    /**
     * Closes the page of the game menu and opens the options popup, unless an outcome box is open.
     */
    void openOptions() {
        if (!this.games.isLoaded() || this.games.isOutcomeOpen()) {
            return;
        }

        if (this.openMenus()) {
            this.glueState.showOptions();
        }
    }

    /**
     * Closes the page of the game menu and opens the save dialog of a live game that can be saved now, unless an outcome box is open.
     *
     * @param fromMenu whether the game menu opened the dialog and opens again on Cancel
     */
    void openSaveGame(boolean fromMenu) {
        ClientSession game = this.games.findSession();
        LocalFolder directory = game == null ? null : game.getSaves().getDirectory();

        if (game == null || directory == null || this.games.isOutcomeOpen() || !game.getSaves().canOpenSaveDialog(this.client.getTime())) {
            return;
        }

        String extension = game.getSaves().getKind().getExtension();

        if (!this.openMenus()) {
            return;
        }

        this.glueState.showSaveGame(new GlueSavePopup.Target() {
            /**
             * @return the folder the dialog lists and writes into
             */
            @Override
            public @NotNull LocalFolder getDirectory() {
                return directory;
            }

            /**
             * @return the file name extension with its dot
             */
            @Override
            public @NotNull String getExtension() {
                return extension;
            }

            /**
             * @return {@code true} if the dialog saves the score screen's replay, {@code false} otherwise
             */
            @Override
            public boolean isReplay() {
                return false;
            }

            /**
             * Saves under a name: writes the replay into {@link #getDirectory()}, or sends the Save Game command whose execution writes the game.
             *
             * @param name the name the dialog read from its name box: the bytes cut to a saved game name buffer, without trailing spaces and without terminator
             * @return {@code true} if the save was written or sent, {@code false} otherwise
             */
            @Override
            public boolean save(byte @NotNull [] name) {
                game.getSaves().requestSave(name, GameDialogs.this.client.getTime());

                return true;
            }
        }, this.getConsoleRace(), saved -> this.returnToMenu(fromMenu && !saved));
    }

    /**
     * Closes the page of the game menu and opens the load dialog of a live game that can load a saved game, unless an outcome box is open.
     *
     * @param fromMenu whether the game menu opened the dialog and opens again on Cancel
     */
    void openLoadGame(boolean fromMenu) {
        ClientSession game = this.games.findSession();
        LocalFolder directory = game == null ? null : game.getSaves().getDirectory();

        if (game == null || directory == null || this.games.isOutcomeOpen() || !game.getSaves().canOpenLoadDialog()) {
            return;
        }

        String extension = game.getSaves().getKind().getExtension();

        if (!this.openMenus()) {
            return;
        }

        this.glueState.showLoadGame(new GlueLoadPopup.Source() {
            /**
             * @return the folder the dialog lists
             */
            @Override
            public @NotNull LocalFolder getDirectory() {
                return directory;
            }

            /**
             * @return the file name extension with its dot
             */
            @Override
            public @NotNull String getExtension() {
                return extension;
            }

            /**
             * Loads a saved game: sends the Load Game command in a game, or starts the game from the glue.
             *
             * @param file the picked file, in {@link #getDirectory()}
             */
            @Override
            public void load(@NotNull LocalFile file) {
                game.getSaves().requestLoad(file);
            }
        }, this.getConsoleRace(), loaded -> this.returnToMenu(fromMenu && !loaded));
    }

    /**
     * Closes the page of the game menu and opens the menus over the game.
     *
     * @return {@code true} if the menus are open, {@code false} otherwise
     */
    private boolean openMenus() {
        this.games.closeMenuPage();

        return this.glueState.openOverGame();
    }

    /**
     * @return the console race of the game, or {@code 0} without a console model
     */
    private int getConsoleRace() {
        ConsoleModel model = this.games.findConsoleModel();

        return model == null ? 0 : model.getRace();
    }

    /**
     * Opens the game page again after a closed dialog, if a game still runs.
     *
     * @param reopen whether the game page opens again
     */
    private void returnToMenu(boolean reopen) {
        GameMenus menus = this.games.findMenus();

        if (reopen && this.games.isLoaded() && menus != null) {
            menus.reopen();
        }
    }
}
