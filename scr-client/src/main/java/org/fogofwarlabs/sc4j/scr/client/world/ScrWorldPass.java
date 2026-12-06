package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.host.FrameTiming;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldView;
import org.fogofwarlabs.sc4j.scr.client.debug.FramePhaseUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrDrawList;
import org.fogofwarlabs.sc4j.scr.render.SceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

/**
 * Draws the SC:R world of a frame as an engine {@link WorldView}: the SC:R layers terrain, ground (the plugins' draw lists of
 * {@link ScrDrawList.Space#GROUND}), scene (the sprites extracted from the game while it plays) and scene finish (overlays, fog and lighting) over
 * the scene backend of the frame's {@link WorldSkin}, then the client's own layers.
 * The skin and its backends reach the engine view only through these layers.
 */
public final class ScrWorldPass {
    /**
     * What the SC:R world layers read from the client for a frame, the colors the players are shown with included.
     */
    public interface Context extends WorldSceneExtraction.ShownColors {
        /**
         * @return the running game's view
         */
        @NotNull ScrGameView getView();

        /**
         * @return {@code true} if the game plays (its sprites are drawn), {@code false} for a map preview
         */
        boolean isPlaybackRequested();

        /**
         * Prepares the read-only interface overlay the scene layer draws with the sprites (selection, placement, markers).
         *
         * @return the overlay, or {@code null} when the client has none
         */
        @Nullable WorldOverlayState prepareOverlay();

        /**
         * Reads the display colour of a player slot.
         *
         * @param owner the player slot
         * @return the colour index of the slot's player, else the slot itself
         */
        int getPlayerColor(int owner);

        /**
         * Shows a rendering warning.
         *
         * @param warning the warning text
         */
        void setAssetWarning(@NotNull String warning);

        /**
         * @return the frame timing that marks each drawn layer, or {@code null} when timing is off
         */
        @Nullable FrameTiming getFrameTiming();

        /**
         * Draws the commands of the plugins' draw lists in {@link ScrDrawList.Space#GROUND} into the world view's target
         * ({@link SceneRenderer#drawExternal}).
         *
         * @param target   the target
         * @param width    the target width in pixels
         * @param height   the target height in pixels
         * @param renderer the world renderer of the pass, whose camera, scale and view place the map in the target
         */
        void paintGround(@NotNull RenderTarget target, int width, int height, @NotNull WorldRenderer renderer);
    }

    /**
     * Draws the terrain of the world pass from the tile IDs of the game's terrain ({@link ScrGameView#createTileReader}) and marks its
     * timing; terrain that cannot be read leaves an asset warning.
     */
    private final class TerrainLayer implements WorldLayer {
        /**
         * Draws the layer for a frame.
         *
         * @param viewport the frame's viewport
         */
        @Override
        public void draw(@NotNull ViewTransform viewport) {
            try {
                ScrGameView view = ScrWorldPass.this.context.getView();
                IntUnaryOperator tileIds = view.createTileReader();

                if (view.hasPlugins()) {
                    ScrWorldPass.this.requireScene().drawTerrain(tileIds, view::findTerrainTile, view::findTerrainTilePicture);
                } else {
                    ScrWorldPass.this.requireScene().drawTerrain(tileIds);
                }
            } catch (IOException exception) {
                ScrWorldPass.this.context.setAssetWarning("Terrain: " + exception.getMessage());
            }

            ScrWorldPass.this.markTiming(FramePhaseUtils.TERRAIN);
        }
    }

    /**
     * Draws the plugins' draw lists of {@link ScrDrawList.Space#GROUND} above the terrain and below the sprites while the game plays; nothing when
     * no plugin draws there.
     */
    private final class GroundLayer implements WorldLayer {
        /**
         * Draws the layer for a frame.
         *
         * @param viewport the frame's viewport
         */
        @Override
        public void draw(@NotNull ViewTransform viewport) {
            Context client = ScrWorldPass.this.context;
            ScrGameView view = client.getView();

            if (!client.isPlaybackRequested() || !view.hasPlugins() || !view.hasDrawCommands(ScrDrawList.Space.GROUND)) {
                return;
            }

            WorldRenderer renderer = ScrWorldPass.this.requireRenderer();

            ScrWorldPass.this.requireScene().drawExternal((target, width, height) -> client.paintGround(target, width, height, renderer));
        }
    }

    /**
     * Draws the sprites extracted from the game while it plays, then marks its timing.
     */
    private final class SceneLayer implements WorldLayer {
        /**
         * Draws the layer for a frame.
         *
         * @param viewport the frame's viewport
         */
        @Override
        public void draw(@NotNull ViewTransform viewport) {
            Context client = ScrWorldPass.this.context;

            if (client.isPlaybackRequested()) {
                // The world overlay reads the interface state, so it is prepared before the extraction.
                WorldOverlayState overlay = client.prepareOverlay();

                ScrWorldPass.this.sceneExtraction.draw(ScrWorldPass.this.requireScene(),
                                                       ScrWorldPass.this.requireRenderer(),
                                                       client.getView(),
                                                       overlay,
                                                       ScrWorldPass.this.playerColors,
                                                       client,
                                                       ScrWorldPass.this.warnings);
            }

            ScrWorldPass.this.markTiming(FramePhaseUtils.SCENE_EXTRACTION);
        }
    }

    /**
     * Finishes the scene of the world pass (its overlays, fog and lighting) and marks its timing.
     */
    private final class SceneFinishLayer implements WorldLayer {
        /**
         * Draws the layer for a frame.
         *
         * @param viewport the frame's viewport
         */
        @Override
        public void draw(@NotNull ViewTransform viewport) {
            ScrWorldPass.this.requireScene().finishScene();
            ScrWorldPass.this.markTiming(FramePhaseUtils.SCENE_FINISH);
        }
    }

    private final @NotNull Context context;

    private final @NotNull WorldSceneExtraction sceneExtraction;
    private final @NotNull IntUnaryOperator playerColors;
    private final @NotNull Consumer<String> warnings;

    private final @NotNull WorldView worldView;

    private @Nullable SceneRenderer scene;
    private @Nullable WorldRenderer renderer;

    /**
     * Creates a {@link ScrWorldPass} instance with the four SC:R layers followed by the client's own layers.
     *
     * @param context      what the layers read from the client
     * @param clientLayers the layers drawn after the SC:R layers, in order
     */
    public ScrWorldPass(@NotNull Context context, @NotNull List<WorldLayer> clientLayers) {
        List<WorldLayer> layers = new ArrayList<>(List.of(new TerrainLayer(), new GroundLayer(), new SceneLayer(), new SceneFinishLayer()));

        layers.addAll(clientLayers);

        this.context = context;

        this.sceneExtraction = new WorldSceneExtraction();
        this.playerColors    = context::getPlayerColor;
        this.warnings        = context::setAssetWarning;

        this.worldView = new WorldView(layers);

        this.scene    = null;
        this.renderer = null;
    }

    /**
     * Returns the world renderer of the pass being drawn.
     *
     * @return the world renderer of the pass being drawn
     * @throws IllegalStateException if no world pass is being drawn
     */
    public @NotNull WorldRenderer requireRenderer() {
        WorldRenderer current = this.renderer;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No world pass is being drawn.");
        }

        return current;
    }


    /**
     * Draws the world layers of a frame through the scene backend of the frame's skin, on the view transform of the client camera.
     *
     * @param scene    the frame's scene backend
     * @param renderer the world renderer the backend draws with
     * @param viewport the view transform of the client camera ({@link ClientCamera#getCamera}): its screen area, position and zoom
     * @throws IOException if a layer cannot read a resource it draws
     */
    public void draw(@NotNull SceneRenderer scene, @NotNull WorldRenderer renderer, @NotNull ViewTransform viewport) throws IOException {
        this.scene    = scene;
        this.renderer = renderer;

        try {
            this.worldView.draw(viewport);
        } finally {
            this.scene    = null;
            this.renderer = null;
        }
    }

    /**
     * @return the scene backend of the pass being drawn
     * @throws IllegalStateException if no world pass is being drawn
     */
    private @NotNull SceneRenderer requireScene() {
        SceneRenderer current = this.scene;

        if (current == null) {
            throw Exceptions.newIllegalStateException("No world pass is being drawn.");
        }

        return current;
    }

    /**
     * Marks the timing of a drawn layer.
     *
     * @param phase the phase ({@link FramePhaseUtils})
     */
    private void markTiming(int phase) {
        FrameTiming timing = this.context.getFrameTiming();

        if (timing != null) {
            timing.mark(phase);
        }
    }
}
