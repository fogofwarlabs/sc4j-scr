package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.jetbrains.annotations.NotNull;

/**
 * Chooses who receives the local player's chat and from whom the local player receives chat.
 * <p>
 * The chosen recipient, the send mask and the receive filter are values of the game context that follow the local player
 * ({@link GameContext#getChatRecipient}, {@link GameContext#getChatSendMask}, {@link GameContext#getChatReceiveFilter}). A mask has a bit for each of
 * the network player IDs {@code 0} through {@code 14}, and bit {@code 15} stands for the observers.
 */
public final class ChatRecipients {
    /**
     * The recipient of every player.
     */
    public static final int RECIPIENT_ALL = 8;
    /**
     * The recipient of the allies.
     */
    public static final int RECIPIENT_ALLIES = 9;
    /**
     * The recipient of the observers.
     */
    public static final int RECIPIENT_OBSERVERS = 10;

    /**
     * The mask that names every player and the observers.
     */
    public static final int ALL_MASK = 0xFFFF;
    /**
     * The mask that names the observers.
     */
    public static final int OBSERVERS_MASK = 0x8000;

    /**
     * The bits of a player ID that select the player's bit of a mask.
     */
    private static final int MASK_ID_BITS = 15;
    /**
     * The bits of a sender's player ID that select the bit of the receive filter.
     */
    private static final int FILTER_ID_BITS = 31;


    private static int createPlayerBit(int playerId) {
        return 1 << (playerId & MASK_ID_BITS);
    }


    private final @NotNull Game game;

    /**
     * Creates a {@link ChatRecipients} instance for one game.
     *
     * @param game the game whose chat the instance directs
     */
    public ChatRecipients(@NotNull Game game) {
        this.game = game;
    }


    /**
     * Sets the values of a new game: every sender is received, the send mask names the allies, and the recipient is the observers for an
     * observer, the allies in a team game or a Top vs Bottom game ({@link GameContext#getGameType()}) that allows alliances outside replay
     * playback, and every player otherwise.
     */
    public void start() {
        GameContext context = this.game.getGameContext();
        boolean teamedGame = this.game.isTeamGame() || context.getGameType() == GameTemplate.TYPE_TOP_VS_BOTTOM;
        int recipient = RECIPIENT_ALL;

        if (this.game.getLocalVision().isObserver()) {
            recipient = RECIPIENT_OBSERVERS;
        } else if (teamedGame && !this.game.isReplayPlayback() && this.game.areAlliancesAllowed()) {
            recipient = RECIPIENT_ALLIES;
        }

        context.setChatReceiveFilter(ALL_MASK);
        context.setChatSendMask(this.createAlliesMask());
        context.setChatRecipient(recipient);
    }

    /**
     * Chooses the recipient and sets the send mask to it, as the messaging dialog does. The writes run through the game's local action journal
     * ({@link InterfaceLink#runLocalAction}).
     *
     * @param recipient the recipient: a slot (a force in a team game), {@link #RECIPIENT_ALL}, {@link #RECIPIENT_ALLIES} or
     *                  {@link #RECIPIENT_OBSERVERS}
     */
    public void choose(int recipient) {
        this.game.getInterfaceLink().runLocalAction(() -> {
            int mask = switch (recipient) {
                case RECIPIENT_ALL -> ALL_MASK;
                case RECIPIENT_ALLIES -> this.createAlliesMask();
                case RECIPIENT_OBSERVERS -> OBSERVERS_MASK;
                default -> this.addRecipient(0, recipient);
            };

            this.game.getGameContext().setChatRecipient(recipient);
            this.game.getGameContext().setChatSendMask(mask);
        });
    }

    /**
     * Rebuilds the send mask after the local player's alliances changed, while the recipient is the allies.
     *
     * @param player the player whose alliances changed
     */
    void updateAllies(int player) {
        GameContext context = this.game.getGameContext();

        if (player == this.game.getInterfaceLink().getLocalPlayerIds().getLocalPlayer() && context.getChatRecipient() == RECIPIENT_ALLIES) {
            context.setChatSendMask(this.createAlliesMask());
        }
    }

    /**
     * Tests the receive filter for a sender.
     *
     * @param senderId the sender's network player ID
     * @return {@code true} if the filter lets the sender's chat through, {@code false} otherwise
     */
    public boolean isReceived(int senderId) {
        return (this.game.getGameContext().getChatReceiveFilter() >>> (senderId & FILTER_ID_BITS) & 1) != 0;
    }

    /**
     * Creates the mask of the local player's allies: in a team game the human members of the forces of the allied slots, otherwise the allied
     * slots. An observer has no allies.
     *
     * @return the mask
     */
    public int createAlliesMask() {
        PlayerRelations relations = this.game.getPlayerTable().getPlayerRelations();
        int local = this.game.getInterfaceLink().getLocalPlayerIds().getLocalPlayer();
        int mask = 0;

        if (this.game.getLocalVision().isObserver() || relations == null || local < 0 || local >= PlayerTable.PLAYER_SLOTS) {
            return mask;
        }

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Player player = this.game.getPlayerTable().getPlayer(slot);

            if (player == null || relations.getAlliance(local, slot) == 0) {
                continue;
            }

            mask |= this.game.isTeamGame() ? this.createForceMask(player.getTeam()) : createPlayerBit(player.getId());
        }

        return mask;
    }

    /**
     * Creates the mask of a chat line to the chosen recipient alone: the stored send mask ({@link GameContext#getChatSendMask}) with the local
     * player and the recipient added in a team game, the local player and the recipient otherwise, and the stored send mask for an observer
     * outside a team game.
     *
     * @return the mask
     */
    public int createRecipientMask() {
        GameContext context = this.game.getGameContext();

        return this.addRecipient(context.getChatSendMask(), context.getChatRecipient());
    }

    /**
     * Applies a single recipient to a mask: a team game adds the local player's force and the recipient's force to it, an observer keeps it, and
     * any other game replaces it by the local player and the recipient.
     *
     * @param mask      the mask
     * @param recipient the recipient, a slot or a force in a team game
     * @return the resulting mask
     */
    private int addRecipient(int mask, int recipient) {
        PlayerTable players = this.game.getPlayerTable();
        int local = this.game.getInterfaceLink().getLocalPlayerIds().getLocalPlayer();
        Player localPlayer = local >= 0 && local < PlayerTable.PLAYER_SLOTS ? players.getPlayer(local) : null;

        if (this.game.isTeamGame()) {
            return mask | this.createForceMask(recipient) | (localPlayer == null ? 0 : this.createForceMask(localPlayer.getTeam()));
        }

        if (this.game.getLocalVision().isObserver()) {
            return mask;
        }

        int result = localPlayer == null ? 0 : createPlayerBit(localPlayer.getId());

        if (PlayerTable.isObserverSlot(recipient)) {
            return result | createPlayerBit(recipient);
        }

        Player player = recipient >= 0 && recipient < PlayerTable.PLAYER_SLOTS ? players.getPlayer(recipient) : null;

        return player == null ? result : result | createPlayerBit(player.getId());
    }

    /**
     * Creates the mask of the human players of a force.
     *
     * @param force the force
     * @return the mask
     */
    private int createForceMask(int force) {
        int mask = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Player player = this.game.getPlayerTable().getPlayer(slot);

            if (player != null && player.getType() == PlayerTypes.HUMAN && player.getTeam() == force) {
                mask |= createPlayerBit(player.getId());
            }
        }

        return mask;
    }
}
