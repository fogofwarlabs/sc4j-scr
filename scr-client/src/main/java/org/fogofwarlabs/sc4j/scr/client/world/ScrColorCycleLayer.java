package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.world.layer.FrameTime;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.jetbrains.annotations.NotNull;

/**
 * Cycles the shown palette of the shown game as a layer of the game screen's world view, live and in replays alike: at the screen's frame
 * update ({@link #update}) the palette advances at most once per {@value #PALETTE_PERIOD} ticks of the host clock while the host window is not
 * minimized, the ColorCycle option is on and the game is not paused. The layer draws nothing; the world draws with the cycled colours.
 */
public final class ScrColorCycleLayer implements WorldLayer {
    /**
     * The host ticks between two palette steps.
     */
    public static final int PALETTE_PERIOD = 10;

    /**
     * What the layer reads from the client and the colour cycles it advances.
     */
    public interface Context {
        /**
         * @return {@code true} if the shown game has colours that cycle, {@code false} otherwise
         */
        boolean hasCyclingColors();

        /**
         * @return {@code true} if the ColorCycle option is on, {@code false} otherwise
         */
        boolean isColorCycling();

        /**
         * @return {@code true} if the host window is minimized, {@code false} otherwise
         */
        boolean isMinimized();

        /**
         * @return {@code true} if a trigger phase gate pauses the game, {@code false} otherwise
         */
        boolean isGamePaused();

        /**
         * Advances the colour cycles of the shown game by one step.
         */
        void advanceColorCycles();
    }

    private final @NotNull HostTickClock clock;
    private final @NotNull Context context;

    private int lastPaletteTick;

    /**
     * Creates a {@link ScrColorCycleLayer} instance whose first update may advance the palette.
     *
     * @param clock   the host clock that times the colour cycle
     * @param context what the layer reads from the client and the colour cycles it advances
     */
    public ScrColorCycleLayer(@NotNull HostTickClock clock, @NotNull Context context) {
        this.clock   = clock;
        this.context = context;

        this.lastPaletteTick = 0;
    }

    /**
     * Updates the layer's timed visuals before the frame draws.
     * <p>
     * Advances the shown palette at most once per {@value #PALETTE_PERIOD} host ticks.
     *
     * @param time the time of the frame, filled again for the next frame
     */
    @Override
    public void update(@NotNull FrameTime time) {
        if (!this.context.hasCyclingColors() || this.context.isMinimized() || !this.context.isColorCycling() || this.context.isGamePaused()) {
            return;
        }

        int hostTicks = this.clock.readTicks();

        if (Integer.compareUnsigned(hostTicks - this.lastPaletteTick, PALETTE_PERIOD) < 0) {
            return;
        }

        this.lastPaletteTick = hostTicks;
        this.context.advanceColorCycles();
    }

    /**
     * Draws the layer for a frame.
     * <p>
     * Does nothing.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        // The world draws with the cycled colours.
    }
}
