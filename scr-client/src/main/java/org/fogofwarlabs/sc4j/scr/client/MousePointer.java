package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the pointer of the client in framebuffer pixels and the mouse button WORD.
 * <p>
 * The stored position is the one the game interface reads: the cursor, the hover, the placement box and every press. Every event of the pointer
 * device stores the position of the device. A write of the simulation changes the stored position alone ({@link #store}): the device stays where it
 * is, the camera scroll at the screen edges goes on reading the device ({@link #getDeviceX()}), and no pointer move is dispatched.
 * <p>
 * The mouse button WORD ({@link LocalInterfaceState#getMouseButtons()}) has a bit for each held button and the moved bit. The client dispatches a
 * pointer move of the device at once, so the moved bit is set only by a write of the simulation, for which the next input dispatch owes a pointer
 * move ({@link #takeMove()}).
 */
final class MousePointer implements StatePart {
    /**
     * The bit of a pointer move that is not dispatched yet.
     */
    static final int MOVED_BIT = 0x01;
    /**
     * The bit of the held left button.
     */
    static final int LEFT_BIT = 0x02;
    /**
     * The bit of the held right button.
     */
    static final int RIGHT_BIT = 0x08;
    /**
     * The bit of the held middle button.
     */
    static final int MIDDLE_BIT = 0x20;

    /**
     * The bits of the three buttons.
     */
    private static final int BUTTON_BITS = LEFT_BIT | RIGHT_BIT | MIDDLE_BIT;


    private float x;
    private float y;

    private float deviceX;
    private float deviceY;
    /**
     * Whether the window or an input script reported a position of the device.
     */
    private boolean known;

    /**
     * Whether the stored position is a write of the simulation that no event of the device replaced.
     */
    private boolean written;

    private int buttons;

    /**
     * Creates a {@link MousePointer} instance at the framebuffer origin without a reported position and with no button held.
     */
    MousePointer() {
        this.x = 0;
        this.y = 0;

        this.deviceX = 0;
        this.deviceY = 0;
        this.known   = false;

        this.written = false;

        this.buttons = 0;
    }

    /**
     * @return the stored framebuffer column
     */
    float getX() {
        return this.x;
    }

    /**
     * @return the stored framebuffer row
     */
    float getY() {
        return this.y;
    }

    /**
     * @return the framebuffer column of the device
     */
    float getDeviceX() {
        return this.deviceX;
    }

    /**
     * @return the framebuffer row of the device
     */
    float getDeviceY() {
        return this.deviceY;
    }

    /**
     * @return {@code true} if the window or an input script reported a position ({@link #move}), {@code false} otherwise
     */
    boolean isKnown() {
        return this.known;
    }

    /**
     * @return {@code true} if the stored position is a write ({@link #store}) that no event of the device replaced, {@code false} otherwise
     */
    boolean isWritten() {
        return this.written;
    }

    /**
     * @return the mouse button WORD
     */
    int getButtons() {
        return this.buttons;
    }

    /**
     * Sets the mouse button WORD, as a write of the simulation does.
     *
     * @param buttons the WORD
     */
    void setButtons(int buttons) {
        this.buttons = buttons;
    }


    /**
     * Records a position the window or an input script reported and stores it.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    void move(float x, float y) {
        this.deviceX = x;
        this.deviceY = y;
        this.known   = true;

        this.storeDevice();
    }

    /**
     * Stores a position the simulation wrote.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    void store(float x, float y) {
        this.x = x;
        this.y = y;

        this.written = true;
    }

    /**
     * Stores the position of the device, as every event of the device does.
     */
    void storeDevice() {
        this.x = this.deviceX;
        this.y = this.deviceY;

        this.written = false;
    }

    /**
     * Records a press or a release: an event of the left, the right or the middle button is ignored while the mouse button WORD has the bit of
     * another button, otherwise it sets or clears the bit of its button and stores the position of the device. The event of any other button
     * leaves the WORD.
     *
     * @param event the button event
     * @return {@code true} if the event goes on, {@code false} if it is ignored
     */
    boolean recordButton(@NotNull InputEvent event) {
        PointerButton button = event.findButton();
        int bit = button == null ? 0 : switch (button) {
            case LEFT -> LEFT_BIT;
            case RIGHT -> RIGHT_BIT;
            case MIDDLE -> MIDDLE_BIT;
            default -> 0;
        };

        if (bit != 0 && (this.buttons & ~bit & BUTTON_BITS) != 0) {
            return false;
        }

        this.buttons = event.getType() == InputEvent.Type.BUTTON_PRESSED ? this.buttons | bit : this.buttons & ~bit;

        this.storeDevice();

        return true;
    }

    /**
     * Takes the moved bit off the mouse button WORD.
     *
     * @return {@code true} if the bit was set and a pointer move at the stored position is due, {@code false} otherwise
     */
    boolean takeMove() {
        boolean moved = (this.buttons & MOVED_BIT) != 0;

        this.buttons &= ~MOVED_BIT;

        return moved;
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves a written position. Without one the restored position is that of the device at that time. The mouse button WORD and the position of the
     * device follow the device and stay as they are.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        boolean savedWritten = this.written;
        float savedX = this.x;
        float savedY = this.y;

        return () -> {
            if (savedWritten) {
                this.store(savedX, savedY);
            } else {
                this.storeDevice();
            }
        };
    }
}
