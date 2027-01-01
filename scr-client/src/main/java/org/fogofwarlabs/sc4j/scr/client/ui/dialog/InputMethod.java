package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.host.TextInputMethod;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Shows the composition of the window's input method ({@link TextInputMethod}) in the edit text that takes it, the way the game does: each
 * composition update takes back the previous composition with caret movement and deletion keys and types the new text through the client's
 * input route; a composition with clauses then moves the caret back to its cursor, one without clauses leaves the caret after its text. A
 * refused character rolls the update back and cancels the composition. It also names the input language of the edit control's language mark.
 * <p>
 * The composition belongs to one edit text: the text of a dialog's text input control ({@link EditControl}) or the chat line. The engine client
 * routes a composition to the layer or scene that takes text and turns the window's input method on while there is one. A composition that
 * reaches another edit text starts there, and {@link #endComposition(EditText)} ends it when its edit text loses the text input; the composed
 * characters stay as typed text.
 */
public final class InputMethod {
    private static final int INPUT_JAPANESE = 1;
    private static final int INPUT_KOREAN = 2;
    private static final int INPUT_CHINESE_TRADITIONAL = 3;
    private static final int INPUT_CHINESE_OTHER = 4;
    private static final int INPUT_ENGLISH = 5;
    private static final int INPUT_POLISH = 6;
    private static final int INPUT_RUSSIAN = 7;

    /**
     * The country of traditional Chinese input ({@code zh-TW}).
     */
    private static final @NotNull String TRADITIONAL_CHINESE_COUNTRY = "TW";

    /**
     * Returns the input-language code of a keyboard layout's locale, with {@code 0} for an unsupported language.
     *
     * @param locale the keyboard layout's locale
     * @return the input language
     */
    static int getInputLanguage(@NotNull Locale locale) {
        return switch (locale.getLanguage()) {
            case "zh" -> TRADITIONAL_CHINESE_COUNTRY.equals(locale.getCountry()) ? INPUT_CHINESE_TRADITIONAL : INPUT_CHINESE_OTHER;
            case "en" -> INPUT_ENGLISH;
            case "ja" -> INPUT_JAPANESE;
            case "ko" -> INPUT_KOREAN;
            case "pl" -> INPUT_POLISH;
            case "ru" -> INPUT_RUSSIAN;
            default -> 0;
        };
    }

    /**
     * Supplies the window's input method, or {@code null} while there is no window.
     */
    private final @NotNull Supplier<@Nullable TextInputMethod> method;
    /**
     * Receives the key presses, key releases and typed characters of a composition update.
     */
    private final @NotNull Consumer<@NotNull InputEvent> sink;

    /**
     * The edit text the composition is shown in, or {@code null} before the first composition.
     */
    private @Nullable EditText target;

    /**
     * The shown composition length to delete during the next update.
     */
    private int compositionLength;
    private boolean composing;
    /**
     * How far the caret was moved left last time.
     */
    private int caretMovedLeft;

    /**
     * Whether the characters of an update are being typed.
     */
    private boolean inserting;
    /**
     * Whether the focused edit refused a character during the current insertion.
     */
    private boolean rejected;

    /**
     * The start of the target clause within the shown composition, in characters.
     */
    private int clauseStart;
    /**
     * The end of the target clause within the shown composition, in characters.
     */
    private int clauseEnd;
    /**
     * The cursor within the shown composition, in characters.
     */
    private int clauseCursor;

    /**
     * Creates an {@link InputMethod} instance without composition.
     *
     * @param method supplies the window's input method, or {@code null} while there is no window
     * @param sink   receives the key presses, key releases and typed characters of a composition update, which it routes as the window's own to the
     *               edit text that takes text
     */
    public InputMethod(@NotNull Supplier<@Nullable TextInputMethod> method, @NotNull Consumer<@NotNull InputEvent> sink) {
        this.method = method;
        this.sink   = sink;

        this.target = null;

        this.compositionLength = 0;
        this.composing         = false;
        this.caretMovedLeft    = 0;

        this.inserting = false;
        this.rejected  = false;

        this.clauseStart  = 0;
        this.clauseEnd    = 0;
        this.clauseCursor = 0;
    }

    /**
     * Returns the input-language code of the window's keyboard layout while text input is on and the input method converts to the native
     * characters: {@code 1} Japanese, {@code 2} Korean, {@code 3} / {@code 4} Chinese, {@code 5} English, {@code 6} Polish, {@code 7} Russian.
     * The code is {@code 0} without a window, while text input is off, without native conversion and for another language.
     *
     * @return the input-language code
     */
    public int getInputLanguage() {
        TextInputMethod current = this.method.get();

        if (current == null || !current.isEnabled()) {
            return 0;
        }

        Locale locale = current.findCompositionLocale();

        return locale == null ? 0 : getInputLanguage(locale);
    }

    /**
     * Returns whether a composition is shown in an edit text. The window's input method then takes the caret keys that move within the
     * composition.
     * <p>
     * The key presses that a composition update sends come while no composition is shown.
     *
     * @param edit the edit text
     * @return {@code true} if a composition is shown in the edit text, {@code false} otherwise
     */
    public boolean isComposing(@NotNull EditText edit) {
        return this.composing && this.target == edit;
    }

    /**
     * @param edit the edit text
     * @return the target clause of the composition shown in the edit text as {start, end, cursor} characters from the composition's start, or {@code null} without a composition or clause
     */
    public int @Nullable [] getCompositionClause(@NotNull EditText edit) {
        if (!this.isComposing(edit) || this.clauseEnd <= this.clauseStart) {
            return null;
        }

        return new int[]{this.clauseStart, this.clauseEnd, this.clauseCursor};
    }


    /**
     * Records that the edit text refused a character of a composition update; a refusal outside an update changes nothing.
     */
    public void rejectInsertion() {
        if (this.inserting) {
            this.rejected = true;
        }
    }

    /**
     * Shows an event of the window's composition in the edit text that takes text: a changed composition replaces the one shown
     * ({@link #showComposition}), committed text stays as typed text ({@link #commitComposition}) and a cancelled composition ends
     * ({@link #endComposition(EditText)}).
     *
     * @param edit  the edit text
     * @param event the event
     * @return {@code true} if the event is a composition event, {@code false} otherwise
     */
    public boolean handleComposition(@NotNull EditText edit, @NotNull InputEvent event) {
        TextComposition composition = event.findComposition();

        switch (event.getType()) {
            case COMPOSITION_CHANGED -> {
                if (composition == null) {
                    return false;
                }

                this.showComposition(edit, composition);
            }
            case COMPOSITION_COMMITTED -> this.commitComposition(edit, event.getText());
            case COMPOSITION_CANCELLED -> this.endComposition(edit);
            default -> {
                return false;
            }
        }

        return true;
    }

    /**
     * Shows a changed composition in the edit text that takes text, in place of the one shown.
     *
     * @param edit        the edit text
     * @param composition the composition; an empty text ends it
     */
    public void showComposition(@NotNull EditText edit, @NotNull TextComposition composition) {
        this.replaceComposition(edit, composition.getText(), composition);
    }

    /**
     * Types composed text that is final into the edit text that takes text, in place of the composition shown.
     *
     * @param edit the edit text
     * @param text the final text, possibly empty
     */
    public void commitComposition(@NotNull EditText edit, @NotNull String text) {
        this.replaceComposition(edit, text, null);
    }

    /**
     * Ends the composition shown in an edit text, whose characters stay as typed text; a composition of another edit text continues.
     *
     * @param edit the edit text
     */
    public void endComposition(@NotNull EditText edit) {
        if (this.target == edit) {
            this.endComposition();
        }
    }

    /**
     * Ends the composition shown in any edit text, whose characters stay as typed text.
     */
    public void endComposition() {
        this.composing         = false;
        this.compositionLength = 0;
        this.caretMovedLeft    = 0;
        this.clauseStart       = 0;
        this.clauseEnd         = 0;
        this.clauseCursor      = 0;
    }

    /**
     * Shows a text in an edit text in place of the composition shown there. A composition of another edit text ends first.
     *
     * @param edit        the edit text
     * @param text        the result or the composition text
     * @param composition the composition, or {@code null} for a result
     */
    private void replaceComposition(@NotNull EditText edit, @NotNull String text, @Nullable TextComposition composition) {
        if (this.target != edit) {
            this.endComposition();

            this.target = edit;
        }

        try {
            this.update(text, composition);
        } catch (RuntimeException exception) {
            this.endComposition();
        }
    }

    /**
     * Removes the previous composition and types the new text through the sink. A rejected insertion rolls back typed characters and cancels
     * the composition; an active composition with clauses keeps its target clause and moves the caret to its cursor.
     *
     * @param text        the result or the composition text
     * @param composition the composition, or {@code null} for a result
     */
    private void update(@NotNull String text, @Nullable TextComposition composition) {
        boolean shown = this.composing;

        // No composition is shown while the update sends its keys and characters.
        this.composing = false;

        for (int step = 0; step < this.caretMovedLeft; step++) {
            this.pressKey(Key.RIGHT);
        }

        this.caretMovedLeft = 0;

        if (shown) {
            for (int step = 0; step < this.compositionLength; step++) {
                this.pressKey(Key.BACKSPACE);
            }
        }

        this.compositionLength = 0;
        this.rejected          = false;
        this.inserting         = true;

        int typed = 0;

        for (int index = 0; index < text.length(); index = text.offsetByCodePoints(index, 1)) {
            this.sink.accept(InputEvent.createCharacterTyped(text.codePointAt(index)));

            if (this.rejected) {
                break;
            }

            typed++;
        }

        this.inserting = false;

        int length = text.length();

        this.clauseStart  = 0;
        this.clauseEnd    = 0;
        this.clauseCursor = length;

        if (this.rejected) {
            // Rejected typed characters are taken back and the composition is cancelled.
            for (int step = 0; step < typed; step++) {
                this.pressKey(Key.BACKSPACE);
            }

            TextInputMethod current = this.method.get();

            if (current != null) {
                current.cancelComposition();
            }

            return;
        }

        if (composition != null && length > 0) {
            // A composition without clauses keeps the caret after its text.
            if (composition.getClauseEnd() > composition.getClauseStart()) {
                this.clauseStart  = composition.getClauseStart();
                this.clauseEnd    = composition.getClauseEnd();
                this.clauseCursor = composition.getCursor();

                for (int step = this.clauseCursor; step < length; step++) {
                    this.pressKey(Key.LEFT);

                    this.caretMovedLeft++;
                }
            }

            this.composing         = true;
            this.compositionLength = length;
        }
    }

    private void pressKey(@NotNull Key key) {
        this.sink.accept(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0));
        this.sink.accept(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, 0));
    }
}
