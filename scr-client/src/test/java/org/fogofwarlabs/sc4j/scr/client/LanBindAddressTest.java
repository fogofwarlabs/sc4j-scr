package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.access.NetworkAccess;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanDiscovery;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

/**
 * Verifies that a LAN game of the launch options uses the address of the engine setting {@link EngineSettings#LAN_BIND_ADDRESS}.
 */
@RequiresInstallation
final class LanBindAddressTest {
    private static final @NotNull String MAP = "(2)Bottleneck.scm";

    private static final @NotNull Duration DISCOVERY_LIMIT = Duration.ofSeconds(30);
    private static final long FRAME_WAIT_MILLISECONDS = 5;

    private static int findFreePort() throws Exception {
        try (DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static boolean isListed(@NotNull LanDiscovery discovery, int port) {
        return discovery.getGames().stream().anyMatch(game -> game.getAddress().getPort() == port);
    }


    @Test
    void a_hosted_game_is_listed_only_at_the_address_of_the_setting(@TempDir @NotNull Path directory) throws Exception {
        int port = findFreePort();
        NetworkAddress address = NetworkAddress.ofLoopback(port);
        Map<String, Object> options = Map.of("melee", ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP).toString(),
                                             "lan", true, "lan-port", (long) port, "lan-players", 2L,
                                             "renderer", "sd");

        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, options)) {
            NetworkAccess network = scenario.getClient().getRun().getContext().getNetwork();

            scenario.getClient().getRun().getContext().getSettings().set(EngineSettings.LAN_BIND_ADDRESS, "127.0.0.1");

            try (LanDiscovery sameAddress = LanDiscovery.open(TestWorkUtils.getScope(), network, address);
                 LanDiscovery otherInterfaces = LanDiscovery.open(TestWorkUtils.getScope(), network, NetworkAddress.ofEveryInterface(port))) {
                long deadline = System.nanoTime() + DISCOVERY_LIMIT.toNanos();

                while (!isListed(sameAddress, port) && System.nanoTime() < deadline) {
                    scenario.runFrame();
                    Thread.sleep(FRAME_WAIT_MILLISECONDS);
                }

                Assertions.assertTrue(sameAddress.getGames().stream().anyMatch(game -> game.getAddress().equals(address)));
                Assertions.assertFalse(isListed(otherInterfaces, port));
            }
        }
    }
}
