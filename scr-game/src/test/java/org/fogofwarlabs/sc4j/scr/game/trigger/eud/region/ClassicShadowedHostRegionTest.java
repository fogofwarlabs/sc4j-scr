package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.scr.game.player.LocalPlayerIds;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Checks the player ID regions of the local machine ({@link ClassicShadowedHostRegion}).
 */
final class ClassicShadowedHostRegionTest {
    private static final int ACTIVE_PLAYER_REGION = 0;
    private static final int ACTIVE_HUMAN_REGION = 1;
    private static final int LOCAL_PLAYER_REGION = 2;
    private static final int LOCAL_HUMAN_REGION = 3;

    private static final int LOCAL_PLAYER = 2;
    private static final int LOCAL_HUMAN = 5;

    private static final int LARGEST_PLAYER = 7;
    private static final int FIRST_SHADOWED_VALUE = 8;
    private static final int NEGATIVE_VALUE = -1;

    @Test
    void read_dword_should_give_the_active_and_the_local_ids() {
        LocalPlayerIds ids = new LocalPlayerIds(LOCAL_PLAYER, LOCAL_HUMAN);
        List<ClassicRegion> regions = ClassicShadowedHostRegion.createLocalPlayerRegions(ids);

        ids.setActivePlayer(0);
        ids.setActiveHuman(1);

        Assertions.assertEquals(0, regions.get(ACTIVE_PLAYER_REGION).readDword(0));
        Assertions.assertEquals(1, regions.get(ACTIVE_HUMAN_REGION).readDword(0));
        Assertions.assertEquals(LOCAL_PLAYER, regions.get(LOCAL_PLAYER_REGION).readDword(0));
        Assertions.assertEquals(LOCAL_HUMAN, regions.get(LOCAL_HUMAN_REGION).readDword(0));
    }

    @Test
    void write_dword_should_change_the_player_id_with_a_player_value_only() {
        LocalPlayerIds ids = new LocalPlayerIds(LOCAL_PLAYER, LOCAL_HUMAN);
        ClassicRegion region = ClassicShadowedHostRegion.createLocalPlayerRegions(ids).get(LOCAL_PLAYER_REGION);

        region.writeDword(0, LARGEST_PLAYER);

        Assertions.assertEquals(LARGEST_PLAYER, ids.getLocalPlayer());

        for (int value : new int[]{FIRST_SHADOWED_VALUE, NEGATIVE_VALUE}) {
            region.writeDword(0, value);

            Assertions.assertEquals(value, region.readDword(0));
            Assertions.assertEquals(LARGEST_PLAYER, ids.getLocalPlayer(), "The player ID keeps its value.");
        }

        region.writeDword(0, 0);
        ids.setLocalPlayer(1);

        Assertions.assertEquals(1, region.readDword(0), "A player value ends the shadowing.");
    }

    @Test
    void write_modified_should_apply_the_modifier_to_the_shadow() {
        LocalPlayerIds ids = new LocalPlayerIds(LOCAL_PLAYER, LOCAL_HUMAN);
        ClassicRegion region = ClassicShadowedHostRegion.createLocalPlayerRegions(ids).get(LOCAL_HUMAN_REGION);

        region.writeModified(0, TriggerModifiers.ADD, FIRST_SHADOWED_VALUE);

        Assertions.assertEquals(LOCAL_HUMAN, ids.getLocalHuman());
        Assertions.assertEquals(LOCAL_HUMAN + FIRST_SHADOWED_VALUE, region.readDword(0));

        region.writeModified(0, TriggerModifiers.SUBTRACT, LARGEST_PLAYER);

        Assertions.assertEquals(LOCAL_HUMAN + FIRST_SHADOWED_VALUE - LARGEST_PLAYER, ids.getLocalHuman());
    }

    @Test
    void read_snapshot_should_restore_the_shadow_and_leave_the_player_id() throws IOException {
        LocalPlayerIds ids = new LocalPlayerIds(LOCAL_PLAYER, LOCAL_HUMAN);
        ClassicRegion source = createLocalPlayerRegion(new LocalPlayerIds(0, 0));
        ClassicRegion target = createLocalPlayerRegion(ids);

        source.writeDword(0, FIRST_SHADOWED_VALUE);
        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(FIRST_SHADOWED_VALUE, target.readDword(0));
        Assertions.assertEquals(LOCAL_PLAYER, ids.getLocalPlayer());
    }

    private static @NotNull ClassicRegion createLocalPlayerRegion(@NotNull LocalPlayerIds ids) {
        return ClassicShadowedHostRegion.createLocalPlayerRegions(ids).get(LOCAL_PLAYER_REGION);
    }
}
