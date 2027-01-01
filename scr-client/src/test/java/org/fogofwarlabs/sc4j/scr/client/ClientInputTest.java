package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.InputHandler;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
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
 * Tests the client-wide input steps: the recorded pointer, a button that the window reports away from it or that the mouse button WORD refuses, and
 * the event that stays pending while another one is routed.
 */
final class ClientInputTest {
    private static final int NO_MODIFIERS = 0;

    /**
     * The launch options of a hidden replay client that never finds its replay.
     */
    private static final @NotNull String @NotNull [] HIDDEN_CLIENT_ARGUMENTS = {"--replay", "absent.rep", "--hidden", "--control", "0"};

    private static final float POINTER_X = 160.0f;
    private static final float POINTER_Y = 120.0f;
    private static final float REPORTED_X = 10.0f;
    private static final float REPORTED_Y = 20.0f;

    private ScrClientScenario scenario;

    @BeforeEach
    void openScenario(@TempDir @NotNull Path directory) throws Exception {
        this.scenario = new ScrClientScenario(directory);
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    @Test
    void a_button_reported_away_from_the_pointer_goes_on_at_the_pointer() throws SettingValuesException {
        ScrClient scrClient = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);
        SceneClient client = this.scenario.getClient();
        List<InputEvent> routed = new ArrayList<>();

        scrClient.input.open();
        client.addInputHandler(event -> {
            routed.add(event);

            return false;
        });

        client.handleInput(InputEvent.createPointerMoved(POINTER_X, POINTER_Y));
        client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, REPORTED_X, REPORTED_Y, false));

        Assertions.assertEquals(POINTER_X, scrClient.windowPointer.getX());
        Assertions.assertEquals(POINTER_Y, scrClient.windowPointer.getY());
        Assertions.assertEquals(List.of(InputEvent.Type.POINTER_MOVED, InputEvent.Type.BUTTON_PRESSED), routed.stream().map(InputEvent::getType).toList(),
                                "the reported press itself goes no further");
        Assertions.assertEquals(POINTER_X, routed.getLast().getX());
        Assertions.assertEquals(POINTER_Y, routed.getLast().getY());
    }

    @Test
    void a_button_that_the_mouse_button_word_refuses_goes_nowhere() throws SettingValuesException {
        ScrClient scrClient = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);
        SceneClient client = this.scenario.getClient();
        List<InputEvent.Type> routed = new ArrayList<>();

        scrClient.input.open();
        client.addInputHandler(event -> {
            routed.add(event.getType());

            return false;
        });

        client.handleInput(InputEvent.createPointerMoved(POINTER_X, POINTER_Y));
        client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, NO_MODIFIERS, POINTER_X, POINTER_Y, false));
        client.handleInput(InputEvent.createButtonPressed(PointerButton.RIGHT, NO_MODIFIERS, POINTER_X, POINTER_Y, false));

        Assertions.assertEquals(List.of(InputEvent.Type.POINTER_MOVED, InputEvent.Type.BUTTON_PRESSED), routed);
        Assertions.assertEquals(MousePointer.LEFT_BIT, scrClient.windowPointer.getMouse().getButtons());
    }

    @Test
    void a_closed_input_receives_no_event() throws SettingValuesException {
        ScrClient scrClient = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);

        scrClient.input.open();
        scrClient.input.close();
        this.scenario.getClient().handleInput(InputEvent.createPointerMoved(POINTER_X, POINTER_Y));

        Assertions.assertEquals(0.0f, scrClient.windowPointer.getX());
        Assertions.assertEquals(0.0f, scrClient.windowPointer.getY());
    }

    @Test
    void an_event_stays_pending_while_the_pointer_moves() throws SettingValuesException {
        SceneClient client = this.scenario.getClient();
        WindowPointer pointer = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS).windowPointer;
        PendingInput pending = new PendingInput(client, pointer);
        InputEvent key = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, NO_MODIFIERS);
        List<Boolean> routing = new ArrayList<>();
        InputHandler recorder = event -> {
            routing.add(pending.isRoutingAtPointer());
            pending.set(event);

            return true;
        };

        client.addInputHandler(recorder);
        pending.set(key);
        pending.movePointer(POINTER_X, POINTER_Y);

        Assertions.assertEquals(List.of(true), routing);
        Assertions.assertFalse(pending.isRoutingAtPointer());
        Assertions.assertEquals(POINTER_X, pointer.getX());
        Assertions.assertEquals(POINTER_Y, pointer.getY());
        Assertions.assertSame(key, pending.take());
        Assertions.assertNull(pending.take(), "an event is taken once");
    }

    @Test
    void a_written_chat_mode_stays_until_the_typed_line_closes() throws SettingValuesException {
        ScrClient scrClient = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);

        scrClient.localInput.applyInterfaceWrite(0, ChatPrompt.MODE_OBSERVERS, 0, 0);

        Assertions.assertEquals(ChatPrompt.MODE_OBSERVERS, scrClient.chatPrompt.getMode());

        scrClient.chatPrompt.close();

        Assertions.assertEquals(ChatPrompt.MODE_CLOSED, scrClient.chatPrompt.getMode());
    }
}
