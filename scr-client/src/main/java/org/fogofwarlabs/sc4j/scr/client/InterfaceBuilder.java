package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Builds the interface of the loaded game: the interface itself when the game is loaded, and its model, its world interface and its game menu for
 * each state of the session.
 */
final class InterfaceBuilder {
    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull AssetWarnings warnings;

    private final @NotNull GameViewport viewport;
    private final @NotNull GamePointer pointer;
    private final @NotNull ReplayPlayback playback;
    private final @NotNull WindowDisplay display;

    private final @NotNull ScrTextPresenter textPresenter;
    private final @NotNull GlueState glueState;
    private final @NotNull GameDialogs dialogs;
    private final @NotNull TriggerSounds triggerSounds;
    private final @NotNull GameExit exit;

    /**
     * Creates an {@link InterfaceBuilder} instance.
     *
     * @param client        the engine client, whose scene holds the game screen
     * @param options       the options of the run
     * @param games         the loaded game, which receives the interface
     * @param contexts      the client resources
     * @param warnings      shows the assets that cannot be loaded
     * @param viewport      the screen geometry of the game
     * @param pointer       the pointer over the loaded game
     * @param playback      the playback, which the interface controls
     * @param display       the window mode, which the accelerators of the console depend on
     * @param textPresenter how the client shows map texts
     * @param glueState     the menus, whose options keep the choices of the tips
     * @param dialogs       opens the popups of the menus over the game
     * @param triggerSounds the trigger sounds, which stop when a page of the game menu opens
     * @param exit          ends the game for the game menu
     */
    InterfaceBuilder(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull ClientContextSource contexts,
                     @NotNull AssetWarnings warnings, @NotNull GameViewport viewport, @NotNull GamePointer pointer, @NotNull ReplayPlayback playback,
                     @NotNull WindowDisplay display, @NotNull ScrTextPresenter textPresenter, @NotNull GlueState glueState,
                     @NotNull GameDialogs dialogs, @NotNull TriggerSounds triggerSounds, @NotNull GameExit exit) {
        this.client   = client;
        this.options  = options;
        this.games    = games;
        this.contexts = contexts;
        this.warnings = warnings;

        this.viewport = viewport;
        this.pointer  = pointer;
        this.playback = playback;
        this.display  = display;

        this.textPresenter = textPresenter;
        this.glueState     = glueState;
        this.dialogs       = dialogs;
        this.triggerSounds = triggerSounds;
        this.exit          = exit;
    }


    /**
     * Opens the interface of a loaded game ({@link GameInterface#open}). The interface of the game before it must be closed
     * ({@link GameExit#closeInterface}).
     *
     * @param game the loaded game
     * @throws IOException if the client resources cannot be opened
     */
    void open(@NotNull LoadedGame game) throws IOException {
        GameInterface opened = new GameInterface(game, this.client, this.contexts.require(), this.options, this.viewport, this.pointer, this.playback,
                                                 this.warnings);

        this.games.setInterface(opened);

        opened.open(game.getSession().getView().getMap().getTileset());
    }

    /**
     * Builds the interface of the loaded game for the present state of its session ({@link GameInterface#follow}). A new state also gets its game
     * menu and, in a live game, the unit speech and the tips of the start.
     */
    void follow() {
        GameInterface shown = this.games.findInterface();

        if (shown == null || !shown.follow()) {
            return;
        }

        if (this.games.requireSession().isLive()) {
            this.games.requirePresenter().connectInterface(shown);
        }

        GameMenus menus = new GameMenus(this.games.requireGame(), shown, this.textPresenter, this.options, this.glueState, this.dialogs,
                                        this.triggerSounds, this.warnings, this.exit);

        shown.setMenus(menus);
        menus.open();
        this.games.requireOutcomes().close();

        if (this.games.isConsoleShown()) {
            menus.openStartupTips();
        }
    }

    /**
     * Updates the console of the loaded game for the state after the frames of the pass ({@link GameInterface#update}), with the command display of
     * the game screen. The interface is built for a new state before ({@link #follow}). The console of a live game shows the local player of the
     * session ({@link ClientSession#getLocalPlayer()}), which the game's map can change.
     *
     * @throws IllegalStateException if the game has no interface
     */
    void updateConsole() {
        this.follow();

        ClientSession session = this.games.requireSession();
        ConsoleModel model = this.games.findConsoleModel();

        if (session.isLive() && model != null) {
            int player = session.getLocalPlayer();

            this.games.setConsolePlayer(player);
            model.changeOwnLocalPlayer(player);
        }

        GameScreen screen = GameScene.findScreen(this.client);

        this.games.requireInterface().update(this.games.getConsolePlayer(), this.games.isReplayControls(), !this.display.isFullScreen(),
                                             screen == null ? null : screen.getHud().findCommandDisplay());
    }
}
