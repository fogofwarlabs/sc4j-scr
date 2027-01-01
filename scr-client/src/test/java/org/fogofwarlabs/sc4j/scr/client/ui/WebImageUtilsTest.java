package org.fogofwarlabs.sc4j.scr.client.ui;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceImage;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that the images of the installed web pages are read as RGBA pixels and that a file that is no picture is refused by its name.
 */
@RequiresInstallation
final class WebImageUtilsTest {
    private static final @NotNull String IMAGE = "down_arrow_yellow_32.png";
    private static final int IMAGE_SIZE = 32;

    /**
     * A film of the web pages' image folder.
     */
    private static final @NotNull String FILM = "terran.webm";

    @Test
    void read_should_decode_a_picture_and_refuse_another_file() throws IOException {
        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage);
            InterfaceImage image = WebImageUtils.read(resources, IMAGE);

            Assertions.assertEquals(IMAGE_SIZE, image.getWidth());
            Assertions.assertEquals(IMAGE_SIZE, image.getHeight());

            IOException exception = Assertions.assertThrows(IOException.class, () -> WebImageUtils.read(resources, FILM));

            Assertions.assertTrue(exception.getMessage().contains(FILM), exception.getMessage());
        }
    }
}
