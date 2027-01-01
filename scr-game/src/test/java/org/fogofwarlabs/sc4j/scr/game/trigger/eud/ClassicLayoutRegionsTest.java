package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.game.presentation.HostStatusTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.StatusFunction;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;

/**
 * Checks the classic regions that depend on the memory layout of a game: the wireframe buffers and the status panel table.
 */
@RequiresInstallation
final class ClassicLayoutRegionsTest {
    private static final @NotNull String @NotNull [] WIREFRAME_FILES = {
            "unit/wirefram/wirefram.grp", "unit/wirefram/grpwire.grp", "unit/wirefram/tranwire.grp"
    };
    private static final int @NotNull [] WIREFRAME_BUFFERS = {0x190913E0, 0x190DC2C0, 0x190E8110};
    /**
     * The fourth DWORD of each wireframe buffer in {@link MemoryLayout#X86}, which lies in the first two frame entries.
     */
    private static final int @NotNull [] WIREFRAME_FRAME_DWORDS = {0x02070000, 0x01030000, 0x01030000};
    private static final int FRAME_DWORD_OFFSET = 0xC;
    /**
     * The file offsets of the data offset in the first frame entry and of the second frame entry of a GRP with 8-byte entries.
     */
    private static final int FIRST_DATA_OFFSET = 0xA;
    private static final int SECOND_ENTRY = 0xE;
    /**
     * The bytes that the 64-bit data offset adds to a frame entry.
     */
    private static final int ENTRY_GROWTH = 4;

    private static final int STATUS_TABLE = 0x5193A0;
    private static final int MARINE_CHECK = STATUS_TABLE + 4;
    private static final int MARINE_DRAW = STATUS_TABLE + 8;
    private static final int UNIT_CHECK_FUNCTION = 0x424980;
    private static final int UNIT_DRAW_FUNCTION = 0x426F50;
    private static final int WRITTEN_ID = 7;

    private static @NotNull GameData loadGameData(@NotNull MemoryLayout layout) throws IOException {
        return GameData.load(CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute()), layout);
    }

    private static @NotNull Game startGame(@NotNull GameData gameData) throws IOException {
        return RunningGameScenario.startClientReplay(gameData, GameTestResources.REPLAY_UMS_LOST_TEMPLE).getGame();
    }


    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void wireframe_buffers_should_hold_the_frame_table_of_the_layout(@NotNull MemoryLayout layout) throws IOException {
        try (GameData gameData = loadGameData(layout)) {
            ClassicAddressSpace space = ClassicAddressSpace.create(startGame(gameData));

            for (int index = 0; index < WIREFRAME_BUFFERS.length; index++) {
                byte[] file = gameData.readInstalledFile(WIREFRAME_FILES[index]);
                int buffer = WIREFRAME_BUFFERS[index];
                int growth = layout == MemoryLayout.X86 ? 0 : ENTRY_GROWTH;
                int frames = LittleEndianUtils.readUnsigned16(file, 0);

                Assertions.assertEquals(LittleEndianUtils.readInt32(file, 0), space.readDword(buffer));
                Assertions.assertEquals(LittleEndianUtils.readInt32(file, FIRST_DATA_OFFSET) + frames * growth,
                                        space.readDword(buffer + FIRST_DATA_OFFSET));
                Assertions.assertEquals(LittleEndianUtils.readInt32(file, SECOND_ENTRY), space.readDword(buffer + SECOND_ENTRY + growth));

                if (layout == MemoryLayout.X86) {
                    Assertions.assertEquals(WIREFRAME_FRAME_DWORDS[index], space.readDword(buffer + FRAME_DWORD_OFFSET));
                    Assertions.assertEquals(LittleEndianUtils.readInt32(file, file.length - Integer.BYTES),
                                            space.readDword(buffer + file.length - Integer.BYTES));
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(MemoryLayout.class)
    void status_table_should_reach_the_table_of_the_game_only_in_x86(@NotNull MemoryLayout layout) throws IOException {
        boolean connected = layout == MemoryLayout.X86;

        try (GameData gameData = loadGameData(layout)) {
            Game game = startGame(gameData);
            HostStatusTable table = game.getGameContext().getHostStatusTable();
            ScrTriggerContext triggers = game.getTriggerContext();

            Assertions.assertNotNull(triggers);

            // The game has no address space yet, so this snapshot does not hold the table.
            Assertions.assertNull(triggers.findAddressSpace());

            StateSnapshot start = StateSnapshot.capture(game.getEngineGame());
            ClassicAddressSpace space = triggers.requireAddressSpace();

            Assertions.assertEquals(connected ? UNIT_CHECK_FUNCTION : 0, space.readDword(MARINE_CHECK));
            Assertions.assertEquals(connected ? UNIT_DRAW_FUNCTION : 0, space.readDword(MARINE_DRAW));

            space.writeDword(STATUS_TABLE, WRITTEN_ID);
            space.writeDword(MARINE_DRAW, 0);

            StatusFunction written = connected ? StatusFunction.NONE : StatusFunction.DRAW_UNIT;

            Assertions.assertEquals(WRITTEN_ID, space.readDword(STATUS_TABLE));
            Assertions.assertEquals(connected ? WRITTEN_ID : 0, table.getUnitId(ScrUnitIds.TERRAN_MARINE));
            Assertions.assertEquals(written, table.getDrawFunction(ScrUnitIds.TERRAN_MARINE));

            byte[] row = new byte[Integer.BYTES];

            Assertions.assertEquals(row.length, game.getMemoryView().read(STATUS_TABLE, row, 0, row.length));
            Assertions.assertEquals(WRITTEN_ID, LittleEndianUtils.readInt32(row, 0));

            StateSnapshot changed = StateSnapshot.capture(game.getEngineGame());

            start.restore(game.getEngineGame());

            Assertions.assertEquals(0, table.getUnitId(ScrUnitIds.TERRAN_MARINE));
            Assertions.assertEquals(StatusFunction.DRAW_UNIT, table.getDrawFunction(ScrUnitIds.TERRAN_MARINE));

            changed.restore(game.getEngineGame());

            Assertions.assertEquals(WRITTEN_ID, triggers.requireAddressSpace().readDword(STATUS_TABLE));
            Assertions.assertEquals(connected ? WRITTEN_ID : 0, table.getUnitId(ScrUnitIds.TERRAN_MARINE));
            Assertions.assertEquals(written, table.getDrawFunction(ScrUnitIds.TERRAN_MARINE));
        }
    }
}
