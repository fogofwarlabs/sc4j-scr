package org.fogofwarlabs.sc4j.scr.game.extension;

import org.jetbrains.annotations.Nullable;

/**
 * A game plugin that draws over its game: a picture of palette pixels over the game screen, and a list of shapes, texts and pictures at the real
 * resolution.
 * <p>
 * Several extensions: the first overlay in extension order is drawn, and the draw lists of all plugins are drawn in extension order.
 */
public interface ScrOverlayPlugin extends ScrGamePlugin {
    /**
     * Finds the picture the plugin draws over the game screen and its console.
     *
     * @return the overlay, or {@code null} for none
     */
    default @Nullable ScrScreenOverlay findScreenOverlay() {
        return null;
    }

    /**
     * Finds the shapes, texts and pictures the plugin draws over the game in the frame being drawn. The client draws the list of every plugin, in
     * extension order, at the real resolution: the {@link ScrDrawList.Space#WORLD} commands above the units and below the console, the
     * {@link ScrDrawList.Space#MINIMAP} commands above the minimap, and the {@link ScrDrawList.Space#SCREEN} commands above the console, below
     * the game menus; the {@link ScrDrawList.Space#GROUND} commands above the terrain and below the units, at the resolution of the world view.
     * The client reads the list while it draws and keeps nothing of it but the uploaded pictures, so the plugin may refill the same list for
     * the next frame.
     *
     * @return the list, or {@code null} for none
     */
    default @Nullable ScrDrawList findDrawList() {
        return null;
    }
}
