package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqCryptoUtils;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Reads the files a session's map names, such as the sounds of its triggers: from the storage under the session's locale and audio set first, then
 * from the map's MPQ archive. The maps of a campaign mission name them relative to the mission's directory.
 */
final class SessionMapFiles {
    /**
     * The separator between the campaign directory and a map file name.
     */
    private static final @NotNull String CAMPAIGN_PATH_SEPARATOR = "\\";

    private static final @NotNull Logger LOGGER = Logger.of(SessionMapFiles.class);

    /**
     * The lookup in the storage under the session's locale and audio set.
     */
    private @NotNull SoundPathResolver paths;
    private @Nullable String campaignDirectory;

    private @Nullable LocalFile archiveFile;
    private boolean compatibility;
    /**
     * The opened archive of {@link #archiveFile}, or {@code null} until the first read opens it.
     */
    private @Nullable MpqArchive archive;

    /**
     * Creates a {@link SessionMapFiles} instance that reads the storage only.
     *
     * @param paths the lookup in the storage under the session's locale and audio set
     */
    SessionMapFiles(@NotNull SoundPathResolver paths) {
        this.paths             = paths;
        this.campaignDirectory = null;

        this.archiveFile   = null;
        this.compatibility = false;
        this.archive       = null;
    }

    /**
     * Sets the lookup in the storage, for another locale or audio set of the session.
     *
     * @param paths the lookup
     */
    void setPaths(@NotNull SoundPathResolver paths) {
        this.paths = paths;
    }

    /**
     * Sets the directory the map's file names are relative to.
     *
     * @param campaignDirectory the directory of the campaign mission, or {@code null} for another map
     */
    void setCampaignDirectory(@Nullable String campaignDirectory) {
        this.campaignDirectory = campaignDirectory;
    }

    /**
     * Sets the map's MPQ archive.
     *
     * @param file          the map file
     * @param compatibility whether the archive opens in compatibility mode ({@link MpqArchive#open(LocalFile, boolean)})
     * @param archive       the opened archive of the file, or {@code null} to open it at the first read
     */
    void setArchive(@NotNull LocalFile file, boolean compatibility, @Nullable MpqArchive archive) {
        this.archiveFile   = file;
        this.compatibility = compatibility;
        this.archive       = archive;
    }

    /**
     * @return the map file with the map's MPQ archive, or {@code null} without one
     */
    @Nullable LocalFile findArchiveFile() {
        return this.archiveFile;
    }


    /**
     * Reads the file named by the raw bytes of a map string, such as the sound path of a trigger action.
     * <p>
     * The storage and the map's MPQ archive are searched with the undecoded bytes, so CP949 and Windows-1252 names resolve in the archive.
     * Never throws.
     *
     * @param rawPath the raw file name bytes
     * @return the file contents, or {@code null} if neither the storage nor the map file holds the file
     */
    byte @Nullable [] read(byte @NotNull [] rawPath) {
        try {
            byte[] name = rawPath;

            if (this.campaignDirectory != null) {
                byte[] directory = MpqCryptoUtils.toNameBytes(this.campaignDirectory + CAMPAIGN_PATH_SEPARATOR);

                name = Arrays.copyOf(directory, directory.length + rawPath.length);
                System.arraycopy(rawPath, 0, name, directory.length, rawPath.length);
            }

            if (this.archive == null && this.archiveFile != null) {
                this.archive = MpqArchive.open(this.archiveFile, this.compatibility);
            }

            return this.paths.readAsset(name, this.archive);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("MAP FILE UNAVAILABLE: " + LegacyTextUtils.decode(rawPath, 0, rawPath.length) + ": " + exception.getMessage());
        }

        return null;
    }
}
