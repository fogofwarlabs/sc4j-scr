package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.scr.render.ui.TrueTypeText;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the box of the web pages' tooltip ({@code .ToolTip}): a black fill inside a {@code 1} px border in the pages' border colour with corners
 * rounded by {@code 4}, around a padding of {@code 5}. The sizes are CSS pixels; a scale gives the interface units of one CSS pixel (the glue
 * pages draw one CSS pixel as one interface unit). The border stays one interface unit wide.
 */
public final class WebTooltipStyle implements BoxStyle {
    private static final float PADDING = 5;
    private static final float BORDER = 1;
    private static final float RADIUS = 4;
    /**
     * The font size of the tooltip's own font ({@code eurostile-reg}).
     */
    private static final float FONT_SIZE = 8;

    /**
     * The font slot of the tooltip's own font on a glue page ({@link #getFontSlot} at scale {@code 1}).
     */
    public static final int FONT = getFontSlot(1);

    /**
     * Returns the font slot of the tooltip's own font.
     *
     * @param scale the interface units of one CSS pixel
     * @return the font slot
     */
    public static int getFontSlot(float scale) {
        return WebPanelStyleUtils.getFontSlot(TrueTypeText.WEB_REGULAR_FAMILY, FONT_SIZE * scale, 0);
    }

    /**
     * Returns the distance from the box's edge to its content: the border and the padding.
     *
     * @param scale the interface units of one CSS pixel
     * @return the inset in interface units
     */
    public static float getInset(float scale) {
        return (PADDING + BORDER) * scale;
    }

    private final float scale;

    /**
     * Creates a {@link WebTooltipStyle} instance.
     *
     * @param scale the interface units of one CSS pixel
     */
    public WebTooltipStyle(float scale) {
        this.scale = scale;
    }

    /**
     * Draws the box.
     *
     * @param canvas the canvas, between its begin and end
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width
     * @param height the height
     */
    @Override
    public void draw(@NotNull Canvas canvas, float x, float y, float width, float height) {
        WebPanelStyleUtils.drawBox(canvas::fillRectangle,
                                   x, y, width, height,
                                   RADIUS * this.scale,
                                   WebPanelStyleUtils.BORDER, WebPanelStyleUtils.BACKGROUND,
                                   true, true,
                                   true, true);
    }
}
