package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleModel;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.EditText;
import org.fogofwarlabs.sc4j.scr.client.ui.input.PlacementPreview;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.data.color.ColorTables;
import org.fogofwarlabs.sc4j.scr.data.color.SharedColor;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.function.IntBinaryOperator;

/**
 * Draws the console of the loaded game and what lies between the world and the menus: the selection box, the placement grid, the additions of the
 * game's plugins, the prompt line and the pages of the game menu. It places the cursor of the game after them.
 * <p>
 * The model of the console comes from the update of the pass ({@link GameInterface#update}). A frame that is not drawn can prepare the same interface
 * state without drawing ({@link #prepareInterface}).
 */
final class ConsolePainter {
    /**
     * The targeting prompt key.
     */
    private static final @NotNull String TARGET_PROMPT_KEY = "strTARGET";
    /**
     * The placement prompt key.
     */
    private static final @NotNull String LOCATION_PROMPT_KEY = "strLOCATION";

    private static final int DRAG_OUTLINE_THICKNESS = 1;

    private static final int PLACEMENT_VALID_COLOR = 0x1AFF1A40;
    private static final int PLACEMENT_INVALID_COLOR = 0xFF1A1A40;

    /**
     * The height of the SD interface target in pixels ({@link WorldRenderer#beginSdInterface}).
     */
    private static final int SD_INTERFACE_HEIGHT = WorldRenderer.SD_TARGET_HEIGHT * WorldRenderer.SD_COMPOSE_SCALE;

    private static void drawPlacementTiles(@NotNull InterfaceRenderer renderer, @NotNull ClientCamera camera, int left, int top, int columns,
                                           int rows, @NotNull IntBinaryOperator codes) {
        float size = TerrainTileset.TILE_SIZE * camera.getZoom();

        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int color = codes.applyAsInt(row, column) == 0 ? PLACEMENT_VALID_COLOR : PLACEMENT_INVALID_COLOR;

                renderer.fillRectangle(camera.worldToScreenX(left + column * TerrainTileset.TILE_SIZE),
                                       camera.worldToScreenY(top + row * TerrainTileset.TILE_SIZE),
                                       size, size, color);
            }
        }
    }

    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull AssetWarnings warnings;
    private final @NotNull WorldGraphics graphics;
    private final @NotNull ViewGeometry geometry;

    private final @NotNull PluginOverlay plugins;
    private final @NotNull DeveloperHud developerHud;
    private final @NotNull GameScreenFactory screens;

    private final @NotNull ChatPrompt chatPrompt;
    private final @NotNull ClientInput input;
    private final @NotNull InterfaceCapture capture;
    private final @NotNull WindowCursor cursor;

    /**
     * The shown palette that the resource icons of the plugins are drawn in.
     */
    private final int @NotNull [] palette;

    /**
     * Creates a {@link ConsolePainter} instance.
     *
     * @param client       the engine client, whose scene time blinks the caret
     * @param games        the loaded game with its interface
     * @param contexts     the client resources with the interface renderer
     * @param warnings     shows the failures of the drawing
     * @param graphics     the shown graphics
     * @param geometry     the view and the game screen
     * @param plugins      draws the additions of the game's plugins
     * @param developerHud draws the debug overlay
     * @param screens      lays out the game screen
     * @param chatPrompt   the typed line, whose chat mode hides the prompt of a mode
     * @param input        the input of the client, which follows the element under the pointer
     * @param capture      the running drag, which a focus loss of the window ends
     * @param cursor       the cursor of the window
     */
    ConsolePainter(@NotNull SceneClient client, @NotNull ClientGames games, @NotNull ClientContextSource contexts, @NotNull AssetWarnings warnings,
                   @NotNull WorldGraphics graphics, @NotNull ViewGeometry geometry, @NotNull PluginOverlay plugins,
                   @NotNull DeveloperHud developerHud, @NotNull GameScreenFactory screens, @NotNull ChatPrompt chatPrompt,
                   @NotNull ClientInput input, @NotNull InterfaceCapture capture, @NotNull WindowCursor cursor) {
        this.client   = client;
        this.games    = games;
        this.contexts = contexts;
        this.warnings = warnings;
        this.graphics = graphics;
        this.geometry = geometry;

        this.plugins      = plugins;
        this.developerHud = developerHud;
        this.screens      = screens;

        this.chatPrompt = chatPrompt;
        this.input      = input;
        this.capture    = capture;
        this.cursor     = cursor;

        this.palette = new int[ColorTables.PALETTE_ENTRIES];
    }

    /**
     * @return the text key of the prompt of the active placement or targeting mode, or {@code null} outside those modes
     */
    private @Nullable String findModePromptKey() {
        WorldInterface world = this.games.findWorldInterface();
        ConsoleModel model = this.games.findConsoleModel();

        if (world != null && world.getPlacementType() >= 0) {
            return LOCATION_PROMPT_KEY;
        }

        if (model != null && model.getMode().isTargeting()) {
            return TARGET_PROMPT_KEY;
        }

        return null;
    }


    /**
     * Draws the console over the world view: prepares and lays out the console and the HUD of the game screen, draws them with the additions of the
     * plugins, the prompt and the pages of the game menu, and places the game cursor. Draws nothing while the console is not shown.
     *
     * @param target the SD interface target, or {@code null} to draw over the window
     */
    void draw(@Nullable RenderTarget target) {
        ConsoleView console = this.games.findConsoleView();
        ConsoleModel model = this.games.findConsoleModel();
        WorldInterface world = this.games.findWorldInterface();
        InterfaceRenderer renderer = this.contexts.findInterfaceRenderer();

        if (!this.games.isConsoleShown() || renderer == null || console == null || model == null || world == null) {
            return;
        }

        try {
            ClientCamera camera = this.games.requireSession().getCamera();

            this.plugins.prepare(target == null ? 1 : this.geometry.toWindowFraction(target.getHeight()));

            this.beginTarget(renderer, target);

            this.plugins.drawWorld(camera);
            this.developerHud.drawOverlay(renderer, camera);

            this.drawSelectionBox(renderer, world, camera);
            this.drawPlacementGrid(renderer, world, camera);

            this.plugins.drawScreenOverlay();

            ScrConsolePlacement placement = this.prepareConsole(console, model);

            if (this.games.isConsoleDrawn()) {
                console.setTargetResumer(() -> this.beginTarget(renderer, target));
                console.draw(model, this.geometry.getViewport(), camera);

                if (placement != null) {
                    this.plugins.drawConsoleSurfaces(placement);
                }

                this.plugins.drawMinimap(console);
            }

            this.plugins.drawScreen();

            this.drawPrompt();
            this.games.requireMenus().draw();

            if (this.cursor.takeFocusLoss()) {
                // The window's focus loss ends the running drag.
                this.capture.cancel();
            }

            this.input.updatePointerTarget();
            this.cursor.placeGameCursor();

            renderer.end();
        } catch (IOException | RuntimeException exception) {
            this.warnings.show("Console: " + exception);
        }
    }

    /**
     * Updates the interface state that the next frame of the shown game reads, without drawing: the graphics of the console, the geometry of the
     * game screen, the local display of the game's plugins, the layout of the console and the element under the pointer. The drawing of a pass
     * updates the same state.
     */
    void prepareInterface() {
        ConsoleView console = this.games.findConsoleView();
        ConsoleModel model = this.games.findConsoleModel();

        if (!this.geometry.hasFramebuffer() || this.contexts.findInterfaceRenderer() == null ||
            console == null || model == null || this.games.findWorldInterface() == null) {
            return;
        }

        this.games.requireInterface().selectGraphics(this.graphics.getQuality());
        this.geometry.updateViewport();

        try {
            // SD graphics draw the interface into the SD target, HD graphics over the window.
            this.plugins.prepare(this.graphics.getQuality() == null ? this.geometry.toWindowFraction(SD_INTERFACE_HEIGHT) : 1);

            this.prepareConsole(console, model);
            this.input.updatePointerTarget();
        } catch (IOException | RuntimeException exception) {
            this.warnings.show("Console: " + exception);
        }
    }

    /**
     * Prepares the console and lays out the game screen. If the console is drawn, its placement and resource icons are set from the game's plugins
     * and its dialogs are loaded. The HUD layout of the screen then places the dialogs and the parts of the console.
     *
     * @param console the console
     * @param model   the console model of the pass's update
     * @return the console placement of the game's plugins, or {@code null} without one
     * @throws IOException if the art or a dialog of the console cannot be loaded
     */
    private @Nullable ScrConsolePlacement prepareConsole(@NotNull ConsoleView console, @NotNull ConsoleModel model) throws IOException {
        ClientSession session = this.games.requireSession();
        ScrGameView view = session.getView();
        boolean pluginsLoaded = view.hasPlugins();
        ScrConsolePlacement placement = pluginsLoaded ? view.findConsolePlacement() : null;

        if (this.games.isConsoleDrawn()) {
            SpriteSheet resourceIcons = pluginsLoaded ? view.findResourceIcons() : null;

            session.getColorTables().copyShownPalette(this.palette);

            console.setPlacement(placement);
            console.setResourceIcons(resourceIcons, this.palette);

            console.prepare(model, this.geometry.getViewport());
        }

        GameScreen screen = GameScene.findScreen(this.client);

        if (screen != null) {
            this.screens.layOut(screen);
        }

        return placement;
    }

    /**
     * Begins the drawing of the interface over the window or into the SD interface target, limited to the game screen for the whole drawing, so that
     * a lifted clip returns to the game screen.
     */
    private void beginTarget(@NotNull InterfaceRenderer renderer, @Nullable RenderTarget target) {
        GameViewport viewport = this.geometry.getViewport();
        int clipLeft = Math.round(viewport.getGameLeft());
        int clipWidth = Math.round(viewport.getGameWidth());
        int clipHeight = this.geometry.getViewHeight();

        int width = this.geometry.getFramebufferWidth();
        int height = this.geometry.getFramebufferHeight();

        if (target != null) {
            renderer.begin(target, width, height, clipLeft, 0, clipWidth, clipHeight);
        } else {
            renderer.begin(width, height, clipLeft, 0, clipWidth, clipHeight);
        }
    }

    private void drawSelectionBox(@NotNull InterfaceRenderer renderer, @NotNull WorldInterface world, @NotNull ClientCamera camera) {
        if (!world.isDragSelecting()) {
            return;
        }

        float left = camera.worldToScreenX(world.getDragLeft());
        float top = camera.worldToScreenY(world.getDragTop());

        renderer.drawRectangle(left, top, camera.worldToScreenX(world.getDragRight()) - left, camera.worldToScreenY(world.getDragBottom()) - top,
                               DRAG_OUTLINE_THICKNESS, this.games.requireSession().getColorTables().getSharedColor(SharedColor.GREEN));
    }

    /**
     * Supplies the view used for placement snapping to the world interface, then draws the selected placement footprint and any parent footprint.
     */
    private void drawPlacementGrid(@NotNull InterfaceRenderer renderer, @NotNull WorldInterface world, @NotNull ClientCamera camera) {
        PlacementPreview placement = world.getPlacementPreview();
        GameViewport viewport = this.geometry.getViewport();

        world.setView((int) Math.floor(camera.screenToWorldX(viewport.getGameLeft())), (int) Math.floor(camera.getY()),
                      viewport.getViewTileWidth(camera.getZoom()), viewport.getViewTileHeight(camera.getZoom()));

        if (!placement.isVisible()) {
            return;
        }

        ScrUnitTypeView units = this.games.requireSession().getView().requireGameData().getUnitTypes();

        drawPlacementTiles(renderer, camera,
                           placement.getTileX() * TerrainTileset.TILE_SIZE, placement.getTileY() * TerrainTileset.TILE_SIZE,
                           units.getPlacementWidth(placement.getType()) / TerrainTileset.TILE_SIZE,
                           units.getPlacementHeight(placement.getType()) / TerrainTileset.TILE_SIZE,
                           placement::getTileCode);

        int parent = placement.getParentType();

        if (parent >= 0) {
            drawPlacementTiles(renderer, camera,
                               placement.getParentPixelX(), placement.getParentPixelY(),
                               units.getPlacementWidth(parent) / TerrainTileset.TILE_SIZE,
                               units.getPlacementHeight(parent) / TerrainTileset.TILE_SIZE,
                               placement::getParentTileCode);
        }
    }

    /**
     * Draws the prompt of the active mode or the typed line above the console, while the console is drawn ({@link ClientGames#isConsoleDrawn}).
     */
    private void drawPrompt() {
        if (!this.games.isConsoleDrawn()) {
            return;
        }

        EditText line = this.chatPrompt.getText();
        String modePrompt = this.findModePromptKey();

        if (line == null && this.chatPrompt.getMode() == ChatPrompt.MODE_CLOSED && modePrompt != null && this.games.requireSession().isLive()) {
            // Targeting / placement: the text-box dialog's status control 6, shown while the chat box is closed.
            try {
                this.games.requireConsoleView().drawModePrompt(modePrompt);
            } catch (IOException exception) {
                this.warnings.show("Mode prompt: " + exception.getMessage());
            }
        }

        if (line != null) {
            try {
                // The scene time blinks the caret.
                this.games.requireConsoleView().drawChatBox(line, this.chatPrompt.getScrollMode(), this.client.getTime());
            } catch (IOException exception) {
                this.warnings.show("Chat box: " + exception.getMessage());
            }
        }
    }
}
