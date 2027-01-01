package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.world.layer.FrameTime;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldView;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Verifies that the colour cycle layer advances and shows the display palette at most once per palette period of host ticks while the window is
 * not minimized, the ColorCycle option is on and the game is not paused.
 */
final class ScrColorCycleLayerTest {
    /**
     * The host tick of the first update of a test.
     */
    private static final int FIRST_HOST_TICK = 100;
    /**
     * The frame time an update passes, which the cycle does not read.
     */
    private static final long FRAME_MILLISECONDS = 16L;
    /**
     * The interface ticks an update passes, which the cycle does not read.
     */
    private static final int INTERFACE_TICKS = 1;

    /**
     * A client whose host clock, colours, option, window and pause a test sets, and which counts the steps the layer takes.
     */
    private static final class TestContext implements ScrColorCycleLayer.Context {
        private int stepCount;

        private int hostTicks;
        private boolean cyclingColors;
        private boolean colorCycling;
        private boolean minimized;
        private boolean gamePaused;

        private TestContext() {
            this.stepCount = 0;

            this.hostTicks     = 0;
            this.cyclingColors = true;
            this.colorCycling  = true;
            this.minimized     = false;
            this.gamePaused    = false;
        }

        @Override
        public boolean hasCyclingColors() {
            return this.cyclingColors;
        }

        @Override
        public boolean isColorCycling() {
            return this.colorCycling;
        }

        @Override
        public boolean isMinimized() {
            return this.minimized;
        }

        @Override
        public boolean isGamePaused() {
            return this.gamePaused;
        }

        @Override
        public void advanceColorCycles() {
            this.stepCount++;
        }
    }

    private static @NotNull ScrColorCycleLayer createLayer(@NotNull TestContext context) {
        return new ScrColorCycleLayer(() -> context.hostTicks, context);
    }

    private static @NotNull FrameTime createFrameTime() {
        FrameTime time = new FrameTime();

        time.setMillis(FRAME_MILLISECONDS);
        time.setInterfaceTicks(INTERFACE_TICKS);

        return time;
    }

    private static void updateAt(@NotNull ScrColorCycleLayer layer, @NotNull TestContext context, int hostTicks) {
        context.hostTicks = hostTicks;
        layer.update(createFrameTime());
    }

    @Test
    void update_should_advance_the_palette_at_most_once_per_palette_period() {
        TestContext context = new TestContext();
        ScrColorCycleLayer layer = createLayer(context);

        updateAt(layer, context, FIRST_HOST_TICK);
        updateAt(layer, context, FIRST_HOST_TICK + ScrColorCycleLayer.PALETTE_PERIOD - 1);

        Assertions.assertEquals(1, context.stepCount, "The second update comes before the period passed.");

        updateAt(layer, context, FIRST_HOST_TICK + ScrColorCycleLayer.PALETTE_PERIOD);
        updateAt(layer, context, FIRST_HOST_TICK + ScrColorCycleLayer.PALETTE_PERIOD * 2 - 1);

        Assertions.assertEquals(2, context.stepCount, "The period counts from the last step.");

        updateAt(layer, context, FIRST_HOST_TICK + ScrColorCycleLayer.PALETTE_PERIOD * 4);

        Assertions.assertEquals(3, context.stepCount, "A late update takes one step, not the steps it missed.");
    }

    @Test
    void update_should_hold_the_palette_while_minimized_paused_or_color_cycling_off() {
        TestContext context = new TestContext();
        ScrColorCycleLayer layer = createLayer(context);

        context.minimized = true;
        updateAt(layer, context, FIRST_HOST_TICK);

        context.minimized    = false;
        context.colorCycling = false;
        updateAt(layer, context, FIRST_HOST_TICK);

        context.colorCycling = true;
        context.gamePaused   = true;
        updateAt(layer, context, FIRST_HOST_TICK);

        Assertions.assertEquals(0, context.stepCount);

        context.gamePaused = false;
        updateAt(layer, context, FIRST_HOST_TICK);

        Assertions.assertEquals(1, context.stepCount, "A held update leaves the timer alone.");
    }

    @Test
    void update_should_advance_nothing_without_cycling_colors() {
        TestContext context = new TestContext();
        ScrColorCycleLayer layer = createLayer(context);

        context.cyclingColors = false;

        updateAt(layer, context, FIRST_HOST_TICK);

        Assertions.assertEquals(0, context.stepCount);
    }

    @Test
    void update_should_count_the_period_across_the_host_clock_wraparound() {
        TestContext context = new TestContext();
        ScrColorCycleLayer layer = createLayer(context);
        int wrappingTick = -ScrColorCycleLayer.PALETTE_PERIOD / 2;

        updateAt(layer, context, wrappingTick);
        updateAt(layer, context, wrappingTick + ScrColorCycleLayer.PALETTE_PERIOD - 1);

        Assertions.assertEquals(1, context.stepCount);

        updateAt(layer, context, wrappingTick + ScrColorCycleLayer.PALETTE_PERIOD);

        Assertions.assertEquals(2, context.stepCount);
    }

    @Test
    void world_view_update_cycles_the_palette() {
        TestContext context = new TestContext();
        WorldView view = new WorldView(List.of(createLayer(context)));

        context.hostTicks = FIRST_HOST_TICK;
        view.update(createFrameTime());

        Assertions.assertEquals(1, context.stepCount);
    }
}
