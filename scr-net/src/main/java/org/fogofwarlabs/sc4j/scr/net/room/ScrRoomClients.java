package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkRules;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;

/**
 * Opens the room clients of the multiplayer screens.
 */
public final class ScrRoomClients {
    private static final @NotNull Logger LOGGER = Logger.of(ScrRoomClients.class);

    /**
     * Creates a {@link ScrRoomClient} instance for a player on a network, which publishes the player's presence; the client owns the
     * network and closes it.
     * <p>
     * The client is an {@link EngineRoomClient} with the rules an extension creates for the network
     * ({@link ScrNetworkExtensionUtils#createRules}) if the network is a Beacon.Link network of a known session identity. Otherwise the client
     * is a {@link LanClient}.
     *
     * @param work       the scope the client's work scopes are opened in, such as the client's scope
     * @param playerName the player's name
     * @param network    the network
     * @param mapFolders the map folders a joiner searches for the game's map and saved game and downloads a missing map into
     * @param files      the files of the mod, among which the map of a joiner's saved game is found
     * @return the created {@link ScrRoomClient} instance
     */
    public static @NotNull ScrRoomClient open(@NotNull WorkScope work,
                                              @NotNull String playerName,
                                              @NotNull NetworkProvider network,
                                              @NotNull MapFolders mapFolders, @NotNull ModFiles files) {
        ScrNetworkRules rules = ScrNetworkExtensionUtils.createRules(network.getBeaconLinkSession());

        if (rules == null) {
            return LanClient.open(work, playerName, network, mapFolders, files);
        }

        if (network instanceof BeaconLinkProvider provider) {
            SessionIdentity identity = provider.getSessionIdentity();

            if (identity != null) {
                return EngineRoomClient.open(work, playerName, provider, identity, rules.getSessionRules(), rules.getWaitingTimes(),
                                             new ScrLobbyMaps(mapFolders, rules.getMaximumMapLength()));
            }
        }

        LOGGER.warning("ENGINE ROOM: the network {0} plays no engine rooms; its games use the native lobby.", network);

        return LanClient.open(work, playerName, network, mapFolders, files);
    }


    private ScrRoomClients() {
    }
}
