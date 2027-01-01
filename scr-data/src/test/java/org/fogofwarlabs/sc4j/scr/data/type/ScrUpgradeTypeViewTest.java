package org.fogofwarlabs.sc4j.scr.data.type;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.dat.DatTable;
import org.fogofwarlabs.sc4j.scr.data.format.dat.UpgradesDat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that every {@link ScrUpgradeTypeView} getter returns the upgrades.dat column read of its id, inside the column and past it.
 * <p>
 * The upgrades.dat memory layout is the contract: an id past a column has no bound check, so it reads the bytes that follow the column in the DAT
 * memory.
 */
final class ScrUpgradeTypeViewTest {
    private static final @NotNull String FILE_NAME = "upgrades.dat";
    private static final int UPGRADE = 7;

    @Test
    void getters_match_name_lookup_on_generated_content() throws Exception {
        ColumnGetterAssert.assertGeneratedTables(FILE_NAME,
                                                 UpgradesDat::createSchema, UpgradesDat::createTypeTable,
                                                 UpgradesDat.class, ScrUpgradeTypeView.class);
    }

    @RequiresInstallation
    @Test
    void getters_match_name_lookup_on_installed_content() throws Exception {
        ColumnGetterAssert.assertInstalledTable(FILE_NAME,
                                                UpgradesDat::createSchema, UpgradesDat::createTypeTable,
                                                UpgradesDat.class, ScrUpgradeTypeView.class);
    }

    @Test
    void cost_of_a_level_is_the_low_word_of_the_added_costs() throws IOException {
        DatTable data = UpgradesDat.createSchema().parse(new byte[UpgradesDat.createSchema().getExpectedSize()]);
        ScrUpgradeTypeView upgrades = UpgradesDat.createTypeTable(data);

        data.set(UpgradesDat.MINERAL_COST, UPGRADE, 100);
        data.set(UpgradesDat.MINERAL_COST_FACTOR, UPGRADE, 0x8000);
        data.set(UpgradesDat.GAS_COST, UPGRADE, 0xFFFF);
        data.set(UpgradesDat.GAS_COST_FACTOR, UPGRADE, 3);

        Assertions.assertEquals(100, upgrades.getMineralCost(UPGRADE, 0));
        Assertions.assertEquals(0x8000 + 100, upgrades.getMineralCost(UPGRADE, 1));
        Assertions.assertEquals(100, upgrades.getMineralCost(UPGRADE, 2));
        Assertions.assertEquals(5, upgrades.getGasCost(UPGRADE, 2));
    }
}
