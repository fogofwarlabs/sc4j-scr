package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.audio.PlayingSound;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.game.presentation.PresentationSink;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerEvents;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays the sounds of a game's triggers ({@link TriggerEvents#WAV}) and tracks the running ones, so that the client can stop them.
 */
final class TriggerSounds {
    private final @NotNull ClientOptions options;
    private final @NotNull ClientGames games;

    private final @NotNull List<PlayingSound> playing;

    /**
     * Creates a {@link TriggerSounds} instance.
     *
     * @param options the client options, whose sound settings can silence the sounds
     * @param games   the client's loaded game, whose session plays the sounds
     */
    TriggerSounds(@NotNull ClientOptions options, @NotNull ClientGames games) {
        this.options = options;
        this.games   = games;

        this.playing = new ArrayList<>();
    }

    /**
     * Plays an available map WAV or transmission sound at full volume while sound effects are audible. Missing paths or files are silent.
     *
     * @param path the sound file path
     * @return the handle that stops the sound
     */
    PresentationSink.@NotNull Handle play(byte @NotNull [] path) {
        if (!this.options.getSoundSettings().isSoundEffectsAudible() || path.length == 0) {
            return PresentationSink.Handle.NONE;
        }

        ClientSession session = this.games.requireSession();
        byte[] data = session.getMapFiles().read(path);

        if (data == null) {
            return PresentationSink.Handle.NONE;
        }

        PlayingSound sound = session.playMapSound(data, ClientAudio.MAXIMUM_VOLUME);

        if (sound == null) {
            return PresentationSink.Handle.NONE;
        }

        // Finished sounds leave the list, so it holds at most the sounds the map sound channels play.
        this.playing.removeIf(started -> !started.isPlaying());
        this.playing.add(sound);

        return () -> {
            if (this.playing.remove(sound)) {
                session.stopMapSound(sound);
            }
        };
    }

    /**
     * Stops the running sounds of the loaded game and removes them; without a loaded game no sound runs.
     */
    void stop() {
        ClientSession session = this.games.findSession();

        if (session != null) {
            for (PlayingSound sound : this.playing) {
                session.stopMapSound(sound);
            }
        }

        this.playing.clear();
    }
}
