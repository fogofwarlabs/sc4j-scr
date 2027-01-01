package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

/**
 * Verifies that a LAN game of the launch options that cannot be hosted ends the run of the client with the reason.
 */
@RequiresInstallation
final class LanLaunchFailureTest {
    private static final @NotNull String ABSENT_MAP = "absent.scx";

    private static @NotNull Map<@NotNull String, @NotNull Object> createOptions(@NotNull Path folder) {
        return Map.of("renderer", "sd", "ums", folder.resolve(ABSENT_MAP).toString(), "lan", true);
    }

    private static void assertRunFails(@NotNull ClientSceneScenario scenario, @NotNull Path folder) {
        IllegalStateException failure = Assertions.assertThrows(IllegalStateException.class, () -> scenario.runFrames(() -> false));

        Assertions.assertEquals("The LAN game of the map " + ABSENT_MAP + " cannot be hosted on port 6118: The file does not exist: " +
                                folder.resolve(ABSENT_MAP), failure.getMessage());
    }

    @Test
    void unreadable_map_should_end_the_run_of_a_client(@TempDir @NotNull Path folder) throws Exception {
        try (ClientSceneScenario scenario = new ClientSceneScenario(folder, createOptions(folder))) {
            assertRunFails(scenario, folder);
        }
    }

    @Test
    void unreadable_map_should_end_the_run_of_a_controlled_client(@TempDir @NotNull Path folder) throws Exception {
        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(folder, createOptions(folder))) {
            assertRunFails(scenario, folder);
        }
    }
}
