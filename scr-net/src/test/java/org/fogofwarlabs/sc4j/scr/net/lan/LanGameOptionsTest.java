package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies the size check of the LAN game data that {@link LanGameOptions} parses and the team forces of a team game.
 */
final class LanGameOptionsTest {
    private static final int SHORT_DATA_SIZE = 10;
    private static final @NotNull String SHORT_DATA_MESSAGE = "The game data holds 10 bytes, not 32.";

    private static int @NotNull [] getTeamForces(@NotNull LanGameOptions options) {
        int[] forces = new int[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        for (int slot = 0; slot < forces.length; slot++) {
            forces[slot] = options.getTeamForce(slot);
        }

        return forces;
    }

    @Test
    void parse_should_report_the_received_and_required_sizes_of_short_data() {
        IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class,
                                                                     () -> LanGameOptions.parse(new byte[SHORT_DATA_SIZE]));

        Assertions.assertEquals(SHORT_DATA_MESSAGE, exception.getMessage());
    }

    @Test
    void get_team_force_should_fill_the_slots_team_by_team() {
        Assertions.assertArrayEquals(new int[]{1, 1, 1, 1, 2, 2, 2, 2}, getTeamForces(LanTestResources.createTeamMeleeOptions(2)));
        Assertions.assertArrayEquals(new int[]{1, 1, 1, 2, 2, 2, 3, 3}, getTeamForces(LanTestResources.createTeamMeleeOptions(3)));
        Assertions.assertArrayEquals(new int[]{1, 1, 2, 2, 3, 3, 4, 4}, getTeamForces(LanTestResources.createTeamMeleeOptions(4)));
        Assertions.assertArrayEquals(new int[PlayerTable.PLAYABLE_PLAYER_SLOTS], getTeamForces(LanGameOptions.MELEE), "no teams outside a team game");
    }
}
