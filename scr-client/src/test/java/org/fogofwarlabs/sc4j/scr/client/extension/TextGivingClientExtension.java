package org.fogofwarlabs.sc4j.scr.client.extension;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * A client extension of the tests, named by the service file of the tests, that gives one keyed text in English and Korean and creates no text
 * presenter, so the other tests run with the client's own presenter.
 */
public final class TextGivingClientExtension implements ScrClientExtension {
    /**
     * The key of the text the extension gives.
     */
    public static final @NotNull String TEXT_KEY = "test.leave";
    /**
     * The English text.
     */
    public static final @NotNull String ENGLISH_TEXT = "Leave";
    /**
     * The Korean text.
     */
    public static final @NotNull String KOREAN_TEXT = "나가기";

    private static final @NotNull String KOREAN_LANGUAGE = "ko";

    /**
     * Creates a {@link TextGivingClientExtension} instance.
     */
    public TextGivingClientExtension() {
    }

    /**
     * Finds the extension's text of a key.
     *
     * @param key    the text key
     * @param target the text language of the client
     * @return the Korean text for Korean, the English text otherwise, or {@code null} for another key
     */
    @Override
    public @Nullable String findText(@NotNull String key, @NotNull Locale target) {
        if (!TEXT_KEY.equals(key)) {
            return null;
        }

        return KOREAN_LANGUAGE.equals(target.getLanguage()) ? KOREAN_TEXT : ENGLISH_TEXT;
    }
}
