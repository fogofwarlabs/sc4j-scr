package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Verifies that a file a map names is read from the storage, relative to a campaign mission's directory, and from the map's archive, and that a map
 * file that cannot be opened reads nothing.
 */
@RequiresInstallation
final class SessionMapFilesTest {
    private static final @NotNull String MAP = "(2)Bottleneck.scm";

    private static final @NotNull String LOCALE = "enUS";

    private static final @NotNull String SOUND_DIRECTORY = "sound\\Zerg\\Drone";
    private static final byte @NotNull [] SOUND = "ZDrErr00.WAV".getBytes(StandardCharsets.US_ASCII);
    private static final byte @NotNull [] SCENARIO = "staredit\\scenario.chk".getBytes(StandardCharsets.US_ASCII);

    @Test
    void read_should_search_the_mission_directory_and_the_map_archive() throws IOException {
        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            SessionMapFiles files = new SessionMapFiles(new SoundPathResolver(storage, LOCALE, SoundPathResolver.AudioSet.CLASSIC));

            Assertions.assertNull(files.read(SOUND));

            files.setCampaignDirectory(SOUND_DIRECTORY);

            Assertions.assertNotNull(files.read(SOUND));

            files.setCampaignDirectory(null);

            Assertions.assertNull(files.read(SCENARIO));

            LocalFile map = LocalFile.of(ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP));

            files.setArchive(map, false, null);

            Assertions.assertArrayEquals(MpqArchive.open(map).readFile(SCENARIO), files.read(SCENARIO));
        }
    }

    @Test
    void read_should_return_nothing_for_a_map_file_that_cannot_be_opened(@TempDir @NotNull Path folder) throws IOException {
        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            SessionMapFiles files = new SessionMapFiles(new SoundPathResolver(storage, LOCALE, SoundPathResolver.AudioSet.CLASSIC));

            files.setArchive(LocalFile.of(folder.resolve(MAP)), false, null);

            Assertions.assertNull(files.read(SCENARIO));
        }
    }
}
