package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.jetbrains.annotations.NotNull;

/**
 * A network extension of the tests, named by the service file of the tests, that gives the LAN join version the simulation extensions of the
 * tests need and the shortest start countdown of the LAN lobby.
 */
public final class JoinVersionNetworkExtension implements ScrNetworkExtension {
    private static final int JOIN_VERSION = 6;
    private static final int START_COUNTDOWN = 0;

    /**
     * Creates a {@link JoinVersionNetworkExtension} instance.
     */
    public JoinVersionNetworkExtension() {
    }

    /**
     * Finds the LAN join version of the mod: a host refuses a joiner of another version ({@link LanLobby#JOIN_VERSION}). A mod with a simulation
     * extension gives a version of its own ({@link ScrSimulationExtension}). The method is called once, when the first lobby opens.
     *
     * @return {@value #JOIN_VERSION}
     */
    @Override
    public @NotNull Integer findJoinVersion() {
        return JOIN_VERSION;
    }

    /**
     * Finds the start countdown of the native lobby ({@link LanLobby}), on the local network and over Beacon.Link: the lobby steps from the host's
     * start command to the game, the steps of both included. The lobby counts at least the {@code 8} steps in which the last requests of the
     * players, the host's answers and the game seed reach every player, so {@code 0} gives the shortest countdown. The method returns the same
     * value at every call.
     *
     * @return {@value #START_COUNTDOWN}
     */
    @Override
    public @NotNull Integer findStartCountdownSteps() {
        return START_COUNTDOWN;
    }
}
