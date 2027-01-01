package org.fogofwarlabs.sc4j.scr.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PictureCodecs;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.render.OverlayPass;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceImage;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads the images of SC:R's web pages.
 */
public final class WebImageUtils {
    /**
     * The folder of the web pages' images.
     */
    public static final @NotNull String FOLDER = "webui/dist/lib/images/";

    /**
     * The shift of the alpha byte in a packed ARGB pixel.
     */
    private static final int ALPHA_SHIFT = 3 * Byte.SIZE;
    /**
     * The shift of the red byte in a packed ARGB pixel.
     */
    private static final int RED_SHIFT = Short.SIZE;

    /**
     * Reads an image of the web pages, a PNG or JPEG file.
     *
     * @param resources the resources of the installed game
     * @param name      the file name in {@link #FOLDER}, for example {@code down_arrow_yellow_32.png}
     * @return the image as straight RGBA bytes
     * @throws IOException if the file is missing or is not a readable picture
     */
    public static @NotNull InterfaceImage read(@NotNull ScrResourceProvider resources, @NotNull String name) throws IOException {
        byte[] contents = resources.readFile(FOLDER + name);

        try {
            return toInterfaceImage(PictureCodecs.STANDARD.read(contents));
        } catch (IOException exception) {
            throw Exceptions.newIOException(exception, "Unreadable web image {0}: {1}", name, exception.getMessage());
        }
    }

    private static @NotNull InterfaceImage toInterfaceImage(@NotNull PixelStorage pixels) throws IOException {
        int width = pixels.getWidth();
        int height = pixels.getHeight();
        int[] colors = new int[width * height];
        byte[] rgba = new byte[colors.length * OverlayPass.RGBA_BYTES];

        pixels.readArgb(0, 0, 0, width, height, colors, 0);

        for (int pixel = 0; pixel < colors.length; pixel++) {
            int argb = colors[pixel];
            int offset = pixel * OverlayPass.RGBA_BYTES;

            rgba[offset]                          = (byte) (argb >>> RED_SHIFT);
            rgba[offset + OverlayPass.RGBA_GREEN] = (byte) (argb >>> Byte.SIZE);
            rgba[offset + OverlayPass.RGBA_BLUE]  = (byte) argb;
            rgba[offset + OverlayPass.RGBA_ALPHA] = (byte) (argb >>> ALPHA_SHIFT);
        }

        return new InterfaceImage(width, height, rgba);
    }

    private WebImageUtils() {
    }
}
