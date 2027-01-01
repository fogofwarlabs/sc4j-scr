package org.fogofwarlabs.sc4j.scr.game.extension;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that the plugins of a role are those whose classes implement its interface, in extension order.
 */
final class ScrGamePluginsTest {
    /**
     * A plugin with two roles.
     */
    private static final class InputSoundPlugin implements ScrInputPlugin, ScrSoundPlugin {
    }

    @Test
    void a_plugin_with_several_roles_is_one_object_in_the_plugins_of_each_role() {
        ScrGamePlugin none = new ScrGamePlugin() {
        };
        ScrInputPlugin input = new ScrInputPlugin() {
        };
        InputSoundPlugin both = new InputSoundPlugin();
        ScrTriggerPlugin trigger = new ScrTriggerPlugin() {
        };
        ScrGamePlugin[] created = {none, both, input, trigger};
        ScrGamePlugins plugins = new ScrGamePlugins(created);

        Assertions.assertArrayEquals(created, plugins.getPlugins());
        Assertions.assertArrayEquals(new ScrInputPlugin[]{both, input}, plugins.getInputPlugins());
        Assertions.assertArrayEquals(new ScrSoundPlugin[]{both}, plugins.getSoundPlugins());
        Assertions.assertArrayEquals(new ScrTriggerPlugin[]{trigger}, plugins.getTriggerPlugins());
        Assertions.assertEquals(0, plugins.getImagePlugins().length);
        Assertions.assertEquals(0, plugins.getConsolePlugins().length);
    }
}
