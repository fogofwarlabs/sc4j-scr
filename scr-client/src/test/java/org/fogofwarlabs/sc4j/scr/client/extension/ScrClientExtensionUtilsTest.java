package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Checks that the client finds a mod's keyed text in the text language it asks for, and no text for a key the mod lacks, and that it takes the
 * commands and the launch options of the mod.
 */
final class ScrClientExtensionUtilsTest {
    private static final int HELP_PAGE_LINES = 10;

    @Test
    void find_text_should_give_the_mod_text_of_the_language() {
        String key = TextGivingClientExtension.TEXT_KEY;

        Assertions.assertEquals(TextGivingClientExtension.ENGLISH_TEXT, ScrClientExtensionUtils.findText(key, Locale.US));
        Assertions.assertEquals(TextGivingClientExtension.KOREAN_TEXT, ScrClientExtensionUtils.findText(key, Locale.KOREA));
        Assertions.assertNull(ScrClientExtensionUtils.findText("quit2mnu-1", Locale.US));
    }

    @Test
    void register_commands_should_add_the_commands_of_the_mod() {
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(HELP_PAGE_LINES);

        ScrClientExtensionUtils.registerCommands(registry, () -> null);

        Assertions.assertEquals(TextGivingClientExtension.NO_GAME_REPLY, registry.run(TextGivingClientExtension.COMMAND_NAME));
    }

    @Test
    void create_launch_schema_should_add_the_options_of_the_mod_behind_those_of_the_client() {
        List<SettingDefinition<?>> expected = new ArrayList<>(ScrLaunchOptions.SCHEMA.getDefinitions());

        expected.add(TextGivingClientExtension.LAUNCH_OPTION);

        Assertions.assertEquals(expected, ScrClientExtensionUtils.createLaunchSchema().getDefinitions());
    }
}
