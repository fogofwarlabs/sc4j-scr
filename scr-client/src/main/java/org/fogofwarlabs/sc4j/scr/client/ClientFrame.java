package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.InterfaceSettings;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueCanvas;
import org.fogofwarlabs.sc4j.scr.client.ui.PluginPictures;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.overlay.StatusOverlay;
import org.fogofwarlabs.sc4j.scr.client.ui.text.GluText;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrWorldPass;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.render.SceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Composes the picture of a client frame in the window's target: the world of the loaded game with its console, or the menus, with the loading look,
 * the developer texts, the status overlay and the cursor over them.
 * <p>
 * With SD graphics the interface and the status overlay are drawn into the SD target before its present, with HD graphics over the window.
 * {@link #complete} ends every frame.
 */
final class ClientFrame {
    /**
     * Opaque black in the renderer packed RGBA layout.
     */
    private static final int PILLARBOX_COLOR = 0x000000FF;

    private static final @NotNull String DEFAULT_LOADING_TITLE = "Loading";
    private static final int PERCENT_SCALE = 100;
    /**
     * The loading progress of a frame that shows no loading bar.
     */
    private static final float NO_PROGRESS = -1;

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull LoadingService loading;

    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull AssetWarnings warnings;
    private final @NotNull WorldGraphics graphics;
    private final @NotNull ViewGeometry geometry;

    private final @NotNull ScrWorldPass worldPass;
    private final @NotNull ConsolePainter consolePainter;
    private final @NotNull GlueState glueState;
    private final @NotNull DeveloperHud developerHud;
    /**
     * The status texts over every screen: the frame rate and turns per second.
     */
    private final @NotNull StatusOverlay statusOverlay;
    private final @NotNull ClientProfile profile;

    /**
     * Whether the status overlay of the frame is already drawn.
     */
    private boolean overlayComposed;

    /**
     * Creates a {@link ClientFrame} instance.
     *
     * @param client         the engine client
     * @param options        the options of the run with the interface settings
     * @param loading        the loading service, whose title and progress a loading frame shows
     * @param games          the loaded game with its interface
     * @param contexts       the client resources with the interface renderer and the cursor
     * @param warnings       shows the failures of the drawing
     * @param graphics       the world renderer and the shown graphics
     * @param geometry       the framebuffer, the view and the game screen
     * @param worldPass      the world pass of the loaded game
     * @param consolePainter draws the console of the loaded game
     * @param glueState      the menus
     * @param developerHud   draws the developer texts
     * @param statusOverlay  the status overlay
     * @param profile        the sections of the frame profile
     */
    ClientFrame(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull LoadingService loading, @NotNull ClientGames games,
                @NotNull ClientContextSource contexts, @NotNull AssetWarnings warnings, @NotNull WorldGraphics graphics,
                @NotNull ViewGeometry geometry, @NotNull ScrWorldPass worldPass, @NotNull ConsolePainter consolePainter,
                @NotNull GlueState glueState, @NotNull DeveloperHud developerHud, @NotNull StatusOverlay statusOverlay,
                @NotNull ClientProfile profile) {
        this.client  = client;
        this.options = options;
        this.loading = loading;

        this.games    = games;
        this.contexts = contexts;
        this.warnings = warnings;
        this.graphics = graphics;
        this.geometry = geometry;

        this.worldPass      = worldPass;
        this.consolePainter = consolePainter;
        this.glueState      = glueState;
        this.developerHud   = developerHud;
        this.statusOverlay  = statusOverlay;
        this.profile        = profile;

        this.overlayComposed = false;
    }


    /**
     * Draws the frame of the game: the world of the loaded game with its console, the menus over the game while they show something there, and the
     * developer texts. Without a game the view is empty.
     */
    void drawGame() {
        this.drawFrame(null, NO_PROGRESS);
    }

    /**
     * Draws the loading frame of the game scene: the menus' loading panel over the frame of a loaded game, else the loading bar.
     */
    void drawGameLoading() {
        String title = this.loading.findTitle();
        String message = title == null ? DEFAULT_LOADING_TITLE : title;

        if (this.games.isLoaded() && this.glueState.isOverGame()) {
            // The one loading panel of the glue (LoadingPanel) over the game frame.
            this.drawFrame(message, NO_PROGRESS);

            return;
        }

        float progress = this.loading.getProgress();

        this.drawFrame(message + " " + Math.round(progress * PERCENT_SCALE) + "%", progress);
    }

    /**
     * Draws the loading frame of the pending game.
     *
     * @param caption the loading caption
     */
    void drawCaption(@NotNull String caption) {
        this.drawFrame(caption, NO_PROGRESS);
    }

    /**
     * Draws the current screen of the menus and its popups over the whole framebuffer, with the loading panel while the client's loading runs.
     */
    void drawMenus() {
        this.updateColors();

        RenderTarget target = null;

        if (this.graphics.getGlueQualityPrefix().equals(GlueCanvas.SD_PREFIX)) {
            target = this.graphics.requireRenderer().beginSdFrame(this.geometry.getFramebufferWidth(), this.geometry.getFramebufferHeight());
        }

        this.drawGlue(target, this.loading.isLoading());

        if (target != null) {
            this.composeOverlay(target);
            this.graphics.requireRenderer().presentSd();
        }
    }

    /**
     * Completes the drawn frame of every screen before the engine client presents it, and counts the present for the frame rate: draws the status
     * overlay over the window unless it is drawn already, then the placed cursor. The frame of a game is then multiplied by its shared white
     * ({@link WorldRenderer#multiplyFrame}).
     */
    void complete() {
        ClientContext context = this.contexts.find();

        if (context != null) {
            this.composeOverlay(null);
            this.drawCursor(context);

            if (this.games.isLoaded() && GameScene.find(this.client) != null) {
                this.graphics.requireRenderer().multiplyFrame();
            }
        }

        this.statusOverlay.recordPresent(System.nanoTime());

        this.overlayComposed = false;
    }

    /**
     * Draws the frame of the game or its loading frame, which shows the loading message in place of the world.
     *
     * @param loadingMessage the loading message of a loading frame, or {@code null} for the game frame
     * @param progress       the progress of the loading bar, or {@link #NO_PROGRESS} for a frame without the bar
     */
    private void drawFrame(@Nullable String loadingMessage, float progress) {
        if (!this.geometry.hasFramebuffer()) {
            return;
        }

        this.geometry.updateSurface();

        GameInterface shownInterface = this.games.findInterface();
        PluginPictures pluginPictures = shownInterface == null ? null : shownInterface.findPluginPictures();

        if (pluginPictures != null) {
            pluginPictures.beginFrame();
        }

        ClientCamera camera = !this.games.isLoaded() ? null : this.games.requireSession().getCamera();

        // The frame and the world draw on the view transform of the client camera: its screen area, position and zoom after the viewport update.
        ViewTransform transform = camera == null ? null : camera.getCamera().getTransform();

        HdRenderAssets.Quality quality = this.graphics.getQuality();
        WorldRenderer renderer = this.graphics.requireRenderer();

        renderer.setRenderScaleLimit(quality == null ? 1 : quality.getScale());

        // SD graphics draw the interface into their target before the present.
        renderer.setSdInterfaceDeferred(true);

        this.geometry.updateViewport();

        renderer.beginFrame(this.geometry.getFramebufferWidth(), this.geometry.getFramebufferHeight(),
                            this.geometry.getViewWidth(), this.geometry.getViewHeight(),
                            transform == null ? 0 : transform.getCameraX(), transform == null ? 0 : transform.getCameraY(),
                            transform == null ? 1 : transform.getZoom());

        this.updateColors();

        // Whether the interface of this frame is already drawn into the SD target.
        boolean interfaceDrawn = false;

        if (camera != null && loadingMessage == null) {
            this.drawWorld(renderer, camera);

            this.profile.getOverlay().begin();

            if (renderer.isSdPresentPending()) {
                interfaceDrawn = true;

                this.drawSdInterface(renderer.beginSdInterface());
                renderer.presentSd();
            }

            this.drawPillarbox(renderer);

            this.developerHud.drawInitializationFailure(renderer);
            this.developerHud.drawPlacementOutline(renderer, camera);
        } else {
            this.profile.getOverlay().begin();

            // Without a replay the view is empty; the debug box shows how to open one.
            if (loadingMessage == null) {
                this.developerHud.drawOpeningHint();
            } else if (progress >= 0) {
                this.developerHud.drawLoadingBar(renderer, loadingMessage, progress);
            }
        }

        this.profile.getOverlay().end();
        this.profile.getHud().begin();

        this.warnings.update();
        this.developerHud.drawHud(renderer, this.profile, loadingMessage);

        renderer.endFrame();
        this.developerHud.drawTexts(this.contexts.findInterfaceRenderer());

        this.profile.getHud().end();
        this.profile.getConsole().begin();

        if (!interfaceDrawn) {
            this.consolePainter.draw(null);
        }

        this.developerHud.drawPanel();

        // A loading frame shows the loading panel (the task may have finished within this frame: it then shows 100%).
        if (!interfaceDrawn) {
            this.drawGlueOverGame(null, loadingMessage != null);
        }

        this.profile.getConsole().end();
    }

    private void drawWorld(@NotNull WorldRenderer renderer, @NotNull ClientCamera camera) {
        SceneRenderer scene = this.graphics.prepareScene();

        this.profile.getWorld().begin();

        try {
            try {
                this.worldPass.draw(scene, renderer, camera.getCamera().getTransform());
            } catch (IOException exception) {
                this.warnings.show("World: " + exception.getMessage());
            }

            renderer.finishWorld();
        } finally {
            this.profile.getWorld().end();
        }
    }

    /**
     * Draws the interface of an SD frame into its target: the console with its popups, then the menus over the game, then the status overlay.
     */
    private void drawSdInterface(@NotNull RenderTarget target) {
        this.consolePainter.draw(target);
        this.drawGlueOverGame(target, false);
        this.composeOverlay(target);
    }

    /**
     * Covers the world outside the {@code 4:3} game screen.
     */
    private void drawPillarbox(@NotNull WorldRenderer renderer) {
        GameInterface shown = this.games.findInterface();

        if (shown != null) {
            shown.selectGraphics(this.graphics.getQuality());
        }

        // The camera clamps against the game screen, so the map edges can scroll to the pillarbox edges.
        this.geometry.updateViewport();

        GameViewport viewport = this.geometry.getViewport();
        float left = viewport.getGameLeft();
        float right = viewport.getGameRight();

        if (left > 0) {
            renderer.fillRectangle(0, 0, left, this.geometry.getViewHeight(), PILLARBOX_COLOR);
        }

        if (right < this.geometry.getViewWidth()) {
            renderer.fillRectangle(right, 0, this.geometry.getViewWidth() - right, this.geometry.getViewHeight(), PILLARBOX_COLOR);
        }
    }

    /**
     * Draws the menus over the game frame while they show something there: their popup (the options popup of the game menu, a modal dialog) or
     * the loading panel.
     *
     * @param target       the SD interface target, or {@code null} to draw over the window
     * @param loadingShown whether the client's loading runs (the loading panel shows)
     */
    private void drawGlueOverGame(@Nullable RenderTarget target, boolean loadingShown) {
        if (this.games.isLoaded() && this.glueState.isOverGame() && (loadingShown || this.glueState.isPopupOpen())) {
            this.drawGlue(target, loadingShown);
        }
    }

    /**
     * Draws the menus at the scene time into a target, which their window coordinates are mapped onto, or over the window.
     */
    private void drawGlue(@Nullable RenderTarget target, boolean loadingShown) {
        if (target != null) {
            this.glueState.setTarget(target);
        }

        this.glueState.draw(this.graphics.getGlueQualityPrefix(), this.geometry.getSurface(), this.client.getTime(),
                            loadingShown, this.graphics.findLoadingCaption(), this.loading.getProgress());

        if (target != null) {
            this.glueState.setTarget(null);
        }
    }

    /**
     * Sets the colours of the loaded game in the world renderer, the console and the menus over the game.
     */
    private void updateColors() {
        ConsoleView console = this.games.findConsoleView();
        ColorTables colors = this.games.isLoaded() ? this.games.requireSession().getColorTables() : null;
        GlueCanvas canvas = this.glueState.getCanvas();

        if (canvas != null) {
            canvas.setGameColors(colors);
        }

        if (colors == null) {
            return;
        }

        this.graphics.requireRenderer().setColorTables(colors);

        if (console != null) {
            console.setColorTables(colors);
        }
    }

    private void drawCursor(@NotNull ClientContext context) {
        InterfaceRenderer interfaceRenderer = context.getInterfaceRenderer();

        interfaceRenderer.begin(this.geometry.getFramebufferWidth(), this.geometry.getFramebufferHeight());

        try {
            context.getCursor().drawPlaced();
        } catch (IOException | RuntimeException exception) {
            this.warnings.show("Cursor: " + exception.getMessage());
        }

        interfaceRenderer.end();
    }

    /**
     * Draws the status overlay once per present. With SD graphics it is drawn into the SD compose target before its present and resampled with
     * the screens; otherwise over the window. The overlay uses the small font of the game's font set while a session runs, else of the menus'
     * set, and the interface placement of the screen: the menus' canvas outside a session while the menus are open, else the game screen's
     * ({@link GameViewport}). Turns per second show only in a network game.
     *
     * @param target the render target, or {@code null} for the window
     */
    private void composeOverlay(@Nullable RenderTarget target) {
        ConsoleView console = this.games.findConsoleView();
        ClientContext context = this.contexts.find();

        if (this.overlayComposed || context == null) {
            return;
        }

        InterfaceSettings settings = this.options.getInterfaceSettings();
        LiveGame live = !this.games.isLoaded() ? null : this.games.requireSession().getLiveGame();
        GluText glueText = console == null ? null : console.getGluText();
        InterfaceFonts fonts = !this.games.isLoaded() ? context.getGlueFonts() : context.getGameFonts();
        GlueCanvas canvas = !this.games.isLoaded() ? this.glueState.getCanvas() : null;
        InterfaceRenderer interfaceRenderer = context.getInterfaceRenderer();

        this.overlayComposed = true;

        if (live != null && live.isNetworkGame()) {
            String latency = glueText == null ? "" : glueText.get(StatusOverlay.getLatencyKey(this.games.requireSession().getLatency()));
            String scan = glueText == null || !live.isTurnRateScanning() ? "" : glueText.get(StatusOverlay.getScanKey());

            this.statusOverlay.update(settings, true, live.getTurnRate(), latency, scan);
        } else {
            this.statusOverlay.update(settings, false, 0, "", "");
        }

        if (target != null) {
            interfaceRenderer.begin(target, this.geometry.getFramebufferWidth(), this.geometry.getFramebufferHeight());
        } else {
            interfaceRenderer.begin(this.geometry.getFramebufferWidth(), this.geometry.getFramebufferHeight());
        }

        this.statusOverlay.draw(interfaceRenderer, canvas != null ? canvas : this.geometry.getViewport(), fonts.getFont(InterfaceFonts.SMALL),
                                !this.games.isLoaded() ? InterfaceText.GAME_CODE_COLORS
                                                       : this.games.requireSession().getColorTables().copyTextColors());
        interfaceRenderer.end();
    }
}
