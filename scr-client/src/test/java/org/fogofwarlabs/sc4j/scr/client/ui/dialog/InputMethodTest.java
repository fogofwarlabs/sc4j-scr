package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.host.TextInputMethod;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessTextInputMethod;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditKey;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Verifies the input language mapping of keyboard layout locales, the input language of the window's input method, the language marks, the
 * caret of a composition in an edit text, the edit text a composition belongs to, a refused character and the composition a dialog passes to
 * its text input edit control.
 */
final class InputMethodTest {
    private static final int NO_LANGUAGE = 0;
    private static final int JAPANESE = 1;
    private static final int KOREAN = 2;
    private static final int TRADITIONAL_CHINESE = 3;
    private static final int OTHER_CHINESE = 4;
    private static final int ENGLISH = 5;
    private static final int POLISH = 6;
    private static final int RUSSIAN = 7;

    private static final int MAXIMUM_LENGTH = 78;
    private static final long TIME = 0;

    private static final int FONT_SLOT = 0;
    private static final float EDIT_RIGHT = 400;
    private static final float EDIT_HEIGHT = 20;

    /**
     * A Hangul initial consonant and the syllable it becomes, as a Korean input method composes them.
     */
    private static final @NotNull String HANGUL_INITIAL = "ㄱ";
    private static final @NotNull String HANGUL_SYLLABLE = "한";

    /**
     * Two kana in one clause, as a Japanese input method composes them.
     */
    private static final @NotNull String KANA = "かな";

    /**
     * The edit controls of the dialog that passes them its composition, their rectangle and the dialog's size.
     */
    private static final int EDIT_CONTROL = 1;
    private static final int OTHER_EDIT_CONTROL = 2;
    private static final int EDIT_CONTROL_LEFT = 10;
    private static final int EDIT_CONTROL_TOP = 10;
    private static final int EDIT_CONTROL_WIDTH = 100;
    private static final int EDIT_CONTROL_HEIGHT = 20;
    private static final int DIALOG_SIZE = 200;

    private static @NotNull EditText createEdit(@NotNull String text) {
        EditText edit = new EditText("", MAXIMUM_LENGTH, "");

        text.codePoints().forEach(codePoint -> edit.type(codePoint, TIME));

        return edit;
    }

    private static @NotNull InputMethod createInputMethod(@NotNull EditText edit) {
        return createInputMethod(new HeadlessTextInputMethod(), List.of(edit));
    }

    /**
     * Creates an input method that types into the last edit text of a list.
     *
     * @param method the window's input method
     * @param edits  the edit texts, the one that takes text last
     * @return the input method
     */
    private static @NotNull InputMethod createInputMethod(@NotNull TextInputMethod method, @NotNull List<@NotNull EditText> edits) {
        AtomicReference<@Nullable InputMethod> created = new AtomicReference<>();
        InputMethod inputMethod = new InputMethod(() -> method, event -> {
            InputMethod typing = created.get();
            EditText edit = edits.getLast();

            Assertions.assertNotNull(typing);

            if (event.getType() == InputEvent.Type.CHARACTER_TYPED && !edit.type(event.getCodePoint(), TIME)) {
                typing.rejectInsertion();
            }

            if (event.getType() != InputEvent.Type.KEY_PRESSED) {
                return;
            }

            switch (event.getKey()) {
                case LEFT -> edit.press(TextEditKey.LEFT, TIME);
                case RIGHT -> edit.press(TextEditKey.RIGHT, TIME);
                case BACKSPACE -> edit.press(TextEditKey.BACKSPACE, TIME);
                default -> {
                }
            }
        });

        created.set(inputMethod);

        return inputMethod;
    }

    private static @NotNull TextComposition createComposition(@NotNull String text) {
        return new TextComposition(text, 0, 0, 0);
    }

    private static @NotNull ControlDefinition createEditDefinition(int id) {
        return ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.EDITTEXT), id,
                                                   EDIT_CONTROL_LEFT, EDIT_CONTROL_TOP, EDIT_CONTROL_WIDTH, EDIT_CONTROL_HEIGHT,
                                                   Set.of("WS_VISIBLE"), "", List.of());
    }

    /**
     * Draws a focused edit control with the shared edit draw.
     *
     * @param edit        the edit text to draw
     * @param inputMethod the input method whose composition is drawn
     * @return the drawn edit text, caret included
     */
    private static @NotNull String drawEditText(@NotNull EditText edit, @NotNull InputMethod inputMethod) {
        RecordingDialogPainter painter = new RecordingDialogPainter();

        ControlPainterUtils.drawEditText(painter,
                                         FONT_SLOT,
                                         edit,
                                         inputMethod,
                                         EditText.ScrollMode.CARET,
                                         0, 0,
                                         EDIT_RIGHT, EDIT_HEIGHT,
                                         EDIT_RIGHT,
                                         true,
                                         EditTextStyle.CLASSIC);

        // The language mark is drawn first, the edit text second.
        return painter.getCodeTexts().get(1);
    }

    @Test
    void get_input_language_should_map_keyboard_layout_locales_to_input_languages() {
        Assertions.assertEquals(KOREAN, InputMethod.getInputLanguage(Locale.forLanguageTag("ko-KR")));
        Assertions.assertEquals(JAPANESE, InputMethod.getInputLanguage(Locale.forLanguageTag("ja-JP")));
        Assertions.assertEquals(ENGLISH, InputMethod.getInputLanguage(Locale.forLanguageTag("en-US")));
        Assertions.assertEquals(ENGLISH, InputMethod.getInputLanguage(Locale.forLanguageTag("en-GB")));
        Assertions.assertEquals(POLISH, InputMethod.getInputLanguage(Locale.forLanguageTag("pl-PL")));
        Assertions.assertEquals(RUSSIAN, InputMethod.getInputLanguage(Locale.forLanguageTag("ru-RU")));

        // Chinese: Taiwan (zh-TW) gives 3, the others 4.
        Assertions.assertEquals(TRADITIONAL_CHINESE, InputMethod.getInputLanguage(Locale.forLanguageTag("zh-TW")));
        Assertions.assertEquals(OTHER_CHINESE, InputMethod.getInputLanguage(Locale.forLanguageTag("zh-CN")));
        Assertions.assertEquals(OTHER_CHINESE, InputMethod.getInputLanguage(Locale.forLanguageTag("zh-HK")));

        // Other languages have no input language.
        Assertions.assertEquals(NO_LANGUAGE, InputMethod.getInputLanguage(Locale.forLanguageTag("de-DE")));
    }

    @Test
    void get_input_language_mark_should_map_each_language_to_its_mark() {
        Assertions.assertEquals("| EN", ControlPainterUtils.getInputLanguageMark(NO_LANGUAGE));
        Assertions.assertEquals("| 日本語", ControlPainterUtils.getInputLanguageMark(JAPANESE));
        Assertions.assertEquals("| 가", ControlPainterUtils.getInputLanguageMark(KOREAN));
        Assertions.assertEquals("| 中", ControlPainterUtils.getInputLanguageMark(TRADITIONAL_CHINESE));
        Assertions.assertEquals("| 中", ControlPainterUtils.getInputLanguageMark(OTHER_CHINESE));
        Assertions.assertEquals("| EN", ControlPainterUtils.getInputLanguageMark(ENGLISH));
        Assertions.assertEquals("| PL", ControlPainterUtils.getInputLanguageMark(POLISH));
        Assertions.assertEquals("| RU", ControlPainterUtils.getInputLanguageMark(RUSSIAN));
    }

    @Test
    void get_input_language_should_follow_the_input_method_of_the_window() {
        HeadlessTextInputMethod method = new HeadlessTextInputMethod();
        InputMethod inputMethod = createInputMethod(method, List.of(createEdit("")));

        method.setCompositionLocale(Locale.KOREA);

        Assertions.assertEquals(NO_LANGUAGE, inputMethod.getInputLanguage(), "text input is off");

        method.setEnabled(true);

        Assertions.assertEquals(KOREAN, inputMethod.getInputLanguage());

        method.setCompositionLocale(null);

        Assertions.assertEquals(NO_LANGUAGE, inputMethod.getInputLanguage(), "the input method is in alphanumeric mode");
        Assertions.assertEquals(NO_LANGUAGE, new InputMethod(() -> null, event -> {
        }).getInputLanguage(), "there is no window");
    }

    @Test
    void composition_without_clauses_should_keep_the_caret_after_its_text() {
        EditText edit = createEdit("ab");
        InputMethod inputMethod = createInputMethod(edit);

        inputMethod.showComposition(edit, createComposition(HANGUL_INITIAL));
        inputMethod.showComposition(edit, createComposition(HANGUL_SYLLABLE));

        Assertions.assertEquals("ab" + HANGUL_SYLLABLE, edit.getText());
        Assertions.assertEquals(3, edit.getCaret());
        Assertions.assertEquals("ab" + HANGUL_SYLLABLE + EditText.CARET, drawEditText(edit, inputMethod));
        Assertions.assertNull(inputMethod.getCompositionClause(edit));

        // The committed syllable stays and the next composition follows it.
        inputMethod.commitComposition(edit, HANGUL_SYLLABLE);
        inputMethod.showComposition(edit, createComposition(HANGUL_INITIAL));

        Assertions.assertEquals("ab" + HANGUL_SYLLABLE + HANGUL_INITIAL, edit.getText());
        Assertions.assertEquals(4, edit.getCaret());
        Assertions.assertEquals("ab" + HANGUL_SYLLABLE + HANGUL_INITIAL + EditText.CARET, drawEditText(edit, inputMethod));
    }

    @Test
    void composition_with_clauses_should_move_the_caret_to_its_cursor() {
        EditText edit = createEdit("ab");
        InputMethod inputMethod = createInputMethod(edit);

        inputMethod.showComposition(edit, new TextComposition(KANA, 0, KANA.length(), 1));

        Assertions.assertEquals("ab" + KANA, edit.getText());
        Assertions.assertEquals(3, edit.getCaret());
        Assertions.assertEquals("ab" + KANA.charAt(0) + EditText.CARET + KANA.charAt(1), drawEditText(edit, inputMethod));
        Assertions.assertArrayEquals(new int[]{0, KANA.length(), 1}, inputMethod.getCompositionClause(edit));
        Assertions.assertTrue(inputMethod.isComposing(edit));
        Assertions.assertFalse(inputMethod.isComposing(createEdit("")), "another edit text shows no composition");
        Assertions.assertNull(inputMethod.getCompositionClause(createEdit("")));

        // The next update takes the composition back from its end.
        inputMethod.commitComposition(edit, KANA);

        Assertions.assertEquals("ab" + KANA, edit.getText());
        Assertions.assertEquals(4, edit.getCaret());
        Assertions.assertNull(inputMethod.getCompositionClause(edit));
        Assertions.assertFalse(inputMethod.isComposing(edit));
    }

    @Test
    void composition_of_another_edit_text_should_leave_both_texts_as_typed() {
        EditText first = createEdit("ab");
        EditText second = createEdit("cd");
        List<EditText> edits = new ArrayList<>(List.of(first));
        InputMethod inputMethod = createInputMethod(new HeadlessTextInputMethod(), edits);

        inputMethod.showComposition(first, createComposition(HANGUL_SYLLABLE));
        edits.add(second);
        inputMethod.showComposition(second, createComposition(HANGUL_INITIAL));

        Assertions.assertEquals("ab" + HANGUL_SYLLABLE, first.getText());
        Assertions.assertEquals("cd" + HANGUL_INITIAL, second.getText());
        Assertions.assertFalse(inputMethod.isComposing(first));
        Assertions.assertTrue(inputMethod.isComposing(second));

        // Ending the composition of the edit text without one leaves the other's.
        inputMethod.endComposition(first);

        Assertions.assertTrue(inputMethod.isComposing(second));

        inputMethod.endComposition(second);
        inputMethod.showComposition(second, createComposition(HANGUL_SYLLABLE));

        Assertions.assertEquals("cd" + HANGUL_INITIAL + HANGUL_SYLLABLE, second.getText());
    }

    @Test
    void refused_character_should_take_the_composition_back_and_cancel_it() {
        HeadlessTextInputMethod method = new HeadlessTextInputMethod();
        EditText edit = new EditText("", 1, "");
        InputMethod inputMethod = createInputMethod(method, List.of(edit));

        inputMethod.showComposition(edit, createComposition(KANA));

        Assertions.assertEquals("", edit.getText());
        Assertions.assertFalse(inputMethod.isComposing(edit));
        Assertions.assertEquals(1, method.getCancelCount());

        // A refusal outside a composition update changes nothing.
        inputMethod.rejectInsertion();
        inputMethod.showComposition(edit, createComposition(HANGUL_SYLLABLE));

        Assertions.assertEquals(HANGUL_SYLLABLE, edit.getText());
        Assertions.assertEquals(1, method.getCancelCount());
    }

    @Test
    void dialog_should_pass_a_composition_to_its_text_input_and_end_it_with_the_focus() {
        ControlDefinition control = createEditDefinition(EDIT_CONTROL);
        ControlDefinition other = createEditDefinition(OTHER_EDIT_CONTROL);
        ScrDialog dialog = new ScrDialog(new DialogDefinition("edit", 0, 0, DIALOG_SIZE, DIALOG_SIZE, List.of(control, other)));
        EditText edit = createEdit("ab");
        InputMethod inputMethod = createInputMethod(edit);
        EditControl editControl = dialog.attach(new EditControl(control, edit, inputMethod));
        EditControl otherControl = dialog.attach(new EditControl(other, createEdit(""), inputMethod));

        Assertions.assertFalse(dialog.isTakingText());
        Assertions.assertFalse(dialog.handleInput(InputEvent.createCompositionChanged(createComposition(HANGUL_INITIAL))));
        Assertions.assertEquals("ab", edit.getText());

        dialog.setTextInput(editControl);

        Assertions.assertTrue(dialog.isTakingText());
        Assertions.assertTrue(dialog.handleInput(InputEvent.createCompositionChanged(createComposition(HANGUL_INITIAL))));
        Assertions.assertTrue(dialog.handleInput(InputEvent.createCompositionCommitted(HANGUL_SYLLABLE)));
        Assertions.assertEquals("ab" + HANGUL_SYLLABLE, edit.getText());

        // The focus goes to another edit control and comes back during a composition: the composed character stays.
        Assertions.assertTrue(dialog.handleInput(InputEvent.createCompositionChanged(createComposition(HANGUL_INITIAL))));

        dialog.setTextInput(otherControl);
        dialog.setTextInput(editControl);

        Assertions.assertFalse(inputMethod.isComposing(edit));
        Assertions.assertTrue(dialog.handleInput(InputEvent.createCompositionChanged(createComposition(HANGUL_SYLLABLE))));
        Assertions.assertEquals("ab" + HANGUL_SYLLABLE + HANGUL_INITIAL + HANGUL_SYLLABLE, edit.getText());
    }
}
