package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.game.ScreenInput;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the input route of the game interface: a step takes the events it used and leaves the others to the handlers after it, and the chat
 * line holds a key it took until the key's release or next press.
 */
final class GameClientStateTest {
    private static final int NO_MODIFIERS = 0;
    private static final double WHEEL_OFFSET = 1;
    private static final long TIME = 0;

    /**
     * The launch options of a hidden replay client that never finds its replay.
     */
    private static final @NotNull String @NotNull [] HIDDEN_CLIENT_ARGUMENTS = {"--replay", "absent.rep", "--hidden", "--control", "0"};

    private @NotNull ScrClientScenario scenario;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    @Test
    void input_route_leaves_unused_events_to_later_handlers() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);
        ScreenInput route = client.gameClientState.getInputRoute();
        List<InputEvent> followed = new ArrayList<>();
        InputEvent unboundKey = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.F7, NO_MODIFIERS);
        InputEvent wheel = InputEvent.createWheelScrolled(0, WHEEL_OFFSET, 0, 0);
        InputEvent enter = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, NO_MODIFIERS);

        route.addHandler(event -> {
            followed.add(event);

            return false;
        });

        Assertions.assertFalse(route.handleInput(unboundKey), "a key without action goes on along the route");
        Assertions.assertFalse(route.handleInput(wheel), "a wheel movement that neither scrolls nor zooms goes on along the route");
        Assertions.assertTrue(route.handleInput(enter), "Enter opens the typed line");
        Assertions.assertTrue(client.chatPrompt.isOpen());
        Assertions.assertEquals(List.of(unboundKey, wheel), followed);
    }

    @Test
    void enter_should_follow_a_written_chat_mode() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);
        ChatPrompt prompt = client.chatPrompt;
        InputEvent enter = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, NO_MODIFIERS);

        client.gameClientState.onKeyEvent(enter);

        Assertions.assertEquals(ChatPrompt.MODE_SINGLE_PLAYER, prompt.getMode());

        prompt.open("hello", ChatPrompt.MODE_SINGLE_PLAYER, false);
        client.localInput.applyInterfaceWrite(0, ChatPrompt.MODE_CLOSED, 0, 0);

        Assertions.assertTrue(prompt.isOpen(), "a written mode leaves the line");

        // A mode written to closed makes Enter choose the mode again over the typed text.
        client.gameClientState.onKeyEvent(enter);

        Assertions.assertTrue(prompt.isOpen());
        Assertions.assertEquals(ChatPrompt.MODE_SINGLE_PLAYER, prompt.getMode());

        client.gameClientState.onKeyEvent(enter);

        Assertions.assertFalse(prompt.isOpen(), "the open mode submits and closes the line");
        Assertions.assertEquals(ChatPrompt.MODE_CLOSED, prompt.getMode());

        // With a mode written over the closed line, Enter submits the empty line instead of opening it.
        client.localInput.applyInterfaceWrite(0, ChatPrompt.MODE_ALL, 0, 0);
        client.gameClientState.onKeyEvent(enter);

        Assertions.assertFalse(prompt.isOpen());
        Assertions.assertEquals(ChatPrompt.MODE_CLOSED, prompt.getMode());
    }

    @Test
    void chat_line_holds_an_editing_key_until_its_release_or_next_press() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);
        GameClientState state = client.gameClientState;
        ChatPrompt prompt = client.chatPrompt;

        prompt.open("hello", ChatPrompt.MODE_SINGLE_PLAYER, false);
        prompt.pressKey(Key.BACKSPACE, NO_MODIFIERS, TIME);
        prompt.pressKey(Key.DELETE, NO_MODIFIERS, TIME);
        prompt.close();

        state.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_REPEATED, Key.BACKSPACE, NO_MODIFIERS));

        Assertions.assertTrue(prompt.isHoldingKey(Key.BACKSPACE), "a repeat after the line closed keeps the hold");

        state.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.BACKSPACE, NO_MODIFIERS));
        state.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.DELETE, NO_MODIFIERS));

        Assertions.assertFalse(prompt.isHoldingKey(Key.BACKSPACE), "the release ends the hold");
        Assertions.assertFalse(prompt.isHoldingKey(Key.DELETE), "a press the closed line does not take ends the hold");
    }
}
