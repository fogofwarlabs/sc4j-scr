package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrInputPlugin;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the pointer moves to the middle of the game screen when the triggers resume the game unless a plugin of the game keeps it.
 */
final class UnpausePointerTest {
    @Test
    void is_pointer_recentred_at_unpause_should_hold_unless_a_plugin_keeps_the_pointer() {
        ScrInputPlugin plain = new ScrInputPlugin() {
        };
        ScrInputPlugin keeping = new ScrInputPlugin() {
            @Override
            public boolean isPointerRecentredAtUnpause() {
                return false;
            }
        };

        Assertions.assertTrue(GamePresenter.isPointerRecentredAtUnpause(new ScrInputPlugin[0]), "the native recenter");
        Assertions.assertTrue(GamePresenter.isPointerRecentredAtUnpause(new ScrInputPlugin[]{plain}));
        Assertions.assertFalse(GamePresenter.isPointerRecentredAtUnpause(new ScrInputPlugin[]{plain, keeping}));
    }
}
