package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.client.audio.*;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.LwjglPlatform;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks game track chains, initial tracks and glue track names of {@link Music}, that a track is decoded on the decoder and starts at the
 * saved music volume, that game tracks follow each other while menu tracks repeat, and that the music stops when its volume turns silent and
 * resumes when it rises again.
 */
final class MusicTest {
    private static final int NO_TRACK = 0;
    private static final float DELTA = 1e-6f;

    /**
     * The track of the title screen, the first music of a client start.
     */
    private static final @NotNull String TITLE_TRACK = "title";
    private static final int SAVED_MUSIC_VOLUME = 40;

    /**
     * The device time between two updates of the mixer, shorter than the decoded part of a track.
     */
    private static final long UPDATE_MILLISECONDS = 200;
    /**
     * The number of updates after which every track of the installation has ended.
     */
    private static final int TRACK_UPDATE_LIMIT = 6000;
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;

    /**
     * A silent device with a time set by the test whose stream voices record their gain at each start.
     */
    private static final class StartGainDevice implements AudioDevice {
        private final @NotNull SilentAudioDevice device;
        private final @NotNull List<@NotNull Float> startGains;

        private long milliseconds;

        private StartGainDevice() {
            this.device     = new SilentAudioDevice(() -> this.milliseconds * NANOSECONDS_PER_MILLISECOND);
            this.startGains = new ArrayList<>();

            this.milliseconds = 0L;
        }

        @Override
        public long getTime() {
            return this.device.getTime();
        }

        @Override
        public @NotNull AudioBuffer createBuffer(@NotNull SoundClip clip) {
            return this.device.createBuffer(clip);
        }

        @Override
        public @NotNull AudioVoice createVoice() {
            return this.device.createVoice();
        }

        @Override
        public @NotNull StreamVoice createStreamVoice() {
            return new StartGainVoice(this, this.device.createStreamVoice());
        }

        @Override
        public void close() {
            this.device.close();
        }
    }

    /**
     * A stream voice of a {@link StartGainDevice}.
     */
    private static final class StartGainVoice implements StreamVoice {
        private final @NotNull StartGainDevice owner;
        private final @NotNull StreamVoice voice;

        private float gain;

        private StartGainVoice(@NotNull StartGainDevice owner, @NotNull StreamVoice voice) {
            this.owner = owner;
            this.voice = voice;

            this.gain = 1.0f;
        }

        @Override
        public boolean isPlaying() {
            return this.voice.isPlaying();
        }

        @Override
        public int getPendingClipCount() {
            return this.voice.getPendingClipCount();
        }

        @Override
        public void setGain(float gain) {
            this.voice.setGain(gain);
            this.gain = gain;
        }

        @Override
        public void setPan(float pan) {
            this.voice.setPan(pan);
        }

        @Override
        public void queue(@NotNull SoundClip clip) {
            this.voice.queue(clip);
        }

        @Override
        public void start() {
            this.voice.start();
            this.owner.startGains.add(this.gain);
        }

        @Override
        public void stop() {
            this.voice.stop();
        }

        @Override
        public void release() {
            this.voice.release();
        }
    }

    /**
     * Creates a {@link ClientAudio} instance on a mixer with the volumes of saved options.
     *
     * @param mixer   the mixer
     * @param options the saved options
     * @return the created {@link ClientAudio} instance
     */
    private static @NotNull ClientAudio createAudio(@NotNull AudioMixer mixer, @NotNull SettingValues options) {
        SoundCodecs codecs = new LwjglPlatform(VideoDecoder.NONE).getSoundCodecs();

        return new ClientAudio(mixer, codecs, options);
    }

    /**
     * Creates the client audio with saved options on a silent device, creates the music on it and starts the title track.
     *
     * @param options the saved options
     * @return the gain of the title track's voice when it started
     * @throws IOException if the installation cannot be read
     */
    private static float playTitle(@NotNull SettingValues options) throws IOException {
        StartGainDevice device = new StartGainDevice();

        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             AudioMixer mixer = new AudioMixer(device);
             Music music = new Music(ScrResourceProvider.borrow(storage), createAudio(mixer, options), Runnable::run)) {
            music.play(Music.findTrack(TITLE_TRACK));

            Assertions.assertFalse(device.startGains.isEmpty(), "the title track starts");

            return device.startGains.getFirst();
        }
    }

    /**
     * Advances the device, the mixer and the music in a game until the current track changes or every track of the installation has ended.
     *
     * @param device the device
     * @param mixer  the mixer
     * @param music  the music, with a track that plays
     */
    private static void playUntilNextTrack(@NotNull StartGainDevice device, @NotNull AudioMixer mixer, @NotNull Music music) {
        int track = music.getTrack();

        for (int update = 0; update < TRACK_UPDATE_LIMIT && music.getTrack() == track; update++) {
            device.milliseconds += UPDATE_MILLISECONDS;

            mixer.update(device.milliseconds);
            music.update(device.milliseconds, true, 0);
        }
    }

    @Test
    void find_track_should_find_glue_tracks_by_name() {
        Assertions.assertEquals(25, Music.findTrack("title"));
        Assertions.assertEquals(13, Music.findTrack("zrdyroom"));
        Assertions.assertEquals(16, Music.findTrack("zdefeat"));
        Assertions.assertEquals(21, Music.findTrack("pvict"), "the first of the duplicated victory records");
        Assertions.assertEquals(NO_TRACK, Music.findTrack("missing"));
    }

    @Test
    void get_next_track_should_chain_game_tracks_of_race() {
        Assertions.assertEquals(2, Music.getNextTrack(1, 0));
        Assertions.assertEquals(4, Music.getNextTrack(3, 0));
        Assertions.assertEquals(1, Music.getNextTrack(4, 0), "the fourth Zerg track returns to the first");
        Assertions.assertEquals(9, Music.getNextTrack(12, 0));
        Assertions.assertEquals(1, Music.getNextTrack(27, 0), "Radio Free Zerg continues with the Zerg tracks");
        Assertions.assertEquals(NO_TRACK, Music.getNextTrack(25, 0), "a repeating glue track has no next track");
    }

    @Test
    void get_next_track_should_skip_fourth_track_in_original_campaign() {
        Assertions.assertEquals(1, Music.getNextTrack(3, 12), "Zerg mission 12 skips zerg4");
        Assertions.assertEquals(5, Music.getNextTrack(7, 1));
        Assertions.assertEquals(9, Music.getNextTrack(11, 31));

        Assertions.assertEquals(4, Music.getNextTrack(3, 32), "Brood War missions keep the fourth track");
    }

    @Test
    @RequiresInstallation
    void play_should_start_title_silent_when_saved_music_is_off() throws IOException, SettingValuesException {
        SettingValues disabled = SettingValues.ofDefaults(ScrOptions.SCHEMA);
        SettingValues muted = SettingValues.ofDefaults(ScrOptions.SCHEMA);

        disabled.set(ScrOptions.MUSIC_ENABLED, false);
        muted.set(ScrOptions.MUSIC_VOLUME, 0);

        Assertions.assertEquals(0.0f, playTitle(disabled), DELTA, "music disabled");
        Assertions.assertEquals(0.0f, playTitle(muted), DELTA, "music volume 0");
    }

    @Test
    @RequiresInstallation
    void play_should_start_title_at_saved_music_volume() throws IOException, SettingValuesException {
        SettingValues options = SettingValues.ofDefaults(ScrOptions.SCHEMA);

        options.set(ScrOptions.MUSIC_VOLUME, SAVED_MUSIC_VOLUME);

        Assertions.assertEquals(ClientAudio.getGain(SAVED_MUSIC_VOLUME), playTitle(options), DELTA);
    }

    @Test
    @RequiresInstallation
    void play_should_decode_track_on_decoder() throws IOException, SettingValuesException {
        StartGainDevice device = new StartGainDevice();
        List<Runnable> decoderTasks = new ArrayList<>();

        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             AudioMixer mixer = new AudioMixer(device);
             Music music = new Music(ScrResourceProvider.borrow(storage), createAudio(mixer, SettingValues.ofDefaults(ScrOptions.SCHEMA)),
                                     decoderTasks::add)) {
            music.play(Music.findTrack(TITLE_TRACK));
            mixer.update(0L);

            Assertions.assertTrue(music.isActive());
            Assertions.assertEquals(1, decoderTasks.size());
            Assertions.assertTrue(device.startGains.isEmpty(), "nothing plays before the first part is decoded");

            decoderTasks.getFirst().run();
            mixer.update(0L);

            Assertions.assertEquals(1, device.startGains.size(), "the first part plays while the rest of the track is not decoded");
        }
    }

    @Test
    @RequiresInstallation
    void game_track_is_followed_by_next_track_and_menu_track_repeats() throws IOException, SettingValuesException {
        StartGainDevice device = new StartGainDevice();

        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             AudioMixer mixer = new AudioMixer(device);
             Music music = new Music(ScrResourceProvider.borrow(storage), createAudio(mixer, SettingValues.ofDefaults(ScrOptions.SCHEMA)),
                                     Runnable::run)) {
            int title = Music.findTrack(TITLE_TRACK);

            music.play(Music.FIRST_ZERG_TRACK);
            playUntilNextTrack(device, mixer, music);

            Assertions.assertEquals(Music.getNextTrack(Music.FIRST_ZERG_TRACK, 0), music.getTrack());
            Assertions.assertTrue(music.isActive());

            music.play(title);
            playUntilNextTrack(device, mixer, music);

            Assertions.assertEquals(title, music.getTrack());
            Assertions.assertTrue(music.isActive());
            Assertions.assertEquals(3, device.startGains.size(), "the menu track repeats without a new start");
        }
    }

    @Test
    @RequiresInstallation
    void music_stops_the_track_when_its_volume_turns_silent_and_resumes_it_when_audible() throws IOException, SettingValuesException {
        SettingValues options = SettingValues.ofDefaults(ScrOptions.SCHEMA);
        StartGainDevice device = new StartGainDevice();

        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             AudioMixer mixer = new AudioMixer(device);
             Music music = new Music(ScrResourceProvider.borrow(storage), createAudio(mixer, options), Runnable::run)) {
            int title = Music.findTrack(TITLE_TRACK);

            music.play(title);

            Assertions.assertTrue(music.isActive(), "the title track plays");

            options.set(ScrOptions.MUSIC_ENABLED, false);

            Assertions.assertFalse(music.isActive(), "music off stops the track");
            Assertions.assertEquals(title, music.getTrack(), "the stopped track stays current");

            options.set(ScrOptions.MUSIC_VOLUME, SAVED_MUSIC_VOLUME);

            Assertions.assertFalse(music.isActive(), "a volume change while music is off keeps it stopped");

            options.set(ScrOptions.MUSIC_ENABLED, true);

            Assertions.assertTrue(music.isActive(), "music on resumes the track");
            Assertions.assertEquals(title, music.getTrack());
            Assertions.assertEquals(2, device.startGains.size(), "the track started again");
            Assertions.assertEquals(ClientAudio.getGain(SAVED_MUSIC_VOLUME), device.startGains.getLast(), DELTA, "the track resumes at the volume");
        }
    }
}
