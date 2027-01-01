package org.fogofwarlabs.sc4j.scr.game.visibility;

import org.fogofwarlabs.sc4j.scr.game.test.UnitTestUtils;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks how the visibility system reads the cloak of a unit.
 */
final class ScrVisibilitySystemTest {
    private static final int EVERY_PLAYER = 0xFF;

    @Test
    void is_cloaked_should_follow_the_detector_requirement_whichever_players_detect_the_unit() {
        ScrVisibilitySystem system = new ScrVisibilitySystem();
        Unit unit = UnitTestUtils.createUnit(1);

        Assertions.assertFalse(system.isCloaked(unit));

        unit.setStatus(UnitStatusFlags.REQUIRES_DETECTOR);

        Assertions.assertTrue(system.isCloaked(unit));

        unit.setDetectionFlags(EVERY_PLAYER);

        Assertions.assertTrue(system.isCloaked(unit));
    }
}
