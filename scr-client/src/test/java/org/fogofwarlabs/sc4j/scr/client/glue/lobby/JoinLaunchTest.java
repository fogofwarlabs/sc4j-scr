package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.fogofwarlabs.sc4j.scr.net.room.ListedGame;
import org.fogofwarlabs.sc4j.scr.net.room.ScrRoomClient;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

/**
 * Verifies which listed game a LAN join of the launch options takes, that the join starts when that game is listed, connects to the address of the
 * launch and uses a free port while the game port is taken, and that it fails with a reason at the end of its time limit or if no port can be
 * opened.
 */
final class JoinLaunchTest {
    private static final int PORT = 6118;
    private static final int OTHER_PORT = 6119;

    private static final @NotNull NetworkAddress OWN_ADDRESS = NetworkAddress.parse("192.0.2.10", PORT);
    private static final @NotNull NetworkAddress SECOND_OWN_ADDRESS = NetworkAddress.parse("198.51.100.10", PORT);
    private static final @NotNull NetworkAddress OTHER_MACHINE = NetworkAddress.parse("192.0.2.20", PORT);
    private static final @NotNull List<@NotNull NetworkAddress> LOCAL_ADDRESSES = List.of(OWN_ADDRESS.withPort(NetworkAddress.ANY_PORT),
                                                                                          SECOND_OWN_ADDRESS.withPort(NetworkAddress.ANY_PORT));

    private final @NotNull SilentNetworkScenario network;

    private long now;

    JoinLaunchTest() {
        this.network = new SilentNetworkScenario();

        this.now = 0;
    }

    private @NotNull JoinLaunch createLaunch(@NotNull NetworkAddress address) {
        return new JoinLaunch(address, () -> this.now, ScrRaceIds.RANDOM, null, false);
    }

    private @NotNull LanClient openClient(@NotNull Path folder) {
        return LanClient.open(TestWorkUtils.getScope(), "guest", this.network, new MapFolders(List.of(), null),
                              TestModAccess.createAllowing(folder).getFiles());
    }

    @Test
    void find_game_should_match_the_address_and_port_of_another_machine() {
        this.network.list(OTHER_MACHINE.withPort(OTHER_PORT));
        this.network.list(OWN_ADDRESS);

        ListedGame game = this.network.list(OTHER_MACHINE);

        Assertions.assertSame(game, this.createLaunch(OTHER_MACHINE).findGame(this.network.getGames(), LOCAL_ADDRESSES));
        Assertions.assertNull(this.createLaunch(OTHER_MACHINE.withPort(1)).findGame(this.network.getGames(), LOCAL_ADDRESSES));
    }

    @Test
    void find_game_should_match_a_game_of_this_machine_by_its_port_for_every_own_address() {
        this.network.list(OTHER_MACHINE);
        this.network.list(OWN_ADDRESS.withPort(OTHER_PORT));

        ListedGame game = this.network.list(SECOND_OWN_ADDRESS);

        Assertions.assertSame(game, this.createLaunch(NetworkAddress.ofLoopback(PORT)).findGame(this.network.getGames(), LOCAL_ADDRESSES));
        Assertions.assertSame(game, this.createLaunch(OWN_ADDRESS).findGame(this.network.getGames(), LOCAL_ADDRESSES));
        Assertions.assertNull(this.createLaunch(NetworkAddress.ofLoopback(1)).findGame(this.network.getGames(), LOCAL_ADDRESSES));
    }

    @Test
    void join_should_start_when_the_game_is_listed(@TempDir @NotNull Path folder) {
        JoinLaunch launch = this.createLaunch(NetworkAddress.ofLoopback(PORT));

        try (LanClient client = this.openClient(folder)) {
            Assertions.assertFalse(launch.join(client, LOCAL_ADDRESSES));
            Assertions.assertSame(ScrRoomClient.State.BROWSING, client.getState());

            this.network.list(OWN_ADDRESS);

            Assertions.assertTrue(launch.join(client, LOCAL_ADDRESSES));

            ListedGame connected = this.network.getConnectedGame();

            Assertions.assertNotNull(connected);
            Assertions.assertEquals(NetworkAddress.ofLoopback(PORT), connected.getAddress());
            Assertions.assertSame(ScrRoomClient.State.JOINING, client.getState());
            Assertions.assertEquals(List.of(GameProxySocket.GAME_PORT), this.network.getOpenedPorts());
        }
    }

    @Test
    void join_should_use_a_free_port_while_the_game_port_is_taken(@TempDir @NotNull Path folder) {
        this.network.list(OWN_ADDRESS);
        this.network.takePort(GameProxySocket.GAME_PORT);

        try (LanClient client = this.openClient(folder)) {
            Assertions.assertTrue(this.createLaunch(OWN_ADDRESS).join(client, LOCAL_ADDRESSES));
            Assertions.assertEquals(List.of(NetworkAddress.ANY_PORT), this.network.getOpenedPorts());
        }
    }

    @Test
    void join_should_fail_with_the_address_if_no_port_can_be_opened(@TempDir @NotNull Path folder) {
        this.network.list(OWN_ADDRESS);
        this.network.takePort(GameProxySocket.GAME_PORT);
        this.network.takePort(NetworkAddress.ANY_PORT);

        try (LanClient client = this.openClient(folder)) {
            IllegalStateException failure = Assertions.assertThrows(IllegalStateException.class,
                                                                    () -> this.createLaunch(OWN_ADDRESS).join(client, LOCAL_ADDRESSES));

            Assertions.assertEquals("The LAN game at 192.0.2.10:6118 cannot be joined: Port 0 is taken.", failure.getMessage());
        }
    }

    @Test
    void join_should_fail_at_the_end_of_the_time_limit_that_starts_with_the_first_search(@TempDir @NotNull Path folder) {
        JoinLaunch launch = this.createLaunch(NetworkAddress.ofLoopback(PORT));
        long limit = JoinLaunch.TIME_LIMIT.toMillis();

        this.now = limit;

        try (LanClient client = this.openClient(folder)) {
            Assertions.assertFalse(launch.join(client, LOCAL_ADDRESSES));

            this.now = 2 * limit - 1;

            Assertions.assertFalse(launch.join(client, LOCAL_ADDRESSES));

            this.now = 2 * limit;

            IllegalStateException failure = Assertions.assertThrows(IllegalStateException.class, () -> launch.join(client, LOCAL_ADDRESSES));

            Assertions.assertEquals("The LAN game at 127.0.0.1:6118 cannot be joined: no game was found at this address within 30 seconds",
                                    failure.getMessage());
        }
    }
}
