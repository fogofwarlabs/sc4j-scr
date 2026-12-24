package org.fogofwarlabs.sc4j.scr.client;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the texel of a shown overlay pixel: its palette colour, packed {@code 0x00BBGGRR}, as an opaque {@code 0xAARRGGBB} texel.
 */
final class ScreenOverlayTextureTest {
    private static final int PALETTE_COLOR = 0x00332211;
    private static final int TEXEL = 0xFF112233;
    private static final int OPAQUE_BLACK = 0xFF000000;
    private static final int PALETTE_WHITE = 0x00FFFFFF;
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;

    @Test
    void texel_should_keep_the_palette_channels_and_be_opaque() {
        Assertions.assertEquals(TEXEL, ScreenOverlayTexture.toTexel(PALETTE_COLOR));
        Assertions.assertEquals(OPAQUE_BLACK, ScreenOverlayTexture.toTexel(0));
        Assertions.assertEquals(OPAQUE_WHITE, ScreenOverlayTexture.toTexel(PALETTE_WHITE));
    }
}
