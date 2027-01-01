package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.MasterFade;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.audio.Music;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.jetbrains.annotations.NotNull;

/**
 * Applies the sound settings, the window's focus and the running game to the sound of the client: the master fade, the effects of the game and the
 * music.
 */
final class ClientSound {
    /**
     * The gain of a silent mixer group.
     */
    private static final float SILENT_GAIN = 0.0f;
    /**
     * The effects gain before the first update, which differs from every gain.
     */
    private static final float NO_GAIN = -1;

    private final @NotNull SceneClient client;
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;
    private final @NotNull ClientContextSource contexts;
    private final @NotNull TriggerSounds triggerSounds;

    private final @NotNull MasterFade masterFade;

    private float appliedEffectsGain;
    private boolean musicDucked;

    /**
     * Creates a {@link ClientSound} instance.
     *
     * @param client        the engine client, whose audio takes the fade
     * @param options       the client options, which give the sound settings and the audio set
     * @param games         the client's loaded game
     * @param contexts      the source of the client resources, which play the music
     * @param triggerSounds the trigger sounds, which stop when the sound effects turn silent
     */
    ClientSound(@NotNull SceneClient client, @NotNull ClientOptions options, @NotNull ClientGames games, @NotNull ClientContextSource contexts,
                @NotNull TriggerSounds triggerSounds) {
        this.client        = client;
        this.options       = options;
        this.games         = games;
        this.contexts      = contexts;
        this.triggerSounds = triggerSounds;

        this.masterFade = new MasterFade();

        this.appliedEffectsGain = NO_GAIN;
        this.musicDucked        = false;
    }

    /**
     * Applies the window's master fade as the engine client's audio fade (the master gain is the engine sound volume times the fade), stops the
     * trigger and game sounds when the sound effects turn silent, and applies the unit-speech ducking and the game subtitles. The sound effects
     * bus and the music follow the volumes of the client audio themselves ({@link ClientAudio}).
     */
    void update() {
        ClientContext context = this.contexts.find();
        SoundSettings sound = this.options.getSoundSettings();
        ClientSession game = this.games.findSession();
        boolean active = this.client.getDisplay().getWindow().isFocused();
        float effects = sound.getSoundEffectsGain();

        this.client.setAudioFade(this.masterFade.update(this.client.getTime(), active, sound.isSoundInBackground()));

        if (effects != this.appliedEffectsGain) {
            this.appliedEffectsGain = effects;

            if (effects == SILENT_GAIN && game != null) {
                this.triggerSounds.stop();
                game.stopSoundEffects();
            }
        }

        if (game != null) {
            game.setSoundEffectsEnabled(sound.isSoundEffectsAudible());
            game.setGameSubtitles(sound.isGameSubtitles());
        }

        if (context == null) {
            return;
        }

        Music music = context.getMusic();
        boolean muted = game != null && game.getPresentation().getInterfaceLink().getLocalInterface().getUnitSpeechMuted() != 0;

        if (muted != this.musicDucked) {
            this.musicDucked = muted;
            music.setDucked(muted);
        }

        music.update(this.client.getTime(), game != null && game.isPlaybackRequested(),
                     game == null ? Music.NONE : game.getReplay().getHeader().getCampaignMission());
    }

    /**
     * Starts the running game music at the track the game start chose ({@link ClientSession#getMusicTrack()}).
     *
     * @param game the running session
     */
    void startGameMusic(@NotNull ClientSession game) {
        ClientContext context = this.contexts.find();

        if (context == null) {
            return;
        }

        Music music = context.getMusic();

        music.setAudioSet(this.options.getAudioSet());
        music.fadeOut();

        if (!game.isPlaybackRequested()) {
            return;
        }

        music.start(game.getMusicTrack());
    }

    /**
     * Applies the music-only cheat in a game of a Zerg console: unless the Radio Free Zerg track is the current track, the cheat-on message and
     * that track; otherwise the cheat-off message and the first Zerg track.
     */
    void switchRadioFreeZerg() {
        ClientContext context = this.contexts.find();
        ClientSession game = this.games.findSession();

        if (context == null || game == null || game.getView().getGameContext().getConsoleRace() != ScrRaceIds.ZERG) {
            return;
        }

        Music music = context.getMusic();
        boolean radio = music.getTrack() != Music.RADIO_FREE_ZERG_TRACK;

        game.getPresentation().getInterfaceLink().getMessageLines().writeCheatChange(MessageLines.NO_SENDER_SLOT, radio);
        music.play(radio ? Music.RADIO_FREE_ZERG_TRACK : Music.FIRST_ZERG_TRACK);
    }
}
