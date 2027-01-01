package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

/**
 * Tests the cursor of a window whose client resources are not open.
 */
final class WindowCursorTest {
    private static final @NotNull String @NotNull [] CLIENT_ARGUMENTS = {"--replay", "absent.rep", "--hidden", "--control", "0"};

    private static final int POINTER_X = 160;
    private static final int POINTER_Y = 120;

    private @NotNull ScrClientScenario scenario;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    @Test
    void place_game_cursor_should_place_no_cursor_when_the_client_resources_are_not_open() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(CLIENT_ARGUMENTS);
        WindowCursor cursor = new WindowCursor(this.scenario.getClient(), client.options, client.games, client.contexts, client.warnings,
                                               client.geometry, client.windowPointer);
        HostWindow window = this.scenario.getClient().getDisplay().getWindow();

        client.geometry.update();
        client.geometry.updateViewport();
        client.windowPointer.setPosition(POINTER_X, POINTER_Y);

        Assertions.assertTrue(client.windowPointer.isInside(window, client.geometry.getViewWidth(), client.geometry.getViewHeight()));
        Assertions.assertNull(client.contexts.find());
        Assertions.assertDoesNotThrow(cursor::placeGameCursor);
    }
}
