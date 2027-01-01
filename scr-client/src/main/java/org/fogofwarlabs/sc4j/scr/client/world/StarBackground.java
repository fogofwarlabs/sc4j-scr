package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsGrpFile;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.StarFieldFile;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Draws the star background below the terrain of the space platform maps: the layers of {@link StarFieldFile}, the farthest first, spread over the
 * whole game screen and scrolled by {@link StarScroll}. The stars lie in interface pixels, so that the camera's zoom does not change them. Transparent
 * terrain pixels show them.
 */
public final class StarBackground {
    private static final @NotNull String STARS_FILE = "parallax/star.spk";
    private static final @NotNull String PICTURES_FILE = "parallax/star.dds.grp";

    private static final int OPAQUE_WHITE = 0xFFFFFFFF;

    /**
     * Places a star on an axis of the game screen.
     *
     * @param position    the star's place in its layer
     * @param layerExtent the extent of the layer's area
     * @param viewExtent  the extent of the game screen in interface pixels
     * @param offset      the layer's scroll offset in whole pixels
     * @return the star's place in interface pixels, which may lie outside the game screen
     */
    static int place(int position, int layerExtent, int viewExtent, int offset) {
        int area = viewExtent + StarScroll.MARGIN;
        int placed = (int) (position * ((float) area / layerExtent)) + offset;

        return (placed > area ? placed - area : placed) - StarScroll.MARGIN;
    }

    private static @NotNull Texture createTexture(@NotNull InterfaceRenderer canvas, @NotNull DdsFile picture, @NotNull TextureSampling sampling) {
        Texture texture = canvas.getDevice().createTexture(picture.getWidth(), picture.getHeight(), TexelFormat.RGBA8, sampling);

        texture.write(0, 0, picture.getWidth(), picture.getHeight(), ByteBuffer.wrap(picture.decodeRgba()));

        return texture;
    }

    private final @NotNull GameViewport viewport;
    private final @NotNull StarScroll scroll;

    private AssetResolver.@Nullable AssetSet loadedSet;
    private @Nullable String loadedSkin;

    private @Nullable StarFieldFile stars;
    private final @NotNull List<@NotNull Texture> pictures;

    /**
     * Creates a {@link StarBackground} instance without loaded stars.
     *
     * @param viewport the client's screen geometry
     * @param scroll   the scroll offsets of the layers
     */
    public StarBackground(@NotNull GameViewport viewport, @NotNull StarScroll scroll) {
        this.viewport = viewport;
        this.scroll   = scroll;

        this.loadedSet  = null;
        this.loadedSkin = null;

        this.stars    = null;
        this.pictures = new ArrayList<>(StarFieldFile.LAYER_COUNT);
    }


    /**
     * Loads the stars of a graphics mode and skin unless they are the loaded ones. After a failure nothing is drawn until another graphics mode or
     * skin is loaded.
     *
     * @param resources the game's resources
     * @param canvas    the interface renderer, whose device holds the pictures
     * @param set       the graphics mode
     * @param skin      the HD skin folder, or {@code null} for the default assets
     * @throws IOException if a file is missing or malformed
     */
    public void load(@NotNull ScrResourceProvider resources, @NotNull InterfaceRenderer canvas,
                     AssetResolver.@NotNull AssetSet set, @Nullable String skin) throws IOException {
        if (this.loadedSet == set && Objects.equals(this.loadedSkin, skin)) {
            return;
        }

        this.close();

        this.loadedSet  = set;
        this.loadedSkin = skin;

        StarFieldFile loaded = StarFieldFile.parse(resources.readFile(ScrResourceKeys.ofAsset(set, skin, STARS_FILE)));
        DdsGrpFile frames = DdsGrpFile.parse(resources.readFile(ScrResourceKeys.ofAsset(set, skin, PICTURES_FILE)));
        TextureSampling sampling = set.isHd() ? TextureSampling.LINEAR : TextureSampling.NEAREST;

        for (int layer = 0; layer < Math.min(StarFieldFile.LAYER_COUNT, frames.getFrameCount()); layer++) {
            this.pictures.add(createTexture(canvas, frames.getFrame(layer), sampling));
        }

        this.stars = loaded;
    }

    /**
     * Draws the loaded stars into the world view's target, limited to the game screen; nothing without loaded stars.
     *
     * @param canvas   the interface renderer
     * @param target   the target of the world view
     * @param width    the target width in pixels
     * @param height   the target height in pixels
     * @param renderer the world renderer of the pass, whose view is the window's part of the target
     */
    public void draw(@NotNull InterfaceRenderer canvas, @NotNull RenderTarget target, int width, int height, @NotNull WorldRenderer renderer) {
        StarFieldFile drawn = this.stars;
        AssetResolver.AssetSet set = this.loadedSet;

        if (drawn == null || set == null || this.viewport.getWindowWidth() <= 0) {
            return;
        }

        int viewWidth = this.viewport.getInterfaceWidth();
        float targetScale = (float) renderer.getViewWidth() / this.viewport.getWindowWidth();
        float left = this.viewport.getGameLeft() * targetScale;
        float gameWidth = this.viewport.getGameWidth() * targetScale;
        float scaleX = gameWidth / viewWidth;
        float scaleY = (float) renderer.getViewHeight() / GameViewport.INTERFACE_HEIGHT;

        canvas.begin(target, width, height, Math.round(left), 0, Math.round(gameWidth), renderer.getViewHeight());

        try {
            canvas.translate(left, 0);
            canvas.scale(scaleX, scaleY);

            for (int layer = this.pictures.size() - 1; layer >= 0; layer--) {
                this.drawLayer(canvas, drawn.getLayers().get(layer), layer, set.getScale());
            }
        } finally {
            canvas.end();
        }
    }

    private void drawLayer(@NotNull InterfaceRenderer canvas, StarFieldFile.@NotNull Layer layer, int index, int textureScale) {
        Texture picture = this.pictures.get(index);
        int viewWidth = this.viewport.getInterfaceWidth();
        int viewHeight = GameViewport.INTERFACE_HEIGHT;
        float pictureWidth = picture.getWidth();
        float pictureHeight = picture.getHeight();

        for (StarFieldFile.Star star : layer.getStars()) {
            int x = place(star.getX(), layer.getWidth(), viewWidth, this.scroll.getOffsetX(index));
            int y = place(star.getY(), layer.getHeight(), viewHeight, this.scroll.getOffsetY(index));

            if (x >= viewWidth || x + star.getWidth() <= 0 || y >= viewHeight || y + star.getHeight() <= 0) {
                continue;
            }

            canvas.drawTexture(picture,
                               x, y,
                               (float) star.getWidth() / textureScale, (float) star.getHeight() / textureScale,
                               star.getLeft() / pictureWidth, star.getTop() / pictureHeight,
                               (star.getLeft() + star.getWidth()) / pictureWidth, (star.getTop() + star.getHeight()) / pictureHeight,
                               OPAQUE_WHITE);
        }
    }

    /**
     * Closes the pictures and forgets the loaded stars.
     */
    public void close() {
        for (Texture picture : this.pictures) {
            IgnoreException.execute(
                    picture::close
            );
        }

        this.pictures.clear();

        this.stars      = null;
        this.loadedSet  = null;
        this.loadedSkin = null;
    }
}
