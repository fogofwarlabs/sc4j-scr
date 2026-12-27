package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Tooltip;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.WebPanelStyleUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.WebTooltipStyle;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * Draws the tooltip of a glue screen or popup ({@link GlueScreen#getTooltip}): a {@link Tooltip} in the look of the web pages
 * ({@link WebTooltipStyle}) that the screen's controls ask for while they draw, drawn over them once they are drawn. A tooltip shows only in
 * the frame that asked for it, and only while the screen takes the pointer: it takes input, no popup or open combo box is over it and the
 * pointer is over the window.
 * <p>
 * Every method runs on the client's user interface thread.
 */
public final class GlueTooltip {
    /**
     * The gap between a tooltip and the text it belongs to.
     */
    private static final float GAP = 2;
    private static final int TEXT_WIDTH_PADDING = 1;

    private static final @NotNull Pattern LEADING_SPACES = Pattern.compile("(?dm)^ +");
    private static final @NotNull Theme THEME = Theme.builder()
                                                     .set(Tooltip.STYLE, new WebTooltipStyle(1))
                                                     .set(Tooltip.PADDING, WebTooltipStyle.getInset(1))
                                                     .set(Tooltip.GAP, GAP)
                                                     .build();

    /**
     * Draws the rows as the web pages draw text: with the pages' text shadow, the inline alignment codes of a row aligned in the widest row.
     */
    private static final class PageTooltip extends Tooltip {
        private final @NotNull GlueCanvas canvas;
        private final int slot;

        private PageTooltip(@NotNull GlueCanvas canvas, int slot) {
            super(canvas.getFont(slot));

            this.canvas = canvas;
            this.slot   = slot;
        }

        /**
         * Draws a row of a text in one colour, left-aligned with its shadow.
         *
         * @param canvas the canvas, between its begin and end
         * @param text   the text of the row, without line breaks
         * @param x      the left coordinate of the tooltip's text
         * @param y      the top coordinate of the row
         * @param width  the width of the tooltip's widest row
         * @param color  the packed {@code 0xRRGGBBAA} colour of the text
         */
        @Override
        protected void drawRow(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, float width, int color) {
            String row = text.toString();

            WebPanelStyleUtils.drawText(this.canvas, this.slot, row, x, y, width + TEXT_WIDTH_PADDING, this.canvas.getLineHeight(this.slot, row),
                                        InterfaceText.LEFT | InterfaceText.TOP, color);
        }
    }

    private float pointerX;
    private float pointerY;
    private boolean pointerTaken;

    private @Nullable String text;
    private int slot;
    private float anchorLeft;
    private float anchorTop;
    private float anchorBottom;
    private float maximumWidth;

    /**
     * Creates a {@link GlueTooltip} instance that shows nothing and has no pointer.
     */
    GlueTooltip() {
        this.pointerX     = 0;
        this.pointerY     = 0;
        this.pointerTaken = false;

        this.text         = null;
        this.slot         = 0;
        this.anchorLeft   = 0;
        this.anchorTop    = 0;
        this.anchorBottom = 0;
        this.maximumWidth = 0;
    }

    /**
     * @return the text the tooltip shows in this frame, or {@code null} while it shows none
     */
    public @Nullable String getText() {
        return this.text;
    }


    /**
     * Tells whether the pointer is in a rectangle while the screen takes it.
     *
     * @param left   the rectangle's left in interface pixels
     * @param top    the rectangle's top
     * @param width  the rectangle's width
     * @param height the rectangle's height
     * @return {@code true} if the screen takes the pointer and the pointer is in the rectangle, {@code false} otherwise
     */
    public boolean isPointerIn(float left, float top, float width, float height) {
        return this.pointerTaken && GlueCanvas.contains(this.pointerX, this.pointerY, left, top, width, height);
    }

    /**
     * Shows a text in this frame, in place of a text an earlier control asked for in it.
     *
     * @param text         the text; line feeds break lines, and the spaces a line starts with do not show
     * @param slot         the font slot of the text
     * @param anchorLeft   the left of the text the tooltip belongs to, in interface pixels
     * @param anchorTop    the top of that text
     * @param anchorBottom the bottom of that text
     * @param maximumWidth the widest line of the tooltip's text
     */
    public void show(@NotNull String text, int slot, float anchorLeft, float anchorTop, float anchorBottom, float maximumWidth) {
        this.text         = text;
        this.slot         = slot;
        this.anchorLeft   = anchorLeft;
        this.anchorTop    = anchorTop;
        this.anchorBottom = anchorBottom;
        this.maximumWidth = maximumWidth;
    }

    /**
     * Starts a frame: the tooltip shows nothing until a control asks for a text.
     *
     * @param pointerX     the pointer's interface x
     * @param pointerY     the pointer's interface y
     * @param pointerTaken whether the screen takes the pointer
     */
    void begin(float pointerX, float pointerY, boolean pointerTaken) {
        this.pointerX     = pointerX;
        this.pointerY     = pointerY;
        this.pointerTaken = pointerTaken;

        this.text = null;
    }

    /**
     * Draws the text of this frame, if a control asked for one, over everything drawn before it.
     *
     * @param canvas the glue canvas
     */
    void draw(@NotNull GlueCanvas canvas) {
        String shown = this.text;

        if (shown == null) {
            return;
        }

        Tooltip tooltip = new PageTooltip(canvas, this.slot);
        Theme theme = THEME.toBuilder().set(Tooltip.MAXIMUM_WIDTH, this.maximumWidth).build();

        tooltip.addLine(LEADING_SPACES.matcher(shown).replaceAll(""), WebPanelStyleUtils.TEXT);

        canvas.setClip(0, 0, GlueCanvas.NO_CLIP_SIZE, 0);
        tooltip.draw(canvas, theme, this.anchorLeft, this.anchorTop, this.anchorBottom);
    }
}
