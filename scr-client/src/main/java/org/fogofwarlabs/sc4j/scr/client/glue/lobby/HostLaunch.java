package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueNavigator;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.fogofwarlabs.sc4j.scr.net.room.ScrRoomClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * A LAN game that the launch options host ({@code --lan} with {@code --melee} or {@code --ums}). The lobby screen hosts the map ({@link #host}),
 * moves the players of the launch to their slots, requests the setup from the room as the controls of the host do ({@link #prepare}), and starts the
 * game once the human players of the launch are in the room ({@link #hasPlayers}) and the start checks of the room pass. A slot that a player of the
 * launch cannot take ends the run ({@link #findSlotFailure}).
 */
public final class HostLaunch extends LanLaunch {
    /**
     * Lists the room slots that the map and the game type give to players, in slot order. The slot number of a player is an index of this list.
     */
    private static @NotNull List<@NotNull Integer> listPlayerSlots(@NotNull ScrGameRoom lobby) {
        return IntStream.range(0, PlayerTable.PLAYABLE_PLAYER_SLOTS).filter(lobby::isPlayerSlot).boxed().toList();
    }

    private static int countSlots(@NotNull ScrGameRoom lobby, int type) {
        return (int) IntStream.range(0, PlayerTable.PLAYABLE_PLAYER_SLOTS).filter(slot -> lobby.getRecord(slot).getType() == type).count();
    }

    private static boolean isHolder(MeleeGameSetup.@NotNull PlayerRecord record, @NotNull String name) {
        return PlayerSlots.isPlayerRecord(record) && record.getName().equals(name);
    }

    /**
     * Finds the room slot of a player or an observer by name.
     *
     * @return the room slot index, or {@link PlayerSlots#NO_SLOT} if nobody in the room has the name
     */
    private static int findPlayerSlot(@NotNull ScrGameRoom lobby, @NotNull String name) {
        for (int slot = 0; slot < LobbyTable.RECORDS; slot++) {
            if (isHolder(lobby.getRecord(slot), name)) {
                return slot;
            }
        }

        return PlayerSlots.NO_SLOT;
    }


    private final @NotNull LocalFile map;
    private final boolean usingMapSettings;
    private final int @NotNull [] computerRaces;
    private final int speed;
    private final @Nullable Integer randomSeed;

    private final int port;
    private final int players;
    /**
     * The slot numbers of the listed players by name ({@link #listPlayerSlots}).
     */
    private final @NotNull Map<@NotNull String, @NotNull Integer> playerSlots;

    private boolean computersPrepared;

    /**
     * Creates a {@link HostLaunch} instance.
     *
     * @param map              the map to host
     * @param usingMapSettings whether the game uses the map's settings ({@code --ums}) instead of melee
     * @param race             the race of the local player ({@link MeleeGameSetup#parseRace}); a Use Map Settings slot takes it only if the map lets the player choose
     * @param computerRaces    the races of the computer slots of a melee game ({@link MeleeGameSetup#parseRace}), in slot order
     * @param speed            the game speed, {@code 0} (Slowest) through {@code 6} (Fastest)
     * @param randomSeed       the seed of the game, or {@code null} for a seed from the clock
     * @param port             the UDP port of the game
     * @param players          the number of human players, the host included, that the game starts with
     * @param playerSlots      the slots of players by name, the host's own included, each as the index among the player slots of the map; a player without an entry keeps a slot that no entry names
     * @param playerName       the name of the local player, or {@code null} for the name of the client's player
     * @param briefingSkipped  whether the ready room reports the local player ready as soon as the briefing is open
     */
    public HostLaunch(@NotNull LocalFile map, boolean usingMapSettings,
                      int race, int @NotNull [] computerRaces,
                      int speed, @Nullable Integer randomSeed,
                      int port, int players, @NotNull Map<@NotNull String, @NotNull Integer> playerSlots,
                      @Nullable String playerName, boolean briefingSkipped) {
        super(race, playerName, briefingSkipped);

        this.map              = map;
        this.usingMapSettings = usingMapSettings;
        this.computerRaces    = computerRaces.clone();
        this.speed            = speed;
        this.randomSeed       = randomSeed;

        this.port        = port;
        this.players     = players;
        this.playerSlots = Collections.unmodifiableMap(new LinkedHashMap<>(playerSlots));

        this.computersPrepared = false;
    }

    /**
     * @return the screen that carries out the launch
     */
    @Override
    public GlueNavigator.@NotNull Destination getScreen() {
        return GlueNavigator.Destination.GAME_LOBBY;
    }

    /**
     * Formats the message of a launch that failed.
     *
     * @param reason why the game cannot be hosted or joined
     * @return the message, which names the game of the launch and the reason
     */
    @Override
    @NotNull String formatFailure(@NotNull String reason) {
        return "The LAN game of the map " + this.map.getName() + " cannot be hosted on port " + this.port + ": " + reason;
    }

    /**
     * @return the game type of the hosted game: {@link RoomGameOptions#USE_MAP_SETTINGS} or {@link RoomGameOptions#MELEE}
     */
    @NotNull RoomGameOptions getOptions() {
        return this.usingMapSettings ? RoomGameOptions.USE_MAP_SETTINGS : RoomGameOptions.MELEE;
    }


    /**
     * Hosts the map of the launch on the port of the launch as a game named after the client's player, as the create game screen hosts a chosen
     * map. A map that cannot be read or has no start slots is refused before the game is created.
     *
     * @param client           the room client that hosts the game
     * @param mapCompatibility whether the map is read with the relaxed {@code 1.16}-era map rules
     * @throws IllegalStateException if the map cannot be read or has no start slots, or the game cannot be created
     */
    void host(@NotNull ScrRoomClient client, boolean mapCompatibility) {
        MapInformation information;

        try {
            information = MapInformation.read(this.map, mapCompatibility);
        } catch (IOException | RuntimeException exception) {
            throw this.createFailure(exception);
        }

        if (information.getStartSlots() == 0) {
            throw this.createFailure("the map has no start slots");
        }

        try {
            ScrRoomClient.HostedMap hostedMap = ScrRoomClient.HostedMap.read(this.map, information.getMap(), information.getName());

            client.host(client.getPlayerName(), hostedMap, this.getOptions(), this.speed, this.port);
        } catch (IOException | RuntimeException exception) {
            throw this.createFailure(exception);
        }

        ScrGameRoom room = client.getRoom();
        Integer seed = this.randomSeed;

        if (room != null && seed != null) {
            room.setSeedSource(() -> seed);
        }
    }

    /**
     * Finds why a listed player cannot take its slot: the map has no such slot, a computer holds it, or it is closed.
     *
     * @param lobby the lobby, which has reached its lobby state
     * @return the reason, or {@code null} if every listed player can take its slot
     */
    @Nullable String findSlotFailure(@NotNull ScrGameRoom lobby) {
        List<Integer> roomSlots = listPlayerSlots(lobby);

        for (Map.Entry<String, Integer> entry : this.playerSlots.entrySet()) {
            String name = entry.getKey();
            int slot = entry.getValue();

            if (slot >= roomSlots.size()) {
                return "the map has " + roomSlots.size() + " player slots; the slot of " + name + " must be 0 through " + (roomSlots.size() - 1);
            }

            int type = lobby.getRecord(roomSlots.get(slot)).getType();

            if (type == MeleeGameSetup.TYPE_COMPUTER) {
                return "slot " + slot + " of " + name + " holds a computer player";
            }

            if (type != LobbyTable.TYPE_OPEN && type != PlayerTypes.HUMAN) {
                return "slot " + slot + " of " + name + " is closed";
            }
        }

        return null;
    }

    /**
     * Carries out the setup in the room: each call sends one request of {@link #requestSetup} until the room held the whole setup once. Later
     * calls send nothing, so the player can change the setup in the lobby, until the local player is in another slot: a slot keeps its race when
     * the players change, so the setup is requested again there.
     *
     * @param lobby     the lobby, which has reached its lobby state
     * @param localSlot the room slot index of the local player
     * @return {@code true} if the room held the whole setup with the local player in this slot, {@code false} if a request was sent or a swap is under way
     * @implSpec The listed players of the room are moved to their slots first ({@link #placePlayers}), also after the room held the setup.
     */
    @Override
    boolean prepare(@NotNull ScrGameRoom lobby, int localSlot) {
        return this.placePlayers(lobby) && super.prepare(lobby, localSlot);
    }

    /**
     * Moves the listed players that are in the room to their slots, one swap per call, as the host's slot menu does; the player of the slot takes
     * the slot that the listed player leaves.
     * <p>
     * The two slots of a swap are closed to joining players until it is executed. A player moves to an open slot only while the room has another
     * open slot for every player that is still to join; otherwise the move waits for these players.
     *
     * @return {@code true} if no swap was requested and no change of a room slot is pending, {@code false} otherwise
     */
    private boolean placePlayers(@NotNull ScrGameRoom lobby) {
        if (this.playerSlots.isEmpty()) {
            return true;
        }

        if (lobby.hasPendingSlots()) {
            return false;
        }

        List<Integer> roomSlots = listPlayerSlots(lobby);
        int absent = (int) this.playerSlots.keySet().stream().filter(name -> findPlayerSlot(lobby, name) == PlayerSlots.NO_SLOT).count();
        int expected = Math.max(absent, this.players - countSlots(lobby, PlayerTypes.HUMAN));
        boolean openSlotSpare = countSlots(lobby, LobbyTable.TYPE_OPEN) > expected;

        for (Map.Entry<String, Integer> entry : this.playerSlots.entrySet()) {
            int target = roomSlots.get(entry.getValue());
            MeleeGameSetup.PlayerRecord holder = lobby.getRecord(target);
            int current = findPlayerSlot(lobby, entry.getKey());

            if (current == PlayerSlots.NO_SLOT || isHolder(holder, entry.getKey()) || holder.getType() == LobbyTable.TYPE_OPEN && !openSlotSpare) {
                continue;
            }

            lobby.swapSlots(current, target);

            return false;
        }

        return true;
    }

    /**
     * Requests the next part of the setup that the room does not hold yet, at most one request per call. A request is repeated on the next call until
     * the room slots show it. The default setup is the race of the local player.
     *
     * @param lobby     the lobby, which has reached its lobby state
     * @param localSlot the room slot index of the local player
     * @return {@code true} if the room holds the whole setup, {@code false} if a request was sent
     * @implSpec In a melee game the setup also has the computer slots, in slot order, with their races. They leave out the slots of the listed players
     *         and are requested until the room held all of them once.
     */
    @Override
    boolean requestSetup(@NotNull ScrGameRoom lobby, int localSlot) {
        if (!super.requestSetup(lobby, localSlot)) {
            return false;
        }

        if (this.usingMapSettings || this.computersPrepared) {
            return true;
        }

        List<Integer> roomSlots = listPlayerSlots(lobby);
        List<Integer> listedSlots = this.playerSlots.values().stream().map(roomSlots::get).toList();
        int placed = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && placed < this.computerRaces.length; slot++) {
            if (slot == localSlot || !lobby.isComputerSlotAllowed(slot) || listedSlots.contains(slot)) {
                continue;
            }

            MeleeGameSetup.PlayerRecord record = lobby.getRecord(slot);

            if (record.getType() == LobbyTable.TYPE_OPEN) {
                lobby.setSlotState(slot, LobbyTable.SLOT_COMPUTER);

                return false;
            }

            if (record.getType() != MeleeGameSetup.TYPE_COMPUTER) {
                continue;
            }

            if (record.getRace() != this.computerRaces[placed]) {
                lobby.changeRace(slot, this.computerRaces[placed]);

                return false;
            }

            placed++;
        }

        this.computersPrepared = true;

        return true;
    }

    /**
     * Checks whether the human players of the launch are in the player slots of the room. Observers do not count.
     *
     * @param lobby the lobby
     * @return {@code true} if at least the number of human players of the launch has a player slot and every listed player has its own, {@code false} otherwise
     */
    boolean hasPlayers(@NotNull ScrGameRoom lobby) {
        List<Integer> roomSlots = listPlayerSlots(lobby);

        for (Map.Entry<String, Integer> entry : this.playerSlots.entrySet()) {
            if (!isHolder(lobby.getRecord(roomSlots.get(entry.getValue())), entry.getKey())) {
                return false;
            }
        }

        return countSlots(lobby, PlayerTypes.HUMAN) >= this.players;
    }
}
