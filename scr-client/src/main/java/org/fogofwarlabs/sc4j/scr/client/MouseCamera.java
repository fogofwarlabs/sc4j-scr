package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrCameraInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Zooms the camera of the loaded game with the mouse wheel and pans it with a drag of the middle or right button. The commands {@code /zoom} and
 * {@code /pan} switch both, which are features of the client and not of the native game.
 */
final class MouseCamera {
    /**
     * The target zoom factor of one mouse-wheel step.
     */
    private static final double WHEEL_ZOOM_STEP = 1.2;

    private final @NotNull ClientGames games;
    private final @NotNull ViewGeometry geometry;
    private final @NotNull WindowPointer pointer;
    private final @NotNull InterfaceCapture capture;

    private final @NotNull CameraPanDrag panDrag;

    /**
     * The {@code /zoom on|off} choice, or {@code null} until a command chooses: the wheel then zooms in the replay viewer and not in live games.
     */
    private @Nullable Boolean wheelZoom;
    /**
     * Whether a middle or right press over the game view drags the camera ({@code /pan on}).
     */
    private boolean dragPan;

    /**
     * Creates a {@link MouseCamera} instance with the drag panning off.
     *
     * @param games    the client's loaded game, whose camera moves
     * @param geometry the geometry of the window
     * @param pointer  the client's pointer
     * @param capture  the pointer capture that runs the drag
     */
    MouseCamera(@NotNull ClientGames games, @NotNull ViewGeometry geometry, @NotNull WindowPointer pointer, @NotNull InterfaceCapture capture) {
        this.games    = games;
        this.geometry = geometry;
        this.pointer  = pointer;
        this.capture  = capture;

        this.panDrag = new CameraPanDrag(this::pan, pointer);

        this.wheelZoom = null;
        this.dragPan   = false;
    }

    /**
     * @return {@code true} if the mouse wheel zooms the game view (as {@code /zoom on|off} chose, else in the replay viewer only), {@code false} otherwise
     */
    boolean isWheelZoom() {
        Boolean chosen = this.wheelZoom;

        if (chosen != null) {
            return chosen;
        }

        return this.games.isLoaded() && !this.games.requireSession().isLive();
    }

    /**
     * Sets whether the mouse wheel zooms the game view.
     *
     * @param wheelZoom whether the mouse wheel zooms the game view
     */
    void setWheelZoom(boolean wheelZoom) {
        this.wheelZoom = wheelZoom;
    }

    /**
     * @return {@code true} if a middle or right drag pans the camera, {@code false} otherwise
     */
    boolean isDragPan() {
        return this.dragPan;
    }

    /**
     * Sets whether a middle or right drag pans the camera; switching it off ends a running drag.
     *
     * @param dragPan whether a middle or right drag pans the camera
     */
    void setDragPan(boolean dragPan) {
        this.dragPan = dragPan;

        if (!dragPan) {
            this.capture.cancel(this.panDrag);
        }
    }

    /**
     * Tests whether a button drags the camera: with {@code /pan} on, unless the game's plugins block the edge scroll, the middle button, and the
     * right button while the game console does not show.
     *
     * @param button the button
     * @return {@code true} if a press of the button drags the camera, {@code false} otherwise
     */
    boolean isPanButton(@NotNull PointerButton button) {
        if (!this.dragPan || this.games.isCameraInputBlocked(ScrCameraInput.EDGE_SCROLL)) {
            return false;
        }

        return button == PointerButton.MIDDLE || button == PointerButton.RIGHT && !this.games.isConsoleShown();
    }


    /**
     * Zooms the camera about the pointer for a wheel movement, unless the wheel zoom is off, the game's plugins block the zoom or the pointer is
     * outside the game view.
     *
     * @param verticalOffset the vertical wheel offset, negative toward the user
     * @return {@code true} if the camera zooms, {@code false} otherwise
     */
    boolean zoom(double verticalOffset) {
        if (!this.isWheelZoom() || this.games.isCameraInputBlocked(ScrCameraInput.ZOOM) || !this.games.isLoaded() ||
            !this.geometry.isPointerInView()) {
            return false;
        }

        this.games.requireSession().getCamera().zoomToward((float) Math.pow(WHEEL_ZOOM_STEP, verticalOffset),
                                                           this.pointer.getX(), this.pointer.getY());

        return true;
    }

    /**
     * Starts the drag of the camera at the pointer.
     *
     * @param button the pressed button, whose release ends the drag
     * @return {@code true} if the drag started, {@code false} if the pointer is outside the window
     */
    boolean startPan(@NotNull PointerButton button) {
        GameViewport viewport = this.geometry.getViewport();

        if (this.pointer.getX() >= viewport.getWindowWidth() || this.pointer.getY() >= viewport.getWindowHeight()) {
            return false;
        }

        this.panDrag.start(button);
        this.capture.begin(this.panDrag);

        return true;
    }

    /**
     * Moves the camera by a screen distance; nothing happens without a game, and the game's plugins that block the edge scroll end the drag.
     *
     * @param horizontal the horizontal distance in framebuffer pixels
     * @param vertical   the vertical distance in framebuffer pixels
     */
    private void pan(float horizontal, float vertical) {
        ClientSession session = this.games.findSession();

        if (session == null) {
            return;
        }

        if (this.games.isCameraInputBlocked(ScrCameraInput.EDGE_SCROLL)) {
            this.capture.cancel(this.panDrag);

            return;
        }

        session.getCamera().pan(horizontal, vertical);
    }
}
