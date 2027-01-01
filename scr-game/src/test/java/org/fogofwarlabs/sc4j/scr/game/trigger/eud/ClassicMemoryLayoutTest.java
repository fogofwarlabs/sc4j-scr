package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUnitCounts;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerLocation;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Verifies that the memory view of a game ({@link Game#getMemoryView()}) serves the state of the game at the addresses that
 * {@code docs/control-memory.md} documents. The addresses are literals, so a moved region fails the test.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ClassicMemoryLayoutTest {
    private static final int PLAYER = 1;
    private static final int UNIT_TYPE = 37;
    private static final int TERRAN_SUPPLY = PlayerTable.PLAYER_SLOTS;
    private static final int PROTOSS_SUPPLY = 2 * PlayerTable.PLAYER_SLOTS;

    private static final int UNIT_TABLE = 0x59CCA8;
    private static final int UNIT_ENTRY_SIZE = 336;
    /**
     * The offsets of the DWORDs of a unit entry whose read is an EUD failure.
     */
    private static final int @NotNull [] REFUSED_UNIT_FIELDS = {
            0x74, 0x78, 0x88, 0xB0, 0xB4, 0xB8, 0xBC, 0xF0, 0xF4, 0x100, 0x108, 0x10C, 0x130, 0x134, 0x138, 0x13C, 0x140, 0x144,
            0x148
    };
    /**
     * The documented regions whose values the tests do not compare: the address and the size in bytes.
     */
    private static final int @NotNull [] @NotNull [] SERVED_REGIONS = {
            {0x57EEE0, 12 * 36}, {0x57F1EC, 12 * 4}, {0x58D634, 12 * 12}, {0x58D720, 8 * 4}, {0x6284B8, 12 * 4}, {0x6284E8, 8 * 12 * 4},
            {0x640B58, 1}, {0x640B60, 13 * 218}
    };

    private static @NotNull Game startGame(@NotNull InstallationTestResources resources) throws IOException {
        return RunningGameScenario.startClientReplay(resources.getGameData(), GameTestResources.REPLAY_PVP_FORTRESS).getGame();
    }

    private static @NotNull ByteBuffer read(@NotNull Game game, int address, int size) {
        byte[] bytes = new byte[size];

        Assertions.assertEquals(size, game.getMemoryView().read(address, bytes, 0, size), () -> String.format("0x%08X", address));

        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int readByte(@NotNull Game game, int address) {
        return Byte.toUnsignedInt(read(game, address, Byte.BYTES).get());
    }

    private static int readWord(@NotNull Game game, int address) {
        return Short.toUnsignedInt(read(game, address, Short.BYTES).getShort());
    }

    private static int readDword(@NotNull Game game, int address) {
        return read(game, address, Integer.BYTES).getInt();
    }

    private static int readPlayerDword(@NotNull Game game, int address) {
        return readDword(game, address + PLAYER * Integer.BYTES);
    }

    private static int readUnitTypeCount(@NotNull Game game, int address) {
        return readDword(game, address + (UNIT_TYPE * PlayerTable.PLAYER_SLOTS + PLAYER) * Integer.BYTES);
    }

    private static @NotNull UnitPool requireUnits(@NotNull Game game) {
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        return pool;
    }


    @Test
    void the_player_values_are_at_the_documented_addresses(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startGame(resources);
        Player player = game.getPlayerTable().getPlayer(PLAYER);

        Assertions.assertNotNull(player);

        player.setMinerals(1001);
        player.setGas(1002);
        player.setGatheredGas(1003);
        player.setGatheredMinerals(1004);
        player.setVictoryState(Player.VICTORY_STATE_VICTORY);

        Assertions.assertEquals(1001, readPlayerDword(game, 0x57F0F0));
        Assertions.assertEquals(1002, readPlayerDword(game, 0x57F120));
        Assertions.assertEquals(1003, readPlayerDword(game, 0x57F150));
        Assertions.assertEquals(1004, readPlayerDword(game, 0x57F180));
        Assertions.assertEquals(player.getType(), readByte(game, 0x57F1B4 + PLAYER));
        Assertions.assertEquals(player.getRace(), readByte(game, 0x57F1C0 + PLAYER));
        Assertions.assertEquals(player.getColor(), readPlayerDword(game, 0x57F21C));
        Assertions.assertEquals(Player.VICTORY_STATE_VICTORY, readByte(game, 0x58D700 + PLAYER));

        game.getPlayerTable().getPlayerTechnology().setResearched(PLAYER, 3, true);
        game.getPlayerTable().getPlayerTechnology().setResearched(PLAYER, 25, true);
        game.getPlayerTable().getPlayerUpgrades().setLevel(PLAYER, 5, 2);
        game.getPlayerTable().getPlayerUpgrades().setLevel(PLAYER, 47, 1);

        Assertions.assertEquals(1, readByte(game, 0x58CF44 + PLAYER * 24 + 3));
        Assertions.assertEquals(1, readByte(game, 0x58F140 + PLAYER * 20 + 25 - 24));
        Assertions.assertEquals(2, readByte(game, 0x58D2B0 + PLAYER * 46 + 5));
        Assertions.assertEquals(1, readByte(game, 0x58F32C + PLAYER * 15 + 47 - 46));
    }

    @Test
    void the_player_counters_are_at_the_documented_addresses(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startGame(resources);
        UnitAccounting accounting = game.getPlayerTable().getUnitAccounting();

        Assertions.assertNotNull(accounting);

        int counter = UNIT_TYPE * PlayerTable.PLAYER_SLOTS + PLAYER;
        PlayerUnitCounts deaths = accounting.getScores().getDeathTable();
        PlayerUnitCounts kills = accounting.getScores().getKillTable();

        deaths.setByNativeIndex(counter, 11);
        kills.setByNativeIndex(counter, 12);
        accounting.getScores().setCustomScore(PLAYER, 13);
        accounting.setSupplyCap(PLAYER, 14);
        accounting.setSupplyCap(TERRAN_SUPPLY + PLAYER, 15);
        accounting.setSupplyCap(PROTOSS_SUPPLY + PLAYER, 16);

        Assertions.assertEquals(11, readUnitTypeCount(game, 0x58A364));
        Assertions.assertEquals(12, readUnitTypeCount(game, 0x5878A4));
        Assertions.assertEquals(13, readPlayerDword(game, 0x5822F4));
        Assertions.assertEquals(14, readPlayerDword(game, 0x5821A4));
        Assertions.assertEquals(15, readPlayerDword(game, 0x582234));
        Assertions.assertEquals(16, readPlayerDword(game, 0x5822C4));

        for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
            Assertions.assertEquals(accounting.getSupplyProvided(player), readDword(game, 0x582144 + player * Integer.BYTES));
            Assertions.assertEquals(accounting.getSupplyUsed(player), readDword(game, 0x582174 + player * Integer.BYTES));
            Assertions.assertEquals(accounting.getSupplyProvided(TERRAN_SUPPLY + player), readDword(game, 0x5821D4 + player * Integer.BYTES));
            Assertions.assertEquals(accounting.getSupplyUsed(TERRAN_SUPPLY + player), readDword(game, 0x582204 + player * Integer.BYTES));
            Assertions.assertEquals(accounting.getSupplyProvided(PROTOSS_SUPPLY + player), readDword(game, 0x582264 + player * Integer.BYTES));
            Assertions.assertEquals(accounting.getSupplyUsed(PROTOSS_SUPPLY + player), readDword(game, 0x582294 + player * Integer.BYTES));

            for (int unitType = 0; unitType < 228; unitType++) {
                int offset = (unitType * PlayerTable.PLAYER_SLOTS + player) * Integer.BYTES;

                Assertions.assertEquals(accounting.getTypeCount(unitType, player), readDword(game, 0x582324 + offset));
                Assertions.assertEquals(accounting.getCompletedTypeCount(unitType, player), readDword(game, 0x584DE4 + offset));
            }
        }
    }

    @Test
    void the_game_and_trigger_values_are_at_the_documented_addresses(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startGame(resources);
        ScrTriggerContext triggers = game.getTriggerContext();

        Assertions.assertNotNull(triggers);

        triggers.setSwitch(33, true);
        triggers.modifyCountdownTimer(TriggerModifiers.SET_TO, 90);

        Assertions.assertEquals(triggers.getSessionPlayer(), readDword(game, 0x57F1B0));
        Assertions.assertEquals(game.getMap().getWidth(), readWord(game, 0x57F1D4));
        Assertions.assertEquals(game.getMap().getHeight(), readWord(game, 0x57F1D6));
        Assertions.assertEquals(game.getMap().getTileset(), readWord(game, 0x57F1DC));
        Assertions.assertEquals(game.getCurrentFrame(), readDword(game, 0x57F23C));
        Assertions.assertEquals(90, readDword(game, 0x58D6F4));
        Assertions.assertEquals(triggers.getElapsedClockTicks(), readDword(game, 0x58D6F8));
        Assertions.assertEquals(1 << 1, readDword(game, 0x58DC40 + Integer.BYTES));

        for (int index = 0; index < 255; index++) {
            TriggerLocation location = triggers.getLocation(index);
            ByteBuffer record = read(game, 0x58DC60 + index * 20, 20);

            Assertions.assertEquals(location.getLeft(), record.getInt(0));
            Assertions.assertEquals(location.getTop(), record.getInt(4));
            Assertions.assertEquals(location.getRight(), record.getInt(8));
            Assertions.assertEquals(location.getBottom(), record.getInt(12));
            Assertions.assertEquals(location.getStringIndex(), Short.toUnsignedInt(record.getShort(16)));
            Assertions.assertEquals(location.getElevationFlags(), Short.toUnsignedInt(record.getShort(18)));
        }
    }

    @Test
    void the_local_values_are_at_the_documented_addresses(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startGame(resources);
        LocalView view = game.getInterfaceLink().getLocalView();

        view.setView(320, 256, 77, 88);
        game.getInterfaceLink().getLocalKeyStates().setState(0x41, 0x80);
        game.getInterfaceLink().getLocalInterface().setMouseButtons(2);

        Assertions.assertEquals(320, readDword(game, 0x62848C));
        Assertions.assertEquals(256, readDword(game, 0x6284A8));
        Assertions.assertEquals(10, readWord(game, 0x57F1D0));
        Assertions.assertEquals(8, readWord(game, 0x57F1D2));
        Assertions.assertEquals(77, readDword(game, 0x6CDDC4));
        Assertions.assertEquals(88, readDword(game, 0x6CDDC8));
        Assertions.assertEquals(2, readWord(game, 0x6CDDC0));
        Assertions.assertEquals(0x80, readByte(game, 0x596A18 + 0x41));
    }

    @Test
    void the_units_are_at_the_documented_addresses(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startGame(resources);
        UnitPool pool = requireUnits(game);
        int address = readDword(game, 0x628430);
        int previous = 0;
        int units = 0;

        Assertions.assertEquals(pool.getAllocatedCount(), readDword(game, 0x6283F0));

        while (address != 0) {
            Unit unit = pool.getUnit((address - UNIT_TABLE) / UNIT_ENTRY_SIZE + 1);

            Assertions.assertEquals(previous, readDword(game, address));
            Assertions.assertEquals(unit.getHitPoints(), readDword(game, address + 0x08));
            Assertions.assertEquals(unit.getPositionX(), readWord(game, address + 0x28));
            Assertions.assertEquals(unit.getPositionY(), readWord(game, address + 0x2A));
            Assertions.assertEquals(unit.getOwnerIndex(), readByte(game, address + 0x4C));
            Assertions.assertEquals(unit.getPrimaryOrder(), readByte(game, address + 0x4D));
            Assertions.assertEquals(unit.getShieldPoints(), readDword(game, address + 0x60));
            Assertions.assertEquals(unit.getUnitId(), readWord(game, address + 0x64));
            Assertions.assertEquals(unit.getFirstBuildQueueType(), readWord(game, address + 0x98));
            Assertions.assertEquals(unit.getEnergy(), readWord(game, address + 0xA2));
            Assertions.assertEquals(unit.getRemainingBuildTime(), readWord(game, address + 0xAC));
            Assertions.assertEquals(unit.getStatus(), readDword(game, address + 0xDC));

            previous = address;
            address  = readDword(game, address + 0x04);
            units++;
        }

        Assertions.assertTrue(units > 0);

        for (int owner = 0; owner < PlayerTable.PLAYER_SLOTS; owner++) {
            int first = pool.getFirstOwnerIndex(owner);

            Assertions.assertEquals(first == 0 ? 0 : UNIT_TABLE + (first - 1) * UNIT_ENTRY_SIZE, readDword(game, 0x6283F8 + owner * Integer.BYTES));
        }
    }

    @Test
    void find_refusal_should_return_an_eud_failure_for_the_documented_unit_fields_only(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startGame(resources);
        ClassicMemoryReader view = game.getMemoryView();
        int address = readDword(game, 0x628430);

        for (int field = 0; field < UNIT_ENTRY_SIZE; field += Integer.BYTES) {
            int offset = field;
            boolean refused = Arrays.stream(REFUSED_UNIT_FIELDS).anyMatch(refusedField -> refusedField == offset);

            Assertions.assertEquals(refused ? ClassicMemoryRefusal.EUD_FAILURE : null,
                                    view.findRefusal(address + field),
                                    () -> String.format("0x%X", offset));
        }
    }

    @Test
    void the_other_documented_regions_can_be_read(@NotNull InstallationTestResources resources) throws IOException {
        Game game = startGame(resources);

        for (int[] region : SERVED_REGIONS) {
            Assertions.assertEquals(region[1], read(game, region[0], region[1]).remaining());
        }
    }
}
