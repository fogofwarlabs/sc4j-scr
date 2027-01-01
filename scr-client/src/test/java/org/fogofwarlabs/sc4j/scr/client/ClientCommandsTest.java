package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Tests the commands of the client that select the graphics, capture frames and act on a live game, in a client without a game.
 */
final class ClientCommandsTest {
    private static final @NotNull String @NotNull [] CLIENT_ARGUMENTS = {"--replay", "absent.rep", "--hidden", "--control", "0",
                                                                         "--data", "absent-data"};

    private static final int FRAME_WIDTH = 640;
    private static final int FRAME_HEIGHT = 480;
    private static final long FIRST_FRAME_TIME = 0;
    private static final long SECOND_FRAME_TIME = 20;

    private static final @NotNull Duration CAPTURE_LIMIT = Duration.ofSeconds(20);
    private static final long CAPTURE_POLL_MILLISECONDS = 5;

    @TempDir
    private Path directory;

    private ScrClientScenario scenario;

    @BeforeEach
    void openScenario() throws Exception {
        this.scenario = new ScrClientScenario(this.directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    @Test
    void the_graphics_command_captures_the_first_loading_frame_after_it() throws Exception {
        SceneClient engineClient = this.scenario.getClient();
        ScrClient client = this.scenario.createScrClient(CLIENT_ARGUMENTS);
        Path shot = this.directory.resolve("loading.png");

        Assertions.assertEquals("Graphics sd.", client.commands.getRegistry().run("/graphics sd " + shot));
        Assertions.assertNull(client.graphics.getQuality());

        engineClient.runFrame(FIRST_FRAME_TIME, FRAME_WIDTH, FRAME_HEIGHT);

        Assertions.assertTrue(Files.notExists(shot), "a frame that is no loading frame is not captured");

        client.commands.captureLoadingFrame();
        engineClient.runFrame(SECOND_FRAME_TIME, FRAME_WIDTH, FRAME_HEIGHT);

        Assertions.assertTimeoutPreemptively(CAPTURE_LIMIT, () -> {
            while (Files.notExists(shot)) {
                Thread.sleep(CAPTURE_POLL_MILLISECONDS);
            }
        });
    }

    @Test
    void the_commands_of_a_live_game_refuse_without_one() throws SettingValuesException {
        ConsoleCommandRegistry registry = this.scenario.createScrClient(CLIENT_ARGUMENTS).commands.getRegistry();

        Assertions.assertEquals("Use /cheat in a LAN game; single player always allows cheats.", registry.run("/cheat"));
        Assertions.assertEquals("Use /uihotkey <letter> in a live game.", registry.run("/uihotkey b"));
    }

    @Test
    void a_typed_command_runs_without_a_game() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(CLIENT_ARGUMENTS);

        client.commands.runTyped("/debug");

        Assertions.assertTrue(client.developerHud.isDebugView());
    }
}
