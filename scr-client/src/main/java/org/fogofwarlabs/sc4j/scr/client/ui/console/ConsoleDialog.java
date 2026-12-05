package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog;
import org.jetbrains.annotations.NotNull;

/**
 * One in-game console dialog ({@code statbtn}, {@code statdata}, {@code statres}, {@code statport}, {@code minimap},
 * {@code stat_f10}): its runtime state, an open dialog of the client's dialog stack placed at its layout, and its controls in interface
 * coordinates. The console dialogs are not modal; what none of them takes goes to the game view.
 */
public final class ConsoleDialog {
    private final @NotNull DialogLayout layout;

    private final @NotNull ScrDialog dialog;

    /**
     * Creates a {@link ConsoleDialog} instance.
     *
     * @param layout the dialog's controls in interface coordinates
     */
    public ConsoleDialog(@NotNull DialogLayout layout) {
        this.layout = layout;

        this.dialog = new ScrDialog(layout.getDefinition());

        this.dialog.setAnchor(placed -> placed.setPosition(layout.getX(), layout.getY()));
    }

    /**
     * @return the dialog's controls in interface coordinates
     */
    public @NotNull DialogLayout getLayout() {
        return this.layout;
    }

    /**
     * @return the dialog's runtime state, the layer of the client's dialog stack
     */
    public @NotNull ScrDialog getDialog() {
        return this.dialog;
    }
}
