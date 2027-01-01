package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;

import java.util.function.IntSupplier;

/**
 * Keeps the waiting dialog's values in the local interface state of a game ({@link LocalInterfaceState#getStallCountdown()},
 * {@link LocalInterfaceState#getStallStamp()}), stamped with the game's host clock ({@link MessageLines#getHostClock()}).
 */
final class InterfaceWaitDialogValues implements WaitDialogValues {
    private final @NotNull InterfaceLink interfaceLink;

    /**
     * Creates an {@link InterfaceWaitDialogValues} instance.
     *
     * @param interfaceLink the local interface of the game
     */
    InterfaceWaitDialogValues(@NotNull InterfaceLink interfaceLink) {
        this.interfaceLink = interfaceLink;
    }

    /**
     * @return the seconds of the running or last countdown, an unsigned DWORD
     */
    @Override
    public int getCount() {
        return this.interfaceLink.getLocalInterface().getStallCountdown();
    }

    /**
     * Sets the seconds of the countdown.
     *
     * @param seconds the seconds
     */
    @Override
    public void setCount(int seconds) {
        this.interfaceLink.getLocalInterface().setStallCountdown(seconds);
    }

    /**
     * @return the stamp of the last close on the clock of {@link #readClock}
     */
    @Override
    public int getCloseStamp() {
        return this.interfaceLink.getLocalInterface().getStallStamp();
    }

    /**
     * Sets the stamp of the last close.
     *
     * @param stamp the stamp on the clock of {@link #readClock}
     */
    @Override
    public void setCloseStamp(int stamp) {
        this.interfaceLink.getLocalInterface().setStallStamp(stamp);
    }

    /**
     * Reads the host clock of the game.
     *
     * @param now the time of the transport's clock, which a game without a host clock uses
     * @return the low 32 bits of the clock
     */
    @Override
    public int readClock(long now) {
        IntSupplier hostClock = this.interfaceLink.getMessageLines().getHostClock();

        return hostClock == null ? (int) now : hostClock.getAsInt();
    }
}
