package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the text of an SC:R {@code EDITTEXT} control: the {@link EditText} its screen types into. A screen attaches the edit control
 * once ({@link ScrDialog#attach}) and gives it a new text each time it sets the control's text, so the control object stays the one
 * the screen bound; the screen's procedure painter draws it, since the text inset, font and colour are the screen's.
 * <p>
 * The edit control the screen gives the keyboard focus is its dialog's text input ({@link ScrDialog#setTextInput}): it takes the composition
 * of the input method, which {@link InputMethod} types through the client's key and character route into the focused edit, the way the game
 * shows it.
 */
public final class EditControl extends ScrControl {
    private @NotNull EditText editText;

    /**
     * Creates a {@link EditControl} instance.
     *
     * @param definition the {@code EDITTEXT} definition
     * @param editText   the text the control edits
     */
    public EditControl(@NotNull ControlDefinition definition, @NotNull EditText editText) {
        super(definition);

        this.editText = editText;
    }

    /**
     * @return the text the control edits
     */
    public @NotNull EditText getEditText() {
        return this.editText;
    }

    /**
     * Sets the text the control edits.
     *
     * @param editText the new text
     * @return the text the control edited before, which its owner detaches
     */
    public @NotNull EditText setEditText(@NotNull EditText editText) {
        EditText replaced = this.editText;

        this.editText = editText;

        return replaced;
    }

    /**
     * @return {@code true} always: an edit control edits text
     */
    @Override
    public boolean isTextInput() {
        return true;
    }

    /**
     * Takes a changed composition of the input method while the widget is its dialog's text input ({@link ScrDialog#setTextInput}): the widget
     * shows it in place of the previous one.
     *
     * @param composition the composition; an empty text ends it
     * @return {@code true} if the composition was typed into the focused edit ({@link InputMethod#showComposition}), {@code false} while no edit control takes text
     */
    @Override
    public boolean handleCompositionChanged(@NotNull TextComposition composition) {
        return InputMethod.showComposition(composition);
    }

    /**
     * Takes composed text that is final while the widget is its dialog's text input ({@link ScrDialog#setTextInput}): the widget takes it as
     * typed text in place of its composition.
     *
     * @param text the final text, possibly empty
     * @return {@code true} if the text was typed into the focused edit ({@link InputMethod#commitComposition}), {@code false} while no edit control takes text
     */
    @Override
    public boolean handleCompositionCommitted(@NotNull String text) {
        return InputMethod.commitComposition(text);
    }

    /**
     * Takes the end of a composition without text while the widget is its dialog's text input ({@link ScrDialog#setTextInput}): the widget
     * forgets the composition it shows.
     *
     * @return {@code true} if the composition was forgotten ({@link InputMethod#cancelComposition}), {@code false} while no edit control takes text
     */
    @Override
    public boolean handleCompositionCanceled() {
        return InputMethod.cancelComposition();
    }
}
