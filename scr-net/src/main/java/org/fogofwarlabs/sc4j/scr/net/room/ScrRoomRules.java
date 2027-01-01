package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.beaconlink.api.HostedRoom;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.net.discovery.PublishedRoom;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.ScrRoomData;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Holds the slot rules of an SC:R game room on the engine lobby: the host checks and applies each change by the native lobby table
 * ({@link LobbyTable}) of the room ({@link ScrRoomTable#createTable}).
 * <ul>
 * <li>{@link RoomChange.SetTeam} of the member's own slot asks to move into a force: under Use Map Settings, when the force has no computer
 * slot, the slot the force change reserves ({@link LobbyTable#reserveForceSlot}), else the force's open slot of a move request
 * ({@link LobbyTable#reserveMoveSlot}); it resolves into taking that slot.</li>
 * <li>{@link RoomChange.Observe} takes the open observer slot of a move to the observers ({@link LobbyTable#reserveObserverMoveSlot}).</li>
 * <li>{@link RoomChange.SetFaction} and {@link RoomChange.SetColor} are the race and color requests ({@link LobbyTable#isRaceChangeAllowed},
 * {@link LobbyTable#applyColorRequest}); a slot without faction asks for Random.</li>
 * <li>The host's {@link RoomChange.SetSlotState} is the slot state change ({@link LobbyTable#applySlotState}) and its
 * {@link RoomChange.SwapSlots} the swap ({@link LobbyTable#swapSlots}).</li>
 * <li>A member's {@link RoomChange.Join}, also that of the host, takes the slot of the native placement ({@link LobbyTable#placePlayer}) and is
 * refused if the placement finds none. A member's {@link RoomChange.Leave} releases its slot to the state the map gives it
 * ({@link LobbyTable#releaseSlot}).</li>
 * <li>{@link RoomChange.SetReady} follows the engine's default check and applies as it is; every other change is refused.</li>
 * </ul>
 * <p>
 * A change can affect more slots than it names: a team game's whole force, a computer's Random race, a changed slot's default color. The
 * resolved room has every slot as the changed lobby table has it, and its capacity is the number of its open and held slots
 * ({@link ScrRoomTable#applyTable}).
 * <p>
 * A room is ready to start when every member has the map and holds a slot. The setup names the members and computers of the player slots
 * {@code 0..7}, the room's description is the encoded {@link ScrRoomData}, and the room lists its map by the map title the native lobby shows,
 * cut to fit a room listing ({@link #limitListedName}).
 */
public final class ScrRoomRules implements RoomRules {
    /**
     * Cuts a text to the longest prefix of whole characters whose UTF-8 form fits a name of a room listing: at most
     * {@value HostedRoom#MAXIMUM_NAME_LENGTH} bytes, the least listing limit.
     *
     * @param text the text
     * @return the prefix
     */
    public static @NotNull String limitListedName(@NotNull String text) {
        String limited = text;

        while (limited.getBytes(StandardCharsets.UTF_8).length > HostedRoom.MAXIMUM_NAME_LENGTH) {
            limited = limited.substring(0, limited.offsetByCodePoints(limited.length(), -1));
        }

        return limited;
    }


    private final @NotNull ScrRoomTable table;
    private final @NotNull String mapTitle;

    /**
     * Creates a {@link ScrRoomRules} instance.
     *
     * @param table    the lobby table of the room's map and game options
     * @param mapTitle the title of the room's map, the scenario name the native lobby shows, or an empty text for none
     */
    public ScrRoomRules(@NotNull ScrRoomTable table, @NotNull String mapTitle) {
        this.table    = table;
        this.mapTitle = mapTitle;
    }

    /**
     * Checks a change that a member requests, or the join of a member. The lobby refuses a host change ({@link RoomChange#isHostChange()}) of
     * another member than the host without a call of the rules. A guest whose join is refused is refused as if the room were full; if the join of
     * the host is refused, the room is not opened. A leave is not checked.
     * <p>
     * Allows a join by the engine's default check, any other change when the lobby table of the room applies it.
     *
     * @param room   the room
     * @param member the member that requests the change, or the joining member of a join
     * @param change the change
     * @return {@code true} if the host applies the change, {@code false} otherwise
     */
    @Override
    public boolean allows(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
        if (change instanceof RoomChange.Join) {
            return change.isAllowed(room, member);
        }

        return this.applyChange(this.table.createTable(room), room, member, change) != null;
    }

    /**
     * Resolves an allowed change into the room the host keeps, for example a request of a team into the slot of that team the host picks, a
     * swap of two slots ({@link RoomChange#swapSlots}), or a map change with the slots and capacity of the new map ({@link RoomState#withSlots},
     * {@link RoomState#withCapacity}). The rules may combine changes; the host keeps the resulting room without another check and announces it.
     * <p>
     * A join whose resulting room is {@code null} or lacks the joining member is refused as in {@link #allows}; a leave whose resulting room is
     * {@code null} or still has the leaving member is applied as it is ({@link RoomChange#apply}).
     * <p>
     * Applies the change to the lobby table of the room and the changed table to the room ({@link ScrRoomTable#applyTable}). The resulting room
     * of a join is {@code null} if the native placement finds no slot.
     *
     * @param room   the room
     * @param member the member that requests the change, or the joining or leaving member of a join or leave
     * @param change the change, which the rules allow
     * @return the resulting room, or {@code null} to apply none
     */
    @Override
    public @Nullable RoomState resolve(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
        LobbyTable changedTable = this.table.createTable(room);
        RoomState changed;

        if (change instanceof RoomChange.Join) {
            changed = this.applyJoin(changedTable, room, member);
        } else if (change instanceof RoomChange.Leave) {
            changed = this.applyLeave(changedTable, room, member);
        } else {
            RoomChange applied = this.applyChange(changedTable, room, member, change);

            changed = applied == null ? null : applied.apply(room, member);
        }

        return changed == null ? null : ScrRoomTable.applyTable(changed, changedTable);
    }

    /**
     * Checks whether the room's game can start as far as the room goes; the lobby also waits until every member reaches every other.
     * <p>
     * The room can start when every member has the map and holds a slot.
     *
     * @param room the room
     * @return {@code true} if the game can start, {@code false} otherwise
     */
    @Override
    public boolean isReadyToStart(@NotNull RoomState room) {
        for (RoomMember member : room.getMembers()) {
            if (member.getMapState() != LobbyMapState.PRESENT || room.findSlot(member) == null) {
                return false;
            }
        }

        return true;
    }

    /**
     * Creates the game setup of the room at the start.
     * <p>
     * The setup has a player of every member or computer of the player slots {@code 0..7}, the room's options and the seed.
     *
     * @param room the room
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance, with a player slot for every slot a member plays
     */
    @Override
    public @NotNull GameSetup createSetup(@NotNull RoomState room, long seed) {
        GameSetup.Builder builder = new GameSetup.Builder(room.getMap());

        for (RoomSlot slot : room.getSlots()) {
            if (slot.getIndex() < PlayerTable.PLAYABLE_PLAYER_SLOTS && slot.isPlayed()) {
                builder.addPlayer(slot.createPlayerSlot(null));
            }
        }

        return builder.setOptions(room.getOptions()).setSeed(seed).build();
    }

    /**
     * Creates the mod's data of the room's published description, for example its game type, which a room list shows before a room guest joins the
     * room.
     * <p>
     * The data is the encoded {@link ScrRoomData} of the room's game type, speed and map size.
     *
     * @param room the room
     * @return the data, at most {@value org.fogofwarlabs.sc4j.net.discovery.RoomDescription#MAXIMUM_MOD_DATA_LENGTH} bytes
     */
    @Override
    public byte @NotNull [] describe(@NotNull RoomState room) {
        ScrLobbyOptions options = ScrLobbyOptions.read(room.getOptions());
        RoomGameOptions gameOptions = options.getGameOptions();

        return new ScrRoomData(gameOptions.getTypeId(), gameOptions.getSubTypeId(), options.getSpeed(),
                               this.table.getMapWidth(), this.table.getMapHeight()).encode();
    }

    /**
     * Names the room's map in the room's published description, which a room list shows, for example the title the map file holds. The host
     * refuses a change whose listed name the directory's room listing does not take ({@link PublishedRoom#update}).
     * <p>
     * Names the map title, else the name of the map reference, cut to fit a room listing ({@link #limitListedName}).
     *
     * @param room the room
     * @return the listed map name, by default the name of the room's map reference ({@link MapReference#getName()})
     */
    @Override
    public @NotNull String describeMap(@NotNull RoomState room) {
        return limitListedName(this.mapTitle.isEmpty() ? room.getMap().getName() : this.mapTitle);
    }


    /**
     * Applies a member's join: the member takes the slot of the native placement.
     *
     * @return the room with the member, or {@code null} if the placement finds no slot
     */
    private @Nullable RoomState applyJoin(@NotNull LobbyTable changedTable, @NotNull RoomState room, @NotNull RoomMember member) {
        int index = changedTable.placePlayer(this.table.getOptions(), new boolean[LobbyTable.RECORDS], null, null, member.getPeer().getNumber(),
                                             member.getName(), 0, 0);
        RoomSlot slot = index < 0 ? null : room.findSlot(index);

        return slot == null ? null : RoomChange.takeSlot(slot).apply(room.withJoined(member), member);
    }

    /**
     * Applies a member's leave: the slot it holds is released.
     */
    private @NotNull RoomState applyLeave(@NotNull LobbyTable changedTable, @NotNull RoomState room, @NotNull RoomMember member) {
        RoomSlot slot = room.findSlot(member);

        if (slot != null) {
            changedTable.releaseSlot(slot.getIndex());
        }

        return room.withoutMember(member.getPeer());
    }

    /**
     * Applies a change to the room's lobby table.
     *
     * @return the change the host applies to the room, or {@code null} when the table refuses it
     */
    private @Nullable RoomChange applyChange(@NotNull LobbyTable changedTable, @NotNull RoomState room, @NotNull RoomMember member,
                                             @NotNull RoomChange change) {
        RoomSlot own = room.findSlot(member);
        int ownIndex = own == null ? -1 : own.getIndex();

        if (change instanceof RoomChange.SetTeam team) {
            return team.getSlotIndex() == ownIndex ? this.applyForce(changedTable, room, ownIndex, team.getTeam().getNumber()) : null;
        }

        if (change instanceof RoomChange.Observe) {
            int target = ownIndex < 0 ? -1 : changedTable.reserveObserverMoveSlot(ownIndex, new boolean[LobbyTable.RECORDS]);
            RoomSlot slot = target < 0 ? null : room.findSlot(target);

            if (slot == null) {
                return null;
            }

            changedTable.swapSlots(ownIndex, target);

            return RoomChange.takeSlot(slot);
        }

        if (change instanceof RoomChange.SetFaction faction) {
            return this.applyFaction(changedTable, room, ownIndex, faction);
        }

        if (change instanceof RoomChange.SetColor color) {
            return this.applyColor(changedTable, room, ownIndex, color);
        }

        if (change instanceof RoomChange.SetSlotState slotState) {
            return this.applySlotState(changedTable, room, ownIndex, slotState);
        }

        if (change instanceof RoomChange.SwapSlots swap) {
            int first = swap.getFirstSlotIndex();
            int second = swap.getSecondSlotIndex();

            if (first >= ScrRoomTable.SLOT_COUNT || second >= ScrRoomTable.SLOT_COUNT ||
                !LobbyTable.isSwapAllowed(LobbyTable.getSlotId(first), LobbyTable.getSlotId(second))) {
                return null;
            }

            changedTable.swapSlots(first, second);

            return swap;
        }

        return change instanceof RoomChange.SetReady && change.isAllowed(room, member) ? change : null;
    }

    /**
     * Applies a member's request to move into a force.
     */
    private @Nullable RoomChange applyForce(@NotNull LobbyTable changedTable, @NotNull RoomState room, int ownIndex, int force) {
        RoomGameOptions options = this.table.getOptions();
        boolean[] pendingSlots = new boolean[LobbyTable.RECORDS];
        int target;

        if (options.isUseMapSettings() && !changedTable.hasComputerSlot(force)) {
            target = changedTable.reserveForceSlot(options, ownIndex, force, pendingSlots);

            if (target >= 0) {
                changedTable.moveSlot(ownIndex, target);
            }
        } else {
            target = changedTable.reserveMoveSlot(ownIndex, force, pendingSlots);

            if (target >= 0) {
                changedTable.swapSlots(ownIndex, target);
            }
        }

        RoomSlot slot = target < 0 ? null : room.findSlot(target);

        return slot == null ? null : RoomChange.takeSlot(slot);
    }

    /**
     * Applies a member's race request.
     */
    private @Nullable RoomChange applyFaction(@NotNull LobbyTable changedTable, @NotNull RoomState room, int ownIndex,
                                              @NotNull RoomChange.SetFaction change) {
        RoomSlot slot = room.findSlot(change.getSlotIndex());
        int race = ScrRoomTable.getRace(change.findFaction());

        if (slot == null || ownIndex < 0 || !changedTable.isRaceChangeAllowed(this.table.getOptions(), slot.getIndex(), race, ownIndex, false)) {
            return null;
        }

        changedTable.applyRaceRequest(this.table.getOptions(), slot.getIndex(), race);

        return RoomChange.faction(slot, change.findFaction());
    }

    /**
     * Applies a member's color request.
     */
    private @Nullable RoomChange applyColor(@NotNull LobbyTable changedTable, @NotNull RoomState room, int ownIndex,
                                            @NotNull RoomChange.SetColor change) {
        RoomSlot slot = room.findSlot(change.getSlotIndex());

        if (slot == null || ownIndex < 0 ||
            changedTable.applyColorRequest(this.table.getOptions(), slot.getIndex(), change.getColorIndex(), ownIndex, false) < 0) {
            return null;
        }

        return RoomChange.color(slot, changedTable.getColor(slot.getIndex()));
    }

    /**
     * Applies the host's slot state change.
     */
    private @Nullable RoomChange applySlotState(@NotNull LobbyTable changedTable, @NotNull RoomState room, int ownIndex,
                                                @NotNull RoomChange.SetSlotState change) {
        int state = switch (change.getState()) {
            case COMPUTER -> LobbyTable.SLOT_COMPUTER;
            case OPEN -> LobbyTable.SLOT_OPEN;
            case CLOSED -> LobbyTable.SLOT_CLOSED;
            case HUMAN -> -1;
        };

        if (state < 0 || change.getSlotIndex() >= ScrRoomTable.SLOT_COUNT) {
            return null;
        }

        List<Integer> changed = changedTable.applySlotState(this.table.getOptions(), change.getSlotIndex(), state, ownIndex);

        if (changed == null || changed.isEmpty()) {
            return null;
        }

        int index = changed.contains(change.getSlotIndex()) ? change.getSlotIndex() : changed.getFirst();
        RoomSlot slot = room.findSlot(index);

        return slot == null ? null : RoomChange.slotState(slot, ScrRoomTable.getSlotState(changedTable.getRecord(index).getType()));
    }
}
