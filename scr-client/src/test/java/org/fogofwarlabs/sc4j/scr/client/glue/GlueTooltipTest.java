package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.system.PlatformFonts;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.client.render.DeviceCanvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineFontReader;
import org.fogofwarlabs.sc4j.scr.client.ScrInstallation;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.SheetFrameRecords;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.WebPanelStyleUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.WebTooltipStyle;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks that a glue screen's tooltip finds the pointer only while the screen takes it, shows a text only in the frame that asked for it and
 * draws it in the box, at the place and with the shadow of the web pages' tooltip.
 */
final class GlueTooltipTest {
    private static final float POINTER_X = 120;
    private static final float POINTER_Y = 300;
    private static final float BOX_LEFT = 100;
    private static final float BOX_TOP = 290;
    private static final float BOX_WIDTH = 200;
    private static final float BOX_HEIGHT = 20;
    private static final float OTHER_BOX_TOP = 320;
    private static final float MAXIMUM_WIDTH = 150;

    /**
     * The gap between the tooltip and the text it belongs to, and the border and the padding around the tooltip's text.
     */
    private static final float GAP = 2;
    private static final float INSET = 6;

    private static final int WINDOW_WIDTH = 640;
    private static final int WINDOW_HEIGHT = 480;
    private static final @NotNull String LOCALE = "enUS";
    private static final @NotNull String PALETTE_FOLDER = "glue/palmm";

    /**
     * The arguments of a rectangle fill and of a texture draw on the device's canvas.
     */
    private static final @NotNull String FILL_METHOD = "fillRectangle";
    private static final @NotNull String TEXTURE_METHOD = "drawTexture";
    private static final int WIDTH_ARGUMENT = 2;
    private static final int HEIGHT_ARGUMENT = 3;

    private static final int SHADOW_COLOR = 0x000000FF;
    private static final float TOLERANCE = 0.001f;

    /**
     * One draw call on the device's canvas.
     */
    private static final class DrawCall {
        private final @NotNull String method;
        private final @NotNull List<@NotNull Object> arguments;

        private DrawCall(@NotNull String method, @NotNull List<@NotNull Object> arguments) {
            this.method    = method;
            this.arguments = arguments;
        }

        private float getFloat(int argument) {
            return (float) this.arguments.get(argument);
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof DrawCall call && this.method.equals(call.method) && this.arguments.equals(call.arguments);
        }

        @Override
        public int hashCode() {
            return this.arguments.hashCode();
        }

        @Override
        public @NotNull String toString() {
            return this.method + this.arguments;
        }
    }

    /**
     * Draws tooltips on a glue canvas of a window and returns their draw calls.
     */
    private static final class TooltipCanvas implements AutoCloseable {
        private final @NotNull List<@NotNull DrawCall> calls;

        private final @NotNull InterfaceRenderer renderer;
        private final @NotNull InterfaceFonts glueFonts;
        private final @NotNull InterfaceFonts gameFonts;
        private final @NotNull GlueCanvas canvas;

        private TooltipCanvas(@NotNull ScrResourceProvider resources) throws IOException {
            this.calls = new ArrayList<>();

            GraphicsDevice device = new ImageGraphicsDevice(WINDOW_WIDTH, WINDOW_HEIGHT);
            GraphicsDevice recordingDevice = wrap(GraphicsDevice.class, (proxy, method, arguments) -> {
                Object result = invoke(device, method, arguments);

                return result instanceof DeviceCanvas target ? this.record(target) : result;
            });

            OutlineFontReader fontReader = new HeadlessPlatform().getOutlineFontReader();
            PlatformFonts systemFonts = PlatformFonts.ofNone();

            this.renderer  = new InterfaceRenderer(recordingDevice);
            this.glueFonts = new InterfaceFonts(resources, this.renderer, fontReader, LOCALE, InterfaceFonts.Set.GLUE, systemFonts);
            this.gameFonts = new InterfaceFonts(resources, this.renderer, fontReader, LOCALE);
            this.canvas    = new GlueCanvas(resources, this.renderer, VideoDecoder.NONE, LOCALE, this.glueFonts, this.gameFonts,
                                            new SheetFrameRecords(resources));

            this.canvas.setPalette(GluePalette.load(resources, PALETTE_FOLDER));
            this.canvas.setViewport(GlueCanvas.SD_PREFIX, UiSurface.of(WINDOW_WIDTH, WINDOW_HEIGHT, DisplayScale.ONE), false);
        }

        private @NotNull DeviceCanvas record(@NotNull DeviceCanvas target) {
            return wrap(DeviceCanvas.class, (proxy, method, arguments) -> {
                if (method.getName().equals(FILL_METHOD) || method.getName().equals(TEXTURE_METHOD)) {
                    this.calls.add(new DrawCall(method.getName(), List.of(arguments)));
                }

                return invoke(target, method, arguments);
            });
        }

        private @NotNull List<@NotNull DrawCall> draw(@NotNull String text) {
            GlueTooltip tooltip = new GlueTooltip();

            tooltip.begin(POINTER_X, POINTER_Y, true);
            tooltip.show(text, WebTooltipStyle.FONT, BOX_LEFT, BOX_TOP, BOX_TOP + BOX_HEIGHT, MAXIMUM_WIDTH);

            this.calls.clear();
            this.canvas.begin(WINDOW_WIDTH, WINDOW_HEIGHT);
            tooltip.draw(this.canvas);
            this.canvas.end();

            return List.copyOf(this.calls);
        }

        @Override
        public void close() {
            IgnoreException.execute(
                    this.canvas::close,
                    this.gameFonts::close,
                    this.glueFonts::close,
                    this.renderer::close
            );
        }
    }

    private static <T> @NotNull T wrap(@NotNull Class<T> type, @NotNull InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static @Nullable Object invoke(@NotNull Object target, @NotNull Method method, Object @Nullable [] arguments) throws Throwable {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException exception) {
            throw exception.getCause();
        }
    }

    /**
     * @param calls the draw calls of a tooltip
     * @return the left, top, right and bottom of the rectangle its fills cover
     */
    private static float @NotNull [] getBox(@NotNull List<@NotNull DrawCall> calls) {
        float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, 0, 0};

        for (DrawCall call : calls) {
            if (!call.method.equals(FILL_METHOD)) {
                continue;
            }

            box[0]               = Math.min(box[0], call.getFloat(0));
            box[1]               = Math.min(box[1], call.getFloat(1));
            box[WIDTH_ARGUMENT]  = Math.max(box[WIDTH_ARGUMENT], call.getFloat(0) + call.getFloat(WIDTH_ARGUMENT));
            box[HEIGHT_ARGUMENT] = Math.max(box[HEIGHT_ARGUMENT], call.getFloat(1) + call.getFloat(HEIGHT_ARGUMENT));
        }

        return box;
    }

    @Test
    void is_pointer_in_should_find_the_pointer_only_while_the_screen_takes_it() {
        GlueTooltip tooltip = new GlueTooltip();

        Assertions.assertFalse(tooltip.isPointerIn(BOX_LEFT, BOX_TOP, BOX_WIDTH, BOX_HEIGHT), "No frame has begun.");

        tooltip.begin(POINTER_X, POINTER_Y, true);

        Assertions.assertTrue(tooltip.isPointerIn(BOX_LEFT, BOX_TOP, BOX_WIDTH, BOX_HEIGHT));
        Assertions.assertFalse(tooltip.isPointerIn(BOX_LEFT, OTHER_BOX_TOP, BOX_WIDTH, BOX_HEIGHT));

        tooltip.begin(POINTER_X, POINTER_Y, false);

        Assertions.assertFalse(tooltip.isPointerIn(BOX_LEFT, BOX_TOP, BOX_WIDTH, BOX_HEIGHT), "A popup or a slide holds the pointer.");
    }

    @Test
    void show_should_last_until_the_next_frame_begins() {
        GlueTooltip tooltip = new GlueTooltip();

        tooltip.begin(POINTER_X, POINTER_Y, true);
        tooltip.show("en taro adun", WebTooltipStyle.FONT, BOX_LEFT, BOX_TOP, BOX_TOP + BOX_HEIGHT, MAXIMUM_WIDTH);
        tooltip.show("gg", WebTooltipStyle.FONT, BOX_LEFT, BOX_TOP, BOX_TOP + BOX_HEIGHT, MAXIMUM_WIDTH);

        Assertions.assertEquals("gg", tooltip.getText(), "A later control's text replaces an earlier one in the same frame.");

        tooltip.begin(POINTER_X, POINTER_Y, true);

        Assertions.assertNull(tooltip.getText(), "A frame in which no control asks shows nothing.");
    }

    @RequiresInstallation
    @Test
    void draw_should_put_the_padded_box_of_the_rows_above_the_text_it_belongs_to() throws IOException {
        try (ScrInstallation installation = ScrInstallation.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             TooltipCanvas tooltips = new TooltipCanvas(installation.getResources())) {
            GlueCanvas canvas = tooltips.canvas;
            String latin = "en taro adun";
            String hangul = "\uD55C\uAE00";
            float width = Math.max(canvas.measure(WebTooltipStyle.FONT, latin), canvas.measure(WebTooltipStyle.FONT, hangul)) + 2 * INSET;
            float height = canvas.getLineHeight(WebTooltipStyle.FONT, latin) + canvas.getLineHeight(WebTooltipStyle.FONT, hangul) + 2 * INSET;
            float bottom = BOX_TOP - GAP;

            Assertions.assertNotEquals(canvas.getLineHeight(WebTooltipStyle.FONT, latin), canvas.getLineHeight(WebTooltipStyle.FONT, hangul));
            Assertions.assertArrayEquals(new float[]{BOX_LEFT, bottom - height, BOX_LEFT + width, bottom},
                                         getBox(tooltips.draw(latin + "\n" + hangul)),
                                         TOLERANCE);
        }
    }

    @RequiresInstallation
    @Test
    void draw_should_leave_out_the_spaces_a_line_starts_with() throws IOException {
        try (ScrInstallation installation = ScrInstallation.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             TooltipCanvas tooltips = new TooltipCanvas(installation.getResources())) {
            Assertions.assertEquals(tooltips.draw("gg\nwp"), tooltips.draw("  gg\n   wp"));
        }
    }

    @RequiresInstallation
    @Test
    void draw_should_draw_each_row_over_its_shadow_in_the_text_color() throws IOException {
        try (ScrInstallation installation = ScrInstallation.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             TooltipCanvas tooltips = new TooltipCanvas(installation.getResources())) {
            List<Object> colors = new ArrayList<>();

            for (DrawCall call : tooltips.draw("a\nb")) {
                if (call.method.equals(TEXTURE_METHOD)) {
                    colors.add(call.arguments.getLast());
                }
            }

            Assertions.assertEquals(List.of(SHADOW_COLOR, WebPanelStyleUtils.TEXT, SHADOW_COLOR, WebPanelStyleUtils.TEXT), colors);
        }
    }
}
