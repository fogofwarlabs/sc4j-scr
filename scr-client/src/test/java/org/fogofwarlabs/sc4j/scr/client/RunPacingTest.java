package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

/**
 * Verifies how the launch options determine the start of a playback and the end of a run.
 */
final class RunPacingTest {
    private @NotNull ScrClientScenario scenario;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    private @NotNull RunPacing createPacing(@NotNull String @NotNull ... arguments) throws SettingValuesException {
        return new RunPacing(ClientLaunchScenario.createOptions(arguments), this.scenario.getClient());
    }

    @Test
    void a_normal_run_starts_no_playback_on_load_and_ends_with_a_playback_of_its_options() throws SettingValuesException {
        RunPacing pacing = this.createPacing("--replay", "a.rep");

        Assertions.assertFalse(pacing.isPlayingOnLoad());
        Assertions.assertFalse(pacing.isPreparingInterface());
        Assertions.assertFalse(pacing.isEndingWithPlayback(), "a playback that the user started does not end the run");

        pacing.markPlaybackStarted();

        Assertions.assertTrue(pacing.isEndingWithPlayback());
    }

    @Test
    void a_controlled_run_starts_the_playback_on_load_and_does_not_end_with_it() throws SettingValuesException {
        RunPacing pacing = this.createPacing("--replay", "a.rep", "--control", "0", "--hidden");

        Assertions.assertTrue(pacing.isPlayingOnLoad());
        Assertions.assertTrue(pacing.isPreparingInterface());

        pacing.markPlaybackStarted();

        Assertions.assertFalse(pacing.isEndingWithPlayback());
    }
}
