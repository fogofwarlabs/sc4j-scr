package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.beaconlink.chat.ChannelChat;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatCommand;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntry;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntryKind;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Shows the Beacon.Link community of the shared channel chat's log in a network game's message area.
 * <p>
 * A received whisper shows as the installed text {@code bnet_chat_whisperFromPrefix} with the sender's tagged name, a space and the text, a
 * delivered whisper as {@code bnet_chat_whisperToPrefix} with the target's tagged name, both in the whisper style
 * ({@link MessageLines#writeWhisper(String, String, byte[], boolean)}); a whisper to a player who is not online shows
 * {@code bnet_chat_whisper_invalidUser}. The community's slash commands ({@link #registerCommands}) run in the channel chat
 * ({@link ChannelChat#submit}); their answers and errors show in the message area in the chat's order. Channel lines and member notices stay in
 * the channel screens, and the chat hides blocked players' whispers.
 * <p>
 * Every method runs under the network's lock; {@link #takeWrites} passes the collected writes to the thread that owns the message lines.
 */
public final class GameCommunityChat {
    private static final @NotNull String WHISPER_FROM_KEY = "bnet_chat_whisperFromPrefix";
    private static final @NotNull String WHISPER_TO_KEY = "bnet_chat_whisperToPrefix";
    private static final @NotNull String INVALID_USER_KEY = "bnet_chat_whisper_invalidUser";

    private static final @NotNull String PLAYER_SYNTAX = "<name#tag>";
    private static final @NotNull String AVAILABILITY = "Beacon.Link games.";
    private static final @NotNull String NO_REPLY = "";

    /**
     * Registers a community command under each of its names. The other names refer to the main name in the command list.
     *
     * @param registry the registry
     * @param command  the community command
     * @param syntax   the argument syntax
     * @param summary  the one-line summary
     * @param submit   receives the command line for the channel chat
     * @param optional whether the command also runs without arguments
     */
    private static void register(@NotNull ConsoleCommandRegistry registry, @NotNull ChatCommand command, @NotNull String syntax,
                                 @NotNull String summary, @NotNull Consumer<@NotNull String> submit, boolean optional) {
        String mainName = command.getNames().getFirst();

        for (String name : command.getNames()) {
            ConsoleCommand.Handler handler = arguments -> {
                submit.accept((name + " " + String.join(" ", arguments)).strip());

                return NO_REPLY;
            };
            ConsoleCommand registered = ConsoleCommand.of(name, syntax, name.equals(mainName) ? summary : "the same as " + mainName)
                                                      .otherwise(syntax, summary, handler)
                                                      .availability(AVAILABILITY);

            if (optional) {
                registered.whenEmpty(summary, handler);
            }

            registry.register(registered);
        }
    }

    private final @NotNull ChannelChat chat;

    private final @NotNull String whisperFrom;
    private final @NotNull String whisperTo;
    private final byte @NotNull [] invalidUser;

    private final @NotNull Consumer<@NotNull ChatEntry> log;
    private final @NotNull List<@NotNull Consumer<@NotNull MessageLines>> writes;

    /**
     * Creates a {@link GameCommunityChat} instance.
     *
     * @param chat        the channel chat, which runs the typed commands
     * @param installText the installed texts by key, an empty text for an unknown key
     */
    public GameCommunityChat(@NotNull ChannelChat chat, @NotNull Function<@NotNull String, @NotNull String> installText) {
        this.chat = chat;

        this.whisperFrom = installText.apply(WHISPER_FROM_KEY);
        this.whisperTo   = installText.apply(WHISPER_TO_KEY);
        this.invalidUser = installText.apply(INVALID_USER_KEY).getBytes(StandardCharsets.UTF_8);

        this.log    = this::addEntry;
        this.writes = new ArrayList<>();
    }

    /**
     * Starts taking the channel chat's new entries; the chat's earlier entries are not shown.
     */
    public void attach() {
        this.chat.addLog(this.log, false);
    }

    /**
     * Registers the community commands of a game: whispers, replies, player information, ignoring, friends and away. A command has no reply of its
     * own: the channel chat's answer is an entry of its log ({@link #takeWrites}).
     *
     * @param registry the registry of the client's slash commands
     * @param submit   receives the command line of a run command and passes it to {@link #submit} under the network's lock
     */
    public void registerCommands(@NotNull ConsoleCommandRegistry registry, @NotNull Consumer<@NotNull String> submit) {
        register(registry, ChatCommand.WHISPER, PLAYER_SYNTAX + " <text>", "whisper to a player", submit, false);
        register(registry, ChatCommand.REPLY, "<text>", "reply to the last whisper", submit, false);
        register(registry, ChatCommand.WHOIS, PLAYER_SYNTAX, "show information about a player", submit, false);
        register(registry, ChatCommand.IGNORE, PLAYER_SYNTAX, "ignore a player", submit, false);
        register(registry, ChatCommand.UNIGNORE, PLAYER_SYNTAX, "stop ignoring a player", submit, false);
        register(registry, ChatCommand.FRIENDS, "add|remove|list [name#tag]", "add or remove a friend, or list the friends", submit, true);
        register(registry, ChatCommand.AWAY, "[text]", "switch the away status on or off", submit, true);
    }

    /**
     * Runs a community command in the channel chat.
     *
     * @param line the command line
     */
    public void submit(@NotNull String line) {
        this.chat.submit(line);
    }

    /**
     * Takes the message area writes collected since the last call.
     *
     * @return the writes, in order
     */
    public @NotNull List<@NotNull Consumer<@NotNull MessageLines>> takeWrites() {
        List<Consumer<MessageLines>> taken = List.copyOf(this.writes);

        this.writes.clear();

        return taken;
    }

    /**
     * Shows a channel chat entry: a whisper with the installed whisper prefix, the error of a whisper to a player who is not online with the
     * installed invalid user text, and an entry that names no player (the answer or error of a typed command) as it is. Lines and member
     * notices are left to the channel screens.
     *
     * @param entry the entry
     */
    private void addEntry(@NotNull ChatEntry entry) {
        String name = entry.findPlayerName();

        if (entry.findPlayer() == null || name == null) {
            byte[] text = (entry.getPrefix() + entry.getText()).getBytes(StandardCharsets.UTF_8);

            if (entry.getKind() == ChatEntryKind.ERROR) {
                this.writes.add(lines -> lines.writeErrorMessage(text));
            } else {
                this.writes.add(lines -> lines.writeGameMessage(text, 0));
            }

            return;
        }

        switch (entry.getKind()) {
            case WHISPER -> {
                String format = entry.isSent() ? this.whisperTo : this.whisperFrom;
                byte[] text = entry.getText().getBytes(StandardCharsets.UTF_8);

                this.writes.add(lines -> lines.writeWhisper(format, name, text, !entry.isSent()));
            }
            case ERROR -> this.writes.add(lines -> lines.writeErrorMessage(this.invalidUser));
            default -> {
            }
        }
    }

    /**
     * Stops taking the channel chat's entries.
     */
    public void detach() {
        this.chat.removeLog(this.log);
    }
}
