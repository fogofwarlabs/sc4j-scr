package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.ResourceAmountChangedEvent;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.scr.content.ScrCapacityKinds;
import org.fogofwarlabs.sc4j.scr.content.ScrRaces;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.ability.TwoUnitGameScenario;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks the engine {@link EconomySystem} view of the SC:R economy: the supply cap as the capacity limit and the amount changes the player stores
 * announce, after both amounts of a cost are written.
 */
final class ScrEconomySystemTest {
    /**
     * The player slot of the amount scenario.
     */
    private static final int SLOT = 3;
    /**
     * The minerals the amount scenario sets.
     */
    private static final int MINERALS = 50;
    /**
     * The gas the amount scenario sets.
     */
    private static final int GAS = 25;

    /**
     * The half-supply the scenario's Zerg units provide.
     */
    private static final int SUPPLY_PROVIDED = 30;
    /**
     * The half-supply cap the scenario sets.
     */
    private static final int SUPPLY_CAP = 20;

    /**
     * Creates an SC:R game on a one-tile map with the given listeners.
     */
    private static @NotNull Game createGame(@NotNull EventListenerFactory listeners) {
        GameDefinition.Builder definition = Game.register(new GameDefinition.Builder());
        GameSetup setup = GameSetup.of(null, new GameMap(1, 1, 0, new int[1]), 0);

        definition.addEventListeners(listeners);

        return org.fogofwarlabs.sc4j.engine.game.Game.create(definition.build(), setup.createEngineSetup()).getSystem(Game.SYSTEM_KEY);
    }

    @Test
    void amount_writes_on_every_path_should_announce_each_change_once() {
        List<String> heard = new ArrayList<>();
        Game game = createGame((context, events) -> events.addListener(ResourceAmountChangedEvent.TYPE, event -> heard.add(
                event.getPlayer().getIndex() + " " + event.getResourceKind().getId().getName() + " " + event.getPreviousAmount() + " -> " +
                event.getAmount()
        )));
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();
        Player player = new Player(SLOT, SLOT, PlayerTypes.HUMAN, 0, 0);

        game.getPlayerTable().setPlayer(SLOT, player);
        engineGame.getSystem(EconomySystem.KEY).setAmount(engineGame.getPlayer(SLOT), ScrResources.MINERALS, MINERALS);
        player.setGas(GAS);
        player.setGas(GAS);

        game.getPlayerTable().setPlayer(SLOT, new Player(SLOT, SLOT, PlayerTypes.HUMAN, 0, 0));
        player.setMinerals(0);

        Assertions.assertEquals(List.of(SLOT + " " + ScrResources.MINERALS.getId().getName() + " 0 -> " + MINERALS,
                                        SLOT + " " + ScrResources.GAS.getId().getName() + " 0 -> " + GAS), heard);
    }

    @Test
    void spend_and_refund_should_write_both_amounts_before_the_first_announcement() {
        List<Integer> gasAmounts = new ArrayList<>();
        Game game = createGame((context, events) -> events.addListener(ResourceAmountChangedEvent.TYPE, event -> {
            if (event.getResourceKind() == ScrResources.MINERALS) {
                gasAmounts.add(context.require(EconomySystem.KEY).getAmount(event.getPlayer(), ScrResources.GAS));
            }
        }));
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();
        EconomySystem economy = engineGame.getSystem(EconomySystem.KEY);
        Player player = new Player(SLOT, SLOT, PlayerTypes.HUMAN, 0, 0);
        ResourceCost cost = new ResourceCost.Builder().add(ScrResources.MINERALS, MINERALS).add(ScrResources.GAS, GAS).build();

        game.getPlayerTable().setPlayer(SLOT, player);
        player.setGas(GAS);
        player.setMinerals(MINERALS);
        gasAmounts.clear();

        Assertions.assertTrue(economy.spend(engineGame.getPlayer(SLOT), cost));

        economy.refund(engineGame.getPlayer(SLOT), cost);

        Assertions.assertEquals(List.of(0, GAS), gasAmounts, "the listener of the minerals reads the gas already changed");
    }

    @Test
    @RequiresInstallation
    void capacity_limit_should_be_the_supply_cap_and_bound_the_provided_supply() throws IOException {
        try (GameData data = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_OVERLORD);
            org.fogofwarlabs.sc4j.engine.game.Game engineGame = game.getEngineGame();
            org.fogofwarlabs.sc4j.engine.player.Player player = engineGame.getPlayer(TwoUnitGameScenario.PLAYER);
            EconomySystem economy = engineGame.getSystem(EconomySystem.KEY);
            UnitAccounting accounting = game.getPlayerTable().requireUnitAccounting();

            economy.addCapacityProvided(player, ScrCapacityKinds.SUPPLY, ScrRaces.ZERG, SUPPLY_PROVIDED);
            economy.setCapacityLimit(player, ScrCapacityKinds.SUPPLY, ScrRaces.ZERG, SUPPLY_CAP);

            Assertions.assertEquals(SUPPLY_CAP, accounting.getSupplyCap(TwoUnitGameScenario.PLAYER));
            Assertions.assertEquals(SUPPLY_CAP, economy.getCapacityLimit(player, ScrCapacityKinds.SUPPLY, ScrRaces.ZERG));
            Assertions.assertEquals(SUPPLY_CAP, economy.getCapacityProvided(player, ScrCapacityKinds.SUPPLY, ScrRaces.ZERG));

            economy.setCapacityLimit(player, ScrCapacityKinds.SUPPLY, ScrRaces.ZERG, EconomySystem.NO_CAPACITY_LIMIT);

            Assertions.assertEquals(EconomySystem.NO_CAPACITY_LIMIT, economy.getCapacityLimit(player, ScrCapacityKinds.SUPPLY, ScrRaces.ZERG));
            Assertions.assertEquals(SUPPLY_PROVIDED, economy.getCapacityProvided(player, ScrCapacityKinds.SUPPLY, ScrRaces.ZERG));

            economy.setCapacityLimit(player, ScrCapacityKinds.SUPPLY, null, SUPPLY_CAP);

            Assertions.assertEquals(EconomySystem.NO_CAPACITY_LIMIT, economy.getCapacityLimit(player, ScrCapacityKinds.SUPPLY, null));
            Assertions.assertThrows(IllegalArgumentException.class, () -> economy.setCapacityLimit(player, ScrCapacityKinds.SUPPLY, ScrRaces.ZERG, -1));
        }
    }
}
