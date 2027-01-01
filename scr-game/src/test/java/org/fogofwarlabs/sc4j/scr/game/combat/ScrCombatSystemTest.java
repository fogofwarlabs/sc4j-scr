package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Checks the weapon mounts, the mount choice and the mount cooldowns of {@link ScrCombatSystem}.
 */
@RequiresInstallation
final class ScrCombatSystemTest {
    /**
     * The mount count of a unit type with a ground and an air weapon.
     */
    private static final int GROUND_AND_AIR_MOUNTS = 2;
    /**
     * The remaining cooldown the test sets, in frames.
     */
    private static final int COOLDOWN = 7;
    /**
     * The first remaining cooldown that does not fit a cooldown byte.
     */
    private static final int OVERSIZED_COOLDOWN = 256;
    private static final int BYTE_MASK = 0xFF;

    @Test
    void find_target_mount_should_take_the_ground_or_air_mount_of_the_unit_type() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_MARINE, ScrUnitIds.TERRAN_WRAITH);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit marine = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
            Unit wraith = pool.getUnit(CombatGameScenario.SECOND_UNIT_INDEX);
            CombatSystem combat = game.getEngineGame().getSystem(CombatSystem.KEY);
            List<WeaponMount> marineMounts = combat.getMounts(marine);
            List<WeaponMount> wraithMounts = combat.getMounts(wraith);

            Assertions.assertEquals(GROUND_AND_AIR_MOUNTS, marineMounts.size());
            Assertions.assertEquals(GROUND_AND_AIR_MOUNTS, wraithMounts.size());
            Assertions.assertSame(marineMounts, combat.getMounts(marine), "the mounts are the objects of the unit type");
            Assertions.assertSame(marineMounts.get(0), combat.findTargetMount(marine, marine));
            Assertions.assertSame(marineMounts.get(1), combat.findTargetMount(marine, wraith));
            Assertions.assertSame(wraithMounts.get(0), combat.findTargetMount(wraith, marine));
            Assertions.assertSame(wraithMounts.get(1), combat.findTargetMount(wraith, wraith));
        }
    }

    @Test
    void set_remaining_cooldown_should_write_the_cooldown_byte_of_the_mount() throws IOException {
        try (GameData gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_MARINE, ScrUnitIds.TERRAN_WRAITH);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit marine = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
            Unit wraith = pool.getUnit(CombatGameScenario.SECOND_UNIT_INDEX);
            CombatSystem combat = game.getEngineGame().getSystem(CombatSystem.KEY);
            WeaponMount ground = combat.getMounts(marine).get(0);
            WeaponMount air = combat.getMounts(marine).get(1);

            combat.setRemainingCooldown(marine, ground, 0);
            combat.setRemainingCooldown(marine, air, COOLDOWN);

            Assertions.assertEquals(0, combat.getRemainingCooldown(marine, ground));
            Assertions.assertEquals(COOLDOWN, combat.getRemainingCooldown(marine, air));
            Assertions.assertEquals(0, marine.getCooldownTimers() >>> Unit.GROUND_COOLDOWN_SHIFT & BYTE_MASK);
            Assertions.assertEquals(COOLDOWN, marine.getCooldownTimers() >>> Unit.AIR_COOLDOWN_SHIFT & BYTE_MASK);
            Assertions.assertThrows(IllegalArgumentException.class, () -> combat.getRemainingCooldown(marine, combat.getMounts(wraith).get(0)));
            Assertions.assertThrows(IllegalArgumentException.class, () -> combat.setRemainingCooldown(marine, air, -1));
            Assertions.assertThrows(IllegalArgumentException.class, () -> combat.setRemainingCooldown(marine, air, OVERSIZED_COOLDOWN));
        }
    }
}
