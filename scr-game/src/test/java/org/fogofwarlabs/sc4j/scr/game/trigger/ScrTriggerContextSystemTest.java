package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SnapshotRoundTripScenario;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicStormArchives;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStatTextRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;
import java.util.function.Function;

/**
 * Checks that the state snapshot of the trigger context system restores the trigger scheduling, the running records and the EUD emulation of a
 * running game to equal ticks.
 */
@RequiresInstallation
final class ScrTriggerContextSystemTest {
    private static final @NotNull Function<Game, ScrTriggerContextSystem> PART = game -> game.getEngineGame().getSystem(ScrTriggerContextSystem.KEY);

    /**
     * Addresses of regions with state of their own: an image entry, a stat_txt word, a code constant, the local player, a pointer DWORD and the
     * first free bullet head.
     */
    private static final int IMAGE_ENTRY = ClassicStorageRegion.IMAGE_TABLE + ClassicStorageRegion.IMAGE_ENTRY_SIZE;
    private static final int STAT_TEXT_WORD = ClassicStatTextRegion.BASE + 0x20;
    private static final int CODE_CONSTANT = 0x4A3898;
    private static final int LOCAL_PLAYER = 0x512684;
    private static final int OWNER_POINTER = 0x68C234;
    private static final int BULLET_FIRST_FREE = 0x64EED8;
    private static final int @NotNull [] WRITTEN_ADDRESSES = {
            IMAGE_ENTRY, STAT_TEXT_WORD, CODE_CONSTANT, LOCAL_PLAYER, OWNER_POINTER, BULLET_FIRST_FREE
    };

    /**
     * The iscript column of images.dat, a validated DAT array, and an iscript id past the valid ids, which the column keeps as a shadow.
     */
    private static final int IMAGES_ISCRIPT = 0x66EC48;
    private static final int INVALID_ISCRIPT = 0x19B;

    private static final int WRITTEN_VALUE = 0x5A5A5A5A;

    /**
     * Creates a {@link SnapshotRoundTripScenario.GameStarter} instance that starts the worm EUD replay as a client plays it back
     * ({@link RunningGameScenario#startClientReplay}).
     *
     * @param gameData the installed game data, which must stay open while the runtimes are used
     * @return the created {@link SnapshotRoundTripScenario.GameStarter} instance
     */
    private static @NotNull SnapshotRoundTripScenario.GameStarter createWormStarter(@NotNull GameData gameData) {
        return () -> RunningGameScenario.startClientReplay(gameData, GameTestResources.REPLAY_EUD_WORM_GROWING);
    }

    /**
     * Creates a {@link SnapshotRoundTripScenario.GameStarter} instance that starts the worm EUD replay and discards the running triggers of every
     * player with a classic trigger list, as a leave does, after it released the list first if asked, as a player result does. Without the
     * release, the nodes of the lists keep triggers the running triggers no longer hold.
     *
     * @param gameData the installed game data, which must stay open while the runtimes are used
     * @param release  whether the classic trigger lists are released before the running triggers are discarded
     * @return the created {@link SnapshotRoundTripScenario.GameStarter} instance
     */
    private static @NotNull SnapshotRoundTripScenario.GameStarter createDiscardingStarter(@NotNull GameData gameData, boolean release) {
        SnapshotRoundTripScenario.GameStarter worm = createWormStarter(gameData);

        return () -> {
            ReplayRuntime runtime = worm.start();
            ClassicAddressSpace space = requireAddressSpace(runtime);
            ClassicTriggerMirror mirror = requireMirror(runtime);
            ScrTriggerContext context = requireContext(runtime);

            for (int player = findTriggerList(mirror); player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
                if (mirror.isEmpty(player)) {
                    continue;
                }

                if (release) {
                    mirror.releaseList(player, space);
                }

                context.clearPlayerRecords(player);

                Assertions.assertEquals(release, mirror.isEmpty(player));
            }

            return runtime;
        };
    }

    /**
     * Drops the EUD address space and the classic trigger lists of a running EUD game, which the next use creates again.
     *
     * @param runtime the runtime of a running EUD game
     */
    private static void dropAddressSpace(@NotNull ReplayRuntime runtime) {
        ScrTriggerContext context = requireContext(runtime);

        requireAddressSpace(runtime);

        context.extendedDeathsOperations = null;
        context.triggerMirror            = null;
    }

    /**
     * @param mirror the trigger mirror of a running EUD game
     * @return the first player whose trigger list the mirror holds
     */
    private static int findTriggerList(@NotNull ClassicTriggerMirror mirror) {
        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            if (!mirror.isEmpty(player)) {
                return player;
            }
        }

        return Assertions.fail("The game has no trigger list.");
    }

    /**
     * Reads the bytes of every region of an address space as trigger conditions read them, each up to the first DWORD no region serves.
     *
     * @param space an address space
     * @return the bytes of each region by its base
     */
    private static @NotNull Map<Integer, byte[]> readRegions(@NotNull ClassicAddressSpace space) {
        Map<Integer, byte[]> regions = new TreeMap<>();

        for (ClassicRegion region : space.getRegions()) {
            byte[] bytes = new byte[region.getSize()];
            int count = space.readQuietly(region.getBase(), bytes, 0, bytes.length);

            regions.put(region.getBase(), Arrays.copyOf(bytes, count));
        }

        return regions;
    }

    /**
     * @param first  the bytes of the regions of one address space by their bases
     * @param second the bytes of the regions of another address space by their bases
     * @return the bases of the regions whose bytes differ, or that only one of the spaces holds
     */
    private static @NotNull Set<Integer> findDifferentRegions(@NotNull Map<Integer, byte[]> first, @NotNull Map<Integer, byte[]> second) {
        Set<Integer> bases = new TreeSet<>(first.keySet());

        bases.addAll(second.keySet());
        bases.removeIf(base -> first.containsKey(base) && second.containsKey(base) && Arrays.equals(first.get(base), second.get(base)));

        return bases;
    }

    /**
     * @param runtime the runtime of a running game
     * @return the trigger context of the game
     */
    private static @NotNull ScrTriggerContext requireContext(@NotNull ReplayRuntime runtime) {
        ScrTriggerContext context = runtime.getGame().getTriggerContext();

        Assertions.assertNotNull(context);

        return context;
    }

    /**
     * @param runtime the runtime of a running EUD game
     * @return the classic address space the trigger context of the game made
     */
    private static @NotNull ClassicAddressSpace requireAddressSpace(@NotNull ReplayRuntime runtime) {
        ScrTriggerContext context = requireContext(runtime);

        Assertions.assertNotEquals(0, context.getExtendedDeathsMode(), "The game runs EUD triggers.");

        return Assertions.assertInstanceOf(ClassicAddressSpace.class, context.extendedDeathsOperations, "The game made its address space.");
    }

    /**
     * @param runtime the runtime of a running EUD game
     * @return the classic trigger lists the trigger context of the game made with its address space
     */
    private static @NotNull ClassicTriggerMirror requireMirror(@NotNull ReplayRuntime runtime) {
        requireAddressSpace(runtime);

        ClassicTriggerMirror mirror = requireContext(runtime).triggerMirror;

        Assertions.assertNotNull(mirror);

        return mirror;
    }


    @Test
    void read_snapshot_should_restore_equal_state_and_ticks() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            SnapshotRoundTripScenario.checkRoundTrip(gameData, PART, SnapshotRoundTripScenario.copyFromLaterGame(gameData, PART));
        }
    }

    @Test
    void read_snapshot_should_restore_the_eud_emulation_of_a_later_game() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            SnapshotRoundTripScenario.GameStarter starter = createWormStarter(gameData);
            SnapshotRoundTripScenario.Change later = SnapshotRoundTripScenario.copyFromLaterGame(starter, PART);

            SnapshotRoundTripScenario.checkRoundTrip(starter, PART, runtime -> {
                requireAddressSpace(runtime);
                later.apply(runtime);
            });
        }
    }

    @Test
    void read_snapshot_should_restore_written_eud_storage_and_released_trigger_lists() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            SnapshotRoundTripScenario.checkRoundTrip(createWormStarter(gameData), PART, runtime -> {
                ClassicAddressSpace space = requireAddressSpace(runtime);
                ClassicTriggerMirror mirror = requireMirror(runtime);

                for (int address : WRITTEN_ADDRESSES) {
                    space.writeDword(address, WRITTEN_VALUE);
                }

                space.writeDword(IMAGES_ISCRIPT, INVALID_ISCRIPT);

                for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
                    if (!mirror.isEmpty(player)) {
                        mirror.releaseList(player, space);
                    }
                }
            });
        }
    }

    @Test
    void read_snapshot_should_restore_trigger_nodes_whose_running_triggers_were_discarded() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            SnapshotRoundTripScenario.GameStarter starter = createDiscardingStarter(gameData, false);

            SnapshotRoundTripScenario.checkRoundTrip(starter, PART, SnapshotRoundTripScenario.copyFromLaterGame(starter, PART));
        }
    }

    @Test
    void read_snapshot_should_give_every_eud_address_the_bytes_of_the_written_game() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            SnapshotRoundTripScenario.GameStarter starter = createWormStarter(gameData);

            // Both games stamp the unit finder query markers from the same search count.
            gameData.getUnitFinderSearchCounter().setValue(0);

            ReplayRuntime source = starter.start();

            gameData.getUnitFinderSearchCounter().setValue(0);

            ReplayRuntime target = starter.start();
            ClassicAddressSpace written = requireAddressSpace(source);
            ClassicAddressSpace restored = requireAddressSpace(target);
            ClassicTriggerMirror mirror = requireMirror(source);

            Assertions.assertEquals(Set.of(), findDifferentRegions(readRegions(written), readRegions(restored)), "Two equal games hold equal bytes.");

            for (int address : WRITTEN_ADDRESSES) {
                written.writeDword(address, WRITTEN_VALUE);
            }

            written.writeDword(IMAGES_ISCRIPT, INVALID_ISCRIPT);
            mirror.releaseList(findTriggerList(mirror), written);

            Map<Integer, byte[]> writtenBytes = readRegions(written);

            Assertions.assertNotEquals(Set.of(), findDifferentRegions(writtenBytes, readRegions(restored)));

            SystemSnapshotScenario.copySnapshot(PART.apply(source.getGame()), PART.apply(target.getGame()));

            Assertions.assertEquals(Set.of(), findDifferentRegions(writtenBytes, readRegions(restored)), "Every region reads the written bytes.");
        }
    }

    @Test
    void read_snapshot_should_create_the_eud_address_space_the_context_has_not_made() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            SnapshotRoundTripScenario.checkRoundTrip(createWormStarter(gameData), PART, ScrTriggerContextSystemTest::dropAddressSpace);
        }
    }

    @Test
    void read_snapshot_should_create_the_eud_address_space_around_released_trigger_lists() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            SnapshotRoundTripScenario.checkRoundTrip(createDiscardingStarter(gameData, true), PART, runtime -> {
                Assertions.assertNotNull(requireAddressSpace(runtime).findRegion(ClassicStormArchives.HEAD_BASE),
                                         "The game has a Storm archive list.");

                dropAddressSpace(runtime);
            });
        }
    }

    @Test
    void read_snapshot_should_create_the_eud_address_space_around_nodes_of_discarded_running_triggers() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            SnapshotRoundTripScenario.checkRoundTrip(createDiscardingStarter(gameData, false), PART, ScrTriggerContextSystemTest::dropAddressSpace);
        }
    }

    @Test
    void read_snapshot_should_drop_the_eud_address_space_the_snapshot_does_not_hold() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            ReplayRuntime source = RunningGameScenario.start(gameData);
            ReplayRuntime target = RunningGameScenario.start(gameData);
            ScrTriggerContext context = requireContext(target);

            Assertions.assertNull(requireContext(source).extendedDeathsOperations, "A melee game makes no EUD address space.");
            Assertions.assertInstanceOf(ClassicAddressSpace.class, ExtendedDeathsUtils.getExtendedDeathsOperations(context));

            SystemSnapshotScenario.copySnapshot(PART.apply(source.getGame()), PART.apply(target.getGame()));

            Assertions.assertNull(context.extendedDeathsOperations, "The address space is made again at its next use.");
            Assertions.assertArrayEquals(SystemSnapshotScenario.captureSnapshot(PART.apply(source.getGame())),
                                         SystemSnapshotScenario.captureSnapshot(PART.apply(target.getGame())));
        }
    }
}
