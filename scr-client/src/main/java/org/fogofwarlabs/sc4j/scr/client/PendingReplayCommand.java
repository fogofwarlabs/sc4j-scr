package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplaySelectionCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayTargetCommand;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayCommandIssuer;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Describes the recorded command that the next step of a session's replay runs first, for its inspection: the resolved issuer, and the unit
 * selection or the target of its payload. It neither runs nor consumes the command.
 */
final class PendingReplayCommand {
    /**
     * Describes the pending command of a session: that of its replay session, or the replay's first command before the replay session exists.
     * If the parser skipped unknown command blocks, this may not be the first recorded command.
     *
     * @param session the session
     * @return the command, or {@code null} if no decoded command is left
     */
    static @Nullable PendingReplayCommand find(@NotNull ClientSession session) {
        ReplayRuntime runtime = session.findRuntime();
        ReplaySession replaySession = runtime == null ? null : runtime.getSession();
        List<ReplayCommand> commands = session.getReplay().getCommands();
        ReplayCommand command;

        if (replaySession != null) {
            command = replaySession.getPendingCommand();
        } else {
            command = commands.isEmpty() ? null : commands.getFirst();
        }

        return command == null ? null : new PendingReplayCommand(command, session.resolveCommandIssuer(command.getPlayerId()));
    }


    private final @NotNull ReplayCommand command;
    private final @NotNull ReplayCommandIssuer issuer;

    private final @Nullable ReplaySelectionCommand selection;
    private final @Nullable ReplayTargetCommand target;
    private final @Nullable String error;

    /**
     * Creates a {@link PendingReplayCommand} instance.
     *
     * @param command the recorded command
     * @param issuer  the resolved issuer of the command
     */
    private PendingReplayCommand(@NotNull ReplayCommand command, @NotNull ReplayCommandIssuer issuer) {
        this.command = command;
        this.issuer  = issuer;

        ReplaySelectionCommand selection = null;
        ReplayTargetCommand target = null;
        String error = null;

        try {
            if (ReplaySelectionCommand.supports(command.getTypeId())) {
                selection = ReplaySelectionCommand.parse(command);
            } else if (ReplayTargetCommand.supports(command.getTypeId())) {
                target = ReplayTargetCommand.parse(command);
            }
        } catch (IOException exception) {
            error = exception.getMessage();
        }

        this.selection = selection;
        this.target    = target;
        this.error     = error;
    }

    /**
     * @return the recorded command
     */
    @NotNull ReplayCommand getCommand() {
        return this.command;
    }

    /**
     * @return the issuer of the command; unresolved player records receive no fallback slot
     */
    @NotNull ReplayCommandIssuer getIssuer() {
        return this.issuer;
    }

    /**
     * @return the unit selection with its raw handles, or {@code null} for another command type or an invalid payload
     */
    @Nullable ReplaySelectionCommand getSelection() {
        return this.selection;
    }

    /**
     * @return the target with its unresolved unit handle, or {@code null} for another command type or an invalid payload
     */
    @Nullable ReplayTargetCommand getTarget() {
        return this.target;
    }

    /**
     * @return the error of an invalid payload, or {@code null} without one
     */
    @Nullable String getError() {
        return this.error;
    }
}
