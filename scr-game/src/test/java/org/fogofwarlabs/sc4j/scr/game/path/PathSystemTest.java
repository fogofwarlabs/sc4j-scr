package org.fogofwarlabs.sc4j.scr.game.path;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.Function;

/**
 * Checks that the state snapshot of the path system restores the path pool, the local path search and the terrain contours of a running game to
 * equal ticks.
 */
@RequiresInstallation
final class PathSystemTest {
    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        Function<Game, PathSystem> part = Game::getPathSystem;

        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, part, SnapshotRoundTripScenario.copyFromLaterGame(gameData, part));
        }
    }
}
