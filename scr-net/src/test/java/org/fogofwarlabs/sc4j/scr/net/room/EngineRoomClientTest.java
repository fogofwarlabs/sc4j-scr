package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Verifies that {@link EngineRoomClient} lists, joins, starts and runs the ready room of SC:R rooms on the engine lobby over Beacon.Link,
 * handles booted and lost players, and takes the waiting times and map length of the room extension.
 */
final class EngineRoomClientTest {
    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String GUEST_NAME = "guest";
    /**
     * The room name: longer than a Beacon.Link room listing takes, with characters of more than one UTF-8 byte.
     */
    private static final @NotNull String ROOM_NAME = "엔진 방 - The Long Room Name Of The Engine Room Test";
    private static final @NotNull String MAP_FILE_NAME = "melee.chk";
    /**
     * The map title: longer than a Beacon.Link room listing takes, with characters of more than one UTF-8 byte.
     */
    private static final @NotNull String MAP_TITLE = "격전의 사막 - The Long Melee Map Title Of The Test";

    /**
     * The native player ids of the host and the guest: the players in participant number order.
     */
    private static final int HOST_PLAYER_ID = 0;
    private static final int GUEST_PLAYER_ID = 1;

    private static final long PHASE_LIMIT_MILLISECONDS = 60_000L;
    private static final long POLL_PAUSE_MILLISECONDS = 1L;
    /**
     * The steps the host's ready room runs before the guest presses Start.
     */
    private static final int WAITING_STEPS = 100;

    /**
     * Drives the scenario in real time: the protocol clock follows the real time, the nodes and sessions are polled, and every client runs
     * its network once.
     */
    private static final class Driver {
        private final @NotNull ClientScenario link;
        private final @NotNull List<@NotNull ScrRoomClient> clients;

        private final long realStart;
        private final long protocolStart;

        private Driver(@NotNull ClientScenario link) {
            this.link    = link;
            this.clients = new ArrayList<>();

            this.realStart     = System.nanoTime();
            this.protocolStart = link.getClock().getEpochMillis();
        }

        private void step() throws IOException {
            long target = this.protocolStart + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - this.realStart);

            if (target > this.link.getClock().getEpochMillis()) {
                this.link.getClock().advance(target - this.link.getClock().getEpochMillis());
            }

            this.link.pollAll();

            for (ScrRoomClient client : this.clients) {
                client.update();
            }
        }

        private void runUntil(@NotNull BooleanSupplier condition, @NotNull String description) throws IOException, InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PHASE_LIMIT_MILLISECONDS);

            while (!condition.getAsBoolean()) {
                Assertions.assertTrue(System.nanoTime() < deadline, () -> "not reached in time: " + description);
                this.step();
                Thread.sleep(POLL_PAUSE_MILLISECONDS);
            }
        }
    }

    /**
     * Opens a Beacon.Link session of an engine room tests' mod on 127.0.0.1, waits until it registers at the node and opens a room client on
     * it.
     */
    private static @NotNull EngineRoomClient<?> openClient(@NotNull ClientScenario link, @NotNull PeerSocket node, @NotNull Path folder,
                                                           @NotNull String name, @NotNull String modId) throws IOException {
        SessionIdentity identity = ClientScenario.createIdentity(ClientScenario.ENGINE_VERSION, modId, "1.0.0");
        BeaconLinkClient session = link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)));
        Path maps = Files.createDirectories(folder.resolve(name));

        link.await(() -> session.getObservedAddress() != null, "the session registers");

        ScrRoomClient client = ScrRoomClients.open(name, new BeaconLinkProvider(session, identity), new MapFolders(List.of(maps), maps));

        return Assertions.assertInstanceOf(EngineRoomClient.class, client);
    }

    /**
     * Hosts a room on a melee map.
     */
    private static void hostRoom(@NotNull EngineRoomClient<?> host, @NotNull Path folder) throws IOException {
        byte[] scenario = ScrRoomTestUtils.createScenarioData(ScrRoomTestUtils.MELEE_OWNERS, ScrRoomTestUtils.MELEE_RACES,
                                                              ScrRoomTestUtils.MELEE_FORCES);
        Path mapFile = Files.write(folder.resolve(HOST_NAME).resolve(MAP_FILE_NAME), scenario);

        host.host(ROOM_NAME, ScrRoomClient.HostedMap.read(mapFile, ChkFile.parseTolerant(scenario), MAP_TITLE), RoomGameOptions.MELEE,
                  GameSpeed.FASTEST);
    }

    /**
     * Asserts the waiting times of a client's network game.
     */
    private static void assertWaitingTimes(@NotNull WaitingTimes expected, @NotNull EngineRoomClient<?> client) {
        ScrNetworkGameFactory<?> factory = client.getGameFactory();

        Assertions.assertNotNull(factory);
        Assertions.assertSame(expected, factory.getTimeouts().getWaitingTimes());
    }

    /**
     * Asserts the longest map a client's rooms receive.
     */
    private static void assertMaximumMapLength(long expected, @NotNull EngineRoomClient<?> client) {
        Assertions.assertEquals(expected, client.getMaps().getMaximumMapLength());
    }

    /**
     * Hosts a room on a melee map and lets a guest join it and receive the map, then starts the room's game.
     */
    private static void startRoom(@NotNull Driver driver, @NotNull EngineRoomClient<?> host, @NotNull EngineRoomClient<?> guest,
                                  @NotNull Path folder) throws IOException, InterruptedException {
        joinRoom(driver, host, guest, folder);

        EngineGameRoom hostRoom = host.getRoom();

        Assertions.assertNotNull(hostRoom);
        driver.runUntil(() -> ((LobbyHost<?>) hostRoom.getLobby()).isReadyToStart(), "the room is ready to start");
        Assertions.assertTrue(hostRoom.startGame());
        driver.runUntil(() -> hasStart(host) && hasStart(guest), "both network games take the start");
    }

    /**
     * Hosts a room on a melee map and lets a guest join it and receive the map.
     */
    private static void joinRoom(@NotNull Driver driver, @NotNull EngineRoomClient<?> host, @NotNull EngineRoomClient<?> guest,
                                 @NotNull Path folder) throws IOException, InterruptedException {
        hostRoom(host, folder);

        GameInformation hosted = host.getGameInformation();

        Assertions.assertNotNull(hosted);
        Assertions.assertEquals(ScrRoomRules.limitListedName(ROOM_NAME), hosted.getName());
        assertWaitingTimes(ScrNetworkGameFactory.WAITING_TIMES, host);
        driver.runUntil(() -> !guest.getGames().isEmpty(), "the guest lists the room");

        ListedGame listed = guest.getGames().getFirst();

        Assertions.assertEquals(ScrRoomRules.limitListedName(ROOM_NAME), listed.getInformation().getName());
        Assertions.assertEquals(ScrRoomRules.limitListedName(MAP_TITLE), listed.getInformation().getMapName());
        Assertions.assertEquals(GameSpeed.FASTEST, listed.getInformation().getGameSpeed());

        guest.join(listed);
        driver.runUntil(() -> {
            EngineGameRoom room = guest.getRoom();

            return guest.getState() == ScrRoomClient.State.LOBBY && room != null && room.getTable().isMapKnown();
        }, "the guest enters the room with its map");

        Assertions.assertNotNull(guest.getMapPath());
        Assertions.assertEquals(GameSpeed.FASTEST, guest.getSpeed());
        assertWaitingTimes(ScrNetworkGameFactory.WAITING_TIMES, guest);
        assertMaximumMapLength(FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH, guest);
    }

    private static boolean hasStart(@NotNull EngineRoomClient<?> client) {
        NetworkGame<?> game = client.getNetworkGame();

        return game != null && game.getStart() != null && game.getStartBarrier() != null;
    }

    /**
     * Asserts that a client's start holds each member in the slot of its native player id.
     */
    private static void assertResolvedStart(@NotNull EngineRoomClient<?> client, int localPlayerId) {
        ScrGameStartSource<?> source = client.getStartSource();

        Assertions.assertNotNull(source);

        NetworkGameStart<?> start = source.getStart();
        ScrRoomResolution resolution = source.getResolution();
        NativePeerIds peerIds = source.createPeerIds();

        Assertions.assertNotNull(start);
        Assertions.assertNotNull(resolution);
        Assertions.assertEquals(localPlayerId, peerIds.getLocalPlayerId());
        Assertions.assertSame(start.getLocalPeer(), peerIds.getLocalPeer());

        MeleeGameSetup.PlayerRecord[] records = LobbyResolution.resolve(resolution.createResolutionTable(), resolution.createResolutionOptions(),
                                                                        resolution.getSeed()).getRecords();

        for (LockstepPeer peer : peerIds.getPeers()) {
            RoomMember member = start.getRoom().findMember(peer);
            RoomSlot slot = member == null ? null : start.getRoom().findSlot(member);

            Assertions.assertNotNull(slot);
            Assertions.assertEquals(peerIds.getPlayerId(peer), records[slot.getIndex()].getPlayerId());
        }
    }

    @Test
    void two_players_pass_the_room_and_its_ready_room_over_beacon_link(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                startRoom(driver, host, guest, folder);
                assertResolvedStart(host, HOST_PLAYER_ID);
                assertResolvedStart(guest, GUEST_PLAYER_ID);

                host.beginBriefing();
                guest.beginBriefing();
                host.readyBriefing();

                for (int step = 0; step < WAITING_STEPS; step++) {
                    driver.step();
                    Assertions.assertFalse(host.updateBriefing(), "the host waits for the guest's Start");
                }

                guest.readyBriefing();

                boolean[] passed = new boolean[2];

                driver.runUntil(() -> {
                    passed[0] |= host.updateBriefing();
                    passed[1] |= guest.updateBriefing();

                    return passed[0] && passed[1];
                }, "both pass the ready room");

                NetworkGame<?> taken = host.takeNetworkGame();

                Assertions.assertNull(host.getNetworkGame());
                Assertions.assertThrows(IllegalStateException.class, host::takeNetworkGame);

                taken.close();
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void the_ready_room_releases_a_player_whose_connection_is_lost(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                startRoom(driver, host, guest, folder);

                host.beginBriefing();
                guest.beginBriefing();
                host.readyBriefing();

                driver.clients.remove(guest);
                guest.getNetwork().close();
                driver.runUntil(host::updateBriefing, "the host passes the ready room without the lost guest");
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void a_guest_booted_from_the_room_leaves_its_network_game_and_keeps_the_booted_notice(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            Driver driver = new Driver(link);
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);
            EngineRoomClient<?> guest = openClient(link, node, folder, GUEST_NAME, ScrRoomTestExtension.ENGINE_MOD_ID);

            driver.clients.addAll(List.of(host, guest));

            try {
                joinRoom(driver, host, guest, folder);

                EngineGameRoom hostRoom = host.getRoom();
                EngineGameRoom guestRoom = guest.getRoom();

                Assertions.assertNotNull(hostRoom);
                Assertions.assertNotNull(guestRoom);
                Assertions.assertTrue(hostRoom.boot(guestRoom.getLocalPlayerSlot(), false));
                driver.runUntil(() -> guest.getNetworkGame() == null, "the booted guest leaves the room's network game");

                Assertions.assertSame(guestRoom, guest.getRoom(), "the guest keeps the ended room");
                Assertions.assertEquals(ScrGameRoom.LobbyError.BOOTED, guestRoom.getLobbyError());

                guest.leave();

                Assertions.assertEquals(ScrRoomClient.State.BROWSING, guest.getState());
                Assertions.assertNull(guest.getRoom());
            } finally {
                guest.close();
                host.close();
            }
        }
    }

    @Test
    void the_rooms_take_the_waiting_times_and_map_length_the_extension_gives(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            EngineRoomClient<?> host = openClient(link, node, folder, HOST_NAME, ScrRoomTestExtension.TIMED_MOD_ID);

            try {
                hostRoom(host, folder);
                assertWaitingTimes(ScrRoomTestExtension.WAITING_TIMES, host);
                assertMaximumMapLength(ScrRoomTestExtension.MAXIMUM_MAP_LENGTH, host);
            } finally {
                host.close();
            }
        }
    }
}
