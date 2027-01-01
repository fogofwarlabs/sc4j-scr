package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.MonotonicHostTickClock;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.jetbrains.annotations.NotNull;

/**
 * Determines which clock the games of a run follow, when their playback starts and whether it ends the run. The games of a normal run follow the
 * host time. In a controlled run ({@code --control}) they follow the client time, which the control holds and advances.
 */
final class RunPacing {
    private final boolean controlled;

    private final @NotNull SceneClient client;

    /**
     * Whether the options of the run started the playback ({@code --play}).
     */
    private boolean playbackStarted;

    /**
     * Creates a {@link RunPacing} instance.
     *
     * @param options the options of the run
     * @param client  the engine client
     */
    RunPacing(@NotNull ClientOptions options, @NotNull SceneClient client) {
        this.controlled = options.isControlled();

        this.client = client;

        this.playbackStarted = false;
    }

    /**
     * @return {@code true} if the playback of a replay starts when the replay is loaded, {@code false} if the options or the user start it
     */
    boolean isPlayingOnLoad() {
        return this.controlled;
    }

    /**
     * @return {@code true} if every pass prepares the interface that the next tick reads, {@code false} if only the drawn frames do
     */
    boolean isPreparingInterface() {
        return this.controlled;
    }

    /**
     * @return {@code true} if the options of the run started a playback, {@code false} otherwise
     */
    boolean isPlaybackStarted() {
        return this.playbackStarted;
    }

    /**
     * @return {@code true} if the run ends when its playback stops, because the options started the playback, {@code false} otherwise
     */
    boolean isEndingWithPlayback() {
        return this.playbackStarted && !this.controlled;
    }

    /**
     * Marks that the options of the run started a playback.
     */
    void markPlaybackStarted() {
        this.playbackStarted = true;
    }


    /**
     * Creates the host tick clock of a loaded game: in a controlled run a clock that counts the client time ({@link SceneClient#getTime}),
     * otherwise the clock of the platform or, if the platform has none, a {@link MonotonicHostTickClock}.
     *
     * @return the host tick clock
     */
    @NotNull HostTickClock createTickClock() {
        if (this.controlled) {
            return () -> (int) this.client.getTime();
        }

        HostTickClock tickClock = this.client.getPlatform().getExtras().findTickClock();

        return tickClock != null ? tickClock : new MonotonicHostTickClock();
    }
}
