package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplaySettings;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the chat recipient, the send mask and the receive filter: the values a game starts with, a chosen recipient, and the masks an EUD write
 * of the game context changes.
 */
final class ChatRecipientsTest {
    private static final int MAP_SIZE = 8;
    private static final int TILESET = 0;
    private static final int RANDOM_SEED = 1;
    private static final int UNIT_CAPACITY = 4;

    /**
     * The local player, its ally and an enemy, whose network player IDs differ from their slots.
     */
    private static final int LOCAL_PLAYER = 1;
    private static final int ALLY = 2;
    private static final int ENEMY = 3;
    private static final int PLAYER_ID_OFFSET = 3;

    private static final int LOCAL_BIT = 1 << LOCAL_PLAYER + PLAYER_ID_OFFSET;
    private static final int ALLY_BIT = 1 << ALLY + PLAYER_ID_OFFSET;
    private static final int ENEMY_BIT = 1 << ENEMY + PLAYER_ID_OFFSET;

    /**
     * The forces of the local player and of the ally and the enemy.
     */
    private static final int LOCAL_FORCE = 1;
    private static final int OTHER_FORCE = 2;

    private static final int NO_TEAMS = 0;
    private static final int TEAM_SIZE = 2;

    private static final int ALLIED = 1;
    private static final int NOT_ALLIED = 0;

    /**
     * Creates a {@link Game} instance of three humans that allows alliances, the local player allied with itself and its ally.
     *
     * @param localSlot the local slot, a player's or an observer's
     * @param teamSize  the slots of a team, or {@code 0} outside a team game
     * @return the created {@link Game} instance
     */
    private static @NotNull Game createGame(int localSlot, int teamSize) {
        Game game = Game.create(null, new GameMap(MAP_SIZE, MAP_SIZE, TILESET, new int[MAP_SIZE * MAP_SIZE]), RANDOM_SEED);
        int[] playerTypes = new int[PlayerTable.PLAYER_SLOTS];

        for (int player : new int[]{LOCAL_PLAYER, ALLY, ENEMY}) {
            playerTypes[player] = PlayerTypes.HUMAN;

            game.getPlayerTable().setPlayer(player, new Player(player,
                                                               player + PLAYER_ID_OFFSET,
                                                               PlayerTypes.HUMAN,
                                                               ScrRaceIds.TERRAN,
                                                               player == LOCAL_PLAYER ? LOCAL_FORCE : OTHER_FORCE));
        }

        PlayerRelations relations = new PlayerRelations(playerTypes, false, false, false);

        for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
            relations.setAlliance(LOCAL_PLAYER, player, player == LOCAL_PLAYER || player == ALLY ? ALLIED : NOT_ALLIED);
        }

        game.getPlayerTable().setPlayerRelations(relations);
        game.getUnitSystem().initializeUnitPool(UNIT_CAPACITY);
        game.getInterfaceLink().setLocalPlayerIds(new LocalPlayerIds(localSlot, localSlot));
        game.setSelection(new UnitSelection(game.getUnitSystem().requireUnitPool(), false, teamSize, localSlot));
        game.setGameSettings(new ReplaySettings(0, 0, 0, 0, 0, 0, 0, 0, 1, teamSize, 0, 0, 0, 0, 0, new boolean[PlayerTable.PLAYABLE_PLAYER_SLOTS]));

        return game;
    }

    private static void assertStart(@NotNull Game game, int gameType, int recipient, int sendMask, @NotNull String message) {
        GameContext context = game.getGameContext();

        context.setGameHeaderSection(new ReplayHeaderBuilder().setGameType(gameType, 0).build());
        game.getChatRecipients().start();

        Assertions.assertEquals(recipient, context.getChatRecipient(), message);
        Assertions.assertEquals(sendMask, context.getChatSendMask(), message);
        Assertions.assertEquals(ChatRecipients.ALL_MASK, context.getChatReceiveFilter(), message);
    }


    @Test
    void start_should_choose_the_recipient_by_the_game_and_the_local_slot() {
        Game replay = createGame(LOCAL_PLAYER, TEAM_SIZE);

        replay.setReplayPlayback(true);

        assertStart(createGame(LOCAL_PLAYER, NO_TEAMS), GameTemplate.TYPE_MELEE, ChatRecipients.RECIPIENT_ALL, LOCAL_BIT | ALLY_BIT,
                    "a game without teams");
        assertStart(createGame(LOCAL_PLAYER, NO_TEAMS), GameTemplate.TYPE_TOP_VS_BOTTOM, ChatRecipients.RECIPIENT_ALLIES, LOCAL_BIT | ALLY_BIT,
                    "a Top vs Bottom game");
        assertStart(createGame(LOCAL_PLAYER, TEAM_SIZE), GameTemplate.TYPE_MELEE, ChatRecipients.RECIPIENT_ALLIES,
                    LOCAL_BIT | ALLY_BIT | ENEMY_BIT, "a team game names every human of the allies' forces");
        assertStart(replay, GameTemplate.TYPE_TOP_VS_BOTTOM, ChatRecipients.RECIPIENT_ALL, LOCAL_BIT | ALLY_BIT | ENEMY_BIT, "a replay");
        assertStart(createGame(PlayerTable.FIRST_OBSERVER_SLOT, NO_TEAMS), GameTemplate.TYPE_MELEE, ChatRecipients.RECIPIENT_OBSERVERS, 0,
                    "an observer has no allies");
    }

    @Test
    void choose_should_store_the_recipient_and_its_send_mask() {
        Game game = createGame(LOCAL_PLAYER, NO_TEAMS);
        GameContext context = game.getGameContext();
        ChatRecipients recipients = game.getChatRecipients();

        recipients.choose(ENEMY);

        Assertions.assertEquals(ENEMY, context.getChatRecipient());
        Assertions.assertEquals(LOCAL_BIT | ENEMY_BIT, context.getChatSendMask());

        recipients.choose(ChatRecipients.RECIPIENT_ALL);

        Assertions.assertEquals(ChatRecipients.ALL_MASK, context.getChatSendMask());

        recipients.choose(ChatRecipients.RECIPIENT_OBSERVERS);

        Assertions.assertEquals(ChatRecipients.OBSERVERS_MASK, context.getChatSendMask());
    }

    @Test
    void create_recipient_mask_should_follow_the_written_recipient_and_send_mask() {
        Game game = createGame(LOCAL_PLAYER, NO_TEAMS);
        Game teams = createGame(LOCAL_PLAYER, TEAM_SIZE);

        game.getGameContext().setChatRecipient(ALLY);
        game.getGameContext().setChatSendMask(ChatRecipients.OBSERVERS_MASK);

        Assertions.assertEquals(LOCAL_BIT | ALLY_BIT, game.getChatRecipients().createRecipientMask(), "a game without teams builds the mask anew");

        teams.getGameContext().setChatRecipient(OTHER_FORCE);
        teams.getGameContext().setChatSendMask(ChatRecipients.OBSERVERS_MASK);

        Assertions.assertEquals(ChatRecipients.OBSERVERS_MASK | LOCAL_BIT | ALLY_BIT | ENEMY_BIT, teams.getChatRecipients().createRecipientMask(),
                                "a team game adds the forces to the stored mask");

        // A recipient that names no player reaches the local player alone.
        game.getGameContext().setChatRecipient(0xFF);

        Assertions.assertEquals(LOCAL_BIT, game.getChatRecipients().createRecipientMask());
    }

    @Test
    void is_received_should_read_the_bit_of_the_sender_in_the_filter() {
        Game game = createGame(LOCAL_PLAYER, NO_TEAMS);
        ChatRecipients recipients = game.getChatRecipients();

        recipients.start();
        game.getGameContext().setChatReceiveFilter(ChatRecipients.ALL_MASK & ~ENEMY_BIT);

        Assertions.assertTrue(recipients.isReceived(ALLY + PLAYER_ID_OFFSET));
        Assertions.assertFalse(recipients.isReceived(ENEMY + PLAYER_ID_OFFSET));
        Assertions.assertTrue(recipients.isReceived(PlayerTable.FIRST_OBSERVER_SLOT));
    }

    @Test
    void set_alliances_should_rebuild_the_send_mask_of_the_local_player_that_chats_to_its_allies() {
        Game game = createGame(LOCAL_PLAYER, NO_TEAMS);
        GameContext context = game.getGameContext();
        int nobody = 0;

        game.getChatRecipients().choose(ChatRecipients.RECIPIENT_ALLIES);

        Assertions.assertEquals(LOCAL_BIT | ALLY_BIT, context.getChatSendMask());

        game.getPlayerDeparture().setAlliances(ENEMY, nobody);

        Assertions.assertEquals(LOCAL_BIT | ALLY_BIT, context.getChatSendMask(), "another player's alliances leave the mask");

        game.getPlayerDeparture().setAlliances(LOCAL_PLAYER, nobody);

        Assertions.assertEquals(game.getChatRecipients().createAlliesMask(), context.getChatSendMask());
        Assertions.assertEquals(0, context.getChatSendMask() & ALLY_BIT);

        game.getChatRecipients().choose(ChatRecipients.RECIPIENT_ALL);
        game.getPlayerDeparture().setAlliances(LOCAL_PLAYER, nobody);

        Assertions.assertEquals(ChatRecipients.ALL_MASK, context.getChatSendMask(), "another recipient keeps its mask");
    }
}
