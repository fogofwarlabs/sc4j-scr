package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.client.audio.*;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.LwjglPlatform;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.fogofwarlabs.sc4j.scr.client.audio.ClientAudio;
import org.fogofwarlabs.sc4j.scr.client.audio.FixedVolume;
import org.fogofwarlabs.sc4j.scr.client.audio.Music;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the buffers of the glue sounds: each glue sound is uploaded once, also after the sounds were stopped, and data at each play.
 */
@RequiresInstallation
final class GlueAudioTest {
    private static final @NotNull String DATA_PATH = "sound/glue/mousedown2.wav";

    /**
     * A silent device that counts the created buffers.
     */
    private static final class CountingDevice implements AudioDevice {
        private final @NotNull SilentAudioDevice device;

        private int bufferCount;

        private CountingDevice() {
            this.device = new SilentAudioDevice(() -> 0L);

            this.bufferCount = 0;
        }

        @Override
        public long getTime() {
            return this.device.getTime();
        }

        @Override
        public @NotNull AudioBuffer createBuffer(@NotNull SoundClip clip) {
            this.bufferCount++;

            return this.device.createBuffer(clip);
        }

        @Override
        public @NotNull AudioVoice createVoice() {
            return this.device.createVoice();
        }

        @Override
        public @NotNull StreamVoice createStreamVoice() {
            return this.device.createStreamVoice();
        }

        @Override
        public void close() {
            this.device.close();
        }
    }

    @Test
    void glue_sounds_are_uploaded_once_and_data_at_each_play() throws IOException {
        CountingDevice device = new CountingDevice();

        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             AudioMixer mixer = new AudioMixer(device)) {
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage);
            ClientAudio audio = FixedVolume.createFullAudio(mixer, new LwjglPlatform(VideoDecoder.NONE).getSoundCodecs());
            byte[] data = resources.readFile(DATA_PATH);

            try (Music music = new Music(resources, audio, Runnable::run);
                 GlueAudio glueAudio = new GlueAudio(resources, music, audio)) {
                glueAudio.play(GlueAudio.Sound.MOUSE_OVER);
                glueAudio.play(GlueAudio.Sound.MOUSE_OVER);
                glueAudio.play(GlueAudio.Sound.MOUSE_DOWN);

                Assertions.assertEquals(2, device.bufferCount);

                glueAudio.stopSounds();
                glueAudio.play(GlueAudio.Sound.MOUSE_OVER);

                Assertions.assertEquals(2, device.bufferCount);

                glueAudio.playData(data);
                glueAudio.playData(data);

                Assertions.assertEquals(4, device.bufferCount);
            }
        }
    }
}
