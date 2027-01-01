package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs the drags of the game interface ({@link MinimapDrag}, {@link SelectionBoxDrag}, {@link CameraPanDrag}) on the pointer capture of the
 * client's layers. Nothing runs before the client resources are open.
 */
final class InterfaceCapture {
    private final @NotNull ClientContextSource contexts;

    /**
     * Creates an {@link InterfaceCapture} instance.
     *
     * @param contexts the client resources, whose layers hold the pointer capture
     */
    InterfaceCapture(@NotNull ClientContextSource contexts) {
        this.contexts = contexts;
    }

    /**
     * @return the pointer capture of the client's layers, or {@code null} before the client resources are open
     */
    private @Nullable PointerCapture findCapture() {
        ClientContext context = this.contexts.find();

        return context == null ? null : context.getLayers().getPointerCapture();
    }

    /**
     * @return the running drag, or {@code null} for none
     */
    private @Nullable PointerDrag findDrag() {
        PointerCapture capture = this.findCapture();

        return capture == null ? null : capture.findDrag();
    }

    /**
     * @return {@code true} if a drag runs on the layers, of the game interface or another one, {@code false} otherwise
     */
    boolean isCaptured() {
        return this.findDrag() != null;
    }

    /**
     * @return {@code true} if the running drag confines the pointer (the minimap drag or the selection box), {@code false} otherwise
     */
    boolean isPointerConfined() {
        PointerDrag drag = this.findDrag();

        return drag instanceof MinimapDrag || drag instanceof SelectionBoxDrag;
    }


    /**
     * Starts a drag; a drag that holds the capture already keeps it.
     *
     * @param drag the drag
     */
    void begin(@NotNull PointerDrag drag) {
        PointerCapture capture = this.findCapture();

        if (capture != null && capture.findDrag() != drag) {
            capture.begin(drag);
        }
    }

    /**
     * Cancels a drag without its release action if it runs.
     *
     * @param drag the drag
     */
    void cancel(@NotNull PointerDrag drag) {
        PointerCapture capture = this.findCapture();

        if (capture != null && capture.findDrag() == drag) {
            capture.cancel();
        }
    }

    /**
     * Cancels the running drag of the game interface without its release action; a cancelled selection box selects nothing. A drag of another
     * owner goes on.
     */
    void cancel() {
        PointerCapture capture = this.findCapture();

        if (capture != null && (this.isPointerConfined() || capture.findDrag() instanceof CameraPanDrag)) {
            capture.cancel();
        }
    }
}
