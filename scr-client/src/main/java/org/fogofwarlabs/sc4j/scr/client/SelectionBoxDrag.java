package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The selection box drag of the map view: the left release selects with the box, and a cancel closes the box without a selection or a command.
 * The box follows the pointer through the map view's pointer moves, and the pointer stays in the play view.
 */
final class SelectionBoxDrag implements PointerDrag {
    private final @NotNull Consumer<InputEvent> select;
    private final @NotNull Runnable close;
    private final @NotNull Supplier<@Nullable PointerClip> clip;

    /**
     * Creates a {@link SelectionBoxDrag} instance.
     *
     * @param select selects with the box at a left release
     * @param close  closes the box without a selection
     * @param clip   finds the rectangle the pointer stays in ({@link #findClip})
     */
    SelectionBoxDrag(@NotNull Consumer<InputEvent> select, @NotNull Runnable close, @NotNull Supplier<@Nullable PointerClip> clip) {
        this.select = select;
        this.close  = close;
        this.clip   = clip;
    }


    /**
     * Returns the rectangle the pointer stays in while the drag runs. The client that routes the window's input asks for it while the
     * {@link PointerCapture} holds the drag, so the rectangle may change during the drag.
     *
     * @return the rectangle in the coordinates of {@link #move}, or {@code null} for none
     */
    @Override
    public @Nullable PointerClip findClip() {
        return this.clip.get();
    }

    /**
     * Follows a pointer move while the drag runs.
     * <p>
     * Does nothing.
     *
     * @param x the pointer column
     * @param y the pointer row
     */
    @Override
    public void move(float x, float y) {
    }

    /**
     * Takes a button release while the drag runs and runs the drag's release action if the release ends the drag.
     * <p>
     * A left release ends the drag and selects with the box.
     *
     * @param event the button release
     * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
     */
    @Override
    public boolean release(@NotNull InputEvent event) {
        if (event.findButton() != PointerButton.LEFT) {
            return false;
        }

        this.select.accept(event);

        return true;
    }

    /**
     * Drops the drag without its release action.
     */
    @Override
    public void cancel() {
        this.close.run();
    }
}
