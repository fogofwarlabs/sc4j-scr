package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapDisplay;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.scr.client.cursor.ScrCursorPresenter;
import org.fogofwarlabs.sc4j.scr.client.cursor.ScrCursorResolver;
import org.fogofwarlabs.sc4j.scr.client.debug.DebugCommands;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the SC:R client's game: a running game with the glue's empty screen over it, or the client while no glue screen shows (a run without
 * menus, or before the menus open).
 * <p>
 * Its pass runs the session pass of the running game and hosts the game's {@link GameScreen}, built for every shown game session, with the
 * console's parts on its HUD while the console shows. The screen's slash commands are registered with the client's commands while the screen is
 * open. Without a game its pass updates the glue, which opens its menus as scenes of their own.
 */
final class GameScene extends ScrClientScene {
    /**
     * Finds the game scene that the window shows, also under a loading scene ({@link LoadingScene}).
     *
     * @param client the engine client
     * @return the game scene, or {@code null} if the window shows another scene
     */
    static @Nullable GameScene find(@NotNull SceneClient client) {
        return ScrClientScene.find(client) instanceof GameScene scene ? scene : null;
    }

    /**
     * Finds the game screen of the shown game session in the game scene that the window shows ({@link #getScreen}).
     *
     * @param client the engine client
     * @return the game screen, or {@code null} while none is built for the session
     */
    static @Nullable GameScreen findScreen(@NotNull SceneClient client) {
        GameScene scene = find(client);

        return scene != null ? scene.getScreen() : null;
    }

    private @Nullable GameScreen screen;
    private @Nullable ConsoleView screenConsole;
    private final @NotNull List<@NotNull ConsoleCommand> screenCommands;

    /**
     * Creates a {@link GameScene} instance of an SC:R client.
     *
     * @param scrClient the client, which the scenes share
     */
    GameScene(@NotNull ScrClient scrClient) {
        super(scrClient);

        this.screen         = null;
        this.screenConsole  = null;
        this.screenCommands = new ArrayList<>();
    }

    /**
     * Returns what the scene shows, which chooses the frame limit of the run's engine settings while it is current. The default is
     * {@link FrameContext#MENU}.
     *
     * @return the frame context of the scene
     * @implSpec {@link FrameContext#GAME} while a game runs, {@link FrameContext#MENU} without one.
     */
    @Override
    public @NotNull FrameContext getFrameContext() {
        return this.getScrClient().games.isLoaded() ? FrameContext.GAME : FrameContext.MENU;
    }

    /**
     * @return the client state that takes the window's input while the scene is current
     * @implSpec The client state over the game ({@link ClientInput#getGameInputState}).
     */
    @Override
    @NotNull ClientState getInputState() {
        return this.getScrClient().input.getGameInputState();
    }

    /**
     * @return {@code true} if the scene shows the glue's menus and they take the window's input, {@code false} otherwise
     * @implSpec {@code false}: the scene shows the game.
     */
    @Override
    boolean isShowingMenus() {
        return false;
    }

    /**
     * @return the scene's game screen while its game session is the shown session's, or {@code null} while none is built for it
     */
    @Nullable GameScreen getScreen() {
        GameScreen built = this.screen;
        ClientSession shown = this.getScrClient().games.findSession();

        return built != null && shown != null && built.getSession() == shown.getGameSession() ? built : null;
    }

    /**
     * @return the minimap role of the HUD of the scene's game screen, or {@code null} while the scene has no game screen
     */
    @Nullable MinimapDisplay findMinimapDisplay() {
        GameScreen built = this.screen;

        return built != null ? built.getHud().findMinimapDisplay() : null;
    }


    /**
     * Enters what the scene shows once the scene is open, after the SC:R client is open.
     *
     * @implSpec Does nothing: the scene's first pass builds the game screen of the game that runs ({@link #runPass}).
     */
    @Override
    void enter() {
    }

    /**
     * Runs the scene's pass of a frame after the SC:R client began it ({@link ScrClient#beginPass}): its steps of the client, the glue it shows and
     * whether the engine client draws the frame. A scene that makes another scene current runs the rest of the pass in it
     * ({@link #handOver}).
     *
     * @param time the scene time in milliseconds
     * @implSpec Builds the game screen of the game that runs, also of a game that started at the start of the pass, and shows the loading scene
     *         while the client's loading runs, after it updated the console that the loading frames show ({@link InterfaceBuilder#updateConsole}).
     *         Otherwise runs the client's steps with the session pass ({@link ScrClient#updateClient}), keeps the game screen on the shown game (a
     *         restart shows a new game session) and updates the glue over the game, or the glue's menus once no game runs
     *         ({@link ScrClient#updateGlue}).
     */
    @Override
    void runPass(long time) {
        ScrClient scrClient = this.getScrClient();

        this.ensureScreen();

        if (this.prepareLoading()) {
            // The loading frames show the console of this update; no frame runs while the loading scene covers the game.
            if (scrClient.games.isConsoleShown()) {
                scrClient.interfaceBuilder.updateConsole();
            }

            this.showLoading(time);

            return;
        }

        boolean drawn = scrClient.updateClient(time);

        this.ensureScreen();

        if (drawn) {
            scrClient.updateGlue(time, false);
        }
    }

    /**
     * Shows the cursor context of the pointer on the client's cursor presenter: the game screen's cursor step ({@link GameScreen#updateCursor}),
     * or the context the world interface's resolver finds while the shown session has no game session (a start that failed before its game
     * session existed, whose console still shows over the map).
     *
     * @param presenter the client's cursor presenter, which the game screen shows its cursor on
     * @param resolver  the cursor resolver of the world interface, or {@code null} before one
     * @return {@code true} if the scene showed a cursor context, {@code false} otherwise
     */
    boolean showCursor(@NotNull ScrCursorPresenter presenter, @Nullable ScrCursorResolver resolver) {
        GameScreen shown = this.getScreen();

        if (shown != null) {
            shown.updateCursor();

            return true;
        }

        if (resolver == null) {
            return false;
        }

        presenter.show(resolver.findContext(), null);

        return true;
    }

    /**
     * Draws the frame of what the scene shows into the window's target, without the status overlay and the cursor.
     *
     * @implSpec Draws the game's client frame ({@link ClientFrame#drawGame}).
     */
    @Override
    void drawFrame() {
        this.getScrClient().frame.drawGame();
    }

    /**
     * Draws the loading frame of what the scene shows into the window's target while the loading scene covers it, without the status overlay
     * and the cursor.
     *
     * @implSpec Draws the glue's loading panel over the game, or the loading bar without a game ({@link ClientFrame#drawGameLoading}).
     */
    @Override
    void drawLoadingFrame() {
        this.getScrClient().frame.drawGameLoading();
    }

    /**
     * Builds the game screen of the shown game session, after the console model of the shown game state ({@link InterfaceBuilder#follow}), when
     * its game session, the world interface's issuer or the shown console changed ({@link GameScreenFactory#create}), and registers the screen's
     * slash commands ({@link GameScreen#registerCommands}) and those of the game's community ({@link SessionChat#registerCommands})
     * with the client's commands; a screen that cannot be built shows a warning.
     */
    private void ensureScreen() {
        ScrClient scrClient = this.getScrClient();
        ClientSession shown = scrClient.games.findSession();
        GameSession gameSession = shown != null ? shown.getGameSession() : null;

        if (shown == null || gameSession == null || scrClient.contexts.find() == null) {
            return;
        }

        scrClient.interfaceBuilder.follow();

        WorldInterface world = scrClient.games.findWorldInterface();
        ConsoleView console = scrClient.games.isConsoleShown() ? scrClient.games.findConsoleView() : null;
        GameScreen built = this.screen;

        if (world == null ||
            built != null && built.getSession() == gameSession && built.getIssuer() == world.getIssuer() && this.screenConsole == console) {
            return;
        }

        this.closeScreen();

        try {
            GameScreen created = scrClient.screens.create(shown, gameSession, world, console, scrClient.gameClientState);

            this.screen        = created;
            this.screenConsole = console;

            ConsoleCommandRegistry bound = DebugCommands.createRegistry();

            created.registerCommands(bound);
            shown.getChat().registerCommands(bound);

            for (ConsoleCommand command : bound.getCommands()) {
                scrClient.commands.getRegistry().register(command);
                this.screenCommands.add(command);
            }
        } catch (IOException | RuntimeException exception) {
            scrClient.warnings.show("Console: " + exception);
        }
    }

    /**
     * Leaves what the scene shows as the scene closes, before the last scene ends the SC:R client.
     *
     * @implSpec Closes the game screen ({@link #closeScreen}); the game stays with the client.
     */
    @Override
    void leave() {
        this.closeScreen();
    }


    /**
     * Closes the scene's game screen, which receives no more events of the simulation and closes its HUD parts, and removes the scene's slash
     * commands from the client's commands ({@link ConsoleCommandRegistry#unregister}).
     */
    void closeScreen() {
        GameScreen built = this.screen;

        this.screen        = null;
        this.screenConsole = null;

        if (built != null) {
            built.close();
        }

        for (ConsoleCommand command : this.screenCommands) {
            this.getScrClient().commands.getRegistry().unregister(command);
        }

        this.screenCommands.clear();
    }
}
