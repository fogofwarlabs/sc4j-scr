package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * The selection box drag of the map view: the left release selects with the box, and a cancel closes the box without a selection or a command.
 * The box follows the pointer through the map view's pointer moves.
 */
final class SelectionBoxDrag implements PointerDrag {
    private final @NotNull Consumer<InputEvent> select;
    private final @NotNull Runnable close;

    /**
     * Creates a {@link SelectionBoxDrag} instance.
     *
     * @param select selects with the box at a left release
     * @param close  closes the box without a selection
     */
    SelectionBoxDrag(@NotNull Consumer<InputEvent> select, @NotNull Runnable close) {
        this.select = select;
        this.close  = close;
    }


    /**
     * Does nothing: the map view moves the box's corner with the pointer.
     *
     * @param x the pointer column
     * @param y the pointer row
     */
    @Override
    public void move(float x, float y) {
    }

    /**
     * Selects with the box at a left release.
     *
     * @param event the button release
     * @return {@code true} for a left release, {@code false} otherwise
     */
    @Override
    public boolean release(@NotNull InputEvent event) {
        if (event.getButton() != PointerButton.LEFT) {
            return false;
        }

        this.select.accept(event);

        return true;
    }

    /**
     * Closes the box without a selection.
     */
    @Override
    public void cancel() {
        this.close.run();
    }
}
