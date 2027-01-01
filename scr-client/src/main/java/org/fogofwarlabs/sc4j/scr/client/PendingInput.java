package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the input event that the engine client routes, in framebuffer pixels, until the active client state handles it, and routes events of the
 * client's own pointer through the engine client. An event that is routed while another one is pending leaves that one pending.
 */
final class PendingInput {
    private final @NotNull SceneClient client;
    private final @NotNull WindowPointer pointer;

    private @Nullable InputEvent event;
    private boolean routingAtPointer;

    /**
     * Creates a {@link PendingInput} instance without an event.
     *
     * @param client  the engine client, which routes the events
     * @param pointer the client's pointer
     */
    PendingInput(@NotNull SceneClient client, @NotNull WindowPointer pointer) {
        this.client  = client;
        this.pointer = pointer;

        this.event            = null;
        this.routingAtPointer = false;
    }

    /**
     * @return {@code true} if the routed event is one of the client's own pointer ({@link #routeAtPointer}), {@code false} if it is one of the engine client
     */
    boolean isRoutingAtPointer() {
        return this.routingAtPointer;
    }

    /**
     * @return the pending event, its pointer position in framebuffer pixels, or {@code null} for none
     */
    @Nullable InputEvent find() {
        return this.event;
    }


    /**
     * Makes an event the pending one.
     *
     * @param event the event, its pointer position in framebuffer pixels
     */
    void set(@NotNull InputEvent event) {
        this.event = event;
    }

    /**
     * Returns the pending event and removes it.
     *
     * @return the event, or {@code null} for none
     */
    @Nullable InputEvent take() {
        InputEvent taken = this.event;

        this.event = null;

        return taken;
    }

    /**
     * Routes an event at the client's pointer through the client-wide input handlers, the layers and the scene of the engine client. The event
     * that is pending before is pending again after it.
     *
     * @param event the event, its pointer position in framebuffer pixels
     */
    void routeAtPointer(@NotNull InputEvent event) {
        InputEvent pending = this.event;
        boolean routing = this.routingAtPointer;

        this.routingAtPointer = true;

        try {
            this.client.handleInput(event);
        } finally {
            this.routingAtPointer = routing;
            this.event            = pending;
        }
    }

    /**
     * Routes a pointer move to the present position of the client's pointer.
     */
    void routePointer() {
        this.routeAtPointer(InputEvent.createPointerMoved(this.pointer.getX(), this.pointer.getY()));
    }

    /**
     * Moves the client's pointer and routes the move.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    void movePointer(float x, float y) {
        this.pointer.setPosition(x, y);

        this.routePointer();
    }
}
