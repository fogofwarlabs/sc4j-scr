package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameScreenCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.WorldSkin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Measures the window and places the game and its interface in it: the framebuffer, the interface surface at the display scale, and the viewport of
 * the shown game.
 */
final class ViewGeometry {
    /**
     * The index of the map column in a start screen ({@link #showStartScreen}).
     */
    static final int START_SCREEN_X_INDEX = 0;
    /**
     * The index of the map row in a start screen ({@link #showStartScreen}).
     */
    static final int START_SCREEN_Y_INDEX = 1;

    private static final int INITIAL_WIDTH = 1280;
    private static final int INITIAL_HEIGHT = 800;

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull WorldSkin worldSkin;
    private final @NotNull WindowPointer pointer;

    private int framebufferWidth;
    private int framebufferHeight;
    private int windowWidth;
    private int windowHeight;

    /**
     * The window's interface surface: the view size in framebuffer pixels at the display scale of the window's monitor.
     */
    private @NotNull UiSurface surface;
    private final @NotNull GameViewport viewport;

    /**
     * Creates a {@link ViewGeometry} instance with an initial size, before the window is measured ({@link #update}).
     *
     * @param client    the engine client, whose window is measured
     * @param options   the client options
     * @param games     the client's loaded game, whose camera and console the viewport follows
     * @param worldSkin the graphics of the world, whose HD graphics may use a wide screen
     * @param pointer   the client's pointer
     */
    ViewGeometry(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull WorldSkin worldSkin,
                 @NotNull WindowPointer pointer) {
        this.client    = client;
        this.options   = options;
        this.games     = games;
        this.worldSkin = worldSkin;
        this.pointer   = pointer;

        this.framebufferWidth  = INITIAL_WIDTH;
        this.framebufferHeight = INITIAL_HEIGHT;
        this.windowWidth       = 0;
        this.windowHeight      = 0;

        this.surface  = UiSurface.of(INITIAL_WIDTH, INITIAL_HEIGHT, DisplayScale.ONE);
        this.viewport = new GameViewport();
    }

    /**
     * @return the width of the window's framebuffer in pixels, {@code 0} while the window has none
     */
    int getFramebufferWidth() {
        return this.framebufferWidth;
    }

    /**
     * @return the height of the window's framebuffer in pixels, {@code 0} while the window has none
     */
    int getFramebufferHeight() {
        return this.framebufferHeight;
    }

    /**
     * @return {@code true} if the window's framebuffer has a size to draw into, {@code false} otherwise
     */
    boolean hasFramebuffer() {
        return this.framebufferWidth > 0 && this.framebufferHeight > 0;
    }

    /**
     * @return the window's interface surface
     */
    @NotNull UiSurface getSurface() {
        return this.surface;
    }

    /**
     * @return the width of the interface surface in framebuffer pixels, at least {@code 1}
     */
    int getViewWidth() {
        return this.surface.getFramebufferWidth();
    }

    /**
     * @return the height of the interface surface in framebuffer pixels, at least {@code 1}
     */
    int getViewHeight() {
        return this.surface.getFramebufferHeight();
    }

    /**
     * @return {@code true} if the client's pointer lies left of the right edge and above the bottom edge of the interface surface, {@code false} otherwise
     */
    boolean isPointerInView() {
        return this.pointer.getX() < this.getViewWidth() && this.pointer.getY() < this.getViewHeight();
    }

    /**
     * @return the viewport of the game screen and its interface
     */
    @NotNull GameViewport getViewport() {
        return this.viewport;
    }


    /**
     * Measures the window and updates the interface surface ({@link #updateSurface}).
     */
    void update() {
        HostWindow window = this.client.getDisplay().getWindow();

        this.framebufferWidth  = window.getFramebufferWidth();
        this.framebufferHeight = window.getFramebufferHeight();
        this.windowWidth       = window.getWidth();
        this.windowHeight      = window.getHeight();

        this.updateSurface();
    }

    /**
     * Updates the window's interface surface from the framebuffer and the display scale: the scale of the window's monitor, or
     * {@code --content-scale} for a hidden window. A camera at the native zoom keeps it at the new size.
     */
    void updateSurface() {
        int width = Math.max(1, this.framebufferWidth);
        int height = Math.max(1, this.framebufferHeight);
        float contentScale = this.options.isHidden() ? this.options.getContentScale() : this.client.getDisplay().getWindow().getContentScale();
        DisplayScale scale = DisplayScale.of(contentScale, 1);

        if (width == this.getViewWidth() && height == this.getViewHeight() && scale.equals(this.surface.getScale())) {
            return;
        }

        this.surface = UiSurface.of(width, height, scale);

        if (this.games.isLoaded()) {
            ClientCamera camera = this.games.requireSession().getCamera();
            boolean nativeZoom = camera.isNativeZoom();

            this.updateViewport();

            if (nativeZoom) {
                camera.setNativeZoom();
            }
        }
    }

    /**
     * Updates the viewport from the interface surface, the graphics mode, the console and the replay view, and the camera of the loaded game with
     * it: the play view is the whole height in the replay view and while the game's plugins make it so ({@link ClientGames#isPlayViewFullHeight}).
     */
    void updateViewport() {
        boolean replayView = this.games.isReplayControls() && this.games.isLoaded() && !this.games.requireSession().isLive();

        this.viewport.setSurface(this.surface);
        this.viewport.setInterface(this.worldSkin.getQuality() != null && !this.options.getGraphicsSettings().isOriginalAspectRatio(),
                                   this.games.isLoaded() && this.games.isConsoleShown(), replayView || this.games.isPlayViewFullHeight());

        if (this.games.isLoaded()) {
            ClientCamera camera = this.games.requireSession().getCamera();

            if (camera.getViewport() != this.viewport) {
                camera.setViewport(this.viewport);
            } else {
                camera.applyViewport();
            }
        }
    }

    /**
     * Sets the viewport at the present interface surface on the camera of a game that is not loaded yet.
     *
     * @param camera the camera
     */
    void attachCamera(@NotNull ClientCamera camera) {
        this.viewport.setSurface(this.surface);
        camera.setViewport(this.viewport);
    }

    /**
     * Moves the camera of a started game to its start screen ({@link ClientSession#placeStartScreen}) at the camera's scale.
     *
     * @param session the session of the game
     * @return the map column and the map row of the start screen's top-left corner, or {@code null} if the game has no start screen
     */
    int @Nullable [] showStartScreen(@NotNull ClientSession session) {
        ClientCamera camera = session.getCamera();
        int[] start = session.placeStartScreen(this.viewport.getViewTileWidth(camera.getZoom()), this.viewport.getViewTileHeight(camera.getZoom()));

        if (start != null) {
            GameScreenCamera.ofPlayView(camera, this.viewport).moveTo(start[START_SCREEN_X_INDEX], start[START_SCREEN_Y_INDEX]);
        }

        return start;
    }

    /**
     * Records the pointer position the window has when the client opens, unless the client's pointer does not start at it
     * ({@link WindowPointer#isOpeningAtWindow}).
     */
    void placeOpeningPointer() {
        if (!this.pointer.isOpeningAtWindow()) {
            return;
        }

        HostWindow window = this.client.getDisplay().getWindow();
        float x = (float) (window.getPointerX() * this.framebufferWidth / Math.max(1, this.windowWidth));
        float y = (float) (window.getPointerY() * this.framebufferHeight / Math.max(1, this.windowHeight));

        this.pointer.setPosition(x, y);
    }

    /**
     * Moves the window's pointer to a framebuffer point; nothing moves without the window or while it does not have the input focus.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    void moveWindowPointer(float x, float y) {
        this.client.getDisplay().getWindow().setPointerPosition(x * this.windowWidth / Math.max(1f, this.framebufferWidth),
                                                                y * this.windowHeight / Math.max(1f, this.framebufferHeight));
    }

    /**
     * Converts a height to a fraction of the height of the window's framebuffer.
     *
     * @param height a height in pixels
     * @return the height over the height of the window's framebuffer
     */
    float toWindowFraction(int height) {
        return (float) height / Math.max(1, this.framebufferHeight);
    }

    /**
     * Converts the pointer position of a pointer or wheel event from the logical units of the client's surface to framebuffer pixels; other
     * events, and every event while the surface is pixel-exact or not yet placed, keep their position.
     *
     * @param event an event of the engine client, its pointer position in the logical units of the client's surface
     * @return the event with its pointer position in framebuffer pixels, which the client's screens work in
     */
    @NotNull InputEvent toFramebufferEvent(@NotNull InputEvent event) {
        UiSurface surface = this.client.findSurface();

        if (surface == null || surface.isPixelExact() || !event.isPointerEvent() && event.getType() != InputEvent.Type.WHEEL_SCROLLED) {
            return event;
        }

        float scaleX = surface.getFramebufferWidth() / (float) surface.getWidth();
        float scaleY = surface.getFramebufferHeight() / (float) surface.getHeight();

        return event.createAt(event.getX() * scaleX, event.getY() * scaleY);
    }

    /**
     * Finds the clip the engine client holds the pointer in during a drag of the game interface ({@link PointerDrag#findClip}). A hidden run
     * never clips the platform pointer.
     *
     * @param clip the rectangle of the drag in framebuffer pixels
     * @return the clip in the logical units of the client's surface, or {@code null} in a hidden run
     */
    @Nullable PointerClip findDragClip(@NotNull PointerClip clip) {
        if (this.options.isHidden()) {
            return null;
        }

        UiSurface surface = this.client.findSurface();

        if (surface == null || surface.isPixelExact()) {
            return clip;
        }

        return PointerClip.of(surface.toLogicalX(clip.getLeft()), surface.toLogicalY(clip.getTop()),
                              surface.toLogicalX(clip.getRight()), surface.toLogicalY(clip.getBottom()));
    }
}
