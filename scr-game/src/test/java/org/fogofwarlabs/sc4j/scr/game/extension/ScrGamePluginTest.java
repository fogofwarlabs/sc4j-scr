package org.fogofwarlabs.sc4j.scr.game.extension;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the defaults of a game plugin: the play view of the whole game screen height exactly while the plugin hides the console, and no
 * blocked camera input.
 */
final class ScrGamePluginTest {
    /**
     * A plugin that hides the console or not.
     */
    private static final class ConsolePlugin implements ScrGamePlugin {
        private final boolean consoleHidden;

        private ConsolePlugin(boolean consoleHidden) {
            this.consoleHidden = consoleHidden;
        }

        @Override
        public boolean isConsoleHidden() {
            return this.consoleHidden;
        }
    }

    @Test
    void is_play_view_full_height_should_follow_the_hidden_console_by_default() {
        Assertions.assertFalse(new ConsolePlugin(false).isPlayViewFullHeight(), "the play view ends above the drawn console");
        Assertions.assertTrue(new ConsolePlugin(true).isPlayViewFullHeight(), "a hidden console covers no rows");
    }

    @Test
    void is_camera_input_blocked_should_block_no_input_by_default() {
        ScrGamePlugin plugin = new ConsolePlugin(true);

        for (ScrCameraInput input : ScrCameraInput.values()) {
            Assertions.assertFalse(plugin.isCameraInputBlocked(input), input::name);
        }
    }
}
