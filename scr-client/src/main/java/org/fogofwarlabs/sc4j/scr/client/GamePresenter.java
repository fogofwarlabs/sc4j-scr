package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewJumps;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapDisplay;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapPingKind;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundTable;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.control.ScrSimulationEndUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandInput;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleView;
import org.fogofwarlabs.sc4j.scr.client.ui.console.GameChatTexts;
import org.fogofwarlabs.sc4j.scr.client.ui.input.WorldInterface;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.client.world.ScrCameraDriver;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrInputPlugin;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrMessagePlugin;
import org.fogofwarlabs.sc4j.scr.game.player.LocalPlayerIds;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.*;
import org.fogofwarlabs.sc4j.scr.game.session.LatencyNotice;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TransmissionPortraitTimer;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerEvents;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitRacesUtils;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Presents the events of the loaded game to the local player: its texts and notices, the transmissions, the command errors, the unit
 * notifications and the alerts, with their sounds, talking portraits and minimap pings. It is the presentation sink of the game's session
 * ({@link ClientSession#setPresentationSink}), whose writes to the local input and the local view it passes on, and it ends the game on the stage
 * with the outcome of the local player.
 */
final class GamePresenter implements PresentationSink, StatePart {
    /**
     * The unit types with a {@code units.dat} ready sound (types {@code 0..105}).
     */
    private static final int READY_SOUND_TYPES = 106;

    /**
     * The Zerg race byte of {@link MeleeGameSetup}.
     */
    private static final int ZERG_RACE = 0;
    /**
     * The Terran race byte of {@link MeleeGameSetup}.
     */
    private static final int TERRAN_RACE = 1;

    private static final int ATTACK_UNIT_BLINK_COUNT = 20;
    private static final int ATTACK_UNIT_BLINK_COLOR = 174;
    private static final int ATTACK_AREA_BLINK_COUNT = 8;
    private static final int ATTACK_AREA_BLINK_COLOR = 0x10;

    /**
     * The blink count of a talking alert.
     */
    private static final int ALERT_BLINK_COUNT = 8;
    /**
     * The colour index of notification alerts.
     */
    private static final int NOTIFICATION_COLOR_INDEX = 0x11;

    /**
     * The game-frame cooldown after an off-screen attack alert.
     */
    private static final int ATTACK_ALERT_COOLDOWN_FRAMES = 100;
    /**
     * The margin in map pixels around the visible camera rectangle for attack alerts.
     */
    private static final int ATTACK_ALERT_CAMERA_MARGIN = 64;

    /**
     * The network pause-message key.
     */
    private static final @NotNull String PAUSED_TEXT = "strPAUSED_sd";
    /**
     * The network resume-message key.
     */
    private static final @NotNull String RESUMED_TEXT = "strRESUMED_s";
    /**
     * The network latency-message keys in latency order.
     */
    private static final @NotNull List<String> LATENCY_MESSAGES = List.of("strFIRSTLATENCY_s", "strFIRSTLATENCY_s-1", "strFIRSTLATENCY_s-2");

    /**
     * The bits of a replay ping's sender index that choose the colour of a sender outside the game's players.
     */
    private static final int PING_SENDER_MASK = 0xFF;

    private static final int SMOOTH_CENTER_VIEW_FLAG = 1;
    /**
     * The divisor that halves a length to its center.
     */
    private static final int CENTER_DIVISOR = 2;

    /**
     * Finds the game message of an executed pause or resume that a game's plugins show instead of the native one
     * ({@link ScrMessagePlugin#findPauseNoticeText}).
     *
     * @param plugins the game's plugins
     * @param notice  the executed pause or resume
     * @param name    the name of the player whose command executed, empty for none
     * @param target  the text language of the client
     * @return the first plugin's message in extension order, or {@code null} for the native one
     */
    static @Nullable String findPauseNoticeText(@NotNull ScrMessagePlugin @NotNull [] plugins, @NotNull PauseNotice notice, @NotNull String name,
                                                @NotNull Locale target) {
        for (ScrMessagePlugin plugin : plugins) {
            String text = plugin.findPauseNoticeText(notice, name, target);

            if (text != null) {
                return text;
            }
        }

        return null;
    }

    /**
     * Returns whether the pointer moves to the middle of the game screen when the triggers resume the game: unless a plugin of the game keeps it
     * where it is ({@link ScrInputPlugin#isPointerRecentredAtUnpause}).
     *
     * @param plugins the game's plugins
     * @return {@code true} if every plugin lets the pointer move, {@code false} otherwise
     */
    static boolean isPointerRecentredAtUnpause(@NotNull ScrInputPlugin @NotNull [] plugins) {
        for (ScrInputPlugin plugin : plugins) {
            if (!plugin.isPointerRecentredAtUnpause()) {
                return false;
            }
        }

        return true;
    }

    private final @NotNull ClientSession session;
    private final @NotNull WorldRenderer renderer;

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull GameViewport viewport;
    private final @NotNull ScrCameraDriver cameraDriver;
    private final @NotNull TriggerSounds triggerSounds;
    private final @NotNull LocalInput localInput;
    private final @NotNull ClientStage stage;
    private final @NotNull EndNotice endNotice;

    /**
     * The speech of the units of a live game, or {@code null} in a replay, without a sound table and before the interface of the game is built.
     */
    private @Nullable LocalUnitSpeech speech;

    private final @NotNull TransmissionPortraitTimer transmissionTimer;
    /**
     * The identity of the last transmission, which a later one replaces, or {@code null} before the first.
     */
    private @Nullable Object transmission;

    /**
     * The frame in which the cooldown after an off-screen attack alert ends while no speech counts it.
     */
    private long alertCooldownEnd;

    /**
     * Creates a {@link GamePresenter} instance.
     *
     * @param session       the session of the game
     * @param renderer      the world renderer of the game, whose palette turns grey while the game is paused
     * @param client        the engine client
     * @param options       the client options, which give the sound settings
     * @param games         the client's loaded game, whose interface shows the events
     * @param viewport      the screen geometry of the game
     * @param cameraDriver  the camera driver, which scrolls to the places the triggers show
     * @param triggerSounds the trigger sounds, which end with the skipped transmissions
     * @param localInput    the input state of the game, which takes the writes of the simulation
     * @param stage         the stage that shows the game, which the outcome ends
     * @param endNotice     the fatal notice, which an EUD failure shows
     */
    GamePresenter(@NotNull ClientSession session, @NotNull WorldRenderer renderer, @NotNull SceneClient client, @NotNull ClientOptions options,
                  @NotNull ClientGames games, @NotNull GameViewport viewport, @NotNull ScrCameraDriver cameraDriver,
                  @NotNull TriggerSounds triggerSounds, @NotNull LocalInput localInput, @NotNull ClientStage stage, @NotNull EndNotice endNotice) {
        this.session  = session;
        this.renderer = renderer;

        this.client        = client;
        this.options       = options;
        this.games         = games;
        this.viewport      = viewport;
        this.cameraDriver  = cameraDriver;
        this.triggerSounds = triggerSounds;
        this.localInput    = localInput;
        this.stage         = stage;
        this.endNotice     = endNotice;

        this.speech = null;

        this.transmissionTimer = new TransmissionPortraitTimer();
        this.transmission      = null;

        this.alertCooldownEnd = 0;
    }

    /**
     * @return {@code true} if the talking portrait of a transmission shows, {@code false} otherwise
     */
    boolean isTransmissionShown() {
        return this.transmissionTimer.isArmed();
    }

    /**
     * @param slot the slot of a player of the game
     * @return the name of the player, or its number without a name
     */
    private @NotNull String getPlayerName(int slot) {
        List<ReplayHeader.ReplayPlayer> players = this.session.getReplay().getHeader().getPlayers();

        if (slot >= 0 && slot < players.size() && !players.get(slot).getName().isEmpty()) {
            return players.get(slot).getName();
        }

        return "Player " + (slot + 1);
    }

    /**
     * @return the minimap role of the HUD of the game scene's game screen ({@link GameScene#findMinimapDisplay}), or {@code null} without one
     */
    private @Nullable MinimapDisplay findMinimapDisplay() {
        GameScene scene = GameScene.find(this.client);

        return scene != null ? scene.findMinimapDisplay() : null;
    }

    /**
     * Connects the interface of a live game: the units of the local player respond to selections and orders with speech, and the errors of the
     * local player's commands show in the status line. Without a sound table the units do not speak.
     *
     * @param shown the interface, which follows the present state of the game
     */
    void connectInterface(@NotNull GameInterface shown) {
        WorldInterface world = this.games.requireWorldInterface();
        SoundTable sounds = shown.findSoundTable();

        this.speech = sounds == null ? null : new LocalUnitSpeech(this.session, this.client, shown, sounds, this.options.getSoundSettings());

        if (this.speech != null) {
            world.setResponses(this.speech);
        }

        world.getCommandInput().setFeedbackOutput(this::showCommandFeedback);
    }

    /**
     * Advances the unit speech and the running transmission to the interface time; a transmission that ends continues the triggers that wait for it.
     */
    void update() {
        if (this.speech != null) {
            this.speech.tick();
        }

        if (this.transmissionTimer.expire((int) this.session.getInterfaceTime())) {
            this.session.completeTransmission();
        }
    }

    /**
     * Receives pending network chat and plays the transmission sound when new message lines requested it.
     */
    void receiveChat() {
        if (this.session.isNetworkGame()) {
            this.session.getChat().receive();
        }

        int sounds = this.session.getPresentation().getInterfaceLink().getMessageLines().takeTransmissionSounds();
        SoundTable table = this.games.findSoundTable();
        int sound = table == null || sounds == 0 ? 0 : table.getSoundId("SND_TRANSMISSION");

        if (sound != 0) {
            this.session.playInterfaceSound(sound, -1, ClientAudio.MAXIMUM_VOLUME);
        }
    }

    /**
     * Presents a completed frame.
     *
     * @param frame the frame
     * @implSpec Calls the plugins of the game ({@link ScrGamePlugin#onFramePlayed}).
     */
    @Override
    public void framePlayed(int frame) {
        for (ScrGamePlugin plugin : this.session.getView().getGamePlugins().getPlugins()) {
            plugin.onFramePlayed(frame);
        }
    }

    /**
     * Presents a notification of the message lines.
     *
     * @param report the notification with the values of its write
     * @implSpec The chat listener ({@link GameChatTexts}) and the message area of the console ({@link ConsoleView#getMessageTextListener}) receive
     *         the notification.
     */
    @Override
    public void presentText(@NotNull TextReport report) {
        GameInterface shown = this.games.findInterface();
        ConsoleView console = this.games.findConsoleView();

        report.deliver(shown == null ? null : shown.findChatTexts(), console == null ? null : console.getMessageTextListener());
    }

    /**
     * Presents a latency setting.
     *
     * @param notice the latency setting
     * @implSpec Names the sender of an executed Latency command ({@code strFIRSTLATENCY_s}, {@code _s-1}, {@code _s-2}) in a game message.
     */
    @Override
    public void presentLatencyNotice(@NotNull LatencyNotice notice) {
        ConsoleView console = this.games.findConsoleView();

        if (console == null) {
            return;
        }

        String name = notice.getSlot() < 0 ? "" : this.getPlayerName(notice.getSlot());
        String format = console.getNetworkText(LATENCY_MESSAGES.get(notice.getLatency()));

        this.writeGameMessage(String.format(Locale.ROOT, format, name));
    }

    /**
     * Presents a pause or resume.
     *
     * @param notice the pause or resume
     * @implSpec Applies the pause palette and names the player in a game message, in the text that a plugin of the game gives or the native one.
     */
    @Override
    public void presentPauseNotice(@NotNull PauseNotice notice) {
        ConsoleView console = this.games.findConsoleView();

        this.renderer.setPaletteGrayscale(notice.isPaused());

        if (console == null) {
            return;
        }

        String name = notice.getSlot() < 0 ? "" : this.getPlayerName(notice.getSlot());
        String text = findPauseNoticeText(this.session.getView().getGamePlugins().getMessagePlugins(), notice, name,
                                          GameLocaleUtils.toLocale(this.session.getLocale()));

        if (text == null) {
            text = notice.isPaused() ? String.format(Locale.ROOT, console.getNetworkText(PAUSED_TEXT), name, notice.getPausesLeft())
                                     : String.format(Locale.ROOT, console.getNetworkText(RESUMED_TEXT), name);
        }

        this.writeGameMessage(text);
    }

    private void writeGameMessage(@NotNull String text) {
        this.session.getPresentation().getInterfaceLink().getMessageLines().writeGameMessage(text.getBytes(StandardCharsets.UTF_8), 0);
    }

    /**
     * Presents a trigger event other than a sound ({@link #playTriggerSound}) or a transmission ({@link #showTransmission}).
     *
     * @param kind   the event kind ({@link TriggerEvents})
     * @param first  the first value
     * @param second the second value
     * @param third  the third value
     * @param fourth the fourth value
     * @implSpec Shows a camera move, a minimap ping, the pointer move to the middle of the game screen at a resume of the triggers
     *         ({@link #isPointerRecentredAtUnpause}) and the notice of an EUD failure, which ends the game; other kinds do nothing.
     */
    @Override
    public void presentTriggerEvent(int kind, int first, int second, int third, int fourth) {
        switch (kind) {
            case TriggerEvents.CENTER_VIEW -> {
                if (third == SMOOTH_CENTER_VIEW_FLAG) {
                    // The local view holds the game screen size supplied before the step.
                    LocalView view = this.session.getPresentation().getInterfaceLink().getLocalView();
                    GameMap map = this.session.getView().getMap();
                    int x = view.calculateScrollTargetX(first, map.getPixelWidth());
                    int y = view.calculateScrollTargetY(second, map.getPixelHeight());

                    this.cameraDriver.startCenterView(x, y, this.session::completeCenterView);
                } else {
                    this.session.getCamera().centerGameScreenOn(first, second);
                }
            }
            case TriggerEvents.CENTER_VIEW_FINISH -> this.cameraDriver.finishCenterView();
            case TriggerEvents.MINIMAP_PING -> this.addMinimapPing(first, second, MinimapPingKind.ALERT);
            case TriggerEvents.GAME_PAUSE -> {
                if (first == 0 && isPointerRecentredAtUnpause(this.session.getView().getGamePlugins().getInputPlugins())) {
                    this.localInput.moveMouse(this.viewport.getInterfaceWidth() / CENTER_DIVISOR, GameViewport.INTERFACE_HEIGHT / CENTER_DIVISOR);
                }
            }
            case TriggerEvents.EUD_FAILURE_NOTICE -> this.endNotice.showEudFailure(first != 0, second);
            default -> {
            }
        }
    }

    /**
     * Shows the talking portrait of a transmission ({@link TriggerEvents#TRANSMISSION}).
     *
     * @param unitType             the unit type of the portrait
     * @param positionX            the horizontal position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
     * @param positionY            the vertical position of the speaking unit, or {@link TriggerEvents#NO_POSITION}
     * @param durationMilliseconds the duration of the transmission
     * @return the handle that ends the transmission
     * @implSpec Arms the timer of the transmission. A speaking unit with a position pings the minimap there and stores the alert. The handle does
     *         nothing once a later transmission replaced this one.
     */
    @Override
    public @NotNull Handle showTransmission(int unitType, int positionX, int positionY, int durationMilliseconds) {
        ConsoleView console = this.games.findConsoleView();
        Object shown = new Object();

        this.transmission = shown;
        this.transmissionTimer.arm((int) this.session.getInterfaceTime(), durationMilliseconds);

        if (console != null) {
            console.showTransmission(unitType, durationMilliseconds, this.client.getTime());

            if (positionX != TriggerEvents.NO_POSITION) {
                this.addMinimapPing(positionX, positionY, MinimapPingKind.ALERT);
                this.storeAlert(positionX, positionY);
            }
        }

        return () -> {
            if (this.transmission == shown) {
                this.endTransmission();
            }
        };
    }

    /**
     * Skips the running transmissions and waits of the local triggers ({@link ScrTriggerContext#skipTransmissions}): a local input between
     * frames, not recorded. Each {@link TriggerEvents#TRANSMISSION_SKIP} event hides the talking portrait; the transmission timer ends.
     */
    void skipTransmissions() {
        ScrTriggerContext context = this.session.getView().getTriggerContext();

        // A replay without a human has the trigger local player 8: there are no local triggers to skip.
        if (context == null || context.getLocalPlayer() < 0 || context.getLocalPlayer() >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            return;
        }

        LiveGame live = this.session.getLiveGame();

        context.skipTransmissions(live == null ? 0 : live.getSetup().getCampaignMission());

        TriggerEvents events = context.getEvents();

        for (int index = 0; index < events.getCount(); index++) {
            if (events.getKind(index) == TriggerEvents.TRANSMISSION_SKIP) {
                this.triggerSounds.stop();
                this.endTransmission();
            }
        }
    }

    /**
     * Plays the sound of a trigger ({@link TriggerEvents#WAV}).
     *
     * @param path the sound file path
     * @return the handle that stops the sound
     */
    @Override
    public @NotNull Handle playTriggerSound(byte @NotNull [] path) {
        return this.triggerSounds.play(path);
    }

    /**
     * Presents the outcome screen of the local player, once the tick that made it due is confirmed.
     *
     * @param outcome the outcome screen ({@link ScrTriggerContext#OUTCOME_DEFEAT_SCREEN} or {@link ScrTriggerContext#OUTCOME_VICTORY_SCREEN})
     * @implSpec The live game retains the first outcome ({@link LiveGame#retainOutcome}), whose box opens once
     *         ({@link OutcomeDialogs#openOutcome}). The game ends on the stage with the outcome. A replay shows nothing.
     */
    @Override
    public void presentOutcome(int outcome) {
        LiveGame live = this.session.getLiveGame();

        if (live == null) {
            return;
        }

        live.retainOutcome(outcome);

        this.stage.end(ScrSimulationEndUtils.createOutcome(this.session, outcome));
        this.games.requireOutcomes().openOutcome();
    }

    /**
     * Leaves building placement when the active unit of the local selection can no longer take the placement's construction order for its
     * building type ({@link LocalInterfaceMode#recheckPlacement}).
     */
    @Override
    public void recheckPlacement() {
        WorldInterface world = this.games.findWorldInterface();

        if (world != null) {
            world.recheckPlacement();
        }
    }

    /**
     * Leaves building placement ({@link LocalInterfaceMode#leavePlacement}).
     */
    @Override
    public void leavePlacement() {
        WorldInterface world = this.games.findWorldInterface();

        if (world != null) {
            world.leavePlacement();
        }
    }

    /**
     * Leaves building placement and targeting ({@link LocalInterfaceMode#leaveModes}).
     */
    @Override
    public void leaveModes() {
        WorldInterface world = this.games.findWorldInterface();

        if (world != null) {
            world.leaveModes();
        }
    }

    /**
     * Applies a write of the simulation to the local interface values that the client supplies before every tick.
     *
     * @param mouseButtons       the mouse button state
     * @param chatMode           the chat mode
     * @param gluePalette        the glue palette
     * @param displayedButtonSet the displayed button set
     * @implSpec The written values replace the supplied ones ({@link LocalInput#applyInterfaceWrite}).
     */
    @Override
    public void applyInterfaceWrite(int mouseButtons, int chatMode, int gluePalette, int displayedButtonSet) {
        this.localInput.applyInterfaceWrite(mouseButtons, chatMode, gluePalette, displayedButtonSet);
    }

    /**
     * Moves the local view after a write of the simulation to it.
     *
     * @param screenX the horizontal screen position
     * @param screenY the vertical screen position
     * @param mouseX  the horizontal mouse position
     * @param mouseY  the vertical mouse position
     * @implSpec Moves the camera to the written screen position and, if the written mouse position differs from the supplied one, the stored
     *         position of the pointer ({@link LocalInput#moveView}).
     */
    @Override
    public void moveView(int screenX, int screenY, int mouseX, int mouseY) {
        this.localInput.moveView(screenX, screenY, mouseX, mouseY);
    }

    /**
     * Ends the running transmission: its timer stops and the console hides the talking portrait.
     */
    private void endTransmission() {
        ConsoleView console = this.games.findConsoleView();

        this.transmissionTimer.cancel();

        if (console != null) {
            console.endTransmission();
        }
    }

    /**
     * Presents a command error.
     *
     * @param event the error
     * @param unit  the unit of the error, or {@code null} for an error without an allocated unit or without a unit pool
     * @implSpec Shows the status line and plays the sound of an error that every player sees, or in a live game of an error of the local player, unless
     *         the error names a text key. An error of a unit speaks with the unit and stores the unit's position as the alert; the unit speaks
     *         only while its pool slot still holds it.
     */
    @Override
    public void presentCommandError(CommandErrorEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
        boolean everyPlayer = event.getPlayer() == CommandErrorEvents.EVERY_PLAYER;

        if (!everyPlayer && (!this.session.isLive() || event.getPlayer() != this.session.getLocalPlayer()) || event.getTextKey() != null) {
            return;
        }

        String soundName = switch (event.getSound()) {
            case SUPPLY_LIMIT, ERROR -> "SND_Z_ERROR";
            case INSUFFICIENT_SUPPLY -> "SND_Z_NEED_POWER";
            case INSUFFICIENT_MINERALS -> "SND_Z_NEED_MINERALS";
            case INSUFFICIENT_GAS -> "SND_Z_NEED_GAS";
            case BLOCKED_BUILD_LOCATION -> "SND_Z_CANT_BUILD_THERE";
            case INVALID_BUILD_LOCATION -> "SND_Z_BUILD_INTERRUPTED";
            case GAS_DEPLETED -> "SND_GAS_DEPLETED";
            case ERROR_MESSAGE -> "SND_T_ERROR";
            // NONE is text only; kinds without a mapping play nothing.
            default -> "";
        };
        int race = switch (event.getRace()) {
            case CommandErrorEvents.CONSOLE_RACE -> this.session.getView().getGameContext().getConsoleRace();
            case CommandErrorEvents.NO_RACE -> 0;
            default -> event.getRace();
        };

        boolean positioned = event.getSound() != CommandErrorEvents.Sound.ERROR && event.getSound() != CommandErrorEvents.Sound.ERROR_MESSAGE &&
                             event.getSound() != CommandErrorEvents.Sound.NONE;

        LocalPlayerIds ids = this.session.getPresentation().getInterfaceLink().getLocalPlayerIds();

        // Only the errors of the local human's commands show a text.
        boolean shown = event.getPlayer() == CommandErrorEvents.EVERY_PLAYER || ids.getActiveHuman() == ids.getLocalHuman();
        int textId = shown ? event.getTextId() : CommandInput.NO_TEXT;

        if (unit == null || !positioned) {
            this.showCommandFeedback(textId, soundName, race);

            return;
        }

        if (textId != CommandInput.NO_TEXT) {
            this.showStatus(textId);
        }

        LocalUnitSpeech speech = this.speech;
        Unit speaker = unit.findUnit();
        int sound = speech == null ? 0 : speech.getSoundId(soundName);

        if (sound != 0 && speech.play(sound + race, speaker, true) && speaker != null) {
            speech.talk(speaker, speech.getTalkDuration(sound + race));
        }

        this.storeAlert(unit.getPositionX(), unit.getPositionY());
    }

    /**
     * Shows a status line text and plays a race sound, without a talking unit and an alert ({@link CommandInput.FeedbackOutput#show}).
     *
     * @param statTextId the one-based {@code stat_txt} id, or {@link CommandInput#NO_TEXT} for the sound alone
     * @param soundName  the sfx name of the Zerg sound
     * @param race       the race added to the sfx id
     */
    private void showCommandFeedback(int statTextId, @NotNull String soundName, int race) {
        if (statTextId != CommandInput.NO_TEXT) {
            this.showStatus(statTextId);
        }

        SoundTable sounds = this.games.findSoundTable();
        int sound = sounds == null ? 0 : sounds.getSoundId(soundName);

        if (sound != 0) {
            this.session.playInterfaceSound(sound + race, -1, ClientAudio.MAXIMUM_VOLUME);
        }
    }

    private void showStatus(int statTextId) {
        ConsoleView console = this.games.findConsoleView();

        if (console != null) {
            console.showStatus(console.getText().getString(this.session.getView(), statTextId));
        }
    }

    /**
     * Presents a unit notification.
     *
     * @param event the notification
     * @param unit  the unit of the notification, or {@code null} when its slot is no longer allocated or the game has no unit pool
     * @throws NullPointerException if the world was built without game data
     * @implSpec Shows the talking portrait and the alert indicators and plays the sound of a notification of a live game's local player whose unit was
     *         allocated when its frame raised it. The unit speaks only while its pool slot still holds it.
     */
    @Override
    public void presentNotification(NotificationEvents.@NotNull Event event, @Nullable PresentedUnit unit) {
        LocalUnitSpeech speech = this.speech;
        SoundSettings sound = this.options.getSoundSettings();

        if (!this.session.isLive() || unit == null || event.getOwner() != this.session.getLocalPlayer() || speech == null) {
            return;
        }

        ScrUnitTypeView units = this.session.getView().requireGameData().getUnitTypes();
        Unit speaker = unit.findUnit();
        int type = unit.getType();
        int race = UnitRacesUtils.getDisplayRace(units, type);
        NotificationEvents.Kind kind = event.getKind();
        int talkSound;

        switch (kind) {
            case UNIT_READY -> {
                if (speech.isMuted() || type == ScrUnitIds.PROTOSS_INTERCEPTOR || type == ScrUnitIds.PROTOSS_SCARAB) {
                    return;
                }

                talkSound = type < READY_SOUND_TYPES ? units.getReadySound(type) : 0;

                if (talkSound == 0) {
                    return;
                }

                speech.play(talkSound, speaker, sound.isUnitSpeech());
            }
            case WORK_DONE -> {
                if (speech.isMuted()) {
                    return;
                }

                if (race == ZERG_RACE) {
                    talkSound = speech.getSoundId("SND_Z_WORK_DONE");
                    speech.play(talkSound, speaker, sound.isUnitSpeech());
                } else if (race == TERRAN_RACE) {
                    boolean worker = type == ScrUnitIds.TERRAN_SCV;

                    talkSound = speech.getSoundId(worker ? "SND_T_WORK_DONE" : "SND_T_ADDON_COMPLETE");
                    speech.play(talkSound, speaker, sound.isUnitSpeech());
                } else {
                    talkSound = speech.getSoundId("SND_Z_WORK_DONE");
                }
            }
            case RESEARCH_COMPLETE, UPGRADE_COMPLETE -> {
                String name = kind == NotificationEvents.Kind.RESEARCH_COMPLETE ? "SND_Z_RESEARCH_COMPLETE" : "SND_Z_UPGRADE_COMPLETE";

                talkSound = speech.getSoundId(name) + race;
                speech.play(talkSound, null, true);
            }
            case ADDON_DETACHED -> {
                talkSound = speech.getSoundId("SND_T_DETACH_ADDON");
                speech.play(talkSound, speaker, sound.isBuildingSounds());
            }
            case LANDING_INTERRUPTED -> {
                talkSound = speech.getSoundId("SND_Z_LANDING_INTERRUPTED") + race;
                speech.play(talkSound, speaker, true);
            }
            default -> {
                return;
            }
        }

        this.talkWithAlert(speech, unit, speaker, speech.getTalkDuration(talkSound));
    }

    /**
     * Updates a talking portrait and its camera alert, blink and minimap ping unless a transmission is armed.
     *
     * @param speech               the speech of the local player's units
     * @param unit                 the unit of the notice, whose pool slot and position the alert shows
     * @param speaker              the talking unit, or {@code null} once the unit's pool slot holds another unit
     * @param durationMilliseconds the talking duration
     */
    private void talkWithAlert(@NotNull LocalUnitSpeech speech, @NotNull PresentedUnit unit, @Nullable Unit speaker, long durationMilliseconds) {
        ConsoleView console = this.games.findConsoleView();

        if (this.transmissionTimer.isArmed() || console == null) {
            return;
        }

        if (speaker != null) {
            speech.talk(speaker, durationMilliseconds);
        }

        this.storeAlert(unit.getPositionX(), unit.getPositionY());

        console.blinkUnit(unit.getPoolIndex(), ALERT_BLINK_COUNT, NOTIFICATION_COLOR_INDEX);
        this.addMinimapPing(unit.getPositionX(), unit.getPositionY(), MinimapPingKind.ALERT);
    }

    /**
     * Presents an under-attack alert.
     *
     * @param owner     the owner of the damaged unit
     * @param poolIndex the pool slot of the damaged unit
     * @param unit      the damaged unit, also one that a later hit of the tick killed, or {@code null} when the game has no unit pool
     * @param positionX the horizontal map position of the alert
     * @param positionY the vertical map position of the alert
     * @implSpec The damaged unit of a live game's local player blinks, and an alert outside the camera's view shows on the minimap and speaks. The
     *         cooldown, the screen margin and the alert marks of nearby units keep a later alert of the same area silent. The damaged unit's
     *         alert mark and speech count while its pool slot holds no other unit, also after a later hit of the alert's frame killed it.
     */
    @Override
    public void presentAttackAlert(int owner, int poolIndex, @Nullable PresentedUnit unit, int positionX, int positionY) {
        ConsoleView console = this.games.findConsoleView();

        if (!this.session.isLive() || owner != this.session.getLocalPlayer() || console == null) {
            return;
        }

        long frame = this.session.getLastCompletedFrame();

        console.blinkUnit(poolIndex, ATTACK_UNIT_BLINK_COUNT, ATTACK_UNIT_BLINK_COLOR);

        LocalUnitSpeech speech = this.speech;
        Unit damaged = unit == null ? null : unit.findUnit();

        if ((speech != null ? speech.isAlertCoolingDown() : frame < this.alertCooldownEnd) || damaged != null && damaged.getAlertMark() != 0) {
            return;
        }

        ClientCamera camera = this.session.getCamera();
        float left = camera.screenToWorldX(this.viewport.getGameLeft()) - ATTACK_ALERT_CAMERA_MARGIN;
        float right = camera.screenToWorldX(this.viewport.getGameRight()) + ATTACK_ALERT_CAMERA_MARGIN;
        float top = camera.getY() - ATTACK_ALERT_CAMERA_MARGIN;
        float bottom = camera.screenToWorldY(this.viewport.getWindowHeight()) + ATTACK_ALERT_CAMERA_MARGIN;

        if (positionX >= left && positionX < right && positionY >= top && positionY < bottom) {
            return;
        }

        this.alertCooldownEnd = frame + ATTACK_ALERT_COOLDOWN_FRAMES;
        this.session.getPresentation().getLocalInterfaceEffects().markAttackAlertArea(positionX, positionY);

        this.addMinimapPing(positionX, positionY, ConsoleView.ATTACK_ALERT_PING);
        console.blinkUnit(poolIndex, ATTACK_AREA_BLINK_COUNT, ATTACK_AREA_BLINK_COLOR);
        this.storeAlert(positionX, positionY);

        if (speech != null && damaged != null) {
            speech.respondToAttack(damaged, this.session.getView().getGameContext().getConsoleRace());
        }
    }

    /**
     * Presents a minimap ping command.
     *
     * @param player    the player who pinged
     * @param positionX the horizontal map position
     * @param positionY the vertical map position
     * @implSpec Presents an in-bounds minimap ping of any replay sender in the sender's colour ({@link #PING_SENDER_MASK} for a sender outside the game's
     *         players), or of an allied live sender as an alert ping of the local player's own or an ally ping.
     */
    @Override
    public void presentMinimapPing(int player, int positionX, int positionY) {
        if (this.games.findConsoleView() == null) {
            return;
        }

        ScrGameView state = this.session.getView();
        GameMap map = state.getMap();

        if (positionX >= map.getPixelWidth() || positionY >= map.getPixelHeight()) {
            return;
        }

        if (this.games.isReplayControls()) {
            Player sender = state.findPlayer(player);
            MinimapDisplay minimap = this.findMinimapDisplay();

            if (minimap != null) {
                // A sender outside the game's players shows the colour of its index's low byte.
                minimap.addPing(positionX, positionY, sender != null ? sender : new Player(player & PING_SENDER_MASK));
            }

            return;
        }

        PlayerRelations relations = state.getPlayerTable().getPlayerRelations();
        int local = this.games.getConsolePlayer();

        // An observer holds no player record, so no player is its ally.
        if (relations == null || local >= PlayerTable.PLAYER_SLOTS || relations.getAlliance(player, local) == 0) {
            return;
        }

        this.addMinimapPing(positionX, positionY, player == local ? MinimapPingKind.ALERT : ConsoleView.ALLY_PING);
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the running transmission, the cooldowns of the alerts and the unit speech, and the values that the simulation wrote to the local input
     * ({@link LocalInput#saveValues()}).
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        StatePart.SavedValues timer = this.transmissionTimer.saveValues();
        StatePart.SavedValues speaking = this.speech != null ? this.speech.saveValues() : null;
        StatePart.SavedValues input = this.localInput.saveValues();

        Object savedTransmission = this.transmission;
        long savedCooldownEnd = this.alertCooldownEnd;

        return () -> {
            timer.restore();

            if (speaking != null) {
                speaking.restore();
            }

            input.restore();

            this.transmission     = savedTransmission;
            this.alertCooldownEnd = savedCooldownEnd;
        };
    }

    /**
     * Starts a ping of a kind at a map position on the minimap role of the game screen's HUD
     * ({@link MinimapDisplay#addPing(int, int, MinimapPingKind)}), while the game scene has a game screen.
     *
     * @param x    the map x in pixels
     * @param y    the map y in pixels
     * @param kind the kind of the ping, which chooses its colour
     */
    private void addMinimapPing(int x, int y, @NotNull MinimapPingKind kind) {
        MinimapDisplay minimap = this.findMinimapDisplay();

        if (minimap != null) {
            minimap.addPing(x, y, kind);
        }
    }

    private void storeAlert(int x, int y) {
        ViewJumps jumps = this.games.findViewJumps();

        if (jumps != null) {
            jumps.storeAlert(x, y);
        }
    }
}
