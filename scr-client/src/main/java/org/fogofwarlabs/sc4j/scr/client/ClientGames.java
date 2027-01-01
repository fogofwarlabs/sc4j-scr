package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewJumps;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundTable;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.ChatHistory;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the loaded game of the client, the interface of the game and the player whose console is shown. A new game is set before the interface
 * of the previous game closes.
 */
final class ClientGames {
    private final @NotNull ClientOptions options;

    /**
     * The loaded game, or {@code null} for none; the thread of the tick watch reads it ({@link LiveReplayWriter#saveStalled}).
     */
    private volatile @Nullable LoadedGame game;
    private @Nullable GameInterface gameInterface;

    private int consolePlayer;
    private boolean replayControls;

    /**
     * Creates a {@link ClientGames} instance without a game, with the console player and the replay controls of the options.
     *
     * @param options the options of the run
     */
    ClientGames(@NotNull ClientOptions options) {
        this.options = options;

        this.game          = null;
        this.gameInterface = null;

        this.consolePlayer  = Math.max(0, options.getConsolePlayer());
        this.replayControls = options.getConsolePlayer() < 0 || options.isConsoleReplayControls();
    }

    /**
     * @return {@code true} if a game is loaded, {@code false} otherwise
     */
    boolean isLoaded() {
        return this.game != null;
    }

    /**
     * @return the loaded game, or {@code null} for none
     */
    @Nullable LoadedGame findGame() {
        return this.game;
    }

    /**
     * Sets the loaded game. The interface and the console player stay as they are.
     *
     * @param game the loaded game, or {@code null} for none
     */
    void setGame(@Nullable LoadedGame game) {
        this.game = game;
    }

    /**
     * @return the loaded game
     * @throws IllegalStateException if no game is loaded
     */
    @NotNull LoadedGame requireGame() {
        LoadedGame current = this.game;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No game is loaded.");
        }

        return current;
    }

    /**
     * @return the session of the loaded game, or {@code null} without a game
     */
    @Nullable ClientSession findSession() {
        LoadedGame current = this.game;

        return current == null ? null : current.getSession();
    }

    /**
     * @return the session of the loaded game
     * @throws IllegalStateException if no game is loaded
     */
    @NotNull ClientSession requireSession() {
        return this.requireGame().getSession();
    }

    /**
     * @return the presenter of the loaded game's events
     * @throws IllegalStateException if no game is loaded
     */
    @NotNull GamePresenter requirePresenter() {
        return this.requireGame().getPresenter();
    }

    /**
     * @return the outcome boxes of the loaded game
     * @throws IllegalStateException if no game is loaded
     */
    @NotNull OutcomeDialogs requireOutcomes() {
        return this.requireGame().getOutcomes();
    }

    /**
     * @return {@code true} if an outcome box of the loaded game is open, {@code false} otherwise
     */
    boolean isOutcomeOpen() {
        LoadedGame current = this.game;

        return current != null && current.getOutcomes().isOpen();
    }

    /**
     * @return {@code true} if the loaded game is a live game, {@code false} otherwise
     */
    boolean isLiveSession() {
        ClientSession current = this.findSession();

        return current != null && current.isLive();
    }

    /**
     * @return the interface of the game, or {@code null} for none
     */
    @Nullable GameInterface findInterface() {
        return this.gameInterface;
    }

    /**
     * @return the interface of the game
     * @throws IllegalStateException if there is none
     */
    @NotNull GameInterface requireInterface() {
        GameInterface current = this.gameInterface;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No game interface exists.");
        }

        return current;
    }

    /**
     * Sets the interface of the game.
     *
     * @param gameInterface the interface, or {@code null} for none
     */
    void setInterface(@Nullable GameInterface gameInterface) {
        this.gameInterface = gameInterface;
    }

    /**
     * @return the console view of the game, or {@code null} without one
     */
    @Nullable ConsoleView findConsoleView() {
        GameInterface current = this.gameInterface;

        return current == null ? null : current.findConsoleView();
    }

    /**
     * @return the console view of the game
     * @throws IllegalStateException if there is none
     */
    @NotNull ConsoleView requireConsoleView() {
        ConsoleView current = this.findConsoleView();

        if (current == null) {
            throw Exceptions.newIllegalStateException("No game console exists.");
        }

        return current;
    }

    /**
     * @return the console model of the game, or {@code null} without one
     */
    @Nullable ConsoleModel findConsoleModel() {
        GameInterface current = this.gameInterface;

        return current == null ? null : current.findConsoleModel();
    }

    /**
     * @return the console model of the game
     * @throws IllegalStateException if there is none
     */
    @NotNull ConsoleModel requireConsoleModel() {
        ConsoleModel current = this.findConsoleModel();

        if (current == null) {
            throw Exceptions.newIllegalStateException("No game console exists.");
        }

        return current;
    }

    /**
     * @return the world interface of the game, or {@code null} without one
     */
    @Nullable WorldInterface findWorldInterface() {
        GameInterface current = this.gameInterface;

        return current == null ? null : current.findWorldInterface();
    }

    /**
     * @return the world interface of the game
     * @throws IllegalStateException if there is none
     */
    @NotNull WorldInterface requireWorldInterface() {
        WorldInterface current = this.findWorldInterface();

        if (current == null) {
            throw Exceptions.newIllegalStateException("No world interface exists.");
        }

        return current;
    }

    /**
     * @return the stored views of the game and the jumps to them, or {@code null} without an interface
     */
    @Nullable ViewJumps findViewJumps() {
        GameInterface current = this.gameInterface;

        return current == null ? null : current.findViewJumps();
    }

    /**
     * @return the message history of the game, or {@code null} without an interface
     */
    @Nullable ChatHistory findChatHistory() {
        GameInterface current = this.gameInterface;

        return current == null ? null : current.getChatHistory();
    }

    /**
     * @return the game menu of the game, or {@code null} without one
     */
    @Nullable GameMenus findMenus() {
        GameInterface current = this.gameInterface;

        return current == null ? null : current.findMenus();
    }

    /**
     * @return the game menu of the game
     * @throws IllegalStateException if there is none
     */
    @NotNull GameMenus requireMenus() {
        GameMenus current = this.findMenus();

        if (current == null) {
            throw Exceptions.newIllegalStateException("No game menu exists.");
        }

        return current;
    }

    /**
     * @return {@code true} if a popup of the game is open, a page of the game menu or an outcome box, {@code false} otherwise
     */
    boolean isPopupOpen() {
        GameInterface current = this.gameInterface;

        return current != null && current.isPopupOpen();
    }

    /**
     * @return {@code true} if the waiting dialog of a network game is open, {@code false} otherwise
     */
    boolean isWaitDialogOpen() {
        GameMenus current = this.findMenus();

        return current != null && current.findWaitDialog() != null;
    }

    /**
     * @return the sound names of the game, or {@code null} without them
     */
    @Nullable SoundTable findSoundTable() {
        GameInterface current = this.gameInterface;

        return current == null ? null : current.findSoundTable();
    }

    /**
     * @return the player whose console is shown, or a negative value to show no console
     */
    int getConsolePlayer() {
        return this.consolePlayer;
    }

    /**
     * Sets the player whose console is shown.
     *
     * @param consolePlayer the player whose console is shown, or a negative value to show no console
     */
    void setConsolePlayer(int consolePlayer) {
        this.consolePlayer = consolePlayer;
    }

    /**
     * @return {@code true} if the console of a replay shows the controls of the replay viewer, {@code false} if it shows a player's console
     */
    boolean isReplayControls() {
        return this.replayControls;
    }

    /**
     * Sets whether the controls of the replay viewer are shown.
     *
     * @param replayControls {@code true} to show the controls of the replay viewer, {@code false} to show a player's console
     */
    void setReplayControls(boolean replayControls) {
        this.replayControls = replayControls;
    }

    /**
     * Chooses the console of the loaded game: a live game shows the console of its local player, a replay the console of the options.
     *
     * @throws IllegalStateException if no game is loaded
     */
    void resetConsole() {
        ClientSession current = this.requireSession();

        if (current.isLive()) {
            this.consolePlayer  = current.getLocalPlayer();
            this.replayControls = false;
        } else {
            this.consolePlayer  = Math.max(0, this.options.getConsolePlayer());
            this.replayControls = this.options.getConsolePlayer() < 0 || this.options.isConsoleReplayControls();
        }
    }

    /**
     * @return {@code true} if the console of the game is shown: the game plays, has units, a console view and a console player, {@code false} otherwise
     */
    boolean isConsoleShown() {
        ClientSession current = this.findSession();

        return this.consolePlayer >= 0 && this.findConsoleView() != null && current != null && current.isPlaybackRequested() &&
               current.getView().getUnitSystem().getUnitPool() != null;
    }

    /**
     * @return {@code true} if the console is drawn: shown, and not hidden by the game's plugins, {@code false} otherwise
     */
    boolean isConsoleDrawn() {
        if (!this.isConsoleShown()) {
            return false;
        }

        ScrGameView gameView = this.requireSession().getView();

        return !gameView.hasPlugins() || !gameView.isConsoleHidden();
    }

    /**
     * @return {@code true} if the console is shown and the game's plugins hide its text box, the whole console or the text box dialog ({@link ScrGameView#isDialogHidden}), {@code false} otherwise
     */
    boolean isTextBoxHidden() {
        if (!this.isConsoleShown()) {
            return false;
        }

        ScrGameView gameView = this.requireSession().getView();

        return gameView.hasPlugins() && gameView.isDialogHidden(ScrConsolePlacement.Dialog.TEXT_BOX);
    }

    /**
     * @return {@code true} if the console is shown and the game's plugins make the play view the whole game screen height ({@link ScrGameView#isPlayViewFullHeight}), {@code false} otherwise
     */
    boolean isPlayViewFullHeight() {
        if (!this.isConsoleShown()) {
            return false;
        }

        ScrGameView gameView = this.requireSession().getView();

        return gameView.hasPlugins() && gameView.isPlayViewFullHeight();
    }

    /**
     * @param input a kind of the local player's camera input
     * @return {@code true} if a game runs whose plugins block the input ({@link ScrGameView#isCameraInputBlocked}), {@code false} otherwise
     */
    boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
        ClientSession current = this.findSession();

        return current != null && current.getView().isCameraInputBlocked(input);
    }

    /**
     * Finds the minimap of the drawn console at a window point ({@link ConsoleView#getMinimapGeometry}): while the console is not drawn, no
     * minimap takes the pointer.
     *
     * @param screenX the window x
     * @param screenY the window y
     * @return the minimap geometry, or {@code null} while the console is not drawn or shows no minimap
     */
    int @Nullable [] findMinimapGeometry(float screenX, float screenY) {
        ConsoleView console = this.findConsoleView();

        return console != null && this.isConsoleDrawn() ? console.getMinimapGeometry(screenX, screenY) : null;
    }


    /**
     * Closes the open page of the game menu, if the game has a menu.
     */
    void closeMenuPage() {
        GameMenus menus = this.findMenus();

        if (menus != null) {
            menus.closePage();
        }
    }

    /**
     * Closes the game menu of the game, if it has one.
     */
    void closeMenus() {
        GameMenus menus = this.findMenus();

        if (menus != null) {
            menus.close();
        }
    }
}
