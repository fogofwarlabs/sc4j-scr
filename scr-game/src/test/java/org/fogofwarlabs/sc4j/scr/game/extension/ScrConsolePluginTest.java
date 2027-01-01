package org.fogofwarlabs.sc4j.scr.game.extension;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the play view has the whole game screen height by default exactly while a console plugin hides the console or the console art.
 */
final class ScrConsolePluginTest {
    private static final int SCREEN_WIDTH = 640;
    private static final int SCREEN_HEIGHT = 480;

    /**
     * A plugin that hides the console or not and gives a console placement or none.
     */
    private static final class ConsolePlugin implements ScrConsolePlugin {
        private final boolean consoleHidden;
        private final @Nullable ScrConsolePlacement placement;

        private ConsolePlugin(boolean consoleHidden, @Nullable ScrConsolePlacement placement) {
            this.consoleHidden = consoleHidden;
            this.placement     = placement;
        }

        @Override
        public boolean isConsoleHidden() {
            return this.consoleHidden;
        }

        @Override
        public @Nullable ScrConsolePlacement findConsolePlacement() {
            return this.placement;
        }
    }

    @Test
    void is_play_view_full_height_should_follow_the_hidden_console_by_default() {
        Assertions.assertFalse(new ConsolePlugin(false, null).isPlayViewFullHeight(), "the play view ends above the drawn console");
        Assertions.assertTrue(new ConsolePlugin(true, null).isPlayViewFullHeight(), "a hidden console covers no rows");
    }

    @Test
    void is_play_view_full_height_should_follow_the_hidden_console_art_by_default() {
        ScrConsolePlacement placement = new ScrConsolePlacement(SCREEN_WIDTH, SCREEN_HEIGHT);
        ScrConsolePlugin plugin = new ConsolePlugin(false, placement);

        placement.hideDialog(ScrConsolePlacement.Dialog.COMMAND_CARD);

        Assertions.assertFalse(plugin.isPlayViewFullHeight(), "hidden parts under the shown art keep the console line");

        placement.hideArt();

        Assertions.assertTrue(plugin.isPlayViewFullHeight(), "the hidden art covers no rows");

        placement.restoreArt();

        Assertions.assertFalse(plugin.isPlayViewFullHeight(), "the restored art ends the play view again");
    }
}
