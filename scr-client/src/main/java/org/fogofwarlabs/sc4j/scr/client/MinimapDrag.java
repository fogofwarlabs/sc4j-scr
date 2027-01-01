package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Runs the minimap navigation drag: while it holds the pointer capture, the camera follows the minimap pointer, the pointer stays on the minimap,
 * and a left or right release ends it.
 */
final class MinimapDrag implements PointerDrag {
    private final @NotNull Runnable follow;
    private final @NotNull Supplier<@Nullable PointerClip> clip;

    /**
     * Creates a {@link MinimapDrag} instance.
     *
     * @param follow moves the camera to the minimap pointer
     * @param clip   finds the rectangle the pointer stays in ({@link #findClip})
     */
    MinimapDrag(@NotNull Runnable follow, @NotNull Supplier<@Nullable PointerClip> clip) {
        this.follow = follow;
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
     * Follows a pointer move while the drag runs: moves the camera to the minimap pointer.
     *
     * @param x the pointer column
     * @param y the pointer row
     */
    @Override
    public void move(float x, float y) {
        this.follow.run();
    }

    /**
     * Takes a button release while the drag runs and runs the drag's release action if the release ends the drag.
     *
     * @param event the button release
     * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
     */
    @Override
    public boolean release(@NotNull InputEvent event) {
        return event.findButton() == PointerButton.LEFT || event.findButton() == PointerButton.RIGHT;
    }

    /**
     * Drops the drag without its release action.
     */
    @Override
    public void cancel() {
    }
}
