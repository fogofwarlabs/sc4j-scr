package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.scr.game.state.RuntimeRandom;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the game music rotation of one client process: the offset of the first game track from the race's first track.
 * <p>
 * Every non-campaign game start advances it by one, wrapping after the last offset. Before the first such start it has no offset, and that
 * start draws the starting offset from the game's C runtime generator; later starts draw nothing. The client keeps one instance for its whole
 * run; a headless run starts with a new one, as a new process does.
 */
public final class MusicRotation {
    /**
     * The number of rotation offsets.
     */
    public static final int ROTATION_COUNT = 4;
    /**
     * The rotation before the first non-campaign game start.
     */
    public static final int NO_ROTATION = -1;

    /**
     * The mask that reduces a runtime generator draw to the starting rotation offset.
     */
    private static final int FIRST_ROTATION_MASK = ROTATION_COUNT - 1;

    /**
     * The campaign mission outside campaigns.
     */
    private static final int NO_CAMPAIGN_MISSION = 0;
    /**
     * The last StarCraft campaign mission; the Brood War missions follow it.
     */
    private static final int LAST_ORIGINAL_MISSION = 0x1F;

    /**
     * The first game track of each race: Zerg, Terran and Protoss.
     */
    private static final int @NotNull [] RACE_TRACKS = {1, 5, 9};
    /**
     * The first StarCraft campaign mission of each race: Zerg, Terran and Protoss.
     */
    private static final int @NotNull [] ORIGINAL_CAMPAIGN_STARTS = {12, 1, 22};
    /**
     * The first Brood War campaign mission of each race: Zerg, Terran and Protoss.
     */
    private static final int @NotNull [] EXPANSION_CAMPAIGN_STARTS = {49, 40, 32};

    /**
     * The number of a race's game tracks that its campaign missions cycle through.
     */
    private static final int CAMPAIGN_TRACK_CYCLE = 3;
    /**
     * The offset that selects the fourth track of a Brood War mission at cycle position {@code 0}.
     */
    private static final int EXPANSION_FOURTH_TRACK_OFFSET = 3;

    /**
     * Finds the first game track of a race: outside campaigns the race's first track plus the rotation, in campaigns the track of the mission's
     * position in the race's three-track cycle; a Brood War mission at cycle position {@code 0} takes the race's fourth track.
     *
     * @param race            the race: {@code 0} Zerg, {@code 1} Terran, {@code 2} Protoss; another race has no first track ({@code 0})
     * @param campaignMission the campaign mission, {@code 0} outside campaigns
     * @param rotation        the rotation from {@code 0} to {@code 3}, not read in campaigns
     * @return the track ID
     */
    public static int findGameTrack(int race, int campaignMission, int rotation) {
        boolean knownRace = race >= 0 && race < RACE_TRACKS.length;
        int base = knownRace ? RACE_TRACKS[race] : 0;

        if (campaignMission == NO_CAMPAIGN_MISSION) {
            return base + rotation;
        }

        if (!knownRace) {
            return base;
        }

        boolean expansion = campaignMission > LAST_ORIGINAL_MISSION;
        int distance = campaignMission - (expansion ? EXPANSION_CAMPAIGN_STARTS : ORIGINAL_CAMPAIGN_STARTS)[race];
        int offset = Integer.remainderUnsigned(distance, CAMPAIGN_TRACK_CYCLE);

        return base + offset + (expansion && offset == 0 ? EXPANSION_FOURTH_TRACK_OFFSET : 0);
    }


    private int rotation;

    /**
     * Creates a {@link MusicRotation} instance before the first non-campaign game start.
     */
    public MusicRotation() {
        this.rotation = NO_ROTATION;
    }

    /**
     * @return the rotation offset from {@code 0} to {@code 3}, or {@link #NO_ROTATION} before the first non-campaign game start
     */
    public int getRotation() {
        return this.rotation;
    }

    /**
     * Advances the rotation at a non-campaign game start; the first start draws its starting offset.
     *
     * @param runtimeRandom the game's C runtime generator, drawn from only at the first start
     * @return the rotation offset from {@code 0} to {@code 3}
     */
    public int advance(@NotNull RuntimeRandom runtimeRandom) {
        int start = this.rotation == NO_ROTATION ? runtimeRandom.draw() & FIRST_ROTATION_MASK : this.rotation;
        int next = start + 1;

        this.rotation = next >= ROTATION_COUNT ? 0 : next;

        return this.rotation;
    }
}
