package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.FailureTextUtils;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueNavigator;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A LAN game that the launch options host ({@link HostLaunch}) or join ({@link JoinLaunch}) without input in the menus. The screens that run the room
 * carry out the setup of the local player with it ({@link #prepare}). A launch whose game cannot be hosted or joined ends the run with an exception
 * ({@link #createFailure}).
 */
public abstract class LanLaunch {
    private final int race;
    private final @Nullable String playerName;
    private final boolean briefingSkipped;

    /**
     * The room slot index in which the local player held the whole setup, or {@link PlayerSlots#NO_SLOT}.
     */
    private int preparedSlot;

    /**
     * Creates a {@link LanLaunch} instance.
     *
     * @param race            the race of the local player ({@link MeleeGameSetup#parseRace}); a Use Map Settings slot takes it only if the map lets the player choose
     * @param playerName      the name of the local player, or {@code null} for the name of the client's player
     * @param briefingSkipped whether the ready room reports the local player ready as soon as the briefing is open
     */
    LanLaunch(int race, @Nullable String playerName, boolean briefingSkipped) {
        this.race            = race;
        this.playerName      = playerName;
        this.briefingSkipped = briefingSkipped;

        this.preparedSlot = PlayerSlots.NO_SLOT;
    }

    /**
     * Finds the name of the local player in the launch.
     *
     * @return the name, or {@code null} for the name of the client's player
     */
    public @Nullable String findPlayerName() {
        return this.playerName;
    }

    /**
     * @return the screen that carries out the launch
     */
    public abstract GlueNavigator.@NotNull Destination getScreen();

    /**
     * @return {@code true} if the ready room reports the local player ready as soon as the briefing is open, {@code false} if the player does
     */
    boolean isBriefingSkipped() {
        return this.briefingSkipped;
    }

    /**
     * Formats the message of a launch that failed.
     *
     * @param reason why the game cannot be hosted or joined
     * @return the message, which names the game of the launch and the reason
     */
    abstract @NotNull String formatFailure(@NotNull String reason);


    /**
     * Creates the exception that ends a run whose LAN game cannot be hosted or joined.
     *
     * @param reason why the game cannot be hosted or joined
     * @return the created {@link IllegalStateException} instance
     */
    final @NotNull IllegalStateException createFailure(@NotNull String reason) {
        return Exceptions.newIllegalStateException("{0}", this.formatFailure(reason));
    }

    /**
     * Creates the exception that ends a run whose LAN game cannot be hosted or joined because of an exception.
     *
     * @param cause the exception, whose description is the reason ({@link FailureTextUtils#describe})
     * @return the created {@link IllegalStateException} instance
     */
    final @NotNull IllegalStateException createFailure(@NotNull Exception cause) {
        return Exceptions.newIllegalStateException(cause, "{0}", this.formatFailure(FailureTextUtils.describe(cause)));
    }

    /**
     * Carries out the setup in the room: each call sends one request of {@link #requestSetup} until the room held the whole setup once. Later
     * calls send nothing, so the player can change the setup in the lobby, until the local player is in another slot: a slot keeps its race when
     * the players change, so the setup is requested again there.
     * <p>
     * A screen calls it after every update of the room in which the local player has a player slot. The host sends the start command after the slots
     * ({@link ScrGameRoom#areSlotsSent}), so a joining player requests its setup before the start command reaches it, and the host still answers such
     * a request within the shortest start countdown.
     *
     * @param lobby     the lobby, which has reached its lobby state
     * @param localSlot the room slot index of the local player
     * @return {@code true} if the room held the whole setup with the local player in this slot, {@code false} if a request was sent
     */
    boolean prepare(@NotNull ScrGameRoom lobby, int localSlot) {
        if (this.preparedSlot != localSlot) {
            this.preparedSlot = this.requestSetup(lobby, localSlot) ? localSlot : PlayerSlots.NO_SLOT;
        }

        return this.preparedSlot == localSlot;
    }

    /**
     * Requests the next part of the setup that the room does not hold yet, at most one request per call. A request is repeated on the next call until
     * the room slots show it. The default setup is the race of the local player.
     *
     * @param lobby     the lobby, which has reached its lobby state
     * @param localSlot the room slot index of the local player
     * @return {@code true} if the room holds the whole setup, {@code false} if a request was sent
     */
    boolean requestSetup(@NotNull ScrGameRoom lobby, int localSlot) {
        boolean selectable = !lobby.getOptions().isUseMapSettings() || lobby.isRaceSelectable(localSlot);

        if (!selectable || lobby.getRecord(localSlot).getRace() == this.race) {
            return true;
        }

        lobby.changeRace(localSlot, this.race);

        return false;
    }
}
