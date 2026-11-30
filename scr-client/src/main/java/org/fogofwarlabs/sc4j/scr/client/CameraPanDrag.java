package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;

/**
 * The camera drag of {@code /pan} (a client feature): the camera moves against the pointer while the button that started the drag is held, and
 * that button's release ends it.
 */
final class CameraPanDrag implements PointerDrag {
    /**
     * Moves the camera by a screen distance.
     */
    @FunctionalInterface
    interface Pan {
        /**
         * Moves the camera.
         *
         * @param horizontal the horizontal distance in framebuffer pixels
         * @param vertical   the vertical distance in framebuffer pixels
         */
        void pan(float horizontal, float vertical);
    }

    private final @NotNull Pan pan;

    private @NotNull PointerButton button;
    /**
     * The pointer position the camera last moved from, in framebuffer pixels.
     */
    private float lastX;
    private float lastY;

    /**
     * Creates a {@link CameraPanDrag} instance.
     *
     * @param pan moves the camera
     */
    CameraPanDrag(@NotNull Pan pan) {
        this.pan = pan;

        this.button = PointerButton.MIDDLE;
        this.lastX  = 0.0f;
        this.lastY  = 0.0f;
    }


    /**
     * Prepares a drag of a button press at a pointer position.
     *
     * @param button the pressed button
     * @param x      the pointer column
     * @param y      the pointer row
     */
    void start(@NotNull PointerButton button, float x, float y) {
        this.button = button;
        this.lastX  = x;
        this.lastY  = y;
    }

    /**
     * Moves the camera against the pointer movement since the last position.
     *
     * @param x the pointer column
     * @param y the pointer row
     */
    @Override
    public void move(float x, float y) {
        if (x != this.lastX || y != this.lastY) {
            this.pan.pan(this.lastX - x, this.lastY - y);
        }

        this.lastX = x;
        this.lastY = y;
    }

    /**
     * @param event the button release
     * @return {@code true} for the release of the button that started the drag, {@code false} otherwise
     */
    @Override
    public boolean release(@NotNull InputEvent event) {
        return event.getButton() == this.button;
    }

    /**
     * Ends the drag; the camera stays where it is.
     */
    @Override
    public void cancel() {
    }
}
