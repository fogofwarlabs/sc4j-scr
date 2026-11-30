package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;

/**
 * The minimap navigation drag: while it holds the pointer capture, the camera follows the minimap pointer, and a left or right release ends it.
 */
final class MinimapDrag implements PointerDrag {
    private final @NotNull Runnable follow;

    /**
     * Creates a {@link MinimapDrag} instance.
     *
     * @param follow moves the camera to the minimap pointer
     */
    MinimapDrag(@NotNull Runnable follow) {
        this.follow = follow;
    }


    /**
     * Moves the camera to the minimap pointer.
     *
     * @param x the pointer column
     * @param y the pointer row
     */
    @Override
    public void move(float x, float y) {
        this.follow.run();
    }

    /**
     * @param event the button release
     * @return {@code true} for a left or right release, {@code false} otherwise
     */
    @Override
    public boolean release(@NotNull InputEvent event) {
        return event.getButton() == PointerButton.LEFT || event.getButton() == PointerButton.RIGHT;
    }

    /**
     * Ends the drag; the camera stays where it is.
     */
    @Override
    public void cancel() {
    }
}
