package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.ReplaySessionScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.GameStructureView;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies that memory reads through {@link Game#getMemoryView()} before every tick, and a read of every region every {@value #SEARCH_INTERVAL}
 * ticks, do not change the shared or the full state hash of any tick of a replay.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class ReplayMemoryReadTest {
    private static final int TICK_LIMIT = 300;
    /**
     * The number of ticks between two reads of every region.
     */
    private static final int SEARCH_INTERVAL = 10;

    private static final long ADDRESS_END = 0x1_0000_0000L;
    private static final int FRAME_COUNTER = ClassicAddressSpace.GAME_DATA_ADDRESS + GameStructureView.FRAME_OFFSET;

    /**
     * A pattern that does not occur in the memory of a game. A search for it reads every region.
     */
    private static final byte @NotNull [] ABSENT_PATTERN = "no memory of a game holds this text".getBytes(StandardCharsets.US_ASCII);

    /**
     * Plays a replay without and with memory reads before the hashes of every tick and compares the hashes.
     *
     * @param resources the installation resources
     * @param replay    the replay resource name
     * @return for each tick whether the game had its own EUD address space
     * @throws IOException if the replay cannot be read
     */
    private static @NotNull List<@NotNull Boolean> checkReplay(@NotNull InstallationTestResources resources,
                                                               @NotNull String replay) throws IOException {
        byte[] contents = Files.readAllBytes(GameTestResources.getPath(replay));
        List<Boolean> ownSpaces = new ArrayList<>();
        ReplaySessionScenario.StraightHashes plain = ReplaySessionScenario.playStraight(resources.getGameData(), contents, TICK_LIMIT);
        ReplaySessionScenario.StraightHashes read = ReplaySessionScenario.playStraight(resources.getGameData(), contents, TICK_LIMIT, game -> {
            ScrTriggerContext triggers = game.getTriggerContext();

            Assertions.assertNotNull(triggers);

            readMemory(game, ownSpaces.size() % SEARCH_INTERVAL == 0);
            ownSpaces.add(triggers.findAddressSpace() != null);
        });

        Assertions.assertEquals(TICK_LIMIT, plain.getSharedHashes().size());
        Assertions.assertEquals(plain.getSharedHashes(), read.getSharedHashes());
        Assertions.assertEquals(plain.getFullHashes(), read.getFullHashes());

        return ownSpaces;
    }

    private static void readMemory(@NotNull Game game, boolean everyRegion) {
        ClassicMemoryReader view = game.getMemoryView();
        byte[] frame = new byte[Integer.BYTES];

        Assertions.assertEquals(frame.length, view.read(FRAME_COUNTER, frame, 0, frame.length));
        Assertions.assertEquals(game.getCurrentFrame(), ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN).getInt());
        Assertions.assertNull(view.findRefusal(FRAME_COUNTER));

        if (everyRegion) {
            Assertions.assertEquals(-1, view.find(ABSENT_PATTERN, 0, ADDRESS_END));
        }
    }


    @Test
    void reads_leave_the_state_hashes_of_a_replay_without_eud_triggers_unchanged(@NotNull InstallationTestResources resources) throws IOException {
        List<Boolean> ownSpaces = checkReplay(resources, GameTestResources.REPLAY_PVP_FORTRESS);

        Assertions.assertFalse(ownSpaces.contains(true), "the game creates no EUD address space of its own");
    }

    @Test
    void reads_leave_the_state_hashes_of_an_eud_replay_unchanged(@NotNull InstallationTestResources resources) throws IOException {
        List<Boolean> ownSpaces = checkReplay(resources, GameTestResources.REPLAY_EUD_WORM_GROWING);

        Assertions.assertFalse(ownSpaces.getFirst(), "the first tick is read before the first trigger pass");
        Assertions.assertTrue(ownSpaces.getLast(), "the triggers create the game's EUD address space");
    }
}
