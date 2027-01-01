package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.scr.game.test.StateHashTestUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks which creation inputs the state hash of a {@link UnitCreationContext} holds.
 */
final class UnitCreationContextTest {
    private static final int LIVE_LOCAL_PLAYER = 1;
    private static final int REPLAY_LOCAL_PLAYER = 8;

    private static long computeStateHash(boolean negativeTypeCountsPreserved, boolean registryPresent, boolean foliageEnabled) {
        UnitCreationContext context = new UnitCreationContext(negativeTypeCountsPreserved, registryPresent, foliageEnabled, false, LIVE_LOCAL_PLAYER);

        return StateHashTestUtils.compute(context::contributeStateHash);
    }


    @Test
    void contribute_state_hash_should_leave_out_the_local_player_and_the_completion_refresh_flag() {
        UnitCreationContext live = new UnitCreationContext(false, true, true, false, LIVE_LOCAL_PLAYER);
        UnitCreationContext replay = new UnitCreationContext(false, true, true, true, REPLAY_LOCAL_PLAYER);

        Assertions.assertEquals(StateHashTestUtils.compute(live::contributeStateHash), StateHashTestUtils.compute(replay::contributeStateHash));
    }

    @Test
    void contribute_state_hash_should_change_with_the_shared_creation_inputs() {
        long hash = computeStateHash(false, false, false);

        Assertions.assertNotEquals(hash, computeStateHash(true, false, false));
        Assertions.assertNotEquals(hash, computeStateHash(false, true, false));
        Assertions.assertNotEquals(hash, computeStateHash(false, false, true));
    }
}
