package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.HudPart;
import org.fogofwarlabs.sc4j.scr.client.cursor.ScrCursorResolver;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ScrConsolePlate;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrCameraDriver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds what the client's pointer is over in the loaded game.
 */
final class GamePointer implements ScrCursorResolver.PointerState {
    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;

    private final @NotNull WindowPointer pointer;
    private final @NotNull GameViewport viewport;
    private final @NotNull ScrCameraDriver cameraDriver;

    /**
     * Creates a {@link GamePointer} instance.
     *
     * @param client       the engine client, whose scene holds the game screen
     * @param games        the loaded game
     * @param pointer      the pointer of the client
     * @param viewport     the screen geometry of the game
     * @param cameraDriver the camera driver, whose scroll at an edge the pointer shows
     */
    GamePointer(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull WindowPointer pointer, @NotNull GameViewport viewport,
                @NotNull ScrCameraDriver cameraDriver) {
        this.client = client;
        this.games  = games;

        this.pointer      = pointer;
        this.viewport     = viewport;
        this.cameraDriver = cameraDriver;
    }

    /**
     * @return {@code true} if a trigger pauses the game, {@code false} otherwise
     */
    @Override
    public boolean isTriggerPaused() {
        ClientSession session = this.games.findSession();

        return session != null && session.isTriggerPaused();
    }

    /**
     * @return the edge scroll context of the edge the camera scrolls toward, or {@code null} if it scrolls toward no edge
     */
    @Override
    public @Nullable CursorContext findScrollContext() {
        return CursorContext.ofScroll(this.cameraDriver.getScrollEdgeX(), this.cameraDriver.getScrollEdgeY());
    }

    /**
     * Tests whether the pointer is on the map view: inside the game view's columns and not on the console art, which the game screen's HUD
     * takes through its console plate ({@link ScrConsolePlate}). Without a game screen there is no HUD and no map view, so nothing acts through
     * the drawn console on the map.
     *
     * @return {@code true} if the game screen is built and the pointer is on the map view and not on the console, {@code false} otherwise
     */
    @Override
    public boolean isOverMap() {
        float x = this.pointer.getX();
        float y = this.pointer.getY();

        if (!this.games.isConsoleShown() || x >= this.viewport.getWindowWidth() || y >= this.viewport.getWindowHeight()) {
            return false;
        }

        if (x < this.viewport.getGameLeft() || x >= this.viewport.getGameRight()) {
            return false;
        }

        GameScreen screen = GameScene.findScreen(this.client);

        if (screen == null) {
            return false;
        }

        HudPart plate = screen.getHud().findConsolePlate();

        return plate == null || !plate.getWidget().isAt(x, y);
    }

    /**
     * @return {@code true} if the pointer is over the minimap, {@code false} otherwise
     */
    @Override
    public boolean isOverMinimap() {
        return ConsoleView.isInsideMinimap(this.games.findMinimapGeometry(this.pointer.getX(), this.pointer.getY()));
    }
}
