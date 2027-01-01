package org.fogofwarlabs.sc4j.scr.game.modifier;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUpgrades;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Checks that SC:R stat values go through the engine rules, also for queries without a subject and for the modifiers of an added type, and that the
 * modifiers of an extension change the values of a unit.
 */
@RequiresInstallation
final class ScrStatModifiersTest {
    private static final int PLAYER = 0;
    private static final int TILESET = 0;

    /**
     * The sight range and the weapon damage the modifiers start from.
     */
    private static final int SIGHT_RANGE = 7;
    private static final int DAMAGE = 6;
    /**
     * An armor point with eight fraction bits, and the armor the modifiers start from.
     */
    private static final int ARMOR_POINT = 256;
    private static final int ARMOR = 4 * ARMOR_POINT;

    /**
     * The position of the created units, in map pixels.
     */
    private static final int POSITION_X = 512;
    private static final int POSITION_Y = 512;

    /**
     * The range and the speed that the modifiers of the tests add, and the maximum hit points they set, with eight fractional bits.
     */
    private static final int RANGE_BONUS = 64;
    private static final int SPEED_BONUS = 0x80;
    private static final int MAXIMUM_HIT_POINTS = 100 << 8;
    /**
     * The value the modifiers of a unit start from.
     */
    private static final int VALUE = 1000;
    /**
     * An owner BYTE the game has no player for.
     */
    private static final int UNKNOWN_OWNER = 200;

    private static @NotNull Game createGame(@NotNull GameData data) {
        return createGame(data, true);
    }

    private static @NotNull Game createGame(@NotNull GameData data, boolean expansion) {
        Game game = Game.create(data, new GameMap(1, 1, TILESET, new int[1]), 0);
        PlayerUpgrades upgrades = PlayerProgressTestUtils.createPlayerUpgrades(expansion);

        upgrades.setLevel(PLAYER, ScrUpgradeIds.OCULAR_IMPLANTS, 1);
        upgrades.setLevel(PLAYER, ScrUpgradeIds.TERRAN_INFANTRY_WEAPONS, 1);
        game.getPlayerTable().setPlayerUpgrades(upgrades);

        return game;
    }

    private static int applyArmor(@NotNull Game game, int unitType) {
        return game.applyModifiers(Stat.ARMOR, PLAYER, unitType, TypeRegistry.NO_INDEX, ARMOR);
    }

    /**
     * Loads the installed data with modifiers in the definition of its games, as an extension adds them.
     */
    private static @NotNull GameData loadModified(@NotNull Consumer<@NotNull ContentRegistry> modifiers) throws IOException {
        GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
        GameDefinition.Builder definition = Game.register(new GameDefinition.Builder());

        data.registerContent(definition);
        ScrSimulationExtensionUtils.extendDefinition(definition);
        modifiers.accept(definition.getContent());
        data.setGameDefinition(definition.build());

        return data;
    }

    private static @NotNull Unit createUnit(@NotNull ReplayRuntime runtime, int unitType) {
        Game game = runtime.getGame();
        Unit[] created = new Unit[1];

        RunningGameScenario.runInCommandDispatch(
                runtime, () -> created[0] = RunningGameScenario.createUnit(game, unitType, POSITION_X, POSITION_Y, RunningGameScenario.HUMAN)
        );

        return created[0];
    }


    @Test
    void valid_players_and_types_get_the_native_effect_values_through_the_engine_rules() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = createGame(data);
            ScrStatModifiers modifiers = game.getStatModifiers();
            ContentRules rules = game.getEngineGame().getContentDefinition().getRules();
            Player player = game.getEngineGame().getPlayer(PLAYER);
            UnitType ghost = ScrUnits.get(ScrUnitIds.TERRAN_GHOST);
            UnitType marine = ScrUnits.get(ScrUnitIds.TERRAN_MARINE);
            WeaponType gaussRifle = ScrWeapons.get(ScrWeaponIds.GAUSS_RIFLE);
            StatQuery<UnitType> ghostQuery = new StatQuery<UnitType>(game.getEngineGame()).set(player, ghost, ghost, null);
            StatQuery<WeaponType> rifleQuery = new StatQuery<WeaponType>(game.getEngineGame()).set(player, gaussRifle, marine, null);
            int ghostType = ScrUnitIds.TERRAN_GHOST;
            int marineType = ScrUnitIds.TERRAN_MARINE;
            int rifle = ScrWeaponIds.GAUSS_RIFLE;
            int sight = modifiers.applyNative(Stat.SIGHT_RANGE, PLAYER, ghostType, TypeRegistry.NO_INDEX, SIGHT_RANGE);
            int damage = modifiers.applyNative(Stat.WEAPON_DAMAGE, PLAYER, marineType, rifle, DAMAGE);

            Assertions.assertNotEquals(SIGHT_RANGE, sight);
            Assertions.assertNotEquals(DAMAGE, damage);
            Assertions.assertEquals(sight, game.applyModifiers(Stat.SIGHT_RANGE, PLAYER, ghostType, TypeRegistry.NO_INDEX, SIGHT_RANGE));
            Assertions.assertEquals(damage, game.applyModifiers(Stat.WEAPON_DAMAGE, PLAYER, marineType, rifle, DAMAGE));
            Assertions.assertEquals(sight, rules.apply(Stat.SIGHT_RANGE, ghostQuery, SIGHT_RANGE));
            Assertions.assertEquals(damage, rules.apply(Stat.WEAPON_DAMAGE, rifleQuery, DAMAGE));
        }
    }

    @Test
    void armor_of_an_ultralisk_gets_chitinous_plating_from_the_upgrade_or_as_a_hero_in_the_expansion_only() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = createGame(data);
            PlayerUpgrades upgrades = game.getPlayerTable().requirePlayerUpgrades();

            upgrades.setLevel(PLAYER, ScrUpgradeIds.ZERG_CARAPACE, 1);

            Assertions.assertEquals(ARMOR + ARMOR_POINT, applyArmor(game, ScrUnitIds.ZERG_ULTRALISK));
            Assertions.assertEquals(ARMOR + 3 * ARMOR_POINT, applyArmor(game, ScrUnitIds.HERO_TORRASQUE));

            upgrades.setLevel(PLAYER, ScrUpgradeIds.CHITINOUS_PLATING, 1);

            Assertions.assertEquals(ARMOR + 3 * ARMOR_POINT, applyArmor(game, ScrUnitIds.ZERG_ULTRALISK));
            Assertions.assertEquals(ARMOR + 3 * ARMOR_POINT, applyArmor(game, ScrUnitIds.HERO_TORRASQUE));
            Assertions.assertEquals(ARMOR + ARMOR_POINT, applyArmor(game, ScrUnitIds.ZERG_HYDRALISK));

            Game originalGame = createGame(data, false);

            originalGame.getPlayerTable().requirePlayerUpgrades().setLevel(PLAYER, ScrUpgradeIds.ZERG_CARAPACE, 1);

            Assertions.assertEquals(ARMOR + ARMOR_POINT, applyArmor(originalGame, ScrUnitIds.HERO_TORRASQUE));
        }
    }

    @Test
    void queries_without_subject_get_the_effects_of_their_unit_type_and_no_weapon_damage_bonus() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = createGame(data);
            ContentRules rules = game.getEngineGame().getContentDefinition().getRules();
            Player player = game.getEngineGame().getPlayer(PLAYER);
            UnitType ghost = ScrUnits.get(ScrUnitIds.TERRAN_GHOST);
            UnitType marine = ScrUnits.get(ScrUnitIds.TERRAN_MARINE);
            UnitType zergling = ScrUnits.get(ScrUnitIds.ZERG_ZERGLING);
            StatQuery<UnitType> ghostQuery = new StatQuery<UnitType>(game.getEngineGame()).set(player, null, ghost, null);
            StatQuery<WeaponType> marineQuery = new StatQuery<WeaponType>(game.getEngineGame()).set(player, null, marine, null);
            StatQuery<UnitType> zerglingQuery = new StatQuery<UnitType>(game.getEngineGame()).set(player, null, zergling, null);
            int ghostType = ScrUnitIds.TERRAN_GHOST;
            int sight = game.getStatModifiers().applyNative(Stat.SIGHT_RANGE, PLAYER, ghostType, TypeRegistry.NO_INDEX, SIGHT_RANGE);

            game.getPlayerTable().requirePlayerUpgrades().setLevel(PLAYER, ScrUpgradeIds.ADRENAL_GLANDS, 1);

            Assertions.assertNotEquals(SIGHT_RANGE, sight);
            Assertions.assertEquals(sight, rules.apply(Stat.SIGHT_RANGE, ghostQuery, SIGHT_RANGE));
            Assertions.assertEquals(1, rules.apply(ScrStats.COOLDOWN_UPGRADE, zerglingQuery, 0));
            Assertions.assertEquals(DAMAGE, rules.apply(Stat.WEAPON_DAMAGE, marineQuery, DAMAGE));
        }
    }

    @Test
    void apply_should_ask_a_weapon_stat_without_weapon_for_the_unit_type_with_no_subject() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = createGame(data);
            ContentRules rules = game.getEngineGame().getContentDefinition().getRules();
            Player player = game.getEngineGame().getPlayer(PLAYER);
            StatQuery<WeaponType> marineQuery = new StatQuery<WeaponType>(game.getEngineGame()).set(player, null, ScrUnits.TERRAN_MARINE, null);
            int marine = ScrUnitIds.TERRAN_MARINE;

            game.getPlayerTable().requirePlayerUpgrades().setLevel(PLAYER, ScrUpgradeIds.U_238_SHELLS, 1);

            int range = rules.apply(Stat.WEAPON_RANGE, marineQuery, VALUE);

            Assertions.assertNotEquals(VALUE, range);
            Assertions.assertEquals(range, game.applyModifiers(Stat.WEAPON_RANGE, PLAYER, marine, TypeRegistry.NO_INDEX, VALUE));
        }
    }

    @Test
    void engine_modifiers_of_an_added_type_apply_the_effect_of_its_own_entry() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            UnitType ghostCopy = new UnitType(ScrContentIds.of("Ghost copy"));
            int ghostCopyId = data.getAddedUnitTypes().add(new ScrAddedUnitType.Builder(ghostCopy, "Ghost copy", ScrUnits.TERRAN_GHOST,
                                                                                        data.getUnits()).build());
            Game game = createGame(data);
            ContentRules rules = game.getEngineGame().getContentDefinition().getRules();
            Player player = game.getEngineGame().getPlayer(PLAYER);
            StatQuery<UnitType> query = new StatQuery<UnitType>(game.getEngineGame()).set(player, ghostCopy, ghostCopy, null);
            int sight = game.getStatModifiers().applyNative(Stat.SIGHT_RANGE, PLAYER, ghostCopyId, TypeRegistry.NO_INDEX, SIGHT_RANGE);

            Assertions.assertNotEquals(SIGHT_RANGE, sight);
            Assertions.assertEquals(sight, rules.apply(Stat.SIGHT_RANGE, query, SIGHT_RANGE));
            Assertions.assertEquals(sight, game.applyModifiers(Stat.SIGHT_RANGE, PLAYER, ghostCopyId, TypeRegistry.NO_INDEX, SIGHT_RANGE));
        }
    }

    @Test
    void modifiers_of_an_extension_change_the_values_of_one_unit() throws IOException {
        Unit[] changed = new Unit[1];

        try (GameData data = loadModified(content -> {
            content.addModifier(Stat.WEAPON_RANGE, (query, value) -> query.findUnit() == changed[0] ? value + RANGE_BONUS : value);
            content.addModifier(Stat.TOP_SPEED, (query, value) -> query.findUnit() == changed[0] ? value + SPEED_BONUS : value);
            content.addModifier(Stat.ACCELERATION, (query, value) -> query.findUnit() == changed[0] ? value + SPEED_BONUS : value);
            content.addModifier(Stat.HIT_POINTS, (query, value) -> query.findUnit() == changed[0] ? MAXIMUM_HIT_POINTS : value);
        })) {
            ReplayRuntime runtime = RunningGameScenario.start(data);
            Game game = runtime.getGame();
            Unit vulture = createUnit(runtime, ScrUnitIds.TERRAN_VULTURE);
            Unit other = createUnit(runtime, ScrUnitIds.TERRAN_VULTURE);
            int weapon = game.getUnitTargeting().getGroundWeapon(vulture);
            int range = game.getUnitTargeting().getWeaponMaximumRange(vulture, weapon);
            int topSpeed = vulture.getTopSpeed();
            int acceleration = vulture.getAcceleration();
            int hitPoints = game.getUnitHealth().getMaximumHitPoints(vulture);

            changed[0] = vulture;

            RunningGameScenario.runInCommandDispatch(runtime, () -> {
                game.getUnitSpeed().recalculate(vulture, RunningGameScenario.INSTRUCTION_LIMIT);
                game.getUnitSpeed().recalculate(other, RunningGameScenario.INSTRUCTION_LIMIT);
                game.getUnitHealth().setHitPoints(vulture, MAXIMUM_HIT_POINTS + 1, RunningGameScenario.INSTRUCTION_LIMIT);
            });

            Assertions.assertEquals(range + RANGE_BONUS, game.getUnitTargeting().getWeaponMaximumRange(vulture, weapon));
            Assertions.assertEquals(topSpeed + SPEED_BONUS, vulture.getTopSpeed());
            Assertions.assertEquals(acceleration + SPEED_BONUS, vulture.getAcceleration());
            Assertions.assertEquals(MAXIMUM_HIT_POINTS, vulture.getHitPoints(), "the hit points stop at the changed maximum");
            Assertions.assertEquals(MAXIMUM_HIT_POINTS, game.getEngineGame().getSystem(CombatSystem.KEY).getMaximumHitPoints(vulture));

            Assertions.assertEquals(range, game.getUnitTargeting().getWeaponMaximumRange(other, weapon));
            Assertions.assertEquals(topSpeed, other.getTopSpeed());
            Assertions.assertEquals(acceleration, other.getAcceleration());
            Assertions.assertEquals(hitPoints, game.getUnitHealth().getMaximumHitPoints(other));
        }
    }

    @Test
    void modifiers_reach_a_unit_whose_type_or_owner_the_content_does_not_have() throws IOException {
        List<Player> players = new ArrayList<>();

        try (GameData data = loadModified(content -> {
            content.addModifier(Stat.HIT_POINTS, (query, value) -> {
                players.add(query.getPlayer());

                return query.findUnitType() == null ? value + 1 : value;
            });
            content.addModifier(Stat.WEAPON_RANGE, (query, value) -> query.findUnitType() == null && query.findUnit() != null ? value + 1 : value);
        })) {
            ReplayRuntime runtime = RunningGameScenario.start(data);
            Game game = runtime.getGame();
            Unit marine = createUnit(runtime, ScrUnitIds.TERRAN_MARINE);

            game.getPlayerTable().requirePlayerUpgrades().setLevel(RunningGameScenario.HUMAN, ScrUpgradeIds.U_238_SHELLS, 1);
            marine.setUnitId(ScrUnitIds.NONE);
            players.clear();

            Assertions.assertEquals(VALUE + 1, game.applyModifiers(Stat.HIT_POINTS, marine, VALUE));
            Assertions.assertEquals(VALUE + 1, game.applyModifiers(Stat.WEAPON_RANGE, marine, ScrWeaponIds.GAUSS_RIFLE, VALUE));

            marine.setUnitId(ScrUnitIds.TERRAN_MARINE);
            marine.setOwnerIndex(UNKNOWN_OWNER);

            int range = game.getStatModifiers().applyNative(Stat.WEAPON_RANGE, UNKNOWN_OWNER, ScrUnitIds.TERRAN_MARINE, ScrWeaponIds.GAUSS_RIFLE,
                                                            VALUE);

            Assertions.assertEquals(VALUE + 1, game.applyModifiers(Stat.HIT_POINTS, marine, VALUE));
            Assertions.assertEquals(range + 1, game.applyModifiers(Stat.WEAPON_RANGE, marine, ScrWeaponIds.GAUSS_RIFLE, VALUE));
            Assertions.assertEquals(List.of(game.getEngineGame().getPlayer(RunningGameScenario.HUMAN),
                                            game.getEngineGame().getPlayer(PlayerTable.NEUTRAL_PLAYER_ID)), players);
        }
    }

    @Test
    void speed_and_cooldown_modifiers_switch_no_upgrade_on() throws IOException {
        try (GameData data = loadModified(content -> {
            content.addModifier(Stat.TOP_SPEED, (query, value) -> value + 1);
            content.addModifier(Stat.WEAPON_COOLDOWN, (query, value) -> value + 1);
        })) {
            ReplayRuntime runtime = RunningGameScenario.start(data);
            Unit zergling = createUnit(runtime, ScrUnitIds.ZERG_ZERGLING);

            Assertions.assertEquals(0, zergling.getStatus() & (UnitStatusFlags.SPEED_UPGRADE | UnitStatusFlags.COOLDOWN_UPGRADE));
        }
    }

    @Test
    void upgrade_modifiers_give_a_unit_the_speed_and_the_cooldown_upgrade() throws IOException {
        int upgrades = UnitStatusFlags.SPEED_UPGRADE | UnitStatusFlags.COOLDOWN_UPGRADE;

        try (GameData data = loadModified(content -> {
            content.addModifier(ScrStats.SPEED_UPGRADE, (query, value) -> 1);
            content.addModifier(ScrStats.COOLDOWN_UPGRADE, (query, value) -> 1);
        })) {
            ReplayRuntime runtime = RunningGameScenario.start(data);
            Unit zergling = createUnit(runtime, ScrUnitIds.ZERG_ZERGLING);

            Assertions.assertEquals(upgrades, zergling.getStatus() & upgrades);
        }
    }
}
