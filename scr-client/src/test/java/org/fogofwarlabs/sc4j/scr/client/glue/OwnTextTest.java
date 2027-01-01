package org.fogofwarlabs.sc4j.scr.client.glue;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tests that the catalog of SC4J's own texts holds every text in each of its languages.
 */
final class OwnTextTest {
    private static final @NotNull List<@NotNull String> CATALOG_FILES = List.of("own.properties", "own_ko.properties");

    @Test
    void catalog_files_hold_every_text() throws IOException {
        Set<String> keys = Arrays.stream(OwnText.values()).map(OwnText::getTranslationKey).collect(Collectors.toSet());

        for (String file : CATALOG_FILES) {
            Properties texts = new Properties();

            try (InputStream input = OwnText.class.getResourceAsStream(file)) {
                Assertions.assertNotNull(input, file);

                texts.load(new InputStreamReader(input, StandardCharsets.UTF_8));
            }

            Assertions.assertEquals(keys, texts.stringPropertyNames(), file);
        }
    }
}
