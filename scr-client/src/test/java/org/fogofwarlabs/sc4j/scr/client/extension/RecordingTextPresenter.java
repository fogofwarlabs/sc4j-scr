package org.fogofwarlabs.sc4j.scr.client.extension;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * A text presenter for tests that records the map texts and chat texts it is given and shows the texts it was told to show.
 */
public final class RecordingTextPresenter implements ScrTextPresenter {
    /**
     * A recorded chat text, whose shown text a test sets.
     */
    public static final class Chat implements ScrShownText {
        private final @NotNull ScrChatText chat;

        private @Nullable String shownText;

        private Chat(@NotNull ScrChatText chat) {
            this.chat = chat;

            this.shownText = null;
        }

        /**
         * @return the chat text
         */
        public @NotNull String getText() {
            return this.chat.getText();
        }

        /**
         * @return the length of the start of the text that stays as it is
         */
        public int getProtectedLength() {
            return this.chat.getProtectedLength();
        }

        /**
         * @return the kind of the text
         */
        public @NotNull ScrChatKind getKind() {
            return this.chat.getKind();
        }

        /**
         * @return the place that shows the text
         */
        public @NotNull ScrChatSurface getSurface() {
            return this.chat.getSurface();
        }

        /**
         * @return the text language the text was given with
         */
        public @NotNull Locale getTarget() {
            return this.chat.getTarget();
        }

        /**
         * Sets the text shown in place of the chat text.
         *
         * @param shownText the text shown in place of the chat text from now on
         */
        public void show(@NotNull String shownText) {
            this.shownText = shownText;
        }

        /**
         * @return the text set by {@link #show}, or {@code null} before
         */
        @Override
        public @Nullable String findShownText() {
            return this.shownText;
        }
    }

    /**
     * A recorded map text of a message line, whose shown text a test sets.
     */
    public static final class LineMapText implements ScrShownText {
        private final @NotNull String text;
        private final @NotNull Locale target;

        private @Nullable String shownText;

        private LineMapText(@NotNull String text, @NotNull Locale target) {
            this.text   = text;
            this.target = target;

            this.shownText = null;
        }

        /**
         * @return the map text
         */
        public @NotNull String getText() {
            return this.text;
        }

        /**
         * @return the text language the text was given with
         */
        public @NotNull Locale getTarget() {
            return this.target;
        }

        /**
         * Sets the text shown in place of the map text.
         *
         * @param shownText the text shown in place of the map text from now on
         */
        public void show(@NotNull String shownText) {
            this.shownText = shownText;
        }

        /**
         * @return the text set by {@link #show}, or {@code null} before
         */
        @Override
        public @Nullable String findShownText() {
            return this.shownText;
        }
    }

    private final @NotNull List<@NotNull String> mapTexts;
    private final @NotNull List<@NotNull Chat> chats;
    private final @NotNull List<@NotNull LineMapText> lineMapTexts;

    private final @NotNull Map<@NotNull String, @NotNull String> shownMapTexts;
    private boolean originalTextsShown;

    /**
     * Creates a {@link RecordingTextPresenter} instance that has recorded nothing.
     */
    public RecordingTextPresenter() {
        this.mapTexts     = new ArrayList<>();
        this.chats        = new ArrayList<>();
        this.lineMapTexts = new ArrayList<>();

        this.shownMapTexts      = new HashMap<>();
        this.originalTextsShown = false;
    }

    /**
     * @return the map texts given so far, in order, repeats included
     */
    public @NotNull List<@NotNull String> getMapTexts() {
        return this.mapTexts;
    }

    /**
     * @return the chat texts given so far, in order
     */
    public @NotNull List<@NotNull Chat> getChats() {
        return this.chats;
    }

    /**
     * @return the map texts of message lines given so far, in order
     */
    public @NotNull List<@NotNull LineMapText> getLineMapTexts() {
        return this.lineMapTexts;
    }

    /**
     * Sets the text a map text shows.
     *
     * @param text      a map text
     * @param shownText the text the map text shows from now on
     */
    public void showMapText(@NotNull String text, @NotNull String shownText) {
        this.shownMapTexts.put(text, shownText);
    }

    /**
     * Sets whether every surface shows the original texts from now on ({@link #showsOriginalTexts}).
     *
     * @param originalTextsShown whether the surfaces show the original texts
     */
    public void setOriginalTextsShown(boolean originalTextsShown) {
        this.originalTextsShown = originalTextsShown;
    }

    /**
     * @return the state set by {@link #setOriginalTextsShown}, {@code false} at first
     */
    @Override
    public boolean showsOriginalTexts() {
        return this.originalTextsShown;
    }

    /**
     * @return {@code true}
     */
    @Override
    public boolean presentsMapTexts() {
        return true;
    }

    /**
     * Records the map text and returns the text set for it by {@link #showMapText}, or the text itself.
     *
     * @param text   the map text
     * @param target the text language of the client
     * @return the shown text
     */
    @Override
    public @NotNull String presentMapText(@NotNull String text, @NotNull Locale target) {
        this.mapTexts.add(text);

        return this.shownMapTexts.getOrDefault(text, text);
    }

    /**
     * Records the chat text.
     *
     * @param chat the chat text
     * @return the recorded chat text
     */
    @Override
    public @NotNull ScrShownText presentChat(@NotNull ScrChatText chat) {
        Chat recorded = new Chat(chat);

        this.chats.add(recorded);

        return recorded;
    }

    /**
     * Records the map text of a message line.
     *
     * @param text   the map text
     * @param target the text language of the client
     * @return the recorded map text
     */
    @Override
    public @NotNull ScrShownText presentLineMapText(@NotNull String text, @NotNull Locale target) {
        LineMapText recorded = new LineMapText(text, target);

        this.lineMapTexts.add(recorded);

        return recorded;
    }

    /**
     * Returns the shown text of a recorded map text of a message line with the same text, once a test set it.
     *
     * @param text   the map text
     * @param target the text language of the client
     * @return the shown text, or {@code null} when no recorded map text with the text was shown
     */
    @Override
    public @Nullable String findPresentedMapText(@NotNull String text, @NotNull Locale target) {
        for (LineMapText recorded : this.lineMapTexts) {
            if (recorded.text.equals(text) && recorded.shownText != null) {
                return recorded.shownText;
            }
        }

        return null;
    }
}
