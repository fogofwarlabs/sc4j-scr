package org.fogofwarlabs.sc4j.scr.game.golden;

import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.screcorder.format.recording.RecordWriter;
import org.fogofwarlabs.screcorder.format.recording.metadata.RecordMetadata;
import org.fogofwarlabs.screcorder.format.recording.observation.CaptureConsistency;
import org.fogofwarlabs.screcorder.format.recording.observation.SampleStatus;
import org.fogofwarlabs.screcorder.format.recording.observation.StorageMode;
import org.fogofwarlabs.screcorder.format.recording.summary.Termination;
import org.fogofwarlabs.screcorder.sample.SampleDefinition;
import org.fogofwarlabs.screcorder.sample.SampleDefinitions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/**
 * Checks that {@link NativeRecordingCheck} refuses a recording that leaves nothing or not every comparison sample to compare.
 */
final class NativeRecordingCheckTest {
    private static final @NotNull String REPLAY_FILE = "game.rep";
    private static final @NotNull String RECORDING_FILE = "game.screc";
    private static final @NotNull String DIGEST_ALGORITHM = "SHA-256";

    /**
     * Writes a replay file and a recording of it whose samples are all unavailable, and compares them.
     *
     * @param folder      the folder of the two files
     * @param definitions the samples of the recording
     * @param consistency the consistency of the recorded frames
     * @param frames      the recorded frame numbers
     * @return the message of the refused comparison
     */
    private static @NotNull String compare(@NotNull Path folder, @NotNull List<SampleDefinition<?>> definitions, @NotNull CaptureConsistency consistency,
                                           long @NotNull ... frames) throws IOException, NoSuchAlgorithmException {
        Path replay = Files.write(folder.resolve(REPLAY_FILE), new byte[]{1, 2, 3});
        Path recording = folder.resolve(RECORDING_FILE);
        byte[] digest = MessageDigest.getInstance(DIGEST_ALGORITHM).digest(Files.readAllBytes(replay));
        RecordMetadata metadata = new RecordMetadata.Builder().setRequestedReplayDigest(digest).build();

        try (RecordWriter writer = RecordWriter.open(recording, definitions, metadata, StorageMode.DIGEST)) {
            for (long frame : frames) {
                writer.beginFrame(frame, consistency);

                for (SampleDefinition<?> definition : definitions) {
                    writer.appendUnavailable(definition, SampleStatus.READ_FAILED);
                }

                writer.endFrame();
            }

            writer.finish(Termination.NORMAL);
        }

        try (InstallationTestResources resources = new InstallationTestResources()) {
            return Assertions.assertThrows(IllegalStateException.class, () -> NativeRecordingCheck.compare(resources, replay, recording)).getMessage();
        }
    }

    @Test
    void compare_should_refuse_a_recording_without_a_stable_frame(@TempDir @NotNull Path folder) throws IOException, NoSuchAlgorithmException {
        String message = compare(folder, SampleDefinitions.getComparisonDefinitions(), CaptureConsistency.TORN, 1, 2);

        Assertions.assertEquals("The recording game.screc has no stable frame to compare.", message);
    }

    @Test
    void compare_should_refuse_a_recording_of_the_loading_frame_only(@TempDir @NotNull Path folder) throws IOException, NoSuchAlgorithmException {
        String message = compare(folder, SampleDefinitions.getComparisonDefinitions(), CaptureConsistency.MARKER_STABLE, 0);

        Assertions.assertEquals("The recording game.screc has no stable frame to compare.", message);
    }

    @Test
    void compare_should_refuse_a_frame_without_a_comparison_sample(@TempDir @NotNull Path folder) throws IOException, NoSuchAlgorithmException {
        String message = compare(folder, SampleDefinitions.getComparisonDefinitions(), CaptureConsistency.MARKER_STABLE, 0, 1);

        Assertions.assertEquals("Frame 1 of the recording game.screc has no " + SampleDefinitions.PLAYERS.getName() + " sample.", message);
    }

    @Test
    void compare_should_refuse_a_recording_that_did_not_select_every_comparison_sample(@TempDir @NotNull Path folder) throws IOException,
                                                                                                                             NoSuchAlgorithmException {
        String message = compare(folder, List.of(SampleDefinitions.RANDOM), CaptureConsistency.MARKER_STABLE, 1);

        Assertions.assertEquals("The recording game.screc holds only the comparison samples [" + SampleDefinitions.RANDOM.getName() + "].", message);
    }
}
