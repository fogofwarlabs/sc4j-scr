package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.ClientDisplay;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.host.PresentThrottle;
import org.fogofwarlabs.sc4j.engine.client.platform.GammaControl;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerPair;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.GraphicsSettings;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Applies the options of the client to the engine client's display: the display mode, the window size, the pacing and draw throttle of the
 * presents, and the gamma.
 */
final class WindowDisplay {
    /**
     * The window-mode toggle debounce interval.
     */
    private static final long WINDOW_MODE_DEBOUNCE_MILLISECONDS = 1000;
    /**
     * The window-mode toggle time before the first toggle, far enough in the past that the debounce never holds it.
     */
    private static final long NO_WINDOW_MODE_TIME = Long.MIN_VALUE / 2;

    /**
     * The value of a frame limit that does not limit ({@link ClientDisplay#setFrameLimitOverride}).
     */
    private static final int NO_FRAME_LIMIT = 0;

    private static final int GAMMA_RAMP_BLUE_CHANNEL_INDEX = 2;

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull GlueState glueState;

    /**
     * The fullscreen mode used when returning from windowed mode: the last one in effect. It starts with the fullscreen mode of the engine
     * settings, or with borderless if they hold windowed mode.
     */
    private @NotNull DisplayMode fullscreenMode;
    private long windowModeTime;

    /**
     * The draw throttle of a live game with a short override frame ({@link ClientSession#isDrawThrottled()}): passes between two client frames
     * run only input and simulation, and the frame profile's frame of a client frame covers the passes before it. The user's frame rate limit
     * lengthens its draw interval when the limit's period is longer.
     */
    private final @NotNull PresentThrottle presentThrottle;

    private int appliedGamma;
    /**
     * The gamma ramp of {@link #appliedGamma} that {@link #applyGamma()} passes to the window, or {@code null} before the first frame.
     */
    private short @Nullable [] gammaRamp;

    /**
     * Creates a {@link WindowDisplay} instance.
     *
     * @param client    the engine client, whose display takes the options
     * @param options   the client options
     * @param games     the client's loaded game, which can throttle the presents
     * @param glueState the menus, whose options keep the toggled display mode
     */
    WindowDisplay(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull GlueState glueState) {
        this.client    = client;
        this.options   = options;
        this.games     = games;
        this.glueState = glueState;

        DisplayMode chosenMode = options.getOptionStore().getEngineSettings().get(EngineSettings.WINDOW_MODE);

        this.fullscreenMode = chosenMode == DisplayMode.WINDOWED ? DisplayMode.BORDERLESS : chosenMode;
        this.windowModeTime = NO_WINDOW_MODE_TIME;

        this.presentThrottle = new PresentThrottle(GameSpeed.THROTTLED_DRAW_INTERVAL);

        this.appliedGamma = GraphicsSettings.DEFAULT_GAMMA;
        this.gammaRamp    = null;
    }

    /**
     * @return {@code true} if the applied display mode is fullscreen, {@code false} otherwise
     */
    boolean isFullScreen() {
        DisplayMode mode = this.client.getDisplay().getWindow().findDisplayMode();

        return mode != null && mode != DisplayMode.WINDOWED;
    }


    /**
     * Applies the options to the opened window: the display mode, the window size of the {@code --window} option and the pacing. The saved size of
     * the engine settings does not change.
     */
    void open() {
        this.applyDisplayMode();

        IntegerPair size = this.options.findWindowSize();

        if (size != null) {
            this.client.getDisplay().getWindow().setWindowedSize(size.getFirst(), size.getSecond());
        }

        this.applyDisplayPacing();
    }

    /**
     * Applies the display mode, the draw throttle and the pacing at the start of a pass.
     */
    void update() {
        this.applyDisplayMode();

        // A live game with a short override frame draws at the throttle's interval, never more often than the user's frame rate limit, and never
        // waits for the display or the host's pacing. While the client time is held, the throttle is off and the control determines the drawn
        // frames.
        this.presentThrottle.setFrameRateLimit(this.options.getEffectiveFrameRateLimit());
        this.presentThrottle.setActive(this.games.isLoaded() && this.games.requireSession().isDrawThrottled() && !this.client.isTimeHeld(),
                                       this.client.getTime());

        this.applyDisplayPacing();
    }

    /**
     * Takes the present that is due at the scene time.
     *
     * @return {@code true} if the pass presents a client frame, {@code false} if the draw throttle holds it
     */
    boolean takePresentDue() {
        return this.presentThrottle.takePresentDue(this.client.getTime());
    }

    /**
     * Debounces a change between windowed mode and the last applied fullscreen mode.
     */
    void toggleWindowMode() {
        long now = this.client.getTime();

        if (now - this.windowModeTime < WINDOW_MODE_DEBOUNCE_MILLISECONDS || this.options.isHidden()) {
            return;
        }

        this.windowModeTime = now;
        this.glueState.setDisplayMode(this.isFullScreen() ? DisplayMode.WINDOWED : this.fullscreenMode);
    }

    /**
     * Applies fullscreen display gamma while focused and restores the saved monitor ramp otherwise, through the platform's gamma control
     * ({@link GammaControl#apply}); a platform without one changes no gamma. The ramp is built again only when the gamma option changes.
     */
    void applyGamma() {
        GammaControl control = this.client.getPlatform().getExtras().findGammaControl(this.client.getDisplay().getWindow());

        if (control == null) {
            return;
        }

        int gamma = this.options.getGraphicsSettings().getGamma();
        short[] ramp = this.gammaRamp;

        if (ramp == null || gamma != this.appliedGamma) {
            ramp = new short[GammaControl.RAMP_SIZE * GammaControl.RAMP_CHANNEL_COUNT];

            for (int index = 0; index < GammaControl.RAMP_SIZE; index++) {
                short value = (short) GraphicsSettings.getGammaRampValue(gamma, index);

                ramp[index]                                                          = value;
                ramp[GammaControl.RAMP_SIZE + index]                                 = value;
                ramp[GammaControl.RAMP_SIZE * GAMMA_RAMP_BLUE_CHANNEL_INDEX + index] = value;
            }

            this.gammaRamp    = ramp;
            this.appliedGamma = gamma;
        }

        control.apply(ramp);
    }

    /**
     * Overrides the display's saved mode with the display mode of this run only ({@link ClientOptions#findDisplayModeOverride}) and keeps the
     * fullscreen mode in effect for the window-mode toggle.
     */
    private void applyDisplayMode() {
        ClientDisplay display = this.client.getDisplay();
        DisplayMode override = this.options.findDisplayModeOverride();

        if (display.findDisplayModeOverride() != override) {
            display.setDisplayModeOverride(override);
        }

        DisplayMode mode = display.getAppliedDisplayMode();

        if (mode != DisplayMode.WINDOWED) {
            this.fullscreenMode = mode;
        }
    }

    /**
     * Applies the display pacing of the run through the overrides of the engine client's display, at window creation and on every pass after; the
     * saved engine settings do not change. The display itself applies the saved vertical sync (adaptive falls back to on where the display cannot
     * tear) and the saved frame limits of the menus and of a game, which the scene's frame context chooses between
     * ({@link ClientScene#getFrameContext}); the defaults of these limits are the mod's native limits (the manifest's engine defaults).
     * <p>
     * Only presentation is paced: the simulation advances from host time. The vertical sync of this run ({@link ClientOptions#findVsyncOverride})
     * overrides the saved one. The frame rate limit of the {@code --max-fps} option or of the options ({@code FPSLimit}) overrides both saved
     * limits ({@link ClientOptions#findFrameLimitOverride}). While VSync paces the frames, the override is no limit. A hidden client and a
     * throttled live game override VSync with off, and the throttle keeps the frame limit itself ({@link #presentThrottle}) by an override of no
     * limit.
     */
    private void applyDisplayPacing() {
        ClientDisplay display = this.client.getDisplay();
        VsyncMode vsyncOverride = this.options.isHidden() || this.presentThrottle.isActive() ? VsyncMode.OFF : this.options.findVsyncOverride();
        Integer frameLimitOverride = this.options.getVsync() != VsyncMode.OFF || this.presentThrottle.isActive()
                                     ? Integer.valueOf(NO_FRAME_LIMIT)
                                     : this.options.findFrameLimitOverride();

        if (!Objects.equals(display.findVsyncOverride(), vsyncOverride)) {
            display.setVsyncOverride(vsyncOverride);
        }

        if (!Objects.equals(display.findFrameLimitOverride(), frameLimitOverride)) {
            display.setFrameLimitOverride(frameLimitOverride);
        }
    }
}
