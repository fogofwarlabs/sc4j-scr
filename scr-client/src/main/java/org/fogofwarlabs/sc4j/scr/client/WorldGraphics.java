package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.GraphicsChoice;
import org.fogofwarlabs.sc4j.scr.client.configuration.GraphicsSettings;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueCanvas;
import org.fogofwarlabs.sc4j.scr.client.loading.HdImageSetLoadTask;
import org.fogofwarlabs.sc4j.scr.client.loading.HdTerrainLoadTask;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.WorldSkin;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.render.ClassicSceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.SceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.fogofwarlabs.sc4j.scr.render.hd.HdAnimations;
import org.fogofwarlabs.sc4j.scr.render.hd.HdImageSet;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.fogofwarlabs.sc4j.scr.render.hd.HdSceneRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.function.IntUnaryOperator;

/**
 * Selects the graphics of the client, loads the HD images and scenes that they need, and owns the world renderer that draws them. SD graphics
 * replace HD graphics whose assets cannot be loaded, with a warning.
 */
final class WorldGraphics implements GlueState.GraphicsSelection, AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(WorldGraphics.class);

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull AssetWarnings warnings;

    private final @NotNull LoadingService loading;
    private final @NotNull ClientContextSource contexts;

    private final @NotNull WorldSkin skin;
    /**
     * The world renderer of the loaded map, or {@code null} before the client opens.
     */
    private @Nullable WorldRenderer renderer;

    /**
     * Creates a {@link WorldGraphics} instance with the graphics of the options. The client selects their HD quality again when it opens and its
     * graphics device is known ({@link #open}).
     *
     * @param client   the engine client, whose graphics device draws
     * @param options  the client options
     * @param games    the client's loaded game, whose map the scenes show
     * @param warnings the asset warnings, which show the graphics that cannot be loaded
     * @param loading  the client's loading service, which loads the images and scenes
     * @param contexts the source of the client resources, which keep the image set
     */
    WorldGraphics(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull AssetWarnings warnings,
                  @NotNull LoadingService loading, @NotNull ClientContextSource contexts) {
        this.client   = client;
        this.options  = options;
        this.games    = games;
        this.warnings = warnings;

        this.loading  = loading;
        this.contexts = contexts;

        this.skin     = new WorldSkin(options.getInitialSceneQuality());
        this.renderer = null;
    }

    /**
     * @return the selected graphics with the open scene backends
     */
    @NotNull WorldSkin getSkin() {
        return this.skin;
    }

    /**
     * @return the selected HD quality, or {@code null} for the SD graphics
     */
    @Override
    public HdRenderAssets.@Nullable Quality getQuality() {
        return this.skin.getQuality();
    }

    /**
     * @return the HD quality the graphics device takes ({@link GraphicsChoice#selectHdQuality})
     */
    @Override
    public HdRenderAssets.@NotNull Quality getDeviceQuality() {
        return GraphicsChoice.selectHdQuality(this.client.getDisplay().getWindow().getGraphicsDevice().getCapabilities().getVideoMemory());
    }

    /**
     * @return the glue asset set of the selected graphics
     */
    @NotNull String getGlueQualityPrefix() {
        HdRenderAssets.Quality quality = this.skin.getQuality();

        return quality == null ? GlueCanvas.SD_PREFIX : quality == HdRenderAssets.Quality.HD2 ? GlueCanvas.HD2_PREFIX : GlueCanvas.HD_PREFIX;
    }

    /**
     * @return the name of the HD quality that the loading panel shows, or {@code null} for the SD graphics
     */
    @Nullable String findLoadingCaption() {
        HdRenderAssets.Quality quality = this.skin.getQuality();

        return quality == null ? null : quality.name();
    }

    /**
     * @return the world renderer, or {@code null} before the client opens
     */
    @Nullable WorldRenderer findRenderer() {
        return this.renderer;
    }

    /**
     * @return the world renderer
     * @throws IllegalStateException if the client is not open yet
     */
    @NotNull WorldRenderer requireRenderer() {
        WorldRenderer current = this.renderer;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The world renderer does not exist.");
        }

        return current;
    }

    /**
     * Sets the world renderer of a loaded map. The previous one stays open, and the caller closes it after the scenes that draw with it
     * ({@link #closeScenes}).
     *
     * @param renderer the world renderer
     */
    void setRenderer(@NotNull WorldRenderer renderer) {
        this.renderer = renderer;
    }


    /**
     * Selects the starting graphics by the video memory of the graphics device ({@link ClientOptions#getSceneQuality}) and creates the world
     * renderer.
     *
     * @throws IOException if the world renderer cannot be created
     */
    void open() throws IOException {
        GraphicsDevice device = this.client.getDisplay().getWindow().getGraphicsDevice();

        this.skin.setQuality(this.options.getSceneQuality(device.getCapabilities().getVideoMemory()));
        this.renderer = new WorldRenderer(device);
    }

    /**
     * Creates the world renderer of a started session's map, which is not set yet ({@link #setRenderer}).
     *
     * @param session the session
     * @return the created {@link WorldRenderer} instance, closed by the caller until it is set
     * @throws IOException if the client resources cannot be opened or the map cannot be loaded; no renderer stays open
     */
    @NotNull WorldRenderer createRenderer(@NotNull ClientSession session) throws IOException {
        GameMap map = session.getView().getMap();
        IntUnaryOperator tileIds = session.getView().createTileReader();
        int mapWidth = session.getView().getShownMapWidth();
        int mapHeight = session.getView().getShownMapHeight();
        int[] tiles = new int[mapWidth * mapHeight];

        for (int tileIndex = 0; tileIndex < tiles.length; tileIndex++) {
            tiles[tileIndex] = tileIds.applyAsInt(tileIndex);
        }

        WorldRenderer created = new WorldRenderer(this.client.getDisplay().getWindow().getGraphicsDevice());

        try {
            created.loadMap(this.contexts.require().getResources(), session.getGameData().getGameDefinition().getContentDefinition(),
                            map.getTileset(), mapWidth, mapHeight, tiles);
        } catch (IOException | RuntimeException exception) {
            created.close();

            throw exception;
        }

        return created;
    }

    /**
     * Applies the graphics settings to the world renderer at the start of a pass.
     *
     * @throws IllegalStateException if the client is not open yet
     */
    void applySettings() {
        WorldRenderer current = this.requireRenderer();
        GraphicsSettings settings = this.options.getGraphicsSettings();

        current.setShadowStacking(settings.isShadowStacking());
        current.setSdFilterMode(settings.getSdFilterMode());
    }

    /**
     * Selects the graphics at once: the HD scene of the previous selection closes, and the image set of an HD quality loads once and stays with
     * the client.
     *
     * @param quality the HD quality, or {@code null} for the SD graphics
     */
    @Override
    public void select(HdRenderAssets.@Nullable Quality quality) {
        this.skin.setQuality(quality);

        LOGGER.debug("RENDERER: " + (quality == null ? "SD" : quality.name()));
        this.ensureImageSet(this.loading);
    }

    /**
     * Makes sure the image set of the selected graphics loads (at startup and after a graphics change) and creates the HD scene of a new game,
     * whose map terrain loads with it.
     *
     * @param loading the loading service that runs the tasks
     */
    void prepareLoading(@NotNull LoadingService loading) {
        this.ensureImageSet(loading);

        if (!loading.isLoading() && this.games.isLoaded() && this.skin.isHdScenePending()) {
            try {
                this.openHdScene(loading);
            } catch (IOException | RuntimeException exception) {
                this.selectFallback(exception);
            }
        }
    }

    /**
     * Returns the image set of the selected quality, creating it and starting its load when the quality or the lighting path changed; the SD
     * graphics release it.
     *
     * @param loading the loading service that runs the load, whose tasks a changed quality cancels
     * @return the image set, or {@code null} for the SD graphics or when the HD anims are unavailable
     */
    @Nullable HdImageSet ensureImageSet(@NotNull LoadingService loading) {
        HdRenderAssets.Quality quality = this.skin.getQuality();
        ClientContext current = this.contexts.find();

        if (quality == null) {
            if (current != null && current.getHdImages() != null) {
                loading.cancel();
                this.closeImageSet();
            }

            return null;
        }

        HdImageSet images = current == null ? null : current.getHdImages();

        if (images != null && images.getQuality() == quality && images.isLighting() == this.options.isHdLighting()) {
            return images;
        }

        loading.cancel();
        this.closeImageSet();

        try {
            // The client's one storage and one image set (ClientContext), both kept for the whole run.
            ClientContext context = this.contexts.require();

            images = new HdImageSet(this.client.getUploads(),
                                    HdAnimations.load(context.getResources(), quality, this.options.getHdSkin()),
                                    this.options.isHdLighting());
            context.setHdImages(images);
        } catch (IOException | RuntimeException exception) {
            this.selectFallback(exception);

            return null;
        }

        // Queued behind the client data that opening the client context queued; only the loads above were cancelled.
        loading.enqueue(new HdImageSetLoadTask(images));

        return images;
    }

    /**
     * Opens the HD scene of the selected quality for the session's map, loading the quality's image set first when it is not loaded, and queues
     * the preload of its terrain ({@link HdTerrainLoadTask}), which reads the tiles of the game's terrain ({@link ScrGameView#createTileReader}).
     *
     * @param loading the loading service that runs the tasks
     * @throws IOException if the HD images or the tileset's HD assets are unavailable
     */
    private void openHdScene(@NotNull LoadingService loading) throws IOException {
        ScrGameView view = this.games.requireSession().getView();
        IntUnaryOperator tileIds = view.createTileReader();
        HdImageSet images = this.ensureImageSet(loading);

        if (images == null) {
            throw Exceptions.newIOException("HD images are unavailable.");
        }

        HdSceneRenderer scene = this.skin.openHdScene(this.requireRenderer(),
                                                      this.contexts.require().getHdTilesetAssets(view.getMap().getTileset()), images,
                                                      tileIds, this.options.isHdLighting());

        loading.enqueue(new HdTerrainLoadTask(this.skin, scene));
    }

    /**
     * Selects the SD graphics after a failed load of the HD graphics and shows the failure as a warning.
     *
     * @param failure the failure of the load
     */
    private void selectFallback(@NotNull Exception failure) {
        this.warnings.show("HD renderer unavailable: " + failure.getMessage());
        this.skin.setQuality(null);
    }

    /**
     * Returns the selected scene backend for the loaded map. Both backends receive the same extraction of the game state; the HD backend is
     * created on first use for the loaded map and falls back to the SD backend with a warning when its assets fail; the SD backend draws while
     * the HD terrain preloads.
     *
     * @return the selected scene backend
     * @throws IllegalStateException if no game is loaded or the client resources are not open
     */
    @NotNull SceneRenderer prepareScene() {
        ClientContext current = this.contexts.find();

        if (current == null) {
            throw Exceptions.newIllegalStateException("The client resources are not open.");
        }

        ClassicSceneRenderer classic = this.skin.prepareClassicScene(this.requireRenderer(), current.getResources());

        if (this.skin.getQuality() == null) {
            return classic;
        }

        if (this.skin.getHdScene() == null) {
            try {
                this.openHdScene(this.loading);
            } catch (IOException | RuntimeException exception) {
                this.selectFallback(exception);

                return classic;
            }
        }

        HdSceneRenderer scene = this.skin.getHdScene();

        if (scene == null || scene.isPreloading()) {
            return classic;
        }

        GraphicsSettings settings = this.options.getGraphicsSettings();

        return this.skin.prepareHdScene(settings.isSmoothTurning(), settings.isEnvironmentEffects(), this.client.getTime());
    }


    /**
     * Closes the scenes of the map. The image set stays with the client. The second scene closes also when the first fails.
     */
    void closeScenes() {
        IgnoreException.execute(
                this.skin::closeHdScene,
                this.skin::closeClassicScene
        );
    }

    /**
     * Closes the HD scene, then the image set that it draws from.
     */
    void closeImageSet() {
        ClientContext current = this.contexts.find();

        this.skin.closeHdScene();

        if (current != null) {
            current.setHdImages(null);
        }
    }

    /**
     * Closes the world renderer. The scenes and the client resources close before it.
     */
    @Override
    public void close() {
        if (this.renderer != null) {
            this.renderer.close();
        }
    }
}
