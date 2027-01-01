package org.fogofwarlabs.sc4j.scr.game.session;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks how a drop ends for each split of a session's players.
 */
final class DisconnectResultTest {
    @ParameterizedTest
    @CsvSource({"2,1,HALF_DROPPED", "8,4,HALF_DROPPED", "1,1,DISCONNECTED", "3,2,DISCONNECTED", "3,1,", "8,0,"})
    void decide_should_compare_the_responding_players_with_the_stalled_ones(int present, int stalled, @Nullable DisconnectResult result) {
        Assertions.assertEquals(result, DisconnectResult.decide(present, stalled));
    }
}
