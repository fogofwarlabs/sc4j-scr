package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkFailure;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.scr.net.discovery.LanRecord;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.proxy.GameProxySocket;
import org.fogofwarlabs.sc4j.scr.net.room.GameInformation;
import org.fogofwarlabs.sc4j.scr.net.room.ListedGame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A network that lists the games of a test and on which nobody answers. A port that another program holds cannot be opened.
 */
final class SilentNetworkScenario implements NetworkProvider {
    private static final int MAXIMUM_DATAGRAM_LENGTH = 1_400;

    /**
     * Drops every sent datagram and receives none.
     */
    private static final class SilentLink implements DatagramLink<NetworkAddress> {
        @Override
        public int getMaximumDatagramLength() {
            return MAXIMUM_DATAGRAM_LENGTH;
        }

        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull NetworkAddress target) {
            datagram.position(datagram.limit());
        }

        @Override
        public @Nullable NetworkAddress receive(@NotNull ByteBuffer buffer) {
            return null;
        }

        @Override
        public void close() {
        }
    }

    private final @NotNull List<@NotNull ListedGame> games;
    private final @NotNull Set<@NotNull Integer> takenPorts;
    private final @NotNull List<@NotNull Integer> openedPorts;

    private @Nullable ListedGame connected;

    /**
     * Creates a {@link SilentNetworkScenario} instance that lists no game.
     */
    SilentNetworkScenario() {
        this.games       = new ArrayList<>();
        this.takenPorts  = new HashSet<>();
        this.openedPorts = new ArrayList<>();

        this.connected = null;
    }

    /**
     * @return the ports of the opened sockets, in the order of the calls
     */
    @NotNull List<@NotNull Integer> getOpenedPorts() {
        return List.copyOf(this.openedPorts);
    }

    @Override
    public @NotNull List<ListedGame> getGames() {
        return List.copyOf(this.games);
    }

    @Override
    public @Nullable ListedGame getConnectedGame() {
        return this.connected;
    }

    @Override
    public ProviderSession.@Nullable JoinState getConnectionFailure() {
        return null;
    }

    @Override
    public boolean isReadyToStart() {
        return true;
    }

    @Override
    public @Nullable LinkFailure getFailure() {
        return null;
    }


    /**
     * Lists a game.
     *
     * @param address the address of the game
     * @return the listed game
     */
    @NotNull ListedGame list(@NotNull NetworkAddress address) {
        GameInformation information = new GameInformation("game", "host",
                                                          2, 1, 6, 24,
                                                          1, 8, 0, 0, 0, 0,
                                                          0, 0, 0, false, false, 0,
                                                          "map", "map.scm", 1, 1, "",
                                                          1, 128, 128);
        ListedGame game = new ListedGame(information, address, 0L);

        this.games.add(game);

        return game;
    }

    /**
     * Marks a port as held by another program: {@link #openGameSocket} fails for it.
     *
     * @param port the port
     */
    void takePort(int port) {
        this.takenPorts.add(port);
    }

    @Override
    public void setPresence(@NotNull LanRecord record) {
    }

    @Override
    public void setGame(@NotNull LanRecord record, int port) {
    }

    @Override
    public void withdraw(@NotNull String name) {
    }

    @Override
    public @NotNull GameProxySocket openGameSocket(int port) throws IOException {
        if (this.takenPorts.contains(port)) {
            throw Exceptions.newIOException("Port {0} is taken.", port);
        }

        this.openedPorts.add(port);

        return GameProxySocket.open(new SilentLink(), port);
    }

    @Override
    public void connect(@NotNull ListedGame game) {
        this.connected = game;
    }

    @Override
    public void update() {
    }

    @Override
    public void close() {
    }
}
