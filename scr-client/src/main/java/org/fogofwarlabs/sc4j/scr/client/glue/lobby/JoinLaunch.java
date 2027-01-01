package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueNavigator;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.room.ListedGame;
import org.fogofwarlabs.sc4j.scr.net.room.ScrRoomClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/**
 * A LAN game that the launch options join ({@code --join}). The game list screen joins the game once the network lists it at the address of the
 * launch ({@link #join}). The host starts the game.
 * <p>
 * An address of this machine, such as {@code 127.0.0.1}, names the game of this machine at the same port. The network lists such a game with the
 * address of the interface that found it, which can differ between clients. The join therefore connects to the address of the launch: the players of
 * a game reach each other only if every client of a machine uses the same address of the machine.
 */
public final class JoinLaunch extends LanLaunch {
    /**
     * The time in which the network must list the game, counted from the first search.
     */
    public static final @NotNull Duration TIME_LIMIT = Duration.ofSeconds(30);

    /**
     * Checks whether an address is one of this machine.
     *
     * @param address        the address
     * @param localAddresses the addresses of this machine, at any port
     * @return {@code true} if the address is a loopback address or one of the local addresses, {@code false} otherwise
     */
    static boolean isLocal(@NotNull NetworkAddress address, @NotNull List<@NotNull NetworkAddress> localAddresses) {
        return address.isLoopback() || localAddresses.contains(address.withPort(NetworkAddress.ANY_PORT));
    }


    private final @NotNull NetworkAddress address;
    private final @NotNull NetworkClock clock;

    private boolean searching;
    private long deadline;

    /**
     * Creates a {@link JoinLaunch} instance.
     *
     * @param address         the address of the game
     * @param clock           the clock of the time limit
     * @param race            the race of the local player ({@link MeleeGameSetup#parseRace}); a Use Map Settings slot takes it only if the map lets the player choose
     * @param playerName      the name of the local player, or {@code null} for the name of the client's player
     * @param briefingSkipped whether the ready room reports the local player ready as soon as the briefing is open
     */
    public JoinLaunch(@NotNull NetworkAddress address, @NotNull NetworkClock clock,
                      int race, @Nullable String playerName, boolean briefingSkipped) {
        super(race, playerName, briefingSkipped);

        this.address = address;
        this.clock   = clock;

        this.searching = false;
        this.deadline  = 0;
    }

    /**
     * @return the screen that carries out the launch
     */
    @Override
    public GlueNavigator.@NotNull Destination getScreen() {
        return GlueNavigator.Destination.GAME_LIST;
    }

    /**
     * Formats the message of a launch that failed.
     *
     * @param reason why the game cannot be hosted or joined
     * @return the message, which names the game of the launch and the reason
     */
    @Override
    @NotNull String formatFailure(@NotNull String reason) {
        return "The LAN game at " + this.address + " cannot be joined: " + reason;
    }


    /**
     * Finds the game of the launch among the listed games.
     *
     * @param games          the listed games
     * @param localAddresses the addresses of this machine, at any port
     * @return the game, or {@code null} if none is listed at the address
     */
    @Nullable ListedGame findGame(@NotNull List<@NotNull ListedGame> games, @NotNull List<@NotNull NetworkAddress> localAddresses) {
        boolean local = isLocal(this.address, localAddresses);

        for (ListedGame game : games) {
            NetworkAddress listed = game.getAddress();

            if (listed.equals(this.address) || local && listed.getPort() == this.address.getPort() && isLocal(listed, localAddresses)) {
                return game;
            }
        }

        return null;
    }

    /**
     * Joins the game of the launch if the network lists it. The first call starts the time limit.
     *
     * @param client         the room client, which browses the games
     * @param localAddresses the addresses of this machine, at any port
     * @return {@code true} if the join started, {@code false} if the game is not listed yet
     * @throws IllegalStateException if the game was not listed within the time limit or no port can be opened for the join
     */
    boolean join(@NotNull ScrRoomClient client, @NotNull List<@NotNull NetworkAddress> localAddresses) {
        if (!this.searching) {
            this.searching = true;
            this.deadline  = this.clock.getMillis() + TIME_LIMIT.toMillis();
        }

        ListedGame game = this.findGame(client.getGames(), localAddresses);

        if (game == null) {
            if (this.clock.getMillis() >= this.deadline) {
                throw this.createFailure("no game was found at this address within " + TIME_LIMIT.toSeconds() + " seconds");
            }

            return false;
        }

        try {
            client.join(new ListedGame(game.getInformation(), this.address, game.getRevision()));
        } catch (IOException exception) {
            throw this.createFailure(exception);
        }

        return true;
    }
}
