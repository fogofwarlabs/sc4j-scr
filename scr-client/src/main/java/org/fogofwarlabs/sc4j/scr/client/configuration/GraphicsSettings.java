package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.scr.render.OverlayPass;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the frame rate limit, the gamma and the graphics options of the client from the run's options ({@link OptionStore#get}); none of them
 * changes the game speed.
 */
public final class GraphicsSettings {
    /**
     * The lowest display gamma value.
     */
    public static final int MINIMUM_GAMMA = 60;
    /**
     * The highest display gamma value.
     */
    public static final int MAXIMUM_GAMMA = 140;
    /**
     * The neutral {@code Gamma} value (factor {@code 1.0}, the identity ramp).
     */
    public static final int DEFAULT_GAMMA = 100;

    /**
     * The default frame rate limit value.
     */
    public static final int DEFAULT_FRAME_RATE_LIMIT = 300;

    /**
     * The highest supported SD graphics filter mode.
     */
    public static final int MAXIMUM_SD_FILTER_MODE = 3;

    private static final float GAMMA_FACTOR_SCALE = 100.0f;
    private static final float MINIMUM_GAMMA_FACTOR = 0.6f;
    private static final float MAXIMUM_GAMMA_FACTOR = 1.4f;
    private static final float GAMMA_RAMP_MAXIMUM = 65535.0f;

    /**
     * Computes one 16-bit display gamma-ramp entry for all three color channels.
     *
     * @param gamma the display gamma in hundredths
     * @param index the ramp index, {@code 0} to {@code 255}
     * @return the 16-bit ramp value
     */
    public static int getGammaRampValue(int gamma, int index) {
        float factor = Math.clamp(gamma / GAMMA_FACTOR_SCALE, MINIMUM_GAMMA_FACTOR, MAXIMUM_GAMMA_FACTOR);
        float exponent = (MAXIMUM_GAMMA_FACTOR - factor) + MINIMUM_GAMMA_FACTOR;

        return (int) ((float) Math.pow(index / OverlayPass.CHANNEL_MAXIMUM, exponent) * GAMMA_RAMP_MAXIMUM);
    }


    private final @NotNull OptionStore options;

    /**
     * Creates a {@link GraphicsSettings} instance.
     *
     * @param options the options the values are read from
     */
    public GraphicsSettings(@NotNull OptionStore options) {
        this.options = options;
    }

    /**
     * @return {@code true} if the frame rate limit applies ({@code FPSLimitEnabled}), {@code false} otherwise
     */
    public boolean isFrameRateLimitEnabled() {
        return this.options.get(ScrOptions.FRAME_RATE_LIMIT_ENABLED);
    }

    /**
     * @return the frame rate limit in frames per second ({@code FPSLimit})
     */
    public int getFrameRateLimit() {
        return this.options.get(ScrOptions.FRAME_RATE_LIMIT);
    }

    /**
     * @return the pacing limit, or {@code 0} when disabled; an enabled value of {@code 0} uses {@value #DEFAULT_FRAME_RATE_LIMIT}
     */
    public int getEffectiveFrameRateLimit() {
        if (!this.isFrameRateLimitEnabled()) {
            return 0;
        }

        int limit = this.getFrameRateLimit();

        return limit > 0 ? limit : DEFAULT_FRAME_RATE_LIMIT;
    }

    /**
     * @return {@code true} if HD units turn through every direction frame, {@code false} otherwise
     */
    public boolean isSmoothTurning() {
        return this.options.get(ScrOptions.SMOOTH_TURNING);
    }

    /**
     * @return {@code true} if overlapping unit shadows darken the ground further, {@code false} otherwise
     */
    public boolean isShadowStacking() {
        return this.options.get(ScrOptions.SHADOW_STACKING);
    }

    /**
     * @return {@code true} if HD foliage is drawn and animated, {@code false} otherwise
     */
    public boolean isEnvironmentEffects() {
        return this.options.get(ScrOptions.ENVIRONMENT_EFFECTS);
    }

    /**
     * @return the SD graphics filter ({@code SDFilterMode}: {@code 0} sharp, {@code 1} default, {@code 2}, {@code 3} filtered)
     */
    public int getSdFilterMode() {
        return this.options.get(ScrOptions.SD_FILTER_MODE);
    }

    /**
     * @return {@code true} if the game keeps the native {@code 4:3} layout and {@code 640}-pixel game width, {@code false} otherwise
     */
    public boolean isOriginalAspectRatio() {
        return this.options.get(ScrOptions.ORIGINAL_ASPECT_RATIO);
    }

    /**
     * @return the display gamma in hundredths ({@code Gamma}, {@value #MINIMUM_GAMMA} to {@value #MAXIMUM_GAMMA}, default {@value #DEFAULT_GAMMA})
     */
    public int getGamma() {
        return this.options.get(ScrOptions.GAMMA);
    }
}
