package org.fogofwarlabs.sc4j.scr.game.session;

/**
 * Keeps the values a waiting dialog's {@link WaitCountdown} reads when it opens and counts in: the seconds of the countdown, which stay after the
 * dialog closed, and the clock stamp of the last close.
 */
public interface WaitDialogValues {
    /**
     * @return the seconds of the running or last countdown, an unsigned DWORD
     */
    int getCount();

    /**
     * Sets the seconds of the countdown.
     *
     * @param seconds the seconds
     */
    void setCount(int seconds);

    /**
     * @return the stamp of the last close on the clock of {@link #readClock}
     */
    int getCloseStamp();

    /**
     * Sets the stamp of the last close.
     *
     * @param stamp the stamp on the clock of {@link #readClock}
     */
    void setCloseStamp(int stamp);

    /**
     * Reads the millisecond clock of the close stamp.
     *
     * @param now the time of the transport's clock, for values without a clock of their own
     * @return the low 32 bits of the clock
     */
    int readClock(long now);
}
