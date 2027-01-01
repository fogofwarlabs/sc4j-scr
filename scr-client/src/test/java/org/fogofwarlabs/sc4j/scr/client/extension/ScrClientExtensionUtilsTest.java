package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Verifies what the client uses of a mod's client extensions: the keyed texts in the requested language, no text for a key the mod lacks, the
 * slash commands, and one shared instance of a class that is named for two extension points.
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
    void load_should_share_one_instance_of_a_class_named_for_two_extension_points() {
        ScrClientExtension client = ScrExtensionUtils.load(ScrClientExtension.class).getFirst();

        Assertions.assertTrue(ScrExtensionUtils.load(ScrSimulationExtension.class).stream().anyMatch(extension -> extension == client));
    }
}
