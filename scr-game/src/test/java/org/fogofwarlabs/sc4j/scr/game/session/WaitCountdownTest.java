package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the waiting dialog's countdown: opening, counting down, stopping at zero, holding, continuing below its last count when reopened
 * within the resume time, and counting in the values of a game's local interface, whose changes decide how the next dialog starts.
 */
final class WaitCountdownTest {
    /**
     * The full count, the step time, the resume time and the resume reduction of the countdowns.
     */
    private static final int SECONDS = 5;
    private static final long STEP_MILLIS = 1000L;
    private static final long RESUME_MILLIS = 10_000L;
    private static final int RESUME_REDUCTION_SECONDS = 2;

    private static final int START_CLOCK = 500_000;

    private static @NotNull InterfaceLink createLink() {
        return Game.create(null, new GameMap(1, 1, 0, new int[1]), 0).getInterfaceLink();
    }

    /**
     * Creates a {@link WaitCountdown} instance that counts in the local interface of a game.
     *
     * @param link  the local interface
     * @param clock the host clock of the game, whose first element is the time
     * @return the created {@link WaitCountdown} instance
     */
    private static @NotNull WaitCountdown createInterfaceCountdown(@NotNull InterfaceLink link, int @NotNull [] clock) {
        WaitCountdown countdown = new WaitCountdown(SECONDS, STEP_MILLIS, RESUME_MILLIS, RESUME_REDUCTION_SECONDS);

        link.getMessageLines().setHostClock(() -> clock[0]);
        link.getLocalInterface().setStallStamp((int) (clock[0] - RESUME_MILLIS));
        countdown.setValues(new InterfaceWaitDialogValues(link));

        clock[0]++;

        return countdown;
    }

    @Test
    void advance_should_open_the_dialog_and_count_down_after_more_than_a_step() {
        WaitCountdown countdown = new WaitCountdown(SECONDS, STEP_MILLIS, RESUME_MILLIS, RESUME_REDUCTION_SECONDS);

        Assertions.assertEquals(WaitCountdown.CLOSED, countdown.getCount());
        Assertions.assertFalse(countdown.isOpen());
        Assertions.assertTrue(countdown.advance(100L));
        Assertions.assertEquals(SECONDS, countdown.getCount());

        // Exactly one step later nothing changes; one millisecond more counts a second down.
        Assertions.assertFalse(countdown.advance(100L + STEP_MILLIS));
        Assertions.assertEquals(SECONDS, countdown.getCount());
        Assertions.assertFalse(countdown.advance(101L + STEP_MILLIS));
        Assertions.assertEquals(SECONDS - 1, countdown.getCount());

        long now = 101L + STEP_MILLIS;

        for (int step = 0; step < SECONDS + 2; step++) {
            now += STEP_MILLIS + 1L;
            countdown.advance(now);
        }

        Assertions.assertEquals(0, countdown.getCount());
        Assertions.assertTrue(countdown.isExpired());
        Assertions.assertTrue(countdown.close(now));
        Assertions.assertFalse(countdown.close(now));
        Assertions.assertEquals(WaitCountdown.CLOSED, countdown.getCount());
    }

    @Test
    void hold_should_keep_the_count_and_give_the_next_second_a_full_step() {
        WaitCountdown countdown = new WaitCountdown(SECONDS, STEP_MILLIS, RESUME_MILLIS, RESUME_REDUCTION_SECONDS);

        // A closed dialog stays closed.
        countdown.hold(0L);

        Assertions.assertFalse(countdown.isOpen());
        Assertions.assertTrue(countdown.advance(0L));

        // Held for three steps: the count stays.
        long now = 0L;

        for (int step = 0; step < 3; step++) {
            now += STEP_MILLIS + 1L;
            countdown.hold(now);
        }

        Assertions.assertEquals(SECONDS, countdown.getCount());

        // The first advance after the hold waits a full step from the last hold.
        Assertions.assertFalse(countdown.advance(now + 1L));
        Assertions.assertEquals(SECONDS, countdown.getCount());
        Assertions.assertFalse(countdown.advance(now + STEP_MILLIS));
        Assertions.assertEquals(SECONDS, countdown.getCount());
        Assertions.assertFalse(countdown.advance(now + STEP_MILLIS + 1L));
        Assertions.assertEquals(SECONDS - 1, countdown.getCount());
    }

    @Test
    void reset_should_close_the_dialog_and_start_the_next_one_at_the_full_count() {
        WaitCountdown countdown = new WaitCountdown(SECONDS, STEP_MILLIS, RESUME_MILLIS, RESUME_REDUCTION_SECONDS);

        countdown.advance(0L);
        countdown.advance(STEP_MILLIS + 1L);

        Assertions.assertEquals(SECONDS - 1, countdown.getCount());

        countdown.reset();

        Assertions.assertFalse(countdown.isOpen());
        Assertions.assertTrue(countdown.advance(STEP_MILLIS + 2L));
        Assertions.assertEquals(SECONDS, countdown.getCount());
    }

    @Test
    void advance_should_continue_below_the_last_count_within_the_resume_time() {
        WaitCountdown countdown = new WaitCountdown(SECONDS, STEP_MILLIS, RESUME_MILLIS, RESUME_REDUCTION_SECONDS);

        countdown.advance(0L);
        countdown.advance(STEP_MILLIS + 1L);
        countdown.close(STEP_MILLIS + 1L);

        // The last count was one below the full count; the reopened dialog starts two seconds below it.
        Assertions.assertTrue(countdown.advance(STEP_MILLIS + 1L + RESUME_MILLIS));
        Assertions.assertEquals(SECONDS - 1 - RESUME_REDUCTION_SECONDS, countdown.getCount());

        countdown.close(STEP_MILLIS + 1L + RESUME_MILLIS);

        // A dialog closed longer ago than the resume time starts over.
        Assertions.assertTrue(countdown.advance(STEP_MILLIS + 2L + 2L * RESUME_MILLIS));
        Assertions.assertEquals(SECONDS, countdown.getCount());

        Assertions.assertThrows(IllegalArgumentException.class, () -> new WaitCountdown(-1, STEP_MILLIS, RESUME_MILLIS, RESUME_REDUCTION_SECONDS));
    }

    @Test
    void countdown_should_count_and_stamp_in_the_local_interface_values() {
        InterfaceLink link = createLink();
        LocalInterfaceState local = link.getLocalInterface();
        int[] clock = {START_CLOCK};
        WaitCountdown countdown = createInterfaceCountdown(link, clock);

        Assertions.assertTrue(countdown.advance(0L));
        Assertions.assertEquals(SECONDS, local.getStallCountdown());

        countdown.advance(STEP_MILLIS + 1L);

        Assertions.assertEquals(SECONDS - 1, local.getStallCountdown());
        Assertions.assertEquals(SECONDS - 1, countdown.getCount());

        clock[0] += 3000;
        countdown.close(STEP_MILLIS + 2L);

        Assertions.assertEquals(clock[0], local.getStallStamp());
        Assertions.assertEquals(SECONDS - 1, local.getStallCountdown(), "the closed dialog leaves its last count");
        Assertions.assertEquals(WaitCountdown.CLOSED, countdown.getCount());
    }

    @Test
    void reset_should_leave_the_local_interface_values_and_start_one_dialog_at_the_full_count() {
        InterfaceLink link = createLink();
        LocalInterfaceState local = link.getLocalInterface();
        int[] clock = {START_CLOCK};
        WaitCountdown countdown = createInterfaceCountdown(link, clock);

        countdown.advance(0L);
        local.setStallStamp(clock[0]);
        local.setStallCountdown(1 + RESUME_REDUCTION_SECONDS);
        countdown.reset();

        Assertions.assertEquals(clock[0], local.getStallStamp());
        Assertions.assertEquals(1 + RESUME_REDUCTION_SECONDS, local.getStallCountdown());

        countdown.advance(0L);

        Assertions.assertEquals(SECONDS, countdown.getCount());

        countdown.close(0L);
        countdown.advance(0L);

        Assertions.assertEquals(SECONDS - RESUME_REDUCTION_SECONDS, countdown.getCount(), "the dialog after it continues the count");
    }

    @Test
    void written_values_should_decide_how_the_next_dialog_starts() {
        InterfaceLink link = createLink();
        LocalInterfaceState local = link.getLocalInterface();
        int[] clock = {START_CLOCK};
        WaitCountdown countdown = createInterfaceCountdown(link, clock);

        // A recent stamp continues the written count, which is an unsigned DWORD limited to the full count.
        local.setStallStamp(clock[0]);
        local.setStallCountdown(0);
        countdown.advance(0L);

        Assertions.assertTrue(countdown.isExpired(), "a player may drop the others at once");

        countdown.close(0L);
        local.setStallCountdown(-1);
        countdown.advance(0L);

        Assertions.assertEquals(SECONDS, countdown.getCount());

        // A stamp ahead of the clock counts as recent, an old one starts over.
        countdown.close(0L);
        local.setStallStamp(clock[0] + 1);
        local.setStallCountdown(1 + RESUME_REDUCTION_SECONDS);
        countdown.advance(0L);

        Assertions.assertEquals(1, countdown.getCount());

        countdown.close(0L);
        local.setStallStamp(0);
        countdown.advance(0L);

        Assertions.assertEquals(SECONDS, countdown.getCount());
    }
}
