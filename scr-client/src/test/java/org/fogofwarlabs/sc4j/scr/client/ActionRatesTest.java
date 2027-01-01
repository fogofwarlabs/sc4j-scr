package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Verifies which player records the commands of a replay count for.
 */
@RequiresInstallation
final class ActionRatesTest {
    @Test
    void every_command_of_a_replay_counts_for_a_player_record(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, Map.of("renderer", "sd"), replay)) {
            scenario.runToHeldGame();

            ClientSession session = scenario.getScrClient().games.requireSession();
            int[] slots = ActionRates.createCommandIssuerSlots(session);
            List<ReplayCommand> commands = session.getReplay().getCommands();

            Assertions.assertFalse(commands.isEmpty());

            for (ReplayCommand command : commands) {
                int slot = slots[command.getPlayerId()];

                Assertions.assertTrue(slot >= 0 && slot < PlayerTable.PLAYABLE_PLAYER_SLOTS, "issuer " + command.getPlayerId() + " has slot " + slot);
            }
        }
    }
}
