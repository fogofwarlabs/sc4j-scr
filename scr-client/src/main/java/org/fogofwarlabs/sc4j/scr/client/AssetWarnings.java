package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the warning of the client about missing or failing graphics, sounds and interface data. A warning ends after seven seconds unless it is
 * shown again; a shown warning is logged if it differs from the last logged one.
 */
final class AssetWarnings {
    private static final @NotNull Logger LOGGER = Logger.of(AssetWarnings.class);

    private static final long WARNING_NANOSECONDS = 7_000L * 1_000_000L;

    private @Nullable String warning;
    private long warningTime;

    private @Nullable String reportedWarning;

    /**
     * Creates an {@link AssetWarnings} instance without a warning.
     */
    AssetWarnings() {
        this.warning     = null;
        this.warningTime = 0;

        this.reportedWarning = null;
    }

    /**
     * @return the shown warning, or {@code null} for none
     */
    @Nullable String findWarning() {
        return this.warning;
    }

    /**
     * Shows a warning in place of the present one.
     *
     * @param warning the text of the warning
     */
    void show(@NotNull String warning) {
        this.warning     = warning;
        this.warningTime = System.nanoTime();
    }

    /**
     * Removes the shown warning.
     */
    void clear() {
        this.warning = null;
    }

    /**
     * Ends the shown warning after its time and logs it if it differs from the last logged one.
     */
    void update() {
        String shown = this.warning;

        if (shown != null && System.nanoTime() - this.warningTime >= WARNING_NANOSECONDS) {
            this.warning = null;

            return;
        }

        if (shown != null && !shown.equals(this.reportedWarning)) {
            LOGGER.warning("RENDER WARNING: " + shown);

            this.reportedWarning = shown;
        }
    }
}
