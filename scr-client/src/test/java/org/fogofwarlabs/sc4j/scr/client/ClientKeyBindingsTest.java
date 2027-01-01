package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.debug.CameraCommands;
import org.fogofwarlabs.sc4j.scr.client.debug.DebugCommands;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

/**
 * Tests that the client's own features have no key or mouse bindings: they are chat-line commands only.
 */
final class ClientKeyBindingsTest {
    private static final int NO_MODIFIERS = 0;

    /**
     * The keys and modifiers that the client leaves unbound: F7, F12, Ctrl+F12 and the replay viewer letters and signs.
     */
    private static final @NotNull Object @NotNull [] @NotNull [] UNBOUND_KEYS = {
            {Key.F7, NO_MODIFIERS}, {Key.F12, NO_MODIFIERS}, {Key.F12, KeyModifier.CONTROL.getMask()},
            {Key.O, NO_MODIFIERS}, {Key.N, NO_MODIFIERS}, {Key.R, NO_MODIFIERS}, {Key.G, NO_MODIFIERS},
            {Key.V, NO_MODIFIERS}, {Key.L, NO_MODIFIERS}, {Key.PERIOD, NO_MODIFIERS},
            {Key.COMMA, NO_MODIFIERS}, {Key.HOME, NO_MODIFIERS}, {Key.F, NO_MODIFIERS},
            {Key.LEFT_BRACKET, NO_MODIFIERS}, {Key.RIGHT_BRACKET, NO_MODIFIERS}, {Key.M, NO_MODIFIERS},
            {Key.I, NO_MODIFIERS}, {Key.J, NO_MODIFIERS}, {Key.K, NO_MODIFIERS}, {Key.T, NO_MODIFIERS},
            {Key.BACKSPACE, NO_MODIFIERS}, {Key.W, NO_MODIFIERS}, {Key.A, NO_MODIFIERS},
            {Key.S, NO_MODIFIERS}, {Key.D, NO_MODIFIERS}
    };
    /**
     * The index of the key in a {@link #UNBOUND_KEYS} entry.
     */
    private static final int KEY_INDEX = 0;
    /**
     * The index of the modifier mask in a {@link #UNBOUND_KEYS} entry.
     */
    private static final int MODIFIERS_INDEX = 1;

    /**
     * The launch options of a hidden replay client that never finds its replay.
     */
    private static final @NotNull String @NotNull [] HIDDEN_CLIENT_ARGUMENTS = {"--replay", "absent.rep", "--hidden", "--control", "0"};

    /**
     * The console player that {@code /console player 3} selects.
     */
    private static final int CONSOLE_PLAYER = 3;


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
    void unbound_keys_change_nothing() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);
        GameClientState state = client.gameClientState;
        int consolePlayer = client.games.getConsolePlayer();
        boolean replayControls = client.games.isReplayControls();
        int animation = client.inspection.getRequestedAnimation();

        for (Object[] entry : UNBOUND_KEYS) {
            Key key = (Key) entry[KEY_INDEX];
            int modifiers = (Integer) entry[MODIFIERS_INDEX];

            state.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, modifiers));
            state.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, modifiers));
        }

        Assertions.assertFalse(client.developerHud.isDebugView(), "F12 does not show the debug view");
        Assertions.assertEquals("Debug panel page: performance.", client.commands.getRegistry().run("/debug page"),
                                "Ctrl+F12 does not page the panel");
        Assertions.assertTrue(client.commands.getRegistry().run("/debug lighting").startsWith("Lighting view: lights"),
                              "F7 does not cycle the lighting views");
        Assertions.assertEquals(consolePlayer, client.games.getConsolePlayer(), "G does not cycle the console player");
        Assertions.assertEquals(replayControls, client.games.isReplayControls(), "V does not toggle the replay controls");
        Assertions.assertEquals(animation, client.inspection.getRequestedAnimation(), "J and K do not choose an animation");
        Assertions.assertFalse(client.chatPrompt.isOpen());
    }

    /**
     * Checks that the chat-line commands reach the debug view, the console player and the replay file dialog.
     */
    @Test
    void prompt_commands_reach_the_features_without_key_bindings() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);

        Assertions.assertEquals("Debug view shown.", client.commands.getRegistry().run("/debug"));
        Assertions.assertTrue(client.developerHud.isDebugView());
        Assertions.assertEquals("Debug panel page: performance.", client.commands.getRegistry().run("/debug page"));
        Assertions.assertTrue(client.commands.getRegistry().run("/debug lighting").startsWith("Lighting view: lights"));
        Assertions.assertEquals("Console player 3.", client.commands.getRegistry().run("/console player 3"));
        Assertions.assertEquals(CONSOLE_PLAYER, client.games.getConsolePlayer());
        Assertions.assertEquals("No file dialog in a hidden run.", client.commands.getRegistry().run("/replay open"));
    }

    /**
     * Checks that the wheel zoom and the drag panning are off until {@code /zoom on} and {@code /pan on}, commands that a game screen registers
     * with the client's commands until it closes, and that act on the client.
     */
    @Test
    void wheel_zoom_and_drag_pan_start_off_until_enabled_by_command() throws SettingValuesException {
        ScrClient client = this.scenario.createScrClient(HIDDEN_CLIENT_ARGUMENTS);
        ClientCommandTarget target = client.commandTarget;

        Assertions.assertEquals(ConsoleCommandRegistry.UNKNOWN_COMMAND, client.commands.getRegistry().run("/zoom on"),
                                "no game screen, no camera commands");

        ConsoleCommandRegistry screenCommands = DebugCommands.createRegistry();

        CameraCommands.register(screenCommands, target);

        for (ConsoleCommand command : screenCommands.getCommands()) {
            client.commands.getRegistry().register(command);
        }

        Assertions.assertFalse(target.isWheelZoom());
        Assertions.assertFalse(target.isDragPan());
        Assertions.assertEquals("Wheel zoom on.", client.commands.getRegistry().run("/zoom on"));
        Assertions.assertEquals("Drag panning on.", client.commands.getRegistry().run("/pan on"));
        Assertions.assertTrue(target.isWheelZoom());
        Assertions.assertTrue(target.isDragPan());
        Assertions.assertEquals("Wheel zoom off.", client.commands.getRegistry().run("/zoom off"), "without a game view there is no zoom to reset");
        Assertions.assertFalse(target.isWheelZoom());

        for (ConsoleCommand command : screenCommands.getCommands()) {
            Assertions.assertTrue(client.commands.getRegistry().unregister(command));
        }

        Assertions.assertEquals(ConsoleCommandRegistry.UNKNOWN_COMMAND, client.commands.getRegistry().run("/pan off"),
                                "a closed screen drops its commands");
        Assertions.assertEquals("Debug view shown.", client.commands.getRegistry().run("/debug"), "the client's own commands stay");
    }
}
