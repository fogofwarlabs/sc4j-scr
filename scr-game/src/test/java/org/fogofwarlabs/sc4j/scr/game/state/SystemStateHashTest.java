package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.system.SystemSet;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteSystem;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContextSystem;
import org.fogofwarlabs.sc4j.scr.game.unit.ScrUnitRegistrySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that the SC:R systems register their parts of the state hashes in system order, with the trigger context, unit registry and sprite
 * systems in the machine scope.
 */
final class SystemStateHashTest {
    private static final int TILESET = 0;

    private static final @NotNull List<SystemKey<?>> MACHINE_SYSTEMS = List.of(ScrTriggerContextSystem.KEY, ScrUnitRegistrySystem.KEY,
                                                                               SpriteSystem.KEY);

    private static boolean containsPart(@NotNull List<String> names, @NotNull String name) {
        for (String partName : names) {
            if (partName.equals(name) || partName.startsWith(name + " ")) {
                return true;
            }
        }

        return false;
    }


    @Test
    void the_scr_systems_register_their_state_hash_parts_in_system_order() {
        org.fogofwarlabs.sc4j.engine.game.Game game = Game.create(null, new GameMap(1, 1, TILESET, new int[1]), 0).getEngineGame();
        SystemSet systems = game.getSystems();
        List<String> expected = new ArrayList<>();

        for (int index = 0; index < systems.getCount(); index++) {
            SystemKey<?> key = systems.getKey(index);

            if (systems.get(index) instanceof StateHashContributor && !MACHINE_SYSTEMS.contains(key)) {
                expected.add(key.getName());
            }
        }

        List<String> sharedNames = game.computeSharedStateHashBreakdown().getNames();
        List<String> fullNames = game.computeDetailedStateHashBreakdown().getNames();

        Assertions.assertEquals(expected, sharedNames.subList(sharedNames.size() - expected.size(), sharedNames.size()));

        for (SystemKey<?> key : MACHINE_SYSTEMS) {
            Assertions.assertFalse(containsPart(sharedNames, key.getName()), key.getName() + " in the shared state hash");
            Assertions.assertTrue(containsPart(fullNames, key.getName()), key.getName() + " in the full state hash");
        }
    }
}
