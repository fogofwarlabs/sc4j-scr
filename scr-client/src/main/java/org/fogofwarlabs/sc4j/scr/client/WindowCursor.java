package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorSurface;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.host.PointerMode;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.InterfaceSettings;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.fogofwarlabs.sc4j.scr.client.cursor.GameCursor;
import org.fogofwarlabs.sc4j.scr.client.cursor.PointerSpeed;
import org.fogofwarlabs.sc4j.scr.client.cursor.ScrCursorPresenter;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceTransform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Shows the game cursor at the window's pointer: whether the platform pointer or the frame shows it, the mode, clip and speed of the window's
 * pointer, and the context of the cursor over a game.
 */
final class WindowCursor {
    private static final @NotNull Logger LOGGER = Logger.of(WindowCursor.class);

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull AssetWarnings warnings;
    private final @NotNull ViewGeometry geometry;
    private final @NotNull WindowPointer pointer;

    /**
     * The presenter of the game screen's cursor, whose context is placed as the animated cursor ({@link #placeGameCursor}).
     */
    private final @NotNull ScrCursorPresenter presenter;
    /**
     * The configured pointer speed while the window is active.
     */
    private final @NotNull PointerSpeed speed;

    /**
     * The platform pointer of the window: it shows the game cursor where the cursor is not drawn into the frame, and the blank pointer of a
     * captured game view; created on first use.
     */
    private @Nullable CursorSurface surface;
    private boolean blankSet;

    private @NotNull PointerMode mode;
    /**
     * The pointer clip last set on the window ({@link #updateClip}), or {@code null} for none.
     */
    private @Nullable PointerClip clip;
    private boolean systemHidden;
    /**
     * Whether the window had the focus at the last {@link #takeFocusLoss}; always {@code false} in hidden and input-script runs.
     */
    private boolean focused;

    /**
     * Creates a {@link WindowCursor} instance. Without a stored mouse sensitivity the option starts with the system's pointer speed, which is not
     * written to the file.
     *
     * @param client   the engine client, whose window shows the pointer
     * @param options  the client options
     * @param games    the client's loaded game, whose console draws the cursor
     * @param contexts the source of the client resources, which hold the game cursor
     * @param warnings shows a rejected pointer speed
     * @param geometry the geometry of the window
     * @param pointer  the client's pointer
     */
    WindowCursor(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull ClientContextSource contexts,
                 @NotNull AssetWarnings warnings, @NotNull ViewGeometry geometry, @NotNull WindowPointer pointer) {
        this.client   = client;
        this.options  = options;
        this.games    = games;
        this.contexts = contexts;
        this.warnings = warnings;
        this.geometry = geometry;
        this.pointer  = pointer;

        this.presenter = new ScrCursorPresenter();
        this.speed     = new PointerSpeed(client.getPlatform().getExtras().findPointerSpeed());

        this.surface  = null;
        this.blankSet = false;

        this.mode         = PointerMode.NORMAL;
        this.clip         = null;
        this.systemHidden = false;
        this.focused      = false;

        if (options.getOptionStore().find(ScrOptions.MOUSE_SENSITIVITY) == null) {
            options.getOptionStore().setRunValue(ScrOptions.MOUSE_SENSITIVITY, this.speed.getDefaultSensitivity());
        }
    }

    /**
     * @return the presenter that takes the cursor of the game screen
     */
    @NotNull ScrCursorPresenter getPresenter() {
        return this.presenter;
    }


    /**
     * Applies the configured pointer speed while the visible window is active and reports rejected changes.
     */
    void updateSpeed() {
        InterfaceSettings settings = this.options.getInterfaceSettings();
        boolean active = !this.options.isHidden() && this.client.getDisplay().getWindow().isFocused();

        try {
            this.speed.update(active, settings.isMouseSensitivityEnabled(), Math.max(0, settings.getMouseSensitivity()));
        } catch (RuntimeException exception) {
            this.warnings.show("Pointer speed: " + exception.getMessage());
        }
    }

    /**
     * Restores the system's own pointer speed; a failure is logged.
     */
    void restoreSpeed() {
        try {
            this.speed.restore();
        } catch (RuntimeException exception) {
            LOGGER.warning("POINTER SPEED NOT RESTORED: " + exception.getMessage());
        }
    }

    /**
     * Updates the recorded input focus of the window over a game; hidden runs have no window focus, and controlled runs ignore it.
     *
     * @return {@code true} if the window lost the focus since the last call, {@code false} otherwise
     */
    boolean takeFocusLoss() {
        boolean before = this.focused;

        this.focused = this.pointer.canConfine(this.client.getDisplay().getWindow().isFocused());

        return before && !this.focused;
    }

    /**
     * Places the game cursor of the frame while the pointer is over the game view and hides the system cursor there; the console area shows the
     * arrow. The cursor shows the context that the game scene sets on the presenter ({@link GameScene#showCursor}, {@link ScrCursorPresenter}). The
     * present draws the placed cursor. Hidden runs do not change the platform pointer, and controlled runs never capture it.
     */
    void placeGameCursor() {
        ClientContext context = this.contexts.find();
        HostWindow window = this.client.getDisplay().getWindow();
        boolean inView = this.pointer.isInside(window, this.geometry.getViewWidth(), this.geometry.getViewHeight());
        boolean grab = !this.options.isNoGrab() && this.games.isLoaded() && this.pointer.canConfine(window.isFocused());
        // With the platform pointer (CursorSurface) the cursor pictures are set on the window and stay visible.
        boolean hardware = context != null && this.updateSurface(context.getCursor());
        boolean hidden = inView && !hardware && !this.options.isHidden();

        this.setMode(grab ? PointerMode.CAPTURED : hidden ? PointerMode.HIDDEN : PointerMode.NORMAL);

        // The confinement clips the captured pointer to the game screen, not the window: the bars beside a 4:3 frame are outside it.
        this.updateClip(grab ? this.geometry.getViewport().getScreenClip() : null);

        if (hardware) {
            this.blankSet = false;
        } else if (grab && inView != this.blankSet) {
            if (inView) {
                this.getSurface().hide();
            } else {
                this.getSurface().showDefault();
            }

            this.blankSet = inView;
        } else if (!grab && this.blankSet) {
            this.getSurface().showDefault();
            this.blankSet = false;
        }

        this.systemHidden = hidden;

        if (!inView || context == null) {
            return;
        }

        GameScene scene = GameScene.find(this.client);
        GameInterface shown = this.games.findInterface();

        if (shown == null || shown.findWorldInterface() == null ||
            scene == null || !scene.showCursor(this.presenter, shown.findCursorResolver())) {
            context.getCursor().hide();

            return;
        }

        this.games.requireConsoleView().placeCursor(this.presenter.getContext(), this.pointer.getX(), this.pointer.getY(), this.client.getTime());
    }

    /**
     * Shows the game arrow (the shared {@link GameCursor}) of the menus over the window and hides the system cursor there; a capture or blank cursor
     * left by a game is released first, so the pointer shows after every return to the menus.
     *
     * @return {@code true} if the pointer is over the window, {@code false} otherwise
     */
    boolean showGlueCursor() {
        ClientContext context = this.contexts.find();
        boolean inside = this.pointer.isInside(this.client.getDisplay().getWindow(),
                                               this.geometry.getFramebufferWidth(), this.geometry.getFramebufferHeight());
        boolean hardware = context != null && this.updateSurface(context.getCursor());
        boolean hidden = inside && !this.options.isHidden() && !hardware;

        this.setMode(hidden ? PointerMode.HIDDEN : PointerMode.NORMAL);

        if (this.blankSet) {
            this.getSurface().showDefault();
            this.blankSet = false;
        }

        this.systemHidden = hidden;

        return inside;
    }

    /**
     * Releases the window's pointer when the game view closes: no clip and, after a captured or hidden pointer, the normal mode.
     */
    void release() {
        this.updateClip(null);

        if (!this.systemHidden && this.mode == PointerMode.NORMAL) {
            return;
        }

        this.client.getDisplay().getWindow().setPointerMode(PointerMode.NORMAL);

        if (this.surface != null) {
            this.surface.hide();
        }

        this.mode         = PointerMode.NORMAL;
        this.blankSet     = false;
        this.systemHidden = false;
    }

    /**
     * Sets the platform pointer ({@link HostWindow#createCursorSurface}) as the surface of the game cursor when the cursor is not drawn into the
     * frame: hidden runs and scripted or controlled pointers keep the drawn cursor, as does a platform that refuses custom cursors. The pointer's
     * pictures are sized for the window: the interface's {@code 480} rows fill its height in SD and HD alike.
     *
     * @param cursor the shared game cursor
     * @return {@code true} if the platform pointer shows the cursor, {@code false} otherwise
     */
    private boolean updateSurface(@NotNull GameCursor cursor) {
        InterfaceSettings settings = this.options.getInterfaceSettings();
        boolean drawn = this.pointer.isCursorDrawn() || !settings.isHardwareCursor() || settings.isMouseScaling();
        boolean hardware = !drawn && this.getSurface().isAvailable();

        cursor.setSurface(hardware ? this.surface : null);
        // The cursor is drawn at the 640-wide interface's scale (GameViewport.placeInterface).
        cursor.setSurfaceScale(GameViewport.placeInterface(InterfaceTransform.ORIGINAL_WIDTH, this.geometry.getSurface()).getScale());

        return hardware;
    }

    /**
     * @return the platform pointer of the window, created on first use
     */
    private @NotNull CursorSurface getSurface() {
        CursorSurface current = this.surface;

        if (current == null) {
            current      = this.client.getCursor();
            this.surface = current;
        }

        return current;
    }

    private void setMode(@NotNull PointerMode mode) {
        if (mode != this.mode) {
            this.client.getDisplay().getWindow().setPointerMode(mode);
            this.mode = mode;
        }
    }

    /**
     * Sets the window's own pointer clip when it changes: the captured pointer stays in the game screen (the view rectangle of the shown mode and
     * aspect). While a drag of the game interface runs, the engine client cuts the drag's clip to it ({@link PointerDrag#findClip}).
     *
     * @param clip the clip in framebuffer pixels, or {@code null} for none
     */
    private void updateClip(@Nullable PointerClip clip) {
        if (!Objects.equals(clip, this.clip)) {
            this.client.getDisplay().getWindow().setPointerClip(clip);
            this.clip = clip;
        }
    }
}
