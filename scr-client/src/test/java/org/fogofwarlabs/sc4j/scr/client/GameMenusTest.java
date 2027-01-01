package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrControl;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.GameMenu;
import org.fogofwarlabs.sc4j.scr.client.ui.text.StatText;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/**
 * Verifies the game menu of a loaded game: its keys, an outcome box over it, the mission objectives of a replay, and the menu of a restarted
 * replay.
 */
@RequiresInstallation
final class GameMenusTest {
    private static final int RESTARTED_FRAMES = 2;

    /**
     * The slots of the first human and of the computer of the replay, and two strings of its map.
     */
    private static final int FIRST_HUMAN = 1;
    private static final int OTHER_PLAYER = 0;
    private static final int OBJECTIVES_STRING = 1;
    private static final int OTHER_STRING = 2;

    /**
     * The text control of the Mission Objectives page.
     */
    private static final int OBJECTIVES_TEXT_CONTROL = 2;

    @Test
    void the_menu_holds_a_single_player_game_until_it_closes(@TempDir @NotNull Path directory) throws Exception {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, "(4)Blood Bath.scm");
        Map<String, Object> options = Map.of("melee", map.toString(), "computer", "zerg", "renderer", "sd");

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
            scenario.runToHeldGame();

            ScrClient client = scenario.getScrClient();
            GameMenus menus = client.games.requireMenus();

            menus.closePage();

            Assertions.assertFalse(client.dialogs.isSinglePlayerPaused());
            Assertions.assertFalse(menus.handleKey(Key.ESCAPE), "a closed menu takes no key but F10");

            Assertions.assertTrue(menus.handleKey(Key.F10));
            Assertions.assertTrue(client.games.isPopupOpen());
            Assertions.assertTrue(client.dialogs.isSinglePlayerPaused());

            Assertions.assertTrue(menus.handleKey(Key.ESCAPE));
            Assertions.assertFalse(client.dialogs.isOpen());

            menus.openPage(GameMenu.Page.HELP);
            client.games.requirePresenter().presentOutcome(ScrTriggerContext.OUTCOME_DEFEAT_SCREEN);

            Assertions.assertFalse(menus.isOpen(), "the outcome box closes the menu");
            Assertions.assertSame(client.games.requireOutcomes().findDialog(), menus.findPopup());

            menus.openPage(GameMenu.Page.GAME);

            Assertions.assertFalse(menus.isOpen(), "no page opens over an outcome box");
        }
    }

    @Test
    void the_objectives_page_of_a_replay_shows_the_objectives_of_its_first_human(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, Map.of("renderer", "sd"), replay)) {
            scenario.runToHeldGame();

            ClientSession session = scenario.getScrClient().games.requireSession();
            ScrTriggerContext triggers = Objects.requireNonNull(session.getView().getTriggerContext());
            GameMenus menus = scenario.getScrClient().games.requireMenus();

            Assertions.assertEquals(FIRST_HUMAN, triggers.getSessionPlayer());
            Assertions.assertNotEquals(session.getMapString(OBJECTIVES_STRING), session.getMapString(OTHER_STRING));

            triggers.setMissionObjectives(FIRST_HUMAN, OBJECTIVES_STRING);
            triggers.setMissionObjectives(OTHER_PLAYER, OTHER_STRING);
            menus.openPage(GameMenu.Page.OBJECTIVES);
            scenario.runFrame();

            ScrControl text = Objects.requireNonNull(Objects.requireNonNull(menus.findPopup()).findControl(OBJECTIVES_TEXT_CONTROL));

            Assertions.assertEquals(StatText.stripColors(session.getMapString(OBJECTIVES_STRING)), text.getReplacedText());
        }
    }

    @Test
    void a_restarted_replay_has_a_new_closed_menu(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, Map.of("renderer", "sd"), replay)) {
            scenario.runToHeldGame();

            ScrClient client = scenario.getScrClient();
            ClientSession session = client.games.requireSession();
            GameMenus menus = client.games.requireMenus();

            menus.openPage(GameMenu.Page.GAME);

            Assertions.assertTrue(client.commandTarget.restart());

            scenario.runFrames(RESTARTED_FRAMES);

            Assertions.assertSame(session, client.games.findSession());
            Assertions.assertNotSame(menus, client.games.requireMenus());
            Assertions.assertFalse(menus.isOpen());
            Assertions.assertFalse(client.games.isPopupOpen());
        }
    }
}
