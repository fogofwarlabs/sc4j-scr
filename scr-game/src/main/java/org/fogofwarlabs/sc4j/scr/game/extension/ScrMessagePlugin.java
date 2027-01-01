package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * A game plugin that replaces the texts of the messages that the client writes into the message area of its game.
 * <p>
 * Several extensions: the first text in extension order is shown.
 */
public interface ScrMessagePlugin extends ScrGamePlugin {
    /**
     * Finds the game message an executed pause or resume shows instead of the native one ({@code strPAUSED_sd} or {@code strRESUMED_s}): a pause
     * and resume of a Pause or Resume command, and a resume by the game's pause rule ({@link PauseNotice#isAutomatic()}). The method is called on
     * the plugins in extension order until one returns a text.
     *
     * @param notice     the executed pause or resume
     * @param playerName the name of the player whose command executed, empty for an observer and a resume by the rule
     * @param target     the text language of the client
     * @return the message, or {@code null} for the native one
     */
    default @Nullable String findPauseNoticeText(@NotNull PauseNotice notice, @NotNull String playerName, @NotNull Locale target) {
        return null;
    }
}
