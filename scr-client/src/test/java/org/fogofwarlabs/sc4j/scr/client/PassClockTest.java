package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

/**
 * Verifies the time that a pass takes after a normal pass, a long pause and a loading step.
 */
final class PassClockTest {
    private static final long FIRST_TIME = 5_000;
    private static final long SECOND_TIME = 5_030;
    private static final long MAXIMUM_PASS = 100;

    private @NotNull ScrClientScenario scenario;
    private @NotNull PassClock clock;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
        this.clock    = new PassClock(this.scenario.getClient(), new ClientGames(ClientLaunchScenario.createOptions()));

        this.clock.finish(FIRST_TIME);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    @Test
    void a_pass_takes_the_time_since_the_previous_one_up_to_a_limit() {
        this.clock.begin(SECOND_TIME);

        Assertions.assertEquals(SECOND_TIME - FIRST_TIME, this.clock.measure(SECOND_TIME));
        Assertions.assertEquals(MAXIMUM_PASS, this.clock.measure(FIRST_TIME + 10 * MAXIMUM_PASS));
    }

    @Test
    void the_pass_of_a_loading_step_and_the_next_one_take_no_time() {
        this.clock.markStale();

        Assertions.assertEquals(0, this.clock.measure(SECOND_TIME));

        this.clock.begin(SECOND_TIME);

        Assertions.assertEquals(0, this.clock.measure(SECOND_TIME));
        Assertions.assertEquals(1, this.clock.measure(SECOND_TIME + 1));
    }

    @Test
    void a_pass_without_a_game_runs_no_interface_ticks() {
        this.clock.markLoaded();
        this.clock.begin(SECOND_TIME);

        Assertions.assertEquals(0, this.clock.getInterfaceTicks());
    }
}
