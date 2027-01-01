package org.fogofwarlabs.sc4j.scr.client;

import org.jetbrains.annotations.NotNull;

/**
 * Represents the loaded game of the client: its session and the objects that live as long as the session.
 */
final class LoadedGame {
    private final @NotNull ClientSession session;
    private final @NotNull GamePresenter presenter;
    private final @NotNull OutcomeDialogs outcomes;
    private final @NotNull ActionRates actionRates;

    /**
     * Creates a {@link LoadedGame} instance.
     *
     * @param session     the session of the game, closed by the caller
     * @param presenter   presents the events of the game
     * @param outcomes    shows the outcome boxes of the game
     * @param actionRates counts the actions per minute of the game
     */
    LoadedGame(@NotNull ClientSession session, @NotNull GamePresenter presenter, @NotNull OutcomeDialogs outcomes,
               @NotNull ActionRates actionRates) {
        this.session     = session;
        this.presenter   = presenter;
        this.outcomes    = outcomes;
        this.actionRates = actionRates;
    }

    /**
     * @return the session of the game
     */
    @NotNull ClientSession getSession() {
        return this.session;
    }

    /**
     * @return the presenter of the game's events
     */
    @NotNull GamePresenter getPresenter() {
        return this.presenter;
    }

    /**
     * @return the outcome boxes of the game
     */
    @NotNull OutcomeDialogs getOutcomes() {
        return this.outcomes;
    }

    /**
     * @return the actions per minute of the game
     */
    @NotNull ActionRates getActionRates() {
        return this.actionRates;
    }
}
