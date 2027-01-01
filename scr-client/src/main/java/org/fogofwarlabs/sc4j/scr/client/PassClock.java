package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.jetbrains.annotations.NotNull;

/**
 * Measures the time of the client's passes: the scene time since the previous pass and the interface ticks that a pass runs. A game load or a loading
 * step runs after the scene time of its pass was taken; the clock is then stale, and the next pass takes no time.
 */
final class PassClock {
    /**
     * The longest elapsed time in milliseconds that one pass measures; a longer pause between passes counts as this.
     */
    private static final long MAXIMUM_PASS_MILLISECONDS = 100;
    /**
     * The most interface ticks that one pass runs; a longer pause between passes drops the remaining ticks.
     */
    private static final int MAXIMUM_INTERFACE_TICKS = 4;

    private final @NotNull SceneClient client;
    private final @NotNull ClientGames games;

    /**
     * The scene time of the previous pass in milliseconds.
     */
    private long previousTime;
    private boolean stale;

    private int interfaceTicks;
    /**
     * Whether the interface clock of the loaded game was stamped at the scene time from before its load
     * ({@link ClientSession#stampInterfaceClock}).
     */
    private boolean interfaceStale;

    /**
     * Creates a {@link PassClock} instance whose previous pass is at the scene time {@code 0}.
     *
     * @param client the engine client, which gives the scene time
     * @param games  the client's loaded game, whose interface time gives the interface ticks
     */
    PassClock(@NotNull SceneClient client, @NotNull ClientGames games) {
        this.client = client;
        this.games  = games;

        this.previousTime = 0;
        this.stale        = false;

        this.interfaceTicks = 0;
        this.interfaceStale = false;
    }

    /**
     * Calculates the scene time that a pass takes.
     *
     * @param time the scene time in milliseconds
     * @return the milliseconds since the previous pass, at most {@link #MAXIMUM_PASS_MILLISECONDS}, or {@code 0} while the clock is stale
     */
    long measure(long time) {
        return this.stale ? 0 : Math.min(time - this.previousTime, MAXIMUM_PASS_MILLISECONDS);
    }

    /**
     * @return the interface ticks that the running pass runs, {@code 0} without a loaded game
     */
    int getInterfaceTicks() {
        return this.interfaceTicks;
    }


    /**
     * Begins a pass: restarts a stale clock at the scene time and takes the interface ticks of the pass.
     *
     * @param time the scene time in milliseconds
     */
    void begin(long time) {
        this.restart(time);

        if (!this.games.isLoaded()) {
            this.interfaceTicks = 0;

            return;
        }

        ClientSession session = this.games.requireSession();

        this.interfaceTicks = session.getPresentation().getInterfaceLink().getLocalInterface()
                                     .advanceInterfaceTicks((int) session.getInterfaceTime(), MAXIMUM_INTERFACE_TICKS);
    }

    /**
     * Ends the time of a pass: the next pass measures from it.
     *
     * @param time the scene time in milliseconds
     */
    void finish(long time) {
        this.previousTime = time;
    }

    /**
     * Makes the clock stale after a loading step.
     */
    void markStale() {
        this.stale = true;
    }

    /**
     * Makes the clock and the interface clock of the loaded game stale after a game load, also after a failed one.
     */
    void markLoaded() {
        this.interfaceStale = true;
        this.stale          = true;
    }

    /**
     * Restarts the clocks in the pass of a game load while the client time is held: the rest of the pass runs no interface ticks.
     */
    void restartHeld() {
        this.interfaceTicks = 0;

        this.restart(this.client.getTime());
    }

    private void restart(long time) {
        ClientSession started = this.games.findSession();

        if (this.interfaceStale && started != null && started.isPlaybackRequested()) {
            started.stampInterfaceClock();
        }

        if (this.stale) {
            this.previousTime = time;
        }

        this.interfaceStale = false;
        this.stale          = false;
    }
}
