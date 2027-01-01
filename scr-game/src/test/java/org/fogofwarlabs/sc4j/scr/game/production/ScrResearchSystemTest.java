package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.fogofwarlabs.sc4j.scr.content.*;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.dat.UpgradesDat;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.ability.TwoUnitGameScenario;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrameScenario;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUpgrades;
import org.fogofwarlabs.sc4j.scr.game.replay.NativeCommandScenario;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPoolScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the native Tech, Upgrade, Cancel Tech and Cancel Upgrade commands that the SC:R research system runs through the player actions, and the
 * remaining time of its research.
 */
@RequiresInstallation
final class ScrResearchSystemTest {
    /**
     * The instruction limit of the running frame.
     */
    private static final int INSTRUCTION_LIMIT = 10000;
    /**
     * A first level cost whose sum with the cost of one more level, one point higher, does not fit a WORD.
     */
    private static final int WRAPPING_COST = 0x8000;

    /**
     * The minerals and gas of a player who pays a research or an upgrade.
     */
    private static final int AMPLE_RESOURCES = 1000;

    /**
     * The maximum level of the upgrade of the upgrade checks.
     */
    private static final int MAXIMUM_UPGRADE_LEVEL = 3;

    /**
     * The remaining time of the research.
     */
    private static final int REMAINING_TIME = 100;
    /**
     * The remaining time that the research system sets.
     */
    private static final int CHANGED_REMAINING_TIME = 40;
    /**
     * A remaining time above the WORD of the native field.
     */
    private static final int REMAINING_TIME_ABOVE_WORD = 0x10000;

    /**
     * Creates a game of the research checks: a completed producer of the first player at {@link TwoUnitGameScenario#CASTER_INDEX} that
     * produces, researches and upgrades nothing, a Zergling at {@link TwoUnitGameScenario#TARGET_INDEX}, both in the game with their owner, and a
     * running frame.
     *
     * @param data         the installed game data
     * @param producerType the unit type of the producer
     * @return the created game
     * @throws IOException if the tileset cannot be read
     */
    private static @NotNull Game createResearchGame(@NotNull GameData data, int producerType) throws IOException {
        Game game = TwoUnitGameScenario.createGame(data, producerType, ScrUnitIds.ZERG_ZERGLING);
        UnitPool pool = game.getUnitSystem().requireUnitPool();
        Unit producer = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
        GameFrame frame = GameFrameScenario.createFrame(game, data);

        UnitPoolScenario.commitInitializedUnits(pool, TwoUnitGameScenario.TARGET_INDEX);
        frame.prepare(0, frame.getViewport(), INSTRUCTION_LIMIT);
        game.setFrame(frame);

        producer.setResearchType(ScrTechIds.NONE);
        producer.setUpgradeType(ScrUpgradeIds.NONE);

        for (int slot = 0; slot < Unit.BUILD_QUEUE_SLOTS; slot++) {
            producer.setBuildQueueUnitType(slot, ScrUnitIds.NONE);
        }

        return game;
    }

    /**
     * Creates the game of the cancel checks: a game of {@link #createResearchGame} whose completed Hatchery researches Burrowing.
     *
     * @param data the installed game data
     * @return the created game
     * @throws IOException if the tileset cannot be read
     */
    private static @NotNull Game createCancelGame(@NotNull GameData data) throws IOException {
        Game game = createResearchGame(data, ScrUnitIds.ZERG_HATCHERY);
        Unit hatchery = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);

        hatchery.setResearchType(ScrTechIds.BURROWING);
        game.getPlayerTable().requirePlayerTechnology().setResearching(TwoUnitGameScenario.PLAYER, ScrTechIds.BURROWING, true);

        return game;
    }

    /**
     * Asserts that a verdict gives the answer of another: the same reason, requirement and missing resource.
     *
     * @param expected the expected verdict
     * @param actual   the verdict to check
     */
    private static void assertSameAnswer(@NotNull ActionVerdict expected, @NotNull ActionVerdict actual) {
        Assertions.assertSame(expected.getReason(), actual.getReason());
        Assertions.assertSame(expected.findRequirement(), actual.findRequirement());
        Assertions.assertSame(expected.findResourceKind(), actual.findResourceKind());
    }


    @Test
    void start_research_should_give_the_preview_of_the_tech_command_the_verdict_of_its_execution() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = createResearchGame(data, ScrUnitIds.ZERG_HATCHERY);
            Unit hatchery = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            PlayerActions actions = game.getEngineGame().getPlayerActions();
            ActionRequest request = NativeCommandScenario.createRequest(game, TwoUnitGameScenario.PLAYER, ReplayCommandIds.TECH);
            ActionVerdict poorPreview = actions.checkResearch(request, hatchery, ScrTechs.BURROWING);

            Assertions.assertSame(ActionVerdict.Reason.MISSING_RESOURCE, poorPreview.getReason());
            Assertions.assertSame(ScrResources.MINERALS, poorPreview.findResourceKind());
            Assertions.assertEquals(ScrTechIds.NONE, hatchery.getResearchType());
            assertSameAnswer(poorPreview, actions.research(request, hatchery, ScrTechs.BURROWING));
            Assertions.assertEquals(ScrTechIds.NONE, hatchery.getResearchType());

            player.setMinerals(AMPLE_RESOURCES);
            player.setGas(AMPLE_RESOURCES);

            Assertions.assertSame(ActionVerdict.ALLOWED, actions.checkResearch(request, hatchery, ScrTechs.BURROWING));
            Assertions.assertEquals(ScrTechIds.NONE, hatchery.getResearchType());
            Assertions.assertEquals(AMPLE_RESOURCES, player.getMinerals());
            Assertions.assertSame(ActionVerdict.ALLOWED, actions.research(request, hatchery, ScrTechs.BURROWING));
            Assertions.assertEquals(ScrTechIds.BURROWING, hatchery.getResearchType());
            Assertions.assertEquals(AMPLE_RESOURCES - data.getTechTypes().getMineralCost(ScrTechIds.BURROWING), player.getMinerals());

            ActionVerdict researchingPreview = actions.checkResearch(request, hatchery, ScrTechs.BURROWING);

            Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT, researchingPreview.getReason());
            assertSameAnswer(researchingPreview, actions.research(request, hatchery, ScrTechs.BURROWING));
        }
    }

    @Test
    void start_upgrade_should_give_the_preview_of_the_upgrade_command_the_verdict_of_its_execution() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = createResearchGame(data, ScrUnitIds.ZERG_EVOLUTION_CHAMBER);
            Unit chamber = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            PlayerActions actions = game.getEngineGame().getPlayerActions();
            ActionRequest request = NativeCommandScenario.createRequest(game, TwoUnitGameScenario.PLAYER, ReplayCommandIds.UPGRADE);
            PlayerUpgrades upgrades = game.getPlayerTable().requirePlayerUpgrades();

            upgrades.setMaximumLevel(TwoUnitGameScenario.PLAYER, ScrUpgradeIds.ZERG_CARAPACE, MAXIMUM_UPGRADE_LEVEL);

            ActionVerdict poorPreview = actions.checkUpgrade(request, chamber, ScrUpgrades.ZERG_CARAPACE);

            Assertions.assertSame(ActionVerdict.Reason.MISSING_RESOURCE, poorPreview.getReason());
            assertSameAnswer(poorPreview, actions.upgrade(request, chamber, ScrUpgrades.ZERG_CARAPACE));
            Assertions.assertEquals(ScrUpgradeIds.NONE, chamber.getUpgradeType());

            player.setMinerals(AMPLE_RESOURCES);
            player.setGas(AMPLE_RESOURCES);

            Assertions.assertSame(ActionVerdict.ALLOWED, actions.checkUpgrade(request, chamber, ScrUpgrades.ZERG_CARAPACE));
            Assertions.assertEquals(ScrUpgradeIds.NONE, chamber.getUpgradeType());
            Assertions.assertSame(ActionVerdict.ALLOWED, actions.upgrade(request, chamber, ScrUpgrades.ZERG_CARAPACE));
            Assertions.assertEquals(ScrUpgradeIds.ZERG_CARAPACE, chamber.getUpgradeType());
            Assertions.assertEquals(AMPLE_RESOURCES - data.getUpgradeTypes().getMineralCost(ScrUpgradeIds.ZERG_CARAPACE), player.getMinerals());

            ActionVerdict upgradingPreview = actions.checkUpgrade(request, chamber, ScrUpgrades.ZERG_CARAPACE);

            Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT, upgradingPreview.getReason());
            assertSameAnswer(upgradingPreview, actions.upgrade(request, chamber, ScrUpgrades.ZERG_CARAPACE));
        }
    }

    @Test
    void cancel_research_should_cancel_only_the_research_kind_of_the_native_command() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = createCancelGame(data);
            Unit hatchery = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            PlayerActions actions = game.getEngineGame().getPlayerActions();
            ActionRequest cancelTech = NativeCommandScenario.createRequest(game, TwoUnitGameScenario.PLAYER, ReplayCommandIds.CANCEL_TECH);
            ActionRequest cancelUpgrade = NativeCommandScenario.createRequest(game, TwoUnitGameScenario.PLAYER, ReplayCommandIds.CANCEL_UPGRADE);

            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelResearch(cancelUpgrade.getPreview(), hatchery));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelResearch(cancelUpgrade, hatchery));
            Assertions.assertEquals(ScrTechIds.BURROWING, hatchery.getResearchType());

            hatchery.setStatus(hatchery.getStatus() & ~UnitStatusFlags.COMPLETED);

            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelResearch(cancelTech.getPreview(), hatchery));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelResearch(cancelTech, hatchery));
            Assertions.assertEquals(ScrTechIds.BURROWING, hatchery.getResearchType());

            hatchery.setStatus(hatchery.getStatus() | UnitStatusFlags.COMPLETED);

            Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelResearch(cancelTech.getPreview(), hatchery));
            Assertions.assertEquals(ScrTechIds.BURROWING, hatchery.getResearchType());
            Assertions.assertEquals(0, player.getMinerals());
            Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelResearch(cancelTech, hatchery));
            Assertions.assertEquals(ScrTechIds.NONE, hatchery.getResearchType());
            Assertions.assertFalse(game.getPlayerTable().requirePlayerTechnology().isResearching(TwoUnitGameScenario.PLAYER, ScrTechIds.BURROWING));
            Assertions.assertEquals(data.getTechTypes().getMineralCost(ScrTechIds.BURROWING), player.getMinerals());
            Assertions.assertEquals(data.getTechTypes().getGasCost(ScrTechIds.BURROWING), player.getGas());

            hatchery.setUpgradeType(ScrUpgradeIds.ZERG_CARAPACE);
            game.getPlayerTable().requirePlayerUpgrades().setLevel(TwoUnitGameScenario.PLAYER, ScrUpgradeIds.ZERG_CARAPACE, 1);
            game.requireGameData().getUpgrades().set(UpgradesDat.MINERAL_COST, ScrUpgradeIds.ZERG_CARAPACE, WRAPPING_COST);
            game.requireGameData().getUpgrades().set(UpgradesDat.MINERAL_COST_FACTOR, ScrUpgradeIds.ZERG_CARAPACE, WRAPPING_COST + 1);
            player.setMinerals(0);

            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelResearch(cancelTech.getPreview(), hatchery));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelResearch(cancelTech, hatchery));
            Assertions.assertEquals(ScrUpgradeIds.ZERG_CARAPACE, hatchery.getUpgradeType());
            Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelResearch(cancelUpgrade.getPreview(), hatchery));
            Assertions.assertEquals(ScrUpgradeIds.ZERG_CARAPACE, hatchery.getUpgradeType());
            Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelResearch(cancelUpgrade, hatchery));
            Assertions.assertEquals(ScrUpgradeIds.NONE, hatchery.getUpgradeType());
            Assertions.assertEquals(1, player.getMinerals(), "The refund is the low WORD of the cost.");
        }
    }

    @Test
    void cancel_research_should_refuse_another_player_and_cancel_whichever_runs_without_command() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = createCancelGame(data);
            Unit hatchery = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            PlayerActions actions = game.getEngineGame().getPlayerActions();
            ActionRequest otherRequest = NativeCommandScenario.createRequest(game, TwoUnitGameScenario.OTHER_PLAYER, ReplayCommandIds.CANCEL_TECH);
            ActionRequest request = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER));

            Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.cancelResearch(otherRequest, hatchery));
            Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelResearch(request.getPreview(), hatchery));
            Assertions.assertEquals(ScrTechIds.BURROWING, hatchery.getResearchType());
            Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelResearch(request, hatchery));
            Assertions.assertEquals(ScrTechIds.NONE, hatchery.getResearchType());
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelResearch(request, hatchery));
        }
    }

    @Test
    void set_research_remaining_time_should_change_only_a_running_research() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = createResearchGame(data, ScrUnitIds.ZERG_HATCHERY);
            Unit hatchery = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            ResearchSystem research = game.getEngineGame().getSystem(ResearchSystem.KEY);

            hatchery.setUpgradeResearchTime(REMAINING_TIME);
            research.setResearchRemainingTime(hatchery, CHANGED_REMAINING_TIME);

            Assertions.assertEquals(REMAINING_TIME, hatchery.getUpgradeResearchTime(), "a producer that researches nothing");

            hatchery.setResearchType(ScrTechIds.BURROWING);
            research.setResearchRemainingTime(hatchery, CHANGED_REMAINING_TIME);

            Assertions.assertEquals(CHANGED_REMAINING_TIME, research.getResearchRemainingTime(hatchery));
            Assertions.assertThrows(IllegalArgumentException.class, () -> research.setResearchRemainingTime(hatchery, -1));
            Assertions.assertThrows(IllegalArgumentException.class, () -> research.setResearchRemainingTime(hatchery, REMAINING_TIME_ABOVE_WORD));
            Assertions.assertEquals(CHANGED_REMAINING_TIME, hatchery.getUpgradeResearchTime());
        }
    }
}
