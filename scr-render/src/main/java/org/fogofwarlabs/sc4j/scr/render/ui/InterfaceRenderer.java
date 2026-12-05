package org.fogofwarlabs.sc4j.scr.render.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;

/**
 * Draws RGBA images, solid rectangles and shared game-font text on a window's graphics device: the engine canvas of the device
 * ({@link GraphicsDevice#createCanvas}), which it draws through, with the developer text in the client's interface fonts. Coordinates use a
 * top-left framebuffer origin and colors use packed {@code 0xRRGGBBAA}. Draw after the world renderer has ended its frame.
 */
public final class InterfaceRenderer implements DeviceCanvas {
    private final @NotNull GraphicsDevice device;
    private final @NotNull DeviceCanvas canvas;

    private @Nullable InterfaceFonts textFonts;

    /**
     * Creates an {@link InterfaceRenderer} instance on a graphics device. Its developer text uses the client's game fonts once shared
     * ({@link #setTextFonts}).
     *
     * @param device the graphics device of the window
     */
    public InterfaceRenderer(@NotNull GraphicsDevice device) {
        this.device = device;
        this.canvas = device.createCanvas();

        this.textFonts = null;
    }

    /**
     * @return the graphics device the renderer draws on
     */
    public @NotNull GraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return the width of the drawing coordinates of the current drawing
     */
    @Override
    public int getWidth() {
        return this.canvas.getWidth();
    }

    /**
     * @return the height of the drawing coordinates of the current drawing
     */
    @Override
    public int getHeight() {
        return this.canvas.getHeight();
    }

    /**
     * Sets the interface font slots of the screen ({@link InterfaceFonts}) that {@link #drawText} shares, so the developer text uses the same fonts,
     * locale and text mode as the in-game text. Without it the developer text is not drawn.
     *
     * @param fonts the shared fonts (owned by the caller)
     */
    public void setTextFonts(@NotNull InterfaceFonts fonts) {
        this.textFonts = fonts;
    }

    /**
     * Stops sharing a font set (its owner is closing it); {@link #drawText} draws nothing until another set is shared.
     *
     * @param fonts the shared fonts
     */
    public void releaseTextFonts(@NotNull InterfaceFonts fonts) {
        if (this.textFonts == fonts) {
            this.textFonts = null;
        }
    }


    /**
     * Uploads an RGBA image, sampled linearly when minified and by nearest texel when magnified.
     *
     * @param width      the image width
     * @param height     the image height
     * @param rgbaPixels the row-major RGBA bytes, top row first
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixel array does not match the dimensions
     */
    public @NotNull Texture createTexture(int width, int height, byte @NotNull [] rgbaPixels) {
        if (width <= 0 || height <= 0 || rgbaPixels.length != TextureFormat.RGBA8.getDataSize(width, height)) {
            throw Exceptions.newIllegalArgumentException("RGBA pixels do not match {0} by {1}.", width, height);
        }

        ByteBuffer texels = ByteBuffer.allocateDirect(rgbaPixels.length);
        Texture texture = this.device.createTexture(width, height, TextureFormat.RGBA8, TextureSampling.PICTURE);

        texels.put(0, rgbaPixels);
        texture.write(0, 0, width, height, texels);

        return texture;
    }

    /**
     * Uploads an image as an {@link TextureFormat#RGBA8} texture of the canvas's device, sampled as {@link TextureSampling#PICTURE}.
     *
     * @param width  the image width in pixels
     * @param height the image height in pixels
     * @param colors the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha as the resource model stores them
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixels do not match the dimensions
     */
    @Override
    public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors) {
        return this.canvas.uploadTexture(width, height, colors);
    }

    /**
     * Creates an empty RGBA texture whose texels are replaced from packed {@code 0xRRGGBBAA} ints ({@link Texture#writePixels},
     * {@link Texture#writeRows}).
     *
     * @param width               the texture width
     * @param height              the texture height
     * @param linearMagnification whether magnification filters linearly (minification always does)
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if the size is not positive
     */
    public @NotNull Texture createDynamicTexture(int width, int height, boolean linearMagnification) {
        TextureFilter magnification = linearMagnification ? TextureFilter.LINEAR : TextureFilter.NEAREST;

        return this.device.createTexture(width, height, TextureFormat.RGBA8,
                                         TextureSampling.of(TextureFilter.LINEAR, magnification, TextureWrap.CLAMP));
    }

    /**
     * Begins drawing over the whole window, in window pixel coordinates.
     *
     * @param width  the window framebuffer width in pixels
     * @param height the window framebuffer height in pixels
     */
    @Override
    public void begin(int width, int height) {
        this.canvas.begin(width, height);
    }

    /**
     * Begins drawing into a render target whose pixel grid may differ from the drawing coordinates: the coordinates of
     * {@code coordinateWidth} by {@code coordinateHeight} map onto the whole target (for example a low resolution target that is scaled up to
     * the window afterwards). Only color target {@code 0} is drawn.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @throws IllegalArgumentException if the target belongs to another device or has no color target {@code 0}
     * @throws IllegalStateException    if the renderer is closed
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight) {
        this.canvas.begin(target, coordinateWidth, coordinateHeight);
    }

    /**
     * Sets the rectangle the following drawing is limited to, or lifts the limit.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width, or a negative value to draw over the whole target again
     * @param height the height
     */
    @Override
    public void setClip(int x, int y, int width, int height) {
        this.canvas.setClip(x, y, width, height);
    }

    /**
     * Draws a whole texture into a rectangle.
     *
     * @param texture the texture of this canvas
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
        this.canvas.drawTexture(texture, x, y, width, height, color);
    }

    /**
     * Draws part of a texture into a rectangle.
     *
     * @param texture the texture of this canvas
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param left    the left texture coordinate, {@code 0} to {@code 1}
     * @param top     the top texture coordinate
     * @param right   the right texture coordinate
     * @param bottom  the bottom texture coordinate
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                            float left, float top, float right, float bottom,
                            int color) {
        this.canvas.drawTexture(texture, x, y, width, height, left, top, right, bottom, color);
    }

    /**
     * Draws part of a one-byte signed distance field page ({@link TextureFormat#R8}, for example of a
     * {@link org.fogofwarlabs.sc4j.engine.client.text.GlyphAtlas}) as a glyph: the field's edge at {@value #DISTANCE_FIELD_EDGE} of
     * {@code 255} is the outline, smoothed over the texels around it, filled with the color, with an optional drop shadow.
     * <p>
     * The canvas draws it through its distance field shader.
     *
     * @param page         the page texture, of the canvas's device
     * @param x            the left coordinate
     * @param y            the top coordinate
     * @param width        the drawn width
     * @param height       the drawn height
     * @param left         the left texture coordinate, {@code 0} to {@code 1}
     * @param top          the top texture coordinate
     * @param right        the right texture coordinate
     * @param bottom       the bottom texture coordinate
     * @param color        the packed glyph colour
     * @param shadowOffset the drop shadow offset in texels right and down, or {@code 0}
     * @param shadowPower  the drop shadow weight, or {@code 0} for none
     */
    @Override
    public void drawDistanceField(@NotNull Texture page,
                                  float x, float y, float width, float height,
                                  float left, float top, float right, float bottom,
                                  int color,
                                  float shadowOffset, float shadowPower) {
        this.canvas.drawDistanceField(page, x, y, width, height, left, top, right, bottom, color, shadowOffset, shadowPower);
    }

    /**
     * Sets how the following drawing combines with what is drawn below, until the drawing ends; every drawing starts with
     * {@link BlendMode#ALPHA_COVERAGE}.
     *
     * @param mode the blend mode
     * @throws UnsupportedOperationException if the canvas does not blend in that mode
     */
    @Override
    public void setBlendMode(@NotNull BlendMode mode) {
        this.canvas.setBlendMode(mode);
    }

    /**
     * Fills a rectangle.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width
     * @param height the height
     * @param color  the packed colour
     */
    @Override
    public void fillRectangle(float x, float y, float width, float height, int color) {
        this.canvas.fillRectangle(x, y, width, height, color);
    }

    /**
     * Draws a rectangle outline inside the rectangle.
     *
     * @param x         the left coordinate
     * @param y         the top coordinate
     * @param width     the width
     * @param height    the height
     * @param thickness the line thickness
     * @param color     the packed colour
     */
    @Override
    public void drawRectangle(float x, float y, float width, float height, float thickness, int color) {
        this.canvas.drawRectangle(x, y, width, height, thickness, color);
    }

    /**
     * Draws a straight line of the given thickness.
     *
     * @param sourceX      the start x
     * @param sourceY      the start y
     * @param destinationX the end x
     * @param destinationY the end y
     * @param thickness    the line thickness
     * @param color        the packed colour
     */
    @Override
    public void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color) {
        this.canvas.drawLine(sourceX, sourceY, destinationX, destinationY, thickness, color);
    }

    /**
     * Fills a convex quadrilateral, for example the screen outline of a diamond cell or of a footprint: an axis-aligned rectangle as
     * {@link #fillRectangle}, other outlines as two triangles of the engine canvas.
     *
     * @param corners the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param color   the packed colour
     * @throws IndexOutOfBoundsException if the array is shorter than {@value QuadrilateralUtils#CORNER_VALUES}
     */
    @Override
    public void fillQuadrilateral(float @NotNull [] corners, int color) {
        this.canvas.fillQuadrilateral(corners, color);
    }

    /**
     * Submits the pending drawing.
     */
    @Override
    public void end() {
        this.canvas.end();
    }


    /**
     * Measures a single line of text in the shared {@code font10} ({@link #drawText}).
     *
     * @param text   the text
     * @param height the text height in pixels
     * @return the advance width in pixels
     */
    public float measureText(@NotNull String text, float height) {
        InterfaceFonts fonts = this.textFonts;
        InterfaceFont font = fonts == null ? null : fonts.getFont(InterfaceFonts.NORMAL);

        if (font == null) {
            return 0;
        }

        float scale = height / font.getTextHeight(text);

        return font.measure(text, true) * scale;
    }

    /**
     * Draws a single line of text with its top at the given coordinate in the shared interface font: {@code font10} (the game dialog font, slot
     * {@link InterfaceFonts#NORMAL}) through {@link InterfaceFont}, whose glyphs are the {@code .fnt} bitmaps or the TrueType chain of the locale as
     * for the in-game text, scaled so that its text height is the requested height. The developer screens (debug panel, overlay labels, command
     * results) use it.
     *
     * @param text   the text
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param height the text height in pixels
     * @param color  the packed color
     * @return the pen position after the text
     */
    public float drawText(@NotNull String text, float x, float y, float height, int color) {
        InterfaceFonts fonts = this.textFonts;
        InterfaceFont font = fonts == null ? null : fonts.getFont(InterfaceFonts.NORMAL);

        if (font == null || text.isEmpty()) {
            return x;
        }

        float scale = height / font.getTextHeight(text);

        return font.draw(this, text, x, y, color, TextStyle.builder(font.getDefaultStyle()).setScale(scale).build());
    }


    /**
     * Disposes resources: releases the canvas's own programs, buffers and textures. Closing again does nothing.
     */
    @Override
    public void close() {
        this.canvas.close();
    }
}
