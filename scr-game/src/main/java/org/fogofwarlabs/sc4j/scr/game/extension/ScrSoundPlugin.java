package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.game.presentation.UnitSounds;
import org.jetbrains.annotations.Nullable;

/**
 * A game plugin that replaces the sound files that the sounds of its game play.
 * <p>
 * Several extensions: the first file in extension order is played.
 */
public interface ScrSoundPlugin extends ScrGamePlugin {
    /**
     * Finds the sound file a played game sound plays instead of its sound table entry ({@link UnitSounds}): a WAVE or Ogg Vorbis file on the
     * map sound channels, at the volume of its position. The sound ids from {@value SfxdataDat#SOUND_COUNT} up have no table entry and are free
     * for plugins; they fade to silence outside the screen. The same array is returned while the sound is unchanged.
     *
     * @param soundId the sound id of a played game sound
     * @return the sound file, or {@code null} for the sound table entry
     */
    default byte @Nullable [] findSoundFile(int soundId) {
        return null;
    }
}
