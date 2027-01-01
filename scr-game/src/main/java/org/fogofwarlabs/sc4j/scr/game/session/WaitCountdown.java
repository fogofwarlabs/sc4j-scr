package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingPeers;
import org.jetbrains.annotations.NotNull;

/**
 * Counts down a waiting dialog in whole seconds while a lockstep transport waits for overdue participants, for a network whose dialog counts
 * on its own rule rather than to the drop time of the transport's {@link WaitingPeers}. The transport advances the countdown at every receive
 * that waits for an overdue participant and closes it at the receive that takes every turn.
 * <p>
 * The first advance opens the dialog. When the clock passed the stamp of the last close by more than the resume time, it starts with the full
 * count; otherwise it continues from the last count less the resume reduction, at least {@code 0} and at most the full count. Every later advance
 * more than one step time after the previous count counts one second down, down to {@code 0}, at which the dialog allows a player to drop the
 * overdue participants ({@link LockstepTransport#dropWaitingPeers()}). The countdown never drops anybody by itself. A transport that holds the
 * countdown ({@link #hold(long)}) instead of advancing it keeps the count and restarts its second, so the first advance after the hold counts down
 * only a full step time after the last hold. After a reset ({@link #reset()}) the next dialog starts at the full count.
 * <p>
 * The count and the stamp of the last close are {@link WaitDialogValues}: the countdown's own until {@link #setValues} supplies others, so that a
 * change of them between two dialogs decides how the next one starts.
 * <p>
 * Times are milliseconds of the transport's clock. The transport advances, closes and reads the countdown on the thread that receives.
 */
public final class WaitCountdown {
    /**
     * Keeps the values of a countdown without a game, stamped with the transport's clock.
     */
    private static final class StoredValues implements WaitDialogValues {
        private int count;
        private int closeStamp;

        /**
         * Creates a {@link StoredValues} instance.
         *
         * @param count the seconds of the last countdown
         */
        private StoredValues(int count) {
            this.count      = count;
            this.closeStamp = 0;
        }

        /**
         * @return the seconds of the running or last countdown, an unsigned DWORD
         */
        @Override
        public int getCount() {
            return this.count;
        }

        /**
         * Sets the seconds of the countdown.
         *
         * @param seconds the seconds
         */
        @Override
        public void setCount(int seconds) {
            this.count = seconds;
        }

        /**
         * @return the stamp of the last close on the transport's clock
         */
        @Override
        public int getCloseStamp() {
            return this.closeStamp;
        }

        /**
         * Sets the stamp of the last close.
         *
         * @param stamp the stamp on the transport's clock
         */
        @Override
        public void setCloseStamp(int stamp) {
            this.closeStamp = stamp;
        }

        /**
         * Reads the transport's clock.
         *
         * @param now the time of the transport's clock
         * @return the low 32 bits of the clock
         */
        @Override
        public int readClock(long now) {
            return (int) now;
        }
    }

    /**
     * The count of a closed dialog.
     */
    public static final int CLOSED = -1;

    private final int seconds;
    private final long stepMillis;
    private final long resumeMillis;
    private final int resumeReductionSeconds;

    private @NotNull WaitDialogValues values;

    private boolean open;
    /**
     * Whether the next dialog starts at the full count ({@link #reset()}).
     */
    private boolean restarted;
    private long stepTime;

    /**
     * Creates a {@link WaitCountdown} instance whose dialog is closed and starts with the full count.
     *
     * @param seconds                the full count of a dialog, {@code 0} or more
     * @param stepMillis             the time after which an advance counts one second down, {@code 0} or more
     * @param resumeMillis           the time after a dialog closed within which a new dialog continues its count, {@code 0} or more
     * @param resumeReductionSeconds the seconds a continued count starts below the last count, {@code 0} or more
     * @throws IllegalArgumentException if a value is negative
     */
    public WaitCountdown(int seconds, long stepMillis, long resumeMillis, int resumeReductionSeconds) {
        if (seconds < 0 || stepMillis < 0L || resumeMillis < 0L || resumeReductionSeconds < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid wait countdown: {0} s, step {1} ms, resume {2} ms less {3} s.",
                                                         seconds, stepMillis, resumeMillis, resumeReductionSeconds);
        }

        this.seconds                = seconds;
        this.stepMillis             = stepMillis;
        this.resumeMillis           = resumeMillis;
        this.resumeReductionSeconds = resumeReductionSeconds;

        // The first dialog continues from a last count that gives the full count.
        this.values = new StoredValues(seconds + resumeReductionSeconds);

        this.open      = false;
        this.restarted = false;
        this.stepTime  = 0L;
    }

    /**
     * Sets the values the dialog counts in from its next opening on.
     *
     * @param values the values
     */
    public void setValues(@NotNull WaitDialogValues values) {
        this.values = values;
    }

    /**
     * @return the seconds the dialog shows, {@code 0} once a player may drop the overdue participants, or {@link #CLOSED} while no dialog shows
     */
    public int getCount() {
        return this.open ? this.values.getCount() : CLOSED;
    }

    /**
     * @return {@code true} if the dialog shows, {@code false} otherwise
     */
    public boolean isOpen() {
        return this.open;
    }

    /**
     * @return {@code true} if the dialog shows its count {@code 0}, at which a player may drop the overdue participants, {@code false} otherwise
     */
    public boolean isExpired() {
        return this.open && this.values.getCount() == 0;
    }


    /**
     * Advances the dialog at a receive that waits for an overdue participant: opens it if it is closed, otherwise counts one second down when
     * more than the step time passed since the previous count.
     *
     * @param now the time of the transport's clock
     * @return {@code true} if the advance opened the dialog, {@code false} otherwise
     */
    public boolean advance(long now) {
        if (!this.open) {
            this.values.setCount(this.findStartCount(now));

            this.open      = true;
            this.restarted = false;
            this.stepTime  = now;

            return true;
        }

        if (now - this.stepTime > this.stepMillis) {
            int count = this.values.getCount();

            this.stepTime = now;

            if (count != 0) {
                this.values.setCount(count - 1);
            }
        }

        return false;
    }

    /**
     * Finds the count a dialog that opens starts with. The clock and the stamp are unsigned DWORDs, and the stamp plus the resume time wraps.
     *
     * @param now the time of the transport's clock
     * @return the count
     */
    private int findStartCount(long now) {
        if (this.restarted ||
            Integer.compareUnsigned((int) (this.values.getCloseStamp() + this.resumeMillis), this.values.readClock(now)) < 0) {
            return this.seconds;
        }

        long lastCount = Integer.toUnsignedLong(this.values.getCount());

        return Math.clamp(lastCount - this.resumeReductionSeconds, 0, this.seconds);
    }

    /**
     * Holds the dialog at a receive that waits for an overdue participant while something holds the countdown: keeps the count and restarts
     * the step time, so the next second counts down a full step time after this hold. Does nothing while the dialog is closed.
     *
     * @param now the time of the transport's clock
     */
    public void hold(long now) {
        if (this.open) {
            this.stepTime = now;
        }
    }

    /**
     * Closes the dialog without a count to continue: the next dialog starts at the full count.
     */
    public void reset() {
        this.open      = false;
        this.restarted = true;
    }

    /**
     * Closes the dialog at a receive that took every turn.
     *
     * @param now the time of the transport's clock
     * @return {@code true} if the dialog showed, {@code false} if it was closed already
     */
    public boolean close(long now) {
        if (!this.open) {
            return false;
        }

        this.open = false;

        this.values.setCloseStamp(this.values.readClock(now));

        return true;
    }
}
