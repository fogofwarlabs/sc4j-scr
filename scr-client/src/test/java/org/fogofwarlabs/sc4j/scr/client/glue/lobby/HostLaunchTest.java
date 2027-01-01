package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Verifies that a hosted LAN game of the launch options requests the local race and the computer slots from its melee room once, counts the human
 * players of the room, fails with the reason if its game cannot be hosted, and has the options of its game type.
 */
final class HostLaunchTest {
    private static final int CLOCK_BASE = 10_000_000;
    private static final int STEP_LIMIT = 5_000;
    private static final int PLAYER_LIMIT = 8;
    private static final int PORT = 6118;

    private static final int HOST_SLOT = 0;
    private static final int FIRST_OPEN_SLOT = 1;
    private static final int SECOND_OPEN_SLOT = 2;
    private static final int LAST_OPEN_SLOT = 3;
    private static final int HOST_PLAYER = 0;
    private static final int NO_PLAYER = -1;
    private static final int MELEE_FORCE = 0;

    private static final int TILESET = 1;
    private static final int MAP_SIZE = 128;
    private static final int FORCE_FLAGS_SIZE = 8;
    private static final @NotNull String TEMPLATE = "060606060000000000000000";
    /**
     * The native lobby data of message {@code 0x69} after its id: the custom colour flag, eight map colour bytes, eight colour locks, then the eight
     * slot colours.
     */
    private static final int LOBBY_DATA_SIZE = 153;
    private static final int LOBBY_DATA_COLORS = 17;
    /**
     * The native player block of a lobby's local player.
     */
    private static final int PLAYER_BLOCK_SIZE = 350;

    /**
     * Creates a melee lobby setup: the host in slot {@code 0}, slots {@code 1..3} open, the other player slots unused, two open observer slots.
     *
     * @return the created lobby setup
     */
    private static @NotNull LanLobby.Setup createMeleeSetup() {
        MeleeGameSetup.PlayerRecord[] records = new MeleeGameSetup.PlayerRecord[LobbyTable.RECORDS];

        records[HOST_SLOT] = new MeleeGameSetup.PlayerRecord(HOST_PLAYER, PlayerTypes.HUMAN, ScrRaceIds.RANDOM, MELEE_FORCE, "host");

        for (int slot = FIRST_OPEN_SLOT; slot <= LAST_OPEN_SLOT; slot++) {
            records[slot] = new MeleeGameSetup.PlayerRecord(NO_PLAYER, LobbyTable.TYPE_OPEN, ScrRaceIds.RANDOM, MELEE_FORCE, "");
        }

        for (int slot = LAST_OPEN_SLOT + 1; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            records[slot] = new MeleeGameSetup.PlayerRecord(NO_PLAYER, PlayerTypes.NONE, 0, 0, "");
        }

        for (int index = PlayerTable.PLAYABLE_PLAYER_SLOTS; index < LobbyTable.RECORDS; index++) {
            records[index] = new MeleeGameSetup.PlayerRecord(NO_PLAYER, LobbyTable.TYPE_OBSERVER_OPEN, 0, 0, "");
        }

        byte[] lobbyData = new byte[LOBBY_DATA_SIZE];

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            lobbyData[LOBBY_DATA_COLORS + slot] = (byte) LobbyTable.COLOR_DEFAULT;
        }

        return new LanLobby.Setup(TILESET,
                                  MAP_SIZE, MAP_SIZE,
                                  HexFormat.of().parseHex(TEMPLATE), HexFormat.of().parseHex(TEMPLATE), HexFormat.of().parseHex(TEMPLATE),
                                  new byte[LobbyTable.RECORDS], new byte[FORCE_FLAGS_SIZE],
                                  lobbyData,
                                  records);
    }

    /**
     * Creates the launch of a game without computers in which the host plays Terran.
     */
    private static @NotNull HostLaunch createLaunch(@NotNull Path map, boolean usingMapSettings, int players) {
        return new HostLaunch(LocalFile.of(map), usingMapSettings,
                              ScrRaceIds.TERRAN, new int[0],
                              GameSpeed.FASTEST, null,
                              PORT, players, Map.of(),
                              null, false);
    }


    private int now;
    private @Nullable ProviderSession session;

    private void step(@NotNull LanLobby lobby) {
        this.now++;

        Objects.requireNonNull(this.session).update();
        lobby.update();
    }

    /**
     * Hosts the lobby alone and calls {@link HostLaunch#prepare} on every step of the lobby until it holds the setup.
     *
     * @param launch the launched game
     * @return the lobby
     */
    private @NotNull LanLobby prepare(@NotNull HostLaunch launch) {
        this.now = CLOCK_BASE;

        ProviderSession session = new ProviderSession((address, packet) -> {
        }, () -> this.now);

        this.session = session;

        session.createGame("game", "statistics", "", PLAYER_LIMIT, 0, 0, 0, launch.getOptions().encode(), "host", "");

        LanLobby lobby = new LanLobby(session, () -> this.now, createMeleeSetup(), "host", new byte[PLAYER_BLOCK_SIZE]);
        boolean prepared = false;

        for (int step = 0; step < STEP_LIMIT && !prepared; step++) {
            this.step(lobby);

            prepared = lobby.getState() == ScrGameRoom.State.LOBBY && launch.prepare(lobby, lobby.getPlayerSlot(session.getLocalId()));
        }

        Assertions.assertTrue(prepared, "the lobby holds the setup of the launch");

        return lobby;
    }

    @Test
    void prepare_should_request_the_local_race_and_the_computer_slots_in_slot_order() {
        LanLobby lobby = this.prepare(new HostLaunch(LocalFile.of(Path.of("melee.scm")), false,
                                                     ScrRaceIds.ZERG, new int[]{ScrRaceIds.PROTOSS, ScrRaceIds.TERRAN},
                                                     GameSpeed.FASTEST, null,
                                                     PORT, 1, Map.of(),
                                                     null, false));

        Assertions.assertEquals(ScrRaceIds.ZERG, lobby.getRecord(HOST_SLOT).getRace());
        Assertions.assertEquals(MeleeGameSetup.TYPE_COMPUTER, lobby.getRecord(FIRST_OPEN_SLOT).getType());
        Assertions.assertEquals(ScrRaceIds.PROTOSS, lobby.getRecord(FIRST_OPEN_SLOT).getRace());
        Assertions.assertEquals(MeleeGameSetup.TYPE_COMPUTER, lobby.getRecord(SECOND_OPEN_SLOT).getType());
        Assertions.assertEquals(ScrRaceIds.TERRAN, lobby.getRecord(SECOND_OPEN_SLOT).getRace());
        Assertions.assertEquals(LobbyTable.TYPE_OPEN, lobby.getRecord(LAST_OPEN_SLOT).getType(), "a slot without a requested computer stays open");
        Assertions.assertTrue(GameLobbyScreen.areRacesChosen(lobby::getRecord));
    }

    @Test
    void prepare_should_keep_what_the_player_changes_after_the_lobby_held_the_setup() {
        HostLaunch launch = new HostLaunch(LocalFile.of(Path.of("melee.scm")), false,
                                           ScrRaceIds.ZERG, new int[]{ScrRaceIds.PROTOSS},
                                           GameSpeed.FASTEST, null,
                                           PORT, 2, Map.of(),
                                           null, false);
        LanLobby lobby = this.prepare(launch);

        lobby.changeRace(HOST_SLOT, ScrRaceIds.TERRAN);
        lobby.setSlotState(FIRST_OPEN_SLOT, LobbyTable.SLOT_OPEN);

        for (int step = 0; step < STEP_LIMIT; step++) {
            this.step(lobby);

            Assertions.assertTrue(launch.prepare(lobby, HOST_SLOT));
        }

        Assertions.assertEquals(ScrRaceIds.TERRAN, lobby.getRecord(HOST_SLOT).getRace());
        Assertions.assertEquals(LobbyTable.TYPE_OPEN, lobby.getRecord(FIRST_OPEN_SLOT).getType());
    }

    @Test
    void host_should_fail_with_the_reason_for_an_unreadable_map_and_a_game_port_that_cannot_open(@TempDir @NotNull Path folder) throws IOException {
        Path melee = GameTestResources.getPath(GameTestResources.MAP_ARCHIVE_NEW_AVALON);
        HostLaunch absent = createLaunch(melee.resolveSibling("absent.scm"), false, 1);
        HostLaunch taken = createLaunch(melee, false, 1);
        ModFiles files = TestModAccess.createAllowing(folder).getFiles();
        SilentNetworkScenario network = new SilentNetworkScenario();

        network.takePort(PORT);

        try (LanClient client = LanClient.open(TestWorkUtils.getScope(), "host", network, new MapFolders(List.of(), null), files)) {
            IllegalStateException absentFailure = Assertions.assertThrows(IllegalStateException.class, () -> absent.host(client, true));
            IllegalStateException takenFailure = Assertions.assertThrows(IllegalStateException.class, () -> taken.host(client, true));

            Assertions.assertTrue(absentFailure.getMessage().startsWith("The LAN game of the map absent.scm cannot be hosted on port 6118: "));
            Assertions.assertEquals(taken.formatFailure(takenFailure.getCause().getMessage()), takenFailure.getMessage());
            Assertions.assertNull(client.getLobby(), "no game was created");
        }
    }

    @Test
    void has_players_should_count_the_human_players_and_not_the_computers() {
        LanLobby lobby = this.prepare(new HostLaunch(LocalFile.of(Path.of("melee.scm")), false,
                                                     ScrRaceIds.ZERG, new int[]{ScrRaceIds.PROTOSS},
                                                     GameSpeed.FASTEST, null,
                                                     PORT, 1, Map.of(),
                                                     null, false));

        Assertions.assertTrue(createLaunch(Path.of("melee.scm"), false, 1).hasPlayers(lobby));
        Assertions.assertFalse(createLaunch(Path.of("melee.scm"), false, 2).hasPlayers(lobby), "a host and a computer");
    }

    @Test
    void options_should_follow_the_game_type_of_the_launch() {
        Assertions.assertSame(RoomGameOptions.MELEE, createLaunch(Path.of("melee.scm"), false, 1).getOptions());
        Assertions.assertSame(RoomGameOptions.USE_MAP_SETTINGS, createLaunch(Path.of("ums.scx"), true, 1).getOptions());
    }
}
