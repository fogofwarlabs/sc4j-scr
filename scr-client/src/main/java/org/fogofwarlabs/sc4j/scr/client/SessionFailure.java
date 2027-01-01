package org.fogofwarlabs.sc4j.scr.client;

import org.jetbrains.annotations.NotNull;

/**
 * Represents the failure that stopped the game of a {@link ClientSession}: its exception, the status text and the boundary, a line that names
 * the innermost cause.
 */
public final class SessionFailure {
    private static @NotNull Throwable findInnermostCause(@NotNull Throwable exception) {
        Throwable cause = exception;

        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }

        return cause;
    }

    private static @NotNull String describeBoundary(@NotNull Throwable innermostCause) {
        StackTraceElement[] trace = innermostCause.getStackTrace();
        String location = trace.length == 0 ? "" : " at " + trace[0].getClassName().substring(trace[0].getClassName().lastIndexOf('.') + 1) +
                                                   "." + trace[0].getMethodName();

        return innermostCause.getClass().getSimpleName() + location + ": " + innermostCause.getMessage();
    }


    private final @NotNull Throwable exception;
    private final @NotNull Throwable innermostCause;

    private final @NotNull String status;
    private final @NotNull String boundary;

    /**
     * Creates a {@link SessionFailure} instance.
     *
     * @param place     the step that failed, the first part of the status text
     * @param exception the exception of the step
     */
    SessionFailure(@NotNull String place, @NotNull Throwable exception) {
        this.exception      = exception;
        this.innermostCause = findInnermostCause(exception);

        this.status   = place + ": " + exception.getMessage();
        this.boundary = describeBoundary(this.innermostCause);
    }

    /**
     * @return the exception of the step that failed
     */
    public @NotNull Throwable getException() {
        return this.exception;
    }

    /**
     * @return the step that failed and the message of the exception
     */
    public @NotNull String getStatus() {
        return this.status;
    }

    /**
     * @return the exception type, throwing method and message of the innermost cause
     */
    public @NotNull String getBoundary() {
        return this.boundary;
    }


    /**
     * Describes the innermost cause with its complete stack.
     *
     * @return the innermost cause, followed by one line for each element of its stack
     */
    @NotNull String describeStack() {
        StringBuilder stack = new StringBuilder(this.innermostCause.toString());

        for (StackTraceElement element : this.innermostCause.getStackTrace()) {
            stack.append(System.lineSeparator()).append("    at ").append(element);
        }

        return stack.toString();
    }
}
