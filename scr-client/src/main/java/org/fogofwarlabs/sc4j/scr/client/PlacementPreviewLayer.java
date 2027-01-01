package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.fogofwarlabs.sc4j.scr.client.world.ScrWorldPass;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.game.presentation.ImageScriptPreview;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.render.SceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Draws the map placements of a preview (no playback) over the SC:R world: the selected placement with its inspected image frame or iscript
 * preview, the others in their first image frame. A unit type whose images cannot load is skipped from then on with an asset warning.
 */
final class PlacementPreviewLayer implements WorldLayer {
    private static final @NotNull Logger LOGGER = Logger.of(PlacementPreviewLayer.class);

    /**
     * Draws the shown images of an iscript preview, the last image of its sprite first.
     *
     * @param renderer    the world renderer
     * @param sprite      the sprite of the preview
     * @param playerColor the player colour of the placement's owner
     * @throws IOException if an image cannot be loaded
     */
    private static void drawPreview(@NotNull WorldRenderer renderer, @NotNull Sprite sprite, int playerColor) throws IOException {
        for (int imageIndex = sprite.getImages().size() - 1; imageIndex >= 0; imageIndex--) {
            SpriteImage image = sprite.getImages().get(imageIndex);

            if ((image.getFlags() & SpriteImage.FLAG_HIDDEN) != 0) {
                continue;
            }

            int x = sprite.getX() + image.getOffsetX();
            int y = sprite.getY() + image.getOffsetY();
            boolean flipped = (image.getFlags() & SpriteImage.FLAG_HORIZONTALLY_FLIPPED) != 0;

            if (image.getModifier() == SpriteImage.MODIFIER_SHADOW) {
                renderer.drawShadowImage(image.getImageTypeId(), image.getDrawnFrameIndex(), x, y, flipped);
            } else if (image.getModifier() == SceneRenderer.DRAW_FUNCTION_NORMAL) {
                renderer.drawImage(image.getImageTypeId(), image.getDrawnFrameIndex(), playerColor, x, y, flipped);
            }
        }
    }

    private final @NotNull Supplier<@Nullable ClientSession> sessions;
    private final @NotNull UnitInspection inspection;
    private final @NotNull ScrWorldPass.Context context;

    private final @NotNull Set<Integer> unavailableUnitTypes;

    private @Nullable ScrWorldPass pass;

    /**
     * Creates a {@link PlacementPreviewLayer} instance.
     *
     * @param sessions   the source of the running session
     * @param inspection the inspection of the selected placement
     * @param context    the world pass context that gives the player colours and takes the warnings
     */
    PlacementPreviewLayer(@NotNull Supplier<@Nullable ClientSession> sessions, @NotNull UnitInspection inspection,
                          @NotNull ScrWorldPass.Context context) {
        this.sessions   = sessions;
        this.inspection = inspection;
        this.context    = context;

        this.unavailableUnitTypes = new HashSet<>();

        this.pass = null;
    }

    /**
     * Sets the world pass this layer draws in.
     *
     * @param pass the world pass
     */
    void setPass(@NotNull ScrWorldPass pass) {
        this.pass = pass;
    }


    /**
     * Clears the unit types whose images could not load, for a new game.
     */
    void clearUnavailableUnitTypes() {
        this.unavailableUnitTypes.clear();
    }

    /**
     * Draws the layer for a frame.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        ClientSession session = this.sessions.get();
        ScrWorldPass current = this.pass;

        if (session == null || current == null) {
            return;
        }

        WorldRenderer renderer = current.requireRenderer();
        ChkUnit selectedUnit = session.getPlacementSelection().findPlacement();

        for (ChkUnit unit : session.isPlaybackRequested() ? List.<ChkUnit>of() : session.getPlacements()) {
            if (unit.getUnitId() >= session.getView().requireGameData().getUnitTypes().getCount() ||
                this.unavailableUnitTypes.contains(unit.getUnitId())) {
                continue;
            }

            try {
                this.drawPlacement(renderer, unit, unit == selectedUnit);
            } catch (IOException exception) {
                this.unavailableUnitTypes.add(unit.getUnitId());
                this.context.setAssetWarning("Some unit images could not load; missing types: " + this.unavailableUnitTypes.size());

                LOGGER.warning("UNIT IMAGE " + unit.getUnitId() + ": " + exception.getMessage());
            }
        }
    }

    /**
     * Draws a map placement: the selected one with its iscript preview or its inspected image frame, another one in its first image frame.
     *
     * @param renderer the world renderer
     * @param unit     the placement
     * @param selected whether the placement is the selected one
     * @throws IOException if an image of the unit type cannot be loaded
     */
    private void drawPlacement(@NotNull WorldRenderer renderer, @NotNull ChkUnit unit, boolean selected) throws IOException {
        int playerColor = this.context.getPlayerColor(unit.getOwner());

        if (!selected) {
            renderer.drawUnit(unit.getUnitId(), playerColor, unit.getX(), unit.getY());

            return;
        }

        ImageScriptPreview preview = this.inspection.getPreview();

        if (preview != null) {
            drawPreview(renderer, preview.getSprite(), playerColor);

            return;
        }

        if (this.inspection.getFrameCount() == 0) {
            this.inspection.setFrameCount(renderer.getUnitFrameCount(unit.getUnitId()));
        }

        renderer.drawUnit(unit.getUnitId(), this.inspection.getFrame(), playerColor, unit.getX(), unit.getY(), this.inspection.isFlipped());
    }
}
