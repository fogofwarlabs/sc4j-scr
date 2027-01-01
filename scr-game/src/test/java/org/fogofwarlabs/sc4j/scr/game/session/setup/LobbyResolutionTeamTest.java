package org.fogofwarlabs.sc4j.scr.game.session.setup;

import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

/**
 * Checks that teammates command the resolved leader slot, that the network colors stay with the slots, and that the slot races are rebuilt from
 * the placed players.
 */
final class LobbyResolutionTeamTest {
    private static final int TEMPLATE_START_SLOT_COUNT = 4;
    private static final int TEAM_COUNT = 2;
    private static final int HUMAN_TEAM = 1;
    private static final int COMPUTER_TEAM = 2;
    private static final int COMPUTER_SLOT = 4;
    private static final int SEED = 12345;

    /**
     * A lobby of four teams of two: two humans form the first team, and a computer holds each other team.
     */
    private static final int @NotNull [] FOUR_TEAMS = {1, 1, 2, 2, 3, 3, 4, 4};
    private static final int @NotNull [] FOUR_TEAM_TYPES = {
            PlayerTypes.HUMAN, PlayerTypes.HUMAN,
            LobbyResolution.TYPE_COMPUTER, LobbyResolution.TYPE_COMPUTER,
            LobbyResolution.TYPE_COMPUTER, LobbyResolution.TYPE_COMPUTER,
            LobbyResolution.TYPE_COMPUTER, LobbyResolution.TYPE_COMPUTER
    };
    private static final int FOUR_TEAM_COUNT = 4;
    private static final int SECOND_TEAM_SLOT = 2;
    private static final int THIRD_TEAM_SLOT = 4;
    private static final int SEED_COUNT = 200;

    /**
     * Creates a lobby with four open start slots: two humans (network player IDs 0 and 1) in slots 0 and 1 form team 1, a computer in slot 4
     * forms team 2, and the other slots are open.
     *
     * @return the lobby table
     */
    private static LobbyResolution.@NotNull Table createTable() {
        LobbyResolution.Table table = new LobbyResolution.Table();

        for (int slot = 0; slot < TEMPLATE_START_SLOT_COUNT; slot++) {
            table.templateType[slot] = LobbyResolution.TYPE_OPEN;
            table.savedType[slot]    = LobbyResolution.TYPE_OPEN;
        }

        table.playerId[0] = 0;
        table.type[0]     = MeleeGameSetup.TYPE_HUMAN;
        table.team[0]     = HUMAN_TEAM;
        table.playerId[1] = 1;
        table.type[1]     = MeleeGameSetup.TYPE_HUMAN;
        table.team[1]     = HUMAN_TEAM;

        table.type[COMPUTER_SLOT] = LobbyResolution.TYPE_COMPUTER;
        table.team[COMPUTER_SLOT] = COMPUTER_TEAM;

        for (int slot : new int[]{2, 3, 5, 6, 7}) {
            table.type[slot] = LobbyResolution.TYPE_OPEN;
        }

        return table;
    }

    private static LobbyResolution.@NotNull Options createOptions() {
        return new LobbyResolution.Options(true, false, TEAM_COUNT, false, false);
    }

    private static int findPlayerSlot(LobbyResolution.@NotNull Result result, int playerId) {
        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            if (result.getRecords()[slot].getPlayerId() == playerId) {
                return slot;
            }
        }

        return -1;
    }

    /**
     * Resolves the lobby races of the four teams and creates the races known from a replay: of a computer's team, only the race of the first slot
     * is known.
     *
     * @return the races the lobby slots play, and the known races
     */
    private static int @NotNull [] @NotNull [] resolveFourTeams(int @NotNull [] choices, int @NotNull [] types, int seed) {
        LobbyResolution.Table table = new LobbyResolution.Table();

        System.arraycopy(types, 0, table.type, 0, types.length);
        System.arraycopy(choices, 0, table.race, 0, choices.length);
        System.arraycopy(FOUR_TEAMS, 0, table.team, 0, FOUR_TEAMS.length);

        int[] played = LobbyResolution.resolve(table, new LobbyResolution.Options(true, false, FOUR_TEAM_COUNT, false, false), seed).getSlotRaces();
        int[] known = played.clone();

        for (int slot = SECOND_TEAM_SLOT; slot < known.length; slot += 2) {
            known[slot + 1] = known[slot];
        }

        return new int[][]{played, known};
    }


    @Test
    void resolve_should_make_teammates_command_their_leader_slot() {
        LobbyResolution.Result result = LobbyResolution.resolve(createTable(), createOptions(), SEED);
        int leader = findPlayerSlot(result, 0);
        int follower = findPlayerSlot(result, 1);

        Assertions.assertTrue(leader >= 0 && follower >= 0, "both humans keep a record");
        Assertions.assertEquals(leader, result.getCommandSlots()[leader], "the leader commands itself");
        Assertions.assertEquals(leader, result.getCommandSlots()[follower], "the teammate commands the leader's slot");
    }

    @Test
    void resolve_should_keep_the_network_colors_in_the_slots_when_teams_are_placed() {
        LobbyResolution.Table table = createTable();

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            table.lobbyColor[slot] = slot;
        }

        LobbyResolution.Result result = LobbyResolution.resolve(table, createOptions(), SEED);
        int computer = -1;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            if (result.getRecords()[slot].getType() == PlayerTypes.COMPUTER) {
                computer = slot;
            }
        }

        Assertions.assertTrue(computer >= 0 && computer != COMPUTER_SLOT, "the computer leader leaves its lobby slot");

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Assertions.assertEquals(slot, result.getColorIds()[slot], "slot " + slot + " keeps its network color");
            Assertions.assertEquals(LobbyResolution.getColorRgb(slot), result.getCustomColors()[slot], "slot " + slot + " keeps its custom color");
        }
    }

    @Test
    void rebuild_team_slot_races_should_find_the_races_of_random_computers_and_open_slots() {
        int[] choices = {
                ScrRaceIds.PROTOSS, ScrRaceIds.RANDOM,
                ScrRaceIds.RANDOM, ScrRaceIds.RANDOM,
                ScrRaceIds.RANDOM, ScrRaceIds.RANDOM,
                ScrRaceIds.RANDOM, ScrRaceIds.RANDOM
        };
        int[] types = FOUR_TEAM_TYPES.clone();

        types[1] = LobbyResolution.TYPE_OPEN;

        for (int seed = 0; seed < SEED_COUNT; seed++) {
            int[][] races = resolveFourTeams(choices, types, seed);

            Assertions.assertArrayEquals(races[0], LobbyResolution.rebuildTeamSlotRaces(types, races[1], FOUR_TEAMS, seed), "seed " + seed);
        }
    }

    @Test
    void rebuild_team_slot_races_should_keep_a_chosen_race_that_the_seed_does_not_draw() {
        int[] choices = {
                ScrRaceIds.PROTOSS, ScrRaceIds.TERRAN,
                ScrRaceIds.ZERG, ScrRaceIds.ZERG,
                ScrRaceIds.TERRAN, ScrRaceIds.TERRAN,
                ScrRaceIds.RANDOM, ScrRaceIds.RANDOM
        };
        int chosen = 0;

        for (int seed = 0; seed < SEED_COUNT; seed++) {
            int[][] races = resolveFourTeams(choices, FOUR_TEAM_TYPES, seed);
            int[] rebuilt = LobbyResolution.rebuildTeamSlotRaces(FOUR_TEAM_TYPES, races[1], FOUR_TEAMS, seed);

            for (int slot : new int[]{0, 1, SECOND_TEAM_SLOT, THIRD_TEAM_SLOT, THIRD_TEAM_SLOT + 2}) {
                Assertions.assertEquals(races[1][slot], rebuilt[slot], "seed " + seed + ", slot " + slot);
            }

            if (Arrays.equals(races[0], rebuilt)) {
                chosen++;
            }
        }

        Assertions.assertTrue(chosen > 0, "a lobby of chosen races is rebuilt for some seeds");
    }
}
