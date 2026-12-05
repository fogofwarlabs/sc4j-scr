package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.game.ScreenInput;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the input route of the game interface: a step takes the events it used and leaves the others to the handlers after it.
 */
final class GameClientStateTest {
    private static final int NO_MODIFIERS = 0;
    private static final double WHEEL_OFFSET = 1;

    /**
     * The launch options of a hidden replay client that never finds its replay.
     */
    private static final @NotNull String @NotNull [] HIDDEN_CLIENT_ARGUMENTS = {"--replay", "absent.rep", "--hidden", "--frames", "1"};

    @Test
    void input_route_leaves_unused_events_to_later_handlers() throws SettingValuesException {
        Main client = new Main(new HeadlessPlatform(), ClientLaunchScenario.createOptions(HIDDEN_CLIENT_ARGUMENTS), null);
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
        Assertions.assertTrue(client.gameClientState.getChatPrompt().isOpen());
        Assertions.assertEquals(List.of(unboundKey, wheel), followed);
    }
}
