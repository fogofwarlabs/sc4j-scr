package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

/**
 * Verifies that {@link ScrRoomClients#open} opens the native {@link LanClient} for the local network, for a Beacon.Link network without rules of
 * an extension and for one whose session identity is not known.
 */
final class ScrRoomClientsTest {
    private static final @NotNull String PLAYER_NAME = "player";

    private static void assertOpensNativeClient(@NotNull NetworkProvider provider, @NotNull Path folder) {
        ScrRoomClient client = ScrRoomClients.open(TestWorkUtils.getScope(), PLAYER_NAME, provider,
                                                   new MapFolders(List.of(LocalFolder.of(folder)), LocalFolder.of(folder)),
                                                   TestModAccess.createAllowing(folder).getFiles());

        try {
            Assertions.assertInstanceOf(LanClient.class, client);
        } finally {
            client.close();
        }
    }

    @Test
    void opens_the_native_client_for_the_local_network(@TempDir @NotNull Path folder) {
        assertOpensNativeClient(new ScrRoomTestProvider(), folder);
    }

    @Test
    void opens_the_native_client_for_a_beacon_link_network_without_rules(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            SessionIdentity identity = ClientScenario.createIdentity("1.0.0");
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            BeaconLinkClient session = link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)));

            assertOpensNativeClient(new BeaconLinkProvider(session, identity), folder);
        }
    }

    @Test
    void opens_the_native_client_for_a_network_with_rules_and_an_unknown_session_identity(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            SessionIdentity identity = ClientScenario.createIdentity("1.0.0");
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            BeaconLinkClient session = link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)));

            ScrRoomTestExtension.setRules(session, ScrRoomTestExtension.RULES);

            assertOpensNativeClient(new BeaconLinkProvider(session), folder);
        }
    }
}
