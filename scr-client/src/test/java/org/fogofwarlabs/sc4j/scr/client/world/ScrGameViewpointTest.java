package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the players of the SC:R game view: the local player is the game's local slot, and the viewed player is the player of the game's local
 * vision, which the view and the vision dialog both set.
 */
final class ScrGameViewpointTest {
    private static final int FIRST_PLAYER = 0;
    private static final int SECOND_PLAYER = 1;
    private static final int BOTH_PLAYERS = 1 << FIRST_PLAYER | 1 << SECOND_PLAYER;

    private static final int UNIT_POOL_CAPACITY = 1;
    /**
     * The team size of a selection that is not in a team game.
     */
    private static final int NO_TEAM_SIZE = 0;

    /**
     * Creates a {@link Game} instance on an empty map.
     *
     * @param replay    whether the game plays a replay
     * @param localSlot the local slot
     * @return the created {@link Game} instance
     */
    private static @NotNull Game createGame(boolean replay, int localSlot) {
        Game game = Game.create(null, new GameMap(1, 1, 0, new int[1]), 0);

        game.setReplayPlayback(replay);
        game.setSelection(new UnitSelection(new UnitPool(UNIT_POOL_CAPACITY), true, NO_TEAM_SIZE, localSlot));

        if (game.getLocalVision().isReplayOrObserver()) {
            game.getLocalVision().startReplayOrObserver();
        } else {
            game.getLocalVision().setComparisonMask(1 << localSlot);
        }

        return game;
    }

    @Test
    void game_shows_the_sight_of_its_local_player_only() {
        Game game = createGame(false, SECOND_PLAYER);
        ScrGameView view = new ScrGameView(game);
        Player local = game.getEngineGame().getPlayer(SECOND_PLAYER);

        Assertions.assertSame(local, view.findLocalPlayer());
        Assertions.assertSame(local, view.findViewedPlayer());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> view.setViewedPlayer(null));
        Assertions.assertSame(local, view.findViewedPlayer());
    }

    @Test
    void replay_viewer_follows_one_player_or_everything() {
        Game game = createGame(true, FIRST_PLAYER);
        LocalVision vision = game.getLocalVision();
        ScrGameView view = new ScrGameView(game);
        Player second = game.getEngineGame().getPlayer(SECOND_PLAYER);

        Assertions.assertNull(view.findLocalPlayer(), "a replay viewer plays no player");
        Assertions.assertNull(view.findViewedPlayer(), "a replay starts with the sight of every player");

        view.setViewedPlayer(second);

        Assertions.assertSame(second, view.findViewedPlayer());
        Assertions.assertEquals(1 << SECOND_PLAYER, vision.getReplayMask());
        Assertions.assertFalse(vision.isRevealed());

        vision.removePlayer(SECOND_PLAYER);

        Assertions.assertNull(view.findViewedPlayer(), "a viewed player removed from play leaves the sight of no player");
        Assertions.assertEquals(0, vision.getViewMask());
        Assertions.assertFalse(vision.isRevealed());

        vision.acceptDialog(BOTH_PLAYERS, false);

        Assertions.assertNull(view.findViewedPlayer(), "the vision dialog shows several players together");

        vision.acceptDialog(1 << FIRST_PLAYER, false);

        Assertions.assertSame(game.getEngineGame().getPlayer(FIRST_PLAYER), view.findViewedPlayer(), "the view follows the vision dialog");

        view.setViewedPlayer(null);

        Assertions.assertNull(view.findViewedPlayer());
        Assertions.assertTrue(vision.isRevealed());
        Assertions.assertNull(view.findLocalPlayer(), "the viewed player does not change the local player");
    }

    @Test
    void observer_sees_every_player_without_a_revealed_map() {
        Game game = createGame(false, PlayerTable.FIRST_OBSERVER_SLOT);
        LocalVision vision = game.getLocalVision();
        ScrGameView view = new ScrGameView(game);
        Player second = game.getEngineGame().getPlayer(SECOND_PLAYER);

        Assertions.assertNull(view.findLocalPlayer(), "an observer plays no player");

        view.setViewedPlayer(second);

        Assertions.assertSame(second, view.findViewedPlayer());

        view.setViewedPlayer(null);

        Assertions.assertNull(view.findViewedPlayer());
        Assertions.assertEquals(LocalVision.ALL_PLAYERS, vision.getReplayMask());
        Assertions.assertFalse(vision.isRevealed());
    }
}
