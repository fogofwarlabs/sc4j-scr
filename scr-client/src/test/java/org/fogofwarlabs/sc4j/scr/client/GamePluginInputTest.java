package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks how the local input of a running game reaches its plugins: in extension order until a plugin consumes it, while the triggers pause the
 * game only to the plugins that take keys then, every release paired with a delivered press, and a mouse release withheld from the game when a
 * plugin consumed its press.
 */
final class GamePluginInputTest {
    /**
     * The Windows virtual-key codes of Q and W.
     */
    private static final int Q_KEY = 0x51;
    private static final int W_KEY = 0x57;
    private static final int MAP_X = 320;
    private static final int MAP_Y = 640;

    /**
     * A plugin that records the inputs it sees and consumes the presses of one key and one button, and that may take keys while the triggers
     * pause the game.
     */
    private static final class RecordingPlugin implements ScrInputPlugin {
        private final int consumedKey;
        private final ScrMouseInput.@NotNull Button consumedButton;
        private final boolean keyInputTakenWhileTriggerPaused;

        private final @NotNull List<ScrKeyInput> keys;
        private final @NotNull List<ScrMouseInput> buttons;
        private final @NotNull List<ScrMouseWheelInput> wheels;

        private RecordingPlugin(int consumedKey, ScrMouseInput.@NotNull Button consumedButton) {
            this(consumedKey, consumedButton, false);
        }

        private RecordingPlugin(int consumedKey, ScrMouseInput.@NotNull Button consumedButton, boolean keyInputTakenWhileTriggerPaused) {
            this.consumedKey                     = consumedKey;
            this.consumedButton                  = consumedButton;
            this.keyInputTakenWhileTriggerPaused = keyInputTakenWhileTriggerPaused;

            this.keys    = new ArrayList<>();
            this.buttons = new ArrayList<>();
            this.wheels  = new ArrayList<>();
        }

        @Override
        public boolean isKeyInputTakenWhileTriggerPaused() {
            return this.keyInputTakenWhileTriggerPaused;
        }

        @Override
        public boolean onKeyInput(@NotNull ScrKeyInput input) {
            this.keys.add(input);

            return input.getVirtualKey() == this.consumedKey;
        }

        @Override
        public boolean onMouseInput(@NotNull ScrMouseInput input) {
            this.buttons.add(input);

            return input.getButton() == this.consumedButton;
        }

        /**
         * Consumes the movements away from the user while the plugin consumes a key.
         */
        @Override
        public boolean onMouseWheelInput(@NotNull ScrMouseWheelInput input) {
            this.wheels.add(input);

            return this.consumedKey >= 0 && input.getDelta() > 0;
        }
    }

    @Test
    void key_press_reaches_the_plugins_in_order_until_one_consumes_it() {
        GamePluginInput input = new GamePluginInput();
        RecordingPlugin first = new RecordingPlugin(Q_KEY, ScrMouseInput.Button.LEFT);
        RecordingPlugin second = new RecordingPlugin(-1, ScrMouseInput.Button.LEFT);
        ScrInputPlugin[] plugins = {first, second};

        Assertions.assertTrue(input.pressKey(plugins, Q_KEY, ScrInputModifiers.SHIFT, false));
        Assertions.assertFalse(input.pressKey(plugins, W_KEY, 0, false));

        Assertions.assertEquals(2, first.keys.size());
        Assertions.assertEquals(1, second.keys.size(), "the consumed press reaches no later plugin");
        Assertions.assertEquals(W_KEY, second.keys.getFirst().getVirtualKey());
        Assertions.assertTrue(first.keys.getFirst().isPressed());
        Assertions.assertEquals(ScrInputModifiers.SHIFT, first.keys.getFirst().getModifiers());
    }

    @Test
    void key_release_reaches_the_plugins_only_after_a_delivered_press() {
        GamePluginInput input = new GamePluginInput();
        RecordingPlugin plugin = new RecordingPlugin(-1, ScrMouseInput.Button.LEFT);
        ScrInputPlugin[] plugins = {plugin};

        input.releaseKey(plugins, Q_KEY, 0);

        Assertions.assertEquals(0, plugin.keys.size(), "no release without a delivered press");

        input.pressKey(plugins, Q_KEY, 0, false);
        input.releaseKey(plugins, Q_KEY, 0);
        input.releaseKey(plugins, Q_KEY, 0);

        Assertions.assertEquals(2, plugin.keys.size(), "one release per delivered press");
        Assertions.assertFalse(plugin.keys.getLast().isPressed());

        input.pressKey(plugins, Q_KEY, 0, false);
        input.reset();
        input.releaseKey(plugins, Q_KEY, 0);

        Assertions.assertEquals(3, plugin.keys.size(), "a new game forgets the delivered presses");
    }

    @Test
    void key_press_while_the_triggers_pause_the_game_reaches_only_the_plugins_that_take_keys_then() {
        GamePluginInput input = new GamePluginInput();
        RecordingPlugin closed = new RecordingPlugin(-1, ScrMouseInput.Button.LEFT);
        RecordingPlugin taking = new RecordingPlugin(Q_KEY, ScrMouseInput.Button.LEFT, true);
        ScrInputPlugin[] plugins = {closed, taking};

        Assertions.assertFalse(input.pressKey(new ScrInputPlugin[]{closed}, W_KEY, 0, true), "no plugin takes keys by default");
        Assertions.assertTrue(input.pressKey(plugins, Q_KEY, 0, true));
        Assertions.assertFalse(input.pressKey(plugins, W_KEY, 0, true));

        Assertions.assertEquals(0, closed.keys.size());
        Assertions.assertEquals(2, taking.keys.size());

        input.releaseKey(plugins, Q_KEY, 0);
        input.releaseKey(plugins, W_KEY, 0);

        Assertions.assertEquals(0, closed.keys.size(), "the release goes where the press went");
        Assertions.assertEquals(4, taking.keys.size());
        Assertions.assertFalse(taking.keys.getLast().isPressed());

        input.pressKey(plugins, W_KEY, 0, false);
        input.releaseKey(plugins, W_KEY, 0);

        Assertions.assertEquals(2, closed.keys.size(), "the keys of the running game reach every plugin");
    }

    @Test
    void wheel_movement_reaches_the_plugins_in_order_until_one_consumes_it() {
        GamePluginInput input = new GamePluginInput();
        RecordingPlugin first = new RecordingPlugin(Q_KEY, ScrMouseInput.Button.LEFT);
        RecordingPlugin second = new RecordingPlugin(-1, ScrMouseInput.Button.LEFT);
        ScrInputPlugin[] plugins = {first, second};

        Assertions.assertTrue(input.turnWheel(plugins, 1, 0, MAP_X, MAP_Y));
        Assertions.assertFalse(input.turnWheel(plugins, -0.5, ScrInputModifiers.ALT, MAP_X, MAP_Y));

        Assertions.assertEquals(2, first.wheels.size());
        Assertions.assertEquals(1, second.wheels.size(), "the consumed movement reaches no later plugin");

        ScrMouseWheelInput movement = second.wheels.getFirst();

        Assertions.assertEquals(-0.5, movement.getDelta());
        Assertions.assertEquals(ScrInputModifiers.ALT, movement.getModifiers());
        Assertions.assertEquals(MAP_X, movement.getMapX());
        Assertions.assertEquals(MAP_Y, movement.getMapY());
    }

    @Test
    void mouse_release_is_withheld_from_the_game_when_a_plugin_consumed_its_press() {
        GamePluginInput input = new GamePluginInput();
        RecordingPlugin plugin = new RecordingPlugin(-1, ScrMouseInput.Button.RIGHT);
        ScrInputPlugin[] plugins = {plugin};

        Assertions.assertTrue(input.pressButton(plugins, ScrMouseInput.Button.RIGHT, ScrInputModifiers.CONTROL, MAP_X, MAP_Y));
        Assertions.assertFalse(input.pressButton(plugins, ScrMouseInput.Button.LEFT, 0, MAP_X, MAP_Y));

        Assertions.assertTrue(input.releaseButton(plugins, ScrMouseInput.Button.RIGHT, 0, MAP_X, MAP_Y), "the game never saw the press");
        Assertions.assertFalse(input.releaseButton(plugins, ScrMouseInput.Button.LEFT, 0, MAP_X, MAP_Y), "the game saw the press");
        Assertions.assertFalse(input.releaseButton(plugins, ScrMouseInput.Button.MIDDLE, 0, MAP_X, MAP_Y), "no press, no release");

        Assertions.assertEquals(4, plugin.buttons.size());

        ScrMouseInput press = plugin.buttons.getFirst();

        Assertions.assertEquals(ScrMouseInput.Button.RIGHT, press.getButton());
        Assertions.assertTrue(press.isPressed());
        Assertions.assertEquals(ScrInputModifiers.CONTROL, press.getModifiers());
        Assertions.assertEquals(MAP_X, press.getMapX());
        Assertions.assertEquals(MAP_Y, press.getMapY());
        Assertions.assertFalse(plugin.buttons.get(2).isPressed());
    }
}
