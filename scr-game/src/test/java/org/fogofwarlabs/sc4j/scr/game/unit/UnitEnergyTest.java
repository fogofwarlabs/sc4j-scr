package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.dat.DatTable;
import org.fogofwarlabs.sc4j.scr.data.format.dat.TechdataDat;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the energy cost of technologies and orders.
 */
@RequiresInstallation
final class UnitEnergyTest {
    /**
     * A {@code techdata.dat} energy whose cost with eight fractional bits does not fit a WORD, and the WORD left of it.
     */
    private static final int LARGE_ENERGY = 300;
    private static final int LARGE_ENERGY_COST = 0x2C00;

    private static @Nullable GameData gameData;

    @BeforeAll
    static void loadGameData() throws IOException {
        gameData = GameData.loadFrom(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
    }

    @AfterAll
    static void closeGameData() {
        if (gameData != null) {
            gameData.close();
        }
    }


    @Test
    void get_order_cost_should_return_order_technology_energy_shifted_by_eight() {
        Assertions.assertNotNull(gameData);

        Assertions.assertEquals(100 << 8, UnitEnergy.getOrderCost(gameData, ScrOrderIds.CAST_LOCKDOWN), "Lockdown");
        Assertions.assertEquals(75 << 8, UnitEnergy.getOrderCost(gameData, ScrOrderIds.CAST_PSIONIC_STORM), "Psionic Storm");
        Assertions.assertEquals(100 << 8, UnitEnergy.getOrderCost(gameData, ScrOrderIds.CAST_MAELSTROM), "Maelstrom");
        Assertions.assertEquals(150 << 8, UnitEnergy.getOrderCost(gameData, ScrOrderIds.CAST_MIND_CONTROL), "Mind Control");
        Assertions.assertEquals(0, UnitEnergy.getOrderCost(gameData, ScrOrderIds.ATTACK_UNIT), "an attack order has no technology");
    }

    @Test
    void get_technology_cost_should_keep_the_low_word_and_cost_nothing_past_the_technologies() {
        Assertions.assertNotNull(gameData);

        DatTable technologies = gameData.getTechdata();
        int energy = technologies.get(TechdataDat.ENERGY_COST, ScrTechIds.LOCKDOWN);

        technologies.set(TechdataDat.ENERGY_COST, ScrTechIds.LOCKDOWN, LARGE_ENERGY);

        try {
            Assertions.assertEquals(LARGE_ENERGY_COST, UnitEnergy.getTechnologyCost(gameData, ScrTechIds.LOCKDOWN));
            Assertions.assertEquals(LARGE_ENERGY_COST, UnitEnergy.getOrderCost(gameData, ScrOrderIds.CAST_LOCKDOWN));
        } finally {
            technologies.set(TechdataDat.ENERGY_COST, ScrTechIds.LOCKDOWN, energy);
        }

        Assertions.assertEquals(0, UnitEnergy.getTechnologyCost(gameData, ScrTechIds.NONE));
        Assertions.assertEquals(0, UnitEnergy.getTechnologyCost(gameData, ScrTechIds.NONE + 1));
    }
}
