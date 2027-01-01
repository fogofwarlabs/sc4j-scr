package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.room.ListedGame;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Verifies the address that a join of a listed game connects to and the notice of a failed join.
 */
final class GameListScreenTest {
    private static final int PORT = 6118;

    private static final @NotNull NetworkAddress LOOPBACK = NetworkAddress.ofLoopback(PORT);
    private static final @NotNull NetworkAddress OWN_ADDRESS = NetworkAddress.parse("192.0.2.10", PORT);
    private static final @NotNull NetworkAddress SECOND_OWN_ADDRESS = NetworkAddress.parse("198.51.100.10", PORT);
    private static final @NotNull NetworkAddress OTHER_MACHINE = NetworkAddress.parse("192.0.2.20", PORT);

    private static final @NotNull NetworkAddress NETWORK_ADDRESS = SECOND_OWN_ADDRESS.withPort(NetworkAddress.ANY_PORT);
    private static final @NotNull List<@NotNull NetworkAddress> LOCAL_ADDRESSES = List.of(OWN_ADDRESS.withPort(NetworkAddress.ANY_PORT),
                                                                                          NETWORK_ADDRESS);

    private final @NotNull SilentNetworkScenario network;

    GameListScreenTest() {
        this.network = new SilentNetworkScenario();
    }

    @Test
    void select_address_should_give_a_game_of_this_machine_one_address_whatever_interface_found_it() {
        for (NetworkAddress listed : List.of(LOOPBACK, OWN_ADDRESS, SECOND_OWN_ADDRESS)) {
            ListedGame game = this.network.list(listed);
            ListedGame selected = GameListScreen.selectAddress(game, LOCAL_ADDRESSES, NETWORK_ADDRESS);

            Assertions.assertEquals(SECOND_OWN_ADDRESS, selected.getAddress());
            Assertions.assertSame(game.getInformation(), selected.getInformation());
        }
    }

    @Test
    void select_address_should_keep_a_game_of_another_machine_and_every_game_without_a_network_address() {
        ListedGame other = this.network.list(OTHER_MACHINE);
        ListedGame own = this.network.list(OWN_ADDRESS);

        Assertions.assertSame(other, GameListScreen.selectAddress(other, LOCAL_ADDRESSES, NETWORK_ADDRESS));
        Assertions.assertSame(own, GameListScreen.selectAddress(own, LOCAL_ADDRESSES, null));
    }

    @Test
    void find_join_failure_key_should_return_the_notice_key_of_a_failed_join() {
        ProviderSession.JoinState rejected = ProviderSession.JoinState.REJECTED;

        Assertions.assertEquals("chatSLOTCLOSED", GameListScreen.findJoinFailureKey(JoinRefusal.ROOM_FULL, rejected));
        Assertions.assertEquals("bnet_joinGame_error_invalidPassword", GameListScreen.findJoinFailureKey(JoinRefusal.WRONG_PASSWORD, rejected));
        Assertions.assertEquals("bnet_joinGame_error_timeOut", GameListScreen.findJoinFailureKey(null, ProviderSession.JoinState.TIMED_OUT));
        Assertions.assertNull(GameListScreen.findJoinFailureKey(null, rejected));
        Assertions.assertNull(GameListScreen.findJoinFailureKey(JoinRefusal.GAME_STARTED, rejected));
    }
}
