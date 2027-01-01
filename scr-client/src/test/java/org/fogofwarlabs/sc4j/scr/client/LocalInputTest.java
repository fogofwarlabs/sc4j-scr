package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.extension.VirtualKeys;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalKeyStates;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

/**
 * Tests the input state that the interface of a running game reads: the held buttons and keys of the window's events and the values the game wrote.
 */
@RequiresInstallation
final class LocalInputTest {
    private static final int NO_MODIFIERS = 0;

    private static final float POINTER_X = 640.0f;
    private static final float POINTER_Y = 200.0f;

    private static final int RIGHT_BUTTON = 0x08;
    private static final int WRITTEN_BUTTONS = 0x22;

    @Test
    void the_game_reads_the_held_buttons_and_keys_and_its_own_writes(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, Map.of("renderer", "sd"), replay)) {
            scenario.runToHeldGame();

            ScrClient scrClient = scenario.getScrClient();
            SceneClient client = scrClient.getSceneClient();
            LocalInterfaceState state = scrClient.games.requireSession().getPresentation().getInterfaceLink().getLocalInterface();
            LocalKeyStates keys = scrClient.games.requireSession().getPresentation().getInterfaceLink().getLocalKeyStates();
            int virtualKey = VirtualKeys.of(Key.A);

            client.handleInput(InputEvent.createPointerMoved(POINTER_X, POINTER_Y));
            client.handleInput(InputEvent.createButtonPressed(PointerButton.RIGHT, NO_MODIFIERS, POINTER_X, POINTER_Y, false));
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, NO_MODIFIERS));
            scrClient.localInput.supplyView();
            scrClient.localInput.supplyKeyStates();

            Assertions.assertEquals(RIGHT_BUTTON, state.getMouseButtons());
            Assertions.assertNotEquals(0, keys.getState(virtualKey));

            client.handleInput(InputEvent.createButtonReleased(PointerButton.RIGHT, NO_MODIFIERS, POINTER_X, POINTER_Y));
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.A, NO_MODIFIERS));
            scrClient.localInput.supplyView();
            scrClient.localInput.supplyKeyStates();

            Assertions.assertEquals(0, state.getMouseButtons());
            Assertions.assertEquals(0, keys.getState(virtualKey));

            scrClient.localInput.applyInterfaceWrite(WRITTEN_BUTTONS, ChatPrompt.MODE_OBSERVERS, state.getGluePalette(),
                                                     state.getDisplayedButtonSet());
            scrClient.localInput.supplyView();

            Assertions.assertEquals(WRITTEN_BUTTONS, state.getMouseButtons(), "the written buttons replace the recorded ones");
            Assertions.assertEquals(ChatPrompt.MODE_OBSERVERS, state.getChatMode());
        }
    }
}
