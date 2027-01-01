package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.scr.client.extension.TextGivingClientExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Verifies the schema of the launch options with the options that the client extensions of a mod declare.
 */
final class ScrLaunchOptionsTest {
    @Test
    void create_schema_should_add_the_options_of_the_mod_behind_those_of_the_client() {
        List<SettingDefinition<?>> expected = new ArrayList<>(ScrLaunchOptions.SCHEMA.getDefinitions());

        expected.add(TextGivingClientExtension.LAUNCH_OPTION);

        Assertions.assertEquals(expected, ScrLaunchOptions.createSchema().getDefinitions());
    }
}
