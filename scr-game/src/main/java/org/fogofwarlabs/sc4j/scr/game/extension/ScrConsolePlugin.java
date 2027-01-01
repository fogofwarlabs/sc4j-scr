package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A game plugin that changes the console of its game: whether it is drawn, where its dialogs stand, how much of the game screen it covers, its art
 * and its resource icons.
 * <p>
 * Several extensions: the console is hidden if one plugin hides it, and the play view is the whole height if one plugin makes it so. Each other
 * method is called on the plugins in extension order until one returns an answer.
 */
public interface ScrConsolePlugin extends ScrGamePlugin {
    /**
     * @return {@code true} if the console is not drawn, {@code false} if it is
     */
    default boolean isConsoleHidden() {
        return false;
    }

    /**
     * Returns whether the console covers no rows of the game screen, which makes the play view the whole game screen height: the selection box,
     * the captured pointer, the camera's scroll range and jumps and the Center View centering reach the bottom edge, and the art of a hidden
     * console receives no press. The client calls the method every frame; by default the play view is the whole height while the console is hidden
     * ({@link #isConsoleHidden}) or the plugin's placement hides the console art ({@link ScrConsolePlacement#isArtHidden}).
     *
     * @return {@code true} if the play view is the whole game screen height, {@code false} for the play view above the console
     */
    default boolean isPlayViewFullHeight() {
        if (this.isConsoleHidden()) {
            return true;
        }

        ScrConsolePlacement placement = this.findConsolePlacement();

        return placement != null && placement.isArtHidden();
    }

    /**
     * Finds how the plugin places the console: moved dialogs, the shown console pixels and the dialog pictures.
     *
     * @return the placement, or {@code null} for the installed console
     */
    default @Nullable ScrConsolePlacement findConsolePlacement() {
        return null;
    }

    /**
     * Finds the picture the console draws instead of an installed art file of the shown race console: stretched over the installed file's place
     * and size. The console is hit where a drawn frame picture ({@link ScrConsoleArt#CONSOLE} with the SD graphics, the three pieces with the HD
     * and HD2 graphics) is not transparent. A replaced frame picture of the shown graphics is drawn whole even when a placement shows only some
     * console pixels ({@link ScrConsolePlacement#isMasked}); the placement still limits the dialogs. The same picture is returned while the art
     * is unchanged.
     *
     * @param art the art file
     * @return the picture, or {@code null} for the installed file
     */
    default @Nullable Picture findConsoleArt(@NotNull ScrConsoleArt art) {
        return null;
    }

    /**
     * Finds the resource icons the console draws instead of its installed ones: an indexed sheet whose frames the resource icon frames select,
     * {@code 0} minerals, {@code 1} to {@code 3} gas and {@code 4} to {@code 6} supply of the Zerg, Terran and Protoss. Each frame is drawn at
     * its offset in the frame box from the icon's place. The same sheet is returned while the icons are unchanged.
     *
     * @return the indexed sheet, or {@code null} for the installed icons
     */
    default @Nullable SpriteSheet findResourceIcons() {
        return null;
    }

    /**
     * Finds the picture the console draws for a resource icon instead of its installed icon and of the frame of {@link #findResourceIcons}: fitted
     * into the installed icon's box. The same picture is returned while the icon is unchanged. The icon frames are {@code 0} minerals,
     * {@code 1} to {@code 3} gas and {@code 4} to {@code 6} supply of the Zerg, Terran and Protoss.
     *
     * @param icon the resource icon frame
     * @return the picture, or {@code null} for the other icons
     */
    default @Nullable Picture findResourceIconPicture(int icon) {
        return null;
    }
}
