package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the classic replay flag reads and stores the replay flag of the game.
 */
final class ClassicReplayFlagRegionTest {
    private static final int WRITTEN_FLAG = 0x01020300;

    @Test
    void a_nonzero_write_makes_the_game_a_replay_and_zero_ends_it() {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), 0);
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(new ClassicReplayFlagRegion(game));

        Assertions.assertEquals(0, space.readDword(ClassicReplayFlagRegion.BASE));

        space.writeDword(ClassicReplayFlagRegion.BASE, WRITTEN_FLAG);

        Assertions.assertEquals(WRITTEN_FLAG, space.readDword(ClassicReplayFlagRegion.BASE));
        Assertions.assertTrue(game.isReplayPlayback());

        space.writeDword(ClassicReplayFlagRegion.BASE, 0);

        Assertions.assertFalse(game.isReplayPlayback());

        game.setReplayPlayback(true);

        Assertions.assertEquals(1, space.readDword(ClassicReplayFlagRegion.BASE));
    }
}
