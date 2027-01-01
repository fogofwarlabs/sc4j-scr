package org.fogofwarlabs.sc4j.scr.game.extension;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that an input plugin blocks no camera input by default.
 */
final class ScrInputPluginTest {
    @Test
    void is_camera_input_blocked_should_block_no_input_by_default() {
        ScrInputPlugin plugin = new ScrInputPlugin() {
        };

        for (ScrCameraInput input : ScrCameraInput.values()) {
            Assertions.assertFalse(plugin.isCameraInputBlocked(input), input::name);
        }
    }
}
