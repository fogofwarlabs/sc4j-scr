package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueCanvas;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrDrawList;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrScreenOverlay;
import org.fogofwarlabs.sc4j.scr.game.presentation.LocalDisplay;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Draws what the plugins of the loaded game add to the frame, with the interface renderer of the client: the commands of their draw lists
 * ({@link ScrDrawList}), their screen overlay and the pictures of their console placement. {@link #prepare} sets the painter and the local display of
 * the game before the draw methods. Without plugins the draw methods draw nothing.
 */
final class PluginOverlay {
    /**
     * The divisor that halves a length to its center in floating point.
     */
    private static final float CENTER_FLOAT_DIVISOR = 2.0f;

    /**
     * The packed colour that draws a texture unchanged.
     */
    private static final int OPAQUE_WHITE_COLOR = 0xFFFFFFFF;

    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull WorldGraphics graphics;
    private final @NotNull ViewGeometry geometry;
    private final @NotNull ScrTextPresenter textPresenter;

    private final @NotNull ScreenOverlayTexture screenOverlay;
    /**
     * The texture of the pictures of the console placement.
     */
    private final @NotNull ScreenOverlayTexture consoleSurfaces;
    /**
     * The shown palette of the overlay being drawn.
     */
    private final int @NotNull [] palette;

    /**
     * The placement of the minimap being drawn ({@link ConsoleView#placeMinimap}).
     */
    private final float @NotNull [] minimapPlacement;

    /**
     * Creates a {@link PluginOverlay} instance.
     *
     * @param games         the loaded game
     * @param contexts      the client resources with the interface renderer
     * @param graphics      the shown graphics, which the local display of the game reports
     * @param geometry      the view and the game screen
     * @param textPresenter how the client shows map texts
     */
    PluginOverlay(@NotNull ClientGames games, @NotNull ClientContextSource contexts, @NotNull WorldGraphics graphics, @NotNull ViewGeometry geometry,
                  @NotNull ScrTextPresenter textPresenter) {
        this.games         = games;
        this.contexts      = contexts;
        this.graphics      = graphics;
        this.geometry      = geometry;
        this.textPresenter = textPresenter;

        this.screenOverlay   = new ScreenOverlayTexture(ColorTables.PALETTE_ENTRIES);
        this.consoleSurfaces = new ScreenOverlayTexture(ColorTables.PALETTE_ENTRIES);
        this.palette         = new int[ColorTables.PALETTE_ENTRIES];

        this.minimapPlacement = new float[ConsoleView.MINIMAP_PLACEMENT_VALUES];
    }


    /**
     * Supplies the game screen of the frame to the local display of the game: the interface size, the real pixels per interface unit, the graphics,
     * the font measure and the console rectangles (none while a plugin hides the console). Sets the text colours and the text presenter of the
     * painter. Does nothing without plugins.
     *
     * @param pixels the pixels of the interface's target per pixel of the window
     */
    void prepare(float pixels) {
        ClientSession session = this.games.requireSession();

        if (!session.getView().hasPlugins()) {
            return;
        }

        PluginDrawPainter painter = this.games.requireInterface().preparePluginPainter();
        LocalDisplay display = session.getPresentation().getInterfaceLink().getLocalDisplay();
        GameViewport viewport = this.geometry.getViewport();
        float scale = viewport.getScale() * pixels;
        HdRenderAssets.Quality quality = this.graphics.getQuality();

        if (scale > 0) {
            display.setScreen(viewport.getInterfaceWidth(), GameViewport.INTERFACE_HEIGHT, scale,
                              quality == null
                              ? AssetResolver.AssetSet.SD
                              : quality == HdRenderAssets.Quality.HD2 ? AssetResolver.AssetSet.HD2 : AssetResolver.AssetSet.HD);
        }

        painter.setCodeColors(session.getColorTables().copyTextColors());
        painter.setTextPresenter(this.textPresenter, GameLocaleUtils.toLocale(session.getLocale()));
        display.setTextMeasure(painter);
        display.setConsoleRectangles(session.getView().isConsoleHidden() ? null : this.games.findConsoleView());
    }

    /**
     * Draws the ground commands ({@link ScrDrawList.Space#GROUND}) into the target of the world view, limited to the view, at the camera of the world
     * renderer.
     *
     * @param target   the render target of the world view
     * @param width    the target width in pixels
     * @param height   the target height in pixels
     * @param renderer the world renderer of the pass
     */
    void drawGround(@NotNull RenderTarget target, int width, int height, @NotNull WorldRenderer renderer) {
        InterfaceRenderer interfaceRenderer = this.contexts.findInterfaceRenderer();

        if (interfaceRenderer == null) {
            return;
        }

        this.prepare(1);

        float scale = renderer.getScale();

        interfaceRenderer.begin(target, width, height, 0, 0, renderer.getViewWidth(), renderer.getViewHeight());

        try {
            this.paint(ScrDrawList.Space.GROUND, -renderer.getCameraX() * scale, -renderer.getCameraY() * scale, scale, scale);
        } finally {
            interfaceRenderer.end();
        }
    }

    /**
     * Draws the world commands ({@link ScrDrawList.Space#WORLD}) at the camera.
     *
     * @param camera the camera of the session
     */
    void drawWorld(@NotNull ClientCamera camera) {
        this.paint(ScrDrawList.Space.WORLD, camera.worldToScreenX(0), camera.worldToScreenY(0), camera.getZoom(), camera.getZoom());
    }

    /**
     * Draws the screen overlay, if there is one.
     */
    void drawScreenOverlay() {
        ScrGameView view = this.games.requireSession().getView();

        if (view.hasPlugins()) {
            this.drawOverlay(view.findScreenOverlay(), this.screenOverlay);
        }
    }

    /**
     * Draws the pictures of a console placement over the console.
     *
     * @param placement the placement
     */
    void drawConsoleSurfaces(@NotNull ScrConsolePlacement placement) {
        this.drawOverlay(placement.getSurfaces(), this.consoleSurfaces);
    }

    /**
     * Draws the minimap commands ({@link ScrDrawList.Space#MINIMAP}) on the minimap of the console, limited to the minimap bitmap, then sets the clip
     * of the whole target. Draws nothing while the console shows no minimap.
     *
     * @param console the console
     */
    void drawMinimap(@NotNull ConsoleView console) {
        ScrGameView view = this.games.requireSession().getView();

        if (!view.hasPlugins() || !console.placeMinimap(this.minimapPlacement)) {
            return;
        }

        InterfaceRenderer interfaceRenderer = this.contexts.requireInterfaceRenderer();
        float left = this.minimapPlacement[ConsoleView.MINIMAP_SCREEN_LEFT_INDEX];
        float top = this.minimapPlacement[ConsoleView.MINIMAP_SCREEN_TOP_INDEX];
        float scale = this.minimapPlacement[ConsoleView.MINIMAP_SCREEN_SCALE_INDEX];
        int clipLeft = (int) Math.floor(left);
        int clipTop = (int) Math.floor(top);
        int clipRight = (int) Math.ceil(left + view.getShownMapWidth() * TerrainTileset.TILE_SIZE * scale);
        int clipBottom = (int) Math.ceil(top + view.getShownMapHeight() * TerrainTileset.TILE_SIZE * scale);

        interfaceRenderer.setClip(clipLeft, clipTop, clipRight - clipLeft, clipBottom - clipTop);

        try {
            this.paint(ScrDrawList.Space.MINIMAP, left, top, scale, this.geometry.getViewport().getScale());
        } finally {
            interfaceRenderer.setClip(0, 0, GlueCanvas.NO_CLIP_SIZE, GlueCanvas.NO_CLIP_SIZE);
        }
    }

    /**
     * Draws the screen commands ({@link ScrDrawList.Space#SCREEN}) in the game screen.
     */
    void drawScreen() {
        GameViewport viewport = this.geometry.getViewport();
        float scale = viewport.getScale();

        this.paint(ScrDrawList.Space.SCREEN, viewport.toScreenX(0), viewport.toScreenY(0), scale, scale);
    }

    private void paint(ScrDrawList.@NotNull Space space, float originX, float originY, float scale, float unitScale) {
        ScrGameView view = this.games.requireSession().getView();

        if (!view.hasPlugins()) {
            return;
        }

        PluginDrawPainter painter = this.games.requireInterface().preparePluginPainter();

        painter.setSpace(originX, originY, scale, unitScale);
        view.paintDrawLists(space, painter);
    }

    /**
     * Draws an overlay scaled to the view height and centered in the game screen, each shown pixel in the shown palette, the others transparent.
     *
     * @param overlay the overlay, or {@code null} for none
     * @param texture the texture that shows the overlay
     */
    private void drawOverlay(@Nullable ScrScreenOverlay overlay, @NotNull ScreenOverlayTexture texture) {
        InterfaceRenderer interfaceRenderer = this.contexts.findInterfaceRenderer();

        if (overlay == null || overlay.getShownCount() == 0 || interfaceRenderer == null) {
            return;
        }

        this.games.requireSession().getColorTables().copyShownPalette(this.palette);

        Texture drawn = texture.update(interfaceRenderer, overlay, this.palette);
        float scale = (float) this.geometry.getViewHeight() / overlay.getHeight();
        float drawnWidth = overlay.getWidth() * scale;
        GameViewport viewport = this.geometry.getViewport();
        float left = viewport.getGameLeft() + (viewport.getGameWidth() - drawnWidth) / CENTER_FLOAT_DIVISOR;

        interfaceRenderer.drawTexture(drawn, left, 0, drawnWidth, this.geometry.getViewHeight(), OPAQUE_WHITE_COLOR);
    }
}
