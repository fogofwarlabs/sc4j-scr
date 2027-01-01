package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.audio.*;
import org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.audio.Music;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Plays glue sound effects, music and cinematic audio through the client audio: glue sounds on four channels of the effects bus, on which the
 * oldest sound gives way, and cinematic audio as streams on the master bus. Each {@link Sound} is read, decoded and uploaded at its first play
 * and kept until {@link #close()}. Data playback failures are logged.
 */
public final class GlueAudio implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(GlueAudio.class);

    /**
     * The number of glue sound channels.
     */
    private static final int CHANNEL_COUNT = 4;
    /**
     * The volume of every glue sound.
     */
    private static final int FULL_VOLUME = ClientAudio.MAXIMUM_VOLUME;
    /**
     * The cue of every glue sound, without channel rules.
     */
    private static final @NotNull SoundCue GLUE_CUE = SoundCue.of(0);
    private static final float CENTER = 0.0f;
    /**
     * The gain of a silent sound effect group.
     */
    private static final float SILENT = 0.0f;

    /**
     * The folder of the glue sounds.
     */
    private static final @NotNull String SOUND_FOLDER = "sound/glue/";
    /**
     * The folder of the glue sounds in the SD asset set, read when {@link #SOUND_FOLDER} lacks a sound.
     */
    private static final @NotNull String SD_SOUND_FOLDER = "SD/sound/glue/";

    /**
     * The glue sounds of the generic control code.
     */
    public enum Sound {
        /**
         * The pointer enters a control.
         */
        MOUSE_OVER("mouseover.wav"),
        /**
         * A control is pressed.
         */
        MOUSE_DOWN("mousedown2.wav"),
        /**
         * A screen starts entering.
         */
        SWISH_IN("swishin.wav"),
        /**
         * A screen finishes entering.
         */
        SWISH_LOCK("swishlock.wav"),
        /**
         * A screen starts leaving.
         */
        SWISH_OUT("swishout.wav"),
        /**
         * Score values are counting.
         */
        SCORE_FILL("scorefill.wav"),
        /**
         * Score values finish counting.
         */
        SCORE_FILL_END("scorefillend.wav"),
        /**
         * The lobby start countdown advances.
         */
        CHAT_COUNTDOWN("countdown.wav"),
        /**
         * A player joins the lobby while the window is in the background.
         */
        BATTLE_NET_CLICK("bnetclick.wav");

        private final @NotNull String fileName;

        Sound(@NotNull String fileName) {
            this.fileName = fileName;
        }

        /**
         * @return the file name under {@code sound/glue}
         */
        public @NotNull String getFileName() {
            return this.fileName;
        }
    }

    private final @NotNull ScrResourceProvider resources;
    private final @NotNull Music music;

    private final @Nullable ClientAudio audio;
    /**
     * The samples of the played glue sounds, or {@code null} without audio.
     */
    private final @Nullable SoundBank soundBank;
    /**
     * The files of the played glue sounds, the keys of the sound bank.
     */
    private final @NotNull Map<@NotNull Sound, @NotNull EncodedSound> soundFiles;
    /**
     * The glue sound channels, created by the first glue sound.
     */
    private @Nullable SoundChannels channels;

    /**
     * The open streams, closed with the glue audio.
     */
    private final @NotNull List<AudioStream> streams;

    /**
     * Creates a {@link GlueAudio} instance on the client audio.
     *
     * @param resources the resource provider of the installation
     * @param music     the client's music
     * @param audio     the client audio, or {@code null} to play no glue sound
     */
    public GlueAudio(@NotNull ScrResourceProvider resources, @NotNull Music music, @Nullable ClientAudio audio) {
        this.resources = resources;
        this.music     = music;

        this.audio      = audio;
        this.soundBank  = audio != null ? new SoundBank(audio.getMixer(), audio.getSoundCodecs()) : null;
        this.soundFiles = new EnumMap<>(Sound.class);
        this.channels   = null;

        this.streams = new ArrayList<>();
    }

    /**
     * Plays a glue sound at full volume when the effects bus is enabled and audible.
     *
     * @param sound the sound
     */
    public void play(@NotNull Sound sound) {
        ClientAudio output = this.findEffectsAudio();
        SoundBank bank = this.soundBank;

        if (output == null || bank == null) {
            return;
        }

        try {
            EncodedSound file = this.findSoundFile(sound);

            if (file != null) {
                this.openChannels(output).play(GLUE_CUE, bank.load(file), false, ClientAudio.getGain(FULL_VOLUME), CENTER);
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("GLUE SOUND SKIPPED: " + sound.getFileName() + ": " + exception.getMessage());
        }
    }

    /**
     * Finds the file of a glue sound, read at the first call: the file of {@link #SOUND_FOLDER}, else the one of {@link #SD_SOUND_FOLDER}.
     *
     * @param sound the sound
     * @return the file, or {@code null} if the installation has none
     * @throws IOException if the file cannot be read
     */
    private @Nullable EncodedSound findSoundFile(@NotNull Sound sound) throws IOException {
        EncodedSound file = this.soundFiles.get(sound);

        if (file != null) {
            return file;
        }

        for (String folder : new String[]{SOUND_FOLDER, SD_SOUND_FOLDER}) {
            String path = folder + sound.getFileName();

            if (this.resources.containsFile(path)) {
                file = EncodedSound.of(this.resources.readFile(path));
                this.soundFiles.put(sound, file);

                return file;
            }
        }

        return null;
    }

    /**
     * Plays WAVE or Ogg Vorbis data at full volume on the effects bus; its samples are released when its channel stops or plays another sound.
     * {@link #stopSounds} stops it with the other glue sounds.
     *
     * @param contents the WAVE or Ogg Vorbis file
     */
    public void playData(byte @NotNull [] contents) {
        ClientAudio output = this.findEffectsAudio();

        if (output == null) {
            return;
        }

        try {
            SoundClip clip = output.getSoundCodecs().decode(EncodedSound.of(contents));

            this.openChannels(output).play(GLUE_CUE, output.getMixer().createBuffer(clip), true, ClientAudio.getGain(FULL_VOLUME), CENTER);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("GLUE SOUND SKIPPED: " + exception.getMessage());
        }
    }

    /**
     * Returns the glue sound channels, created at the first call; the oldest glue sound gives way when all four play.
     *
     * @param output the client audio
     * @return the glue sound channels
     * @throws IllegalStateException if a voice cannot be created
     */
    private @NotNull SoundChannels openChannels(@NotNull ClientAudio output) {
        SoundChannels current = this.channels;

        if (current == null) {
            current       = output.getMixer().createChannels(output.getEffectsBus(), CHANNEL_COUNT, new OldestChannelPolicy());
            this.channels = current;
        }

        return current;
    }

    /**
     * Stops all playing glue sounds.
     */
    public void stopSounds() {
        if (this.channels != null) {
            this.channels.stopAll();
        }
    }

    /**
     * Finds the client audio for a glue sound effect.
     *
     * @return the client audio, or {@code null} without audio or while the effects bus is silent
     */
    private @Nullable ClientAudio findEffectsAudio() {
        ClientAudio output = this.audio;

        return output == null || output.getEffectsBus().getGain() == SILENT ? null : output;
    }


    /**
     * Switches to a repeating glue music track unless it is already active.
     *
     * @param track the track name, for example {@code title}
     */
    public void playMusic(@NotNull String track) {
        int trackId = Music.findTrack(track);

        if (trackId == this.music.getTrack() && this.music.isActive()) {
            return;
        }

        this.music.switchTo(trackId);
    }

    /**
     * Fades out the current music.
     */
    public void stopMusic() {
        this.music.fadeOut();
    }


    /**
     * Opens a stream on the master bus, for the audio track of a cinematic.
     *
     * @return the stream, or {@code null} without audio
     * @throws IllegalStateException if the stream's voice cannot be created
     */
    public @Nullable AudioStream openStream() {
        ClientAudio output = this.audio;

        if (output == null) {
            return null;
        }

        AudioStream stream = output.getMixer().createStream(output.getMasterBus());

        this.streams.add(stream);

        return stream;
    }

    /**
     * Queues a sound on a stream at full volume.
     *
     * @param stream the stream of {@link #openStream}
     * @param sound  the sound
     * @throws IllegalStateException if a device operation fails
     */
    public void queueStream(@NotNull AudioStream stream, @NotNull SoundClip sound) {
        stream.queue(sound, ClientAudio.getGain(FULL_VOLUME));
    }

    /**
     * Stops and releases a stream.
     *
     * @param stream the stream of {@link #openStream}
     */
    public void closeStream(@NotNull AudioStream stream) {
        stream.close();
        this.streams.remove(stream);
    }

    private void closeOutput() {
        for (AudioStream stream : this.streams) {
            stream.close();
        }

        this.streams.clear();

        if (this.channels != null) {
            this.channels.close();
        }

        this.channels = null;

        if (this.soundBank != null) {
            this.soundBank.close();
        }
    }


    /**
     * Closes this resource, relinquishing any underlying resources.
     * This method is invoked automatically on objects managed by the
     * {@code try}-with-resources statement.
     *
     * @apiNote While this interface method is declared to throw {@code
     *         Exception}, implementers are <em>strongly</em> encouraged to
     *         declare concrete implementations of the {@code close} method to
     *         throw more specific exceptions, or to throw no exception at all
     *         if the close operation cannot fail.
     *
     *         <p>
     *         Cases where the close operation may fail require careful
     *         attention by implementers. It is strongly advised to relinquish
     *         the underlying resources and to internally <em>mark</em> the
     *         resource as closed, prior to throwing the exception. The {@code
     *         close} method is unlikely to be invoked more than once and so
     *         this ensures that the resources are released in a timely manner.
     *         Furthermore it reduces problems that could arise when the resource
     *         wraps, or is wrapped, by another resource.
     *
     *         <p>
     *         <em>Implementers of this interface are also strongly advised
     *         to not have the {@code close} method throw {@link
     *         InterruptedException}.</em>
     *
     *         <p>
     *         This exception interacts with a thread's interrupted status,
     *         and runtime misbehavior is likely to occur if an {@code
     *         InterruptedException} is {@linkplain Throwable#addSuppressed
     *         suppressed}.
     *
     *         <p>
     *         More generally, if it would cause problems for an
     *         exception to be suppressed, the {@code AutoCloseable.close}
     *         method should not throw it.
     *
     *         <p>
     *         Note that unlike the {@link Closeable#close close}
     *         method of {@link Closeable}, this {@code close} method
     *         is <em>not</em> required to be idempotent.  In other words,
     *         calling this {@code close} method more than once may have some
     *         visible side effect, unlike {@code Closeable.close} which is
     *         required to have no effect if called more than once.
     *
     *         <p>
     *         However, implementers of this interface are strongly encouraged
     *         to make their {@code close} methods idempotent.
     * @implSpec Fades the music, stops glue sounds and closes the open streams, the glue sound channels and the kept glue sounds; the client
     *         retains ownership of the music and the client audio.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this::stopMusic,
                this::stopSounds,
                this::closeOutput
        );
    }
}
