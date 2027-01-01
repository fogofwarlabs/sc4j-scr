package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.console.ProfileCommands;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.GraphicsChoice;
import org.fogofwarlabs.sc4j.scr.client.debug.ConsoleCommands;
import org.fogofwarlabs.sc4j.scr.client.debug.DebugCommands;
import org.fogofwarlabs.sc4j.scr.client.debug.PreviewCommands;
import org.fogofwarlabs.sc4j.scr.client.debug.ReplayCommands;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrCameraDriver;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Registers the slash commands of the client, runs the typed ones and shows their replies in the message lines of the game. The registry lives as
 * long as the client; a shown game screen adds its commands until it closes ({@link GameScene}).
 */
final class ClientCommands {
    private static final @NotNull Logger LOGGER = Logger.of(ClientCommands.class);

    /**
     * How long a command reply stays in the message area.
     */
    private static final int REPLY_MILLISECONDS = 20_000;

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull AssetWarnings warnings;
    private final @NotNull GlueState glueState;

    private final @NotNull ConsoleCommandRegistry registry;

    /**
     * The file of {@code /graphics <quality> <file>} for the next loading frame, or {@code null} for none.
     */
    private @Nullable LocalFile loadingShot;

    /**
     * Creates a {@link ClientCommands} instance with the debug, replay, console, preview, capture and LAN cheat commands. The frame profile command
     * joins them when the client opens ({@link #open}) and the camera commands come with each game screen
     * ({@link ScrCameraDriver#registerCommands}). The commands of the mod's client extensions come last
     * ({@link ScrClientExtensionUtils#registerCommands}).
     *
     * @param client       the engine client, which captures the frames
     * @param options      the client options, whose folders hold the captured files
     * @param games        the client's loaded game
     * @param warnings     the asset warnings, which show a failed capture
     * @param glueState    the menus, whose options keep the chosen graphics
     * @param developerHud the developer view, which the debug commands control
     * @param target       the target of the replay, console and preview commands
     */
    ClientCommands(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull AssetWarnings warnings,
                   @NotNull GlueState glueState, @NotNull DeveloperHud developerHud, @NotNull ClientCommandTarget target) {
        this.client    = client;
        this.options   = options;
        this.games     = games;
        this.warnings  = warnings;
        this.glueState = glueState;

        this.registry = DebugCommands.createRegistry();

        this.loadingShot = null;

        DebugCommands.register(this.registry, developerHud);
        ReplayCommands.register(this.registry, target);
        ConsoleCommands.register(this.registry, target);
        PreviewCommands.register(this.registry, target);

        this.registry.register(this.createGraphicsCommand());
        this.registry.register(this.createShotCommand());
        this.registry.register(this.createCheatCommand());
        this.registry.register(this.createHotkeyCommand());

        ScrClientExtensionUtils.registerCommands(this.registry, () -> !games.isLoaded() ? null : games.requireSession().getPresentation().getInterfaceLink());
    }

    /**
     * @return the registry of the client's slash commands
     */
    @NotNull ConsoleCommandRegistry getRegistry() {
        return this.registry;
    }


    private @NotNull ConsoleCommand createGraphicsCommand() {
        ConsoleCommand command = ConsoleCommand.of("/graphics", "sd|hd2|hd [file.png]", "select the graphics at an exact resolution")
                                               .describe("The image set of the chosen graphics loads. F5 and the options toggle SD " +
                                                         "and HD; their HD resolution follows the video memory. A PNG file name captures " +
                                                         "the first loading frame there, for screenshot sequences.");

        for (GraphicsChoice choice : GraphicsChoice.values()) {
            command.subcommand(choice.getName(), "[file.png]", choice.getDescription(), arguments -> {
                if (arguments.length > 0) {
                    this.loadingShot = this.options.getInstallLayout().resolveUserPath(arguments[0]);
                }

                this.glueState.selectGraphics(choice);

                return "Graphics " + choice.getName() + ".";
            });
        }

        return command.availability("everywhere; the choice is local.").example("/graphics hd2");
    }

    private @NotNull ConsoleCommand createShotCommand() {
        return ConsoleCommand.of("/shot", "<file.png>", "capture the next rendered frame to a PNG file")
                             .otherwise("<file.png>", "write the next rendered frame to that file (screenshot sequences)", arguments -> {
                                 this.captureScreenshot(this.options.getInstallLayout().resolveUserPath(arguments[0]));

                                 return "Shot " + arguments[0] + " at " + this.client.getTime() + " ms.";
                             })
                             .availability("everywhere a frame renders.")
                             .example("/shot shots/view.png");
    }

    private @NotNull ConsoleCommand createCheatCommand() {
        return ConsoleCommand.of("/cheat", "", "allow or forbid cheat codes in a LAN game without other humans")
                             .whenEmpty("toggle the cheat codes; the switch starts off in every network game, where typed " +
                                        "codes are otherwise chat", arguments -> this.toggleCheats())
                             .availability("a LAN game without other human players; single player always allows cheats.")
                             .example("/cheat");
    }

    private @NotNull ConsoleCommand createHotkeyCommand() {
        return ConsoleCommand.of("/uihotkey", "<letter>", "press a command card hotkey (screenshot sequences)")
                             .otherwise("<letter>", "press the command card button whose hotkey is that letter, for " +
                                                    "screenshots of targeting and placement", arguments -> this.pressHotkey(arguments[0]))
                             .availability("live games with the game console.")
                             .example("/uihotkey b");
    }

    private @NotNull String toggleCheats() {
        if (!this.games.isLiveSession() || !this.games.requireSession().isNetworkGame()) {
            return "Use /cheat in a LAN game; single player always allows cheats.";
        }

        if (this.games.requireSession().hasOtherHuman()) {
            return "Cheats are not available with other players.";
        }

        boolean allowed = this.games.requireSession().toggleLocalCheats();
        ConsoleView console = this.games.findConsoleView();
        String text = console == null ? "" : console.getNetworkText(allowed ? "strCHEATON" : "strCHEATOFF");

        return text.isEmpty() ? allowed ? "Cheats enabled." : "Cheats disabled." : text;
    }

    private @NotNull String pressHotkey(@NotNull String argument) {
        if (!this.games.isLiveSession() || !argument.matches("[a-zA-Z]")) {
            return "Use /uihotkey <letter> in a live game.";
        }

        char letter = Character.toLowerCase(argument.charAt(0));
        boolean pressed = this.games.isConsoleShown() && this.games.requireInterface().pressCommandHotkey(Key.ofLetter(letter), 0);

        return "Hotkey " + letter + (pressed ? "." : " ignored.");
    }

    /**
     * Registers the frame profile command when the client opens.
     */
    void open() {
        new ProfileCommands(this.client.getProfile()).register(this.registry);
    }

    /**
     * Runs a typed command line and shows its reply as the game's system messages do: every line through the shared message lines
     * ({@link MessageLines#writeGameMessage}, the game message colour) for {@link #REPLY_MILLISECONDS}. A reply longer than the message area shows
     * a page at a time ({@link ConsoleCommandRegistry#runPaged}, {@code /more} shows the next); without a game the reply is only logged. The log
     * shows only the first word of a command without a reply, such as a whisper ({@link GameCommunityChat#registerCommands}).
     *
     * @param line the typed line
     */
    void runTyped(@NotNull String line) {
        List<String> reply = this.registry.runPaged(line);

        LOGGER.info("COMMAND: " + (reply.isEmpty() ? line.strip().split(" ", 2)[0] : line) + " -> " + String.join(" | ", reply));

        // An unknown command is dropped: never sent, nothing shown.
        if (reply.equals(List.of(ConsoleCommandRegistry.UNKNOWN_COMMAND)) || !this.games.isLoaded()) {
            return;
        }

        MessageLines lines = this.games.requireSession().getPresentation().getInterfaceLink().getMessageLines();

        for (String replyLine : reply) {
            lines.writeGameMessage(replyLine.getBytes(StandardCharsets.UTF_8), REPLY_MILLISECONDS);
        }
    }

    /**
     * Captures the drawn loading frame if {@code /graphics <quality> <file>} requested the first one of its load.
     */
    void captureLoadingFrame() {
        LocalFile file = this.loadingShot;

        if (file != null) {
            this.captureScreenshot(file);
            this.loadingShot = null;
        }
    }

    /**
     * Saves the next drawn frame as it is presented, composed with the status overlay and the cursor, to a PNG file
     * ({@link SceneClient#captureFrame}). A file that cannot be written shows as a warning.
     *
     * @param file the PNG file
     */
    private void captureScreenshot(@NotNull LocalFile file) {
        this.client.captureFrame(file).whenCompleteAsync((saved, failure) -> {
            if (failure != null) {
                this.warnings.show("Screenshot: " + failure.getMessage());
            }
        }, this.client.getFrameLane());
    }
}
