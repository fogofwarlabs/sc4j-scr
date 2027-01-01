package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.data.resource.ScrImageAnimation;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrImageSheet;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A game plugin that replaces what the sprite images of its game draw: the SD and the HD graphics, the image type whose installed graphics are drawn,
 * the frame and the draw function. The images of the simulation stay the same.
 * <p>
 * Several extensions: each method is called on the plugins in extension order until one returns an answer.
 */
public interface ScrImagePlugin extends ScrGamePlugin {
    /**
     * Finds the graphics a sprite image draws instead of its installed GRP: indexed frames that the image's frame index selects, decoded when drawn.
     * Selection circles, health bars and the selection tests keep the installed graphics.
     *
     * @param image an image of a drawn sprite
     * @return the frames the image draws, or {@code null} for its installed graphics
     */
    default @Nullable ScrImageSheet findImageSheet(@NotNull SpriteImage image) {
        return null;
    }

    /**
     * Finds the HD graphics a sprite image draws instead of its installed anim, in the HD and HD2 graphics; the SD graphics keep
     * {@link #findImageSheet}. Selection circles, health bars and the selection tests keep the installed graphics.
     *
     * @param image an image of a drawn sprite
     * @return the anims the image draws, or {@code null} for its installed anim
     */
    default @Nullable ScrImageAnimation findImageAnimation(@NotNull SpriteImage image) {
        return null;
    }

    /**
     * Finds the image type whose installed graphics a sprite image draws instead of its own, in every graphics: its GRP, its anims, their frame
     * placement and lights. A sheet or anim of the image itself ({@link #findImageSheet}, {@link #findImageAnimation}) is drawn instead.
     *
     * @param image an image of a drawn sprite
     * @return the image type, or {@code -1} for the image's own
     */
    default int findImageTypeId(@NotNull SpriteImage image) {
        return -1;
    }

    /**
     * Finds the frame a sprite image draws instead of its own drawn frame, in its installed graphics or in its sheet ({@link #findImageSheet}).
     *
     * @param image an image of a drawn sprite
     * @return the frame index, or {@code -1} for the image's own frame
     */
    default int findImageFrame(@NotNull SpriteImage image) {
        return -1;
    }

    /**
     * Finds the draw function a sprite image draws with instead of its own ({@link SpriteImage#getModifier()}).
     *
     * @param image an image of a drawn sprite
     * @return the draw function, or {@code -1} for the image's own
     */
    default int findImageDrawFunction(@NotNull SpriteImage image) {
        return -1;
    }
}
