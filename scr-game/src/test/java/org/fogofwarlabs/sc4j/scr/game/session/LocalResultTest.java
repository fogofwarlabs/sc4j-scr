package org.fogofwarlabs.sc4j.scr.game.session;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks the local result of every victory state, observer and drop result.
 */
final class LocalResultTest {
    @ParameterizedTest
    @CsvSource({
            "0,false,0,DEFEAT", "1,false,0,DISCONNECTED", "2,false,0,DEFEAT", "3,false,0,VICTORY", "5,false,0,DRAW", "0,true,0,VICTORY",
            "3,false,1,NONE", "3,false,2,DISCONNECTED", "5,false,2,DISCONNECTED", "0,true,1,NONE", "0,true,2,NONE", "3,false,3,VICTORY"
    })
    void decide_should_follow_the_victory_state_and_the_drop_result(int victoryState, boolean observer, int disconnectResult,
                                                                    @NotNull LocalResult result) {
        Assertions.assertEquals(result, LocalResult.decide(victoryState, observer, disconnectResult));
    }
}
