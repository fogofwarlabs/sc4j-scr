package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.MonotonicHostTickClock;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.LwjglPlatform;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Iterator;
import java.util.List;

/**
 * Checks that the elapsed ticks of the host's clock keep the unit phase outside its host-timing diagnostic range, with the clock the client
 * picks: the platform's tick clock, or the monotonic clock where the platform has none.
 */
final class HostTimingTest {
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;
    /**
     * The tolerance of the host clock against the measured interval, in milliseconds.
     */
    private static final int CLOCK_TOLERANCE_MILLISECONDS = 1000;

    /**
     * The largest elapsed tick difference of the diagnostic's short branch.
     */
    private static final int DIAGNOSTIC_ELAPSED_LIMIT = 7500;
    /**
     * The smallest elapsed tick difference of the diagnostic's wrapped branch.
     */
    private static final int DIAGNOSTIC_WRAPPED_MINIMUM = 0x0FFFFFFF;

    /**
     * Two consecutive clock readings across the 32-bit wrap and their wrapped difference.
     */
    private static final int FIRST_READING = 0xFFFFFFF0;
    private static final int SECOND_READING = 0x00000010;
    private static final int WRAPPED_DIFFERENCE = 0x20;

    private static @NotNull HostTickClock createClock() {
        HostTickClock clock = new LwjglPlatform(VideoDecoder.NONE).getExtras().findTickClock();

        return clock != null ? clock : new MonotonicHostTickClock();
    }


    @Test
    void read_elapsed_ticks_should_stay_outside_the_diagnostic_range() {
        int elapsedTicks = createClock().readElapsedTicks();

        Assertions.assertTrue(Integer.compareUnsigned(elapsedTicks, DIAGNOSTIC_ELAPSED_LIMIT) <= 0 ||
                              Integer.compareUnsigned(elapsedTicks, DIAGNOSTIC_WRAPPED_MINIMUM) >= 0,
                              "The elapsed tick difference " + Integer.toUnsignedString(elapsedTicks) + " lies in the diagnostic range.");
    }

    @Test
    void read_ticks_should_follow_the_measured_time() {
        HostTickClock clock = createClock();
        int firstTick = clock.readTicks();
        long firstMeasurement = System.nanoTime();

        clock.readElapsedTicks();

        int lastTick = clock.readTicks();
        long measuredMilliseconds = (System.nanoTime() - firstMeasurement) / NANOSECONDS_PER_MILLISECOND;

        Assertions.assertTrue(Integer.toUnsignedLong(lastTick - firstTick) <= measuredMilliseconds + CLOCK_TOLERANCE_MILLISECONDS,
                              "The clock keeps short elapsed intervals across its wrap.");
    }

    @Test
    void read_elapsed_ticks_should_return_the_wrapped_difference_of_two_clock_readings() {
        Iterator<Integer> readings = List.of(FIRST_READING, SECOND_READING).iterator();
        HostTickClock clock = readings::next;

        Assertions.assertEquals(WRAPPED_DIFFERENCE, clock.readElapsedTicks());
        Assertions.assertFalse(readings.hasNext());
    }
}
