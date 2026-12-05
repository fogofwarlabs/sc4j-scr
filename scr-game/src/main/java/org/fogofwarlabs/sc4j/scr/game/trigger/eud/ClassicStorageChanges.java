package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Writes the own byte storage of a region of the EUD emulation to state snapshots. Storage that holds the bytes it was created with is written
 * as the SHA-256 digest of those bytes ({@link DigestUtils#sha256}), which the reader checks against the bytes its own storage was created with;
 * storage that a write changed, and storage no longer than a digest, is written whole.
 * <p>
 * The region calls {@link #prepareWrite()} before each write, which keeps a copy of the created bytes before the first write changes them.
 */
public final class ClassicStorageChanges implements SnapshotContributor {
    private final byte @NotNull [] storage;

    private byte @Nullable [] initialBytes;
    private byte @Nullable [] initialDigest;

    /**
     * Creates a {@link ClassicStorageChanges} instance for the storage of a region, which holds the bytes it was created with.
     *
     * @param storage the bytes the region serves, retained
     */
    public ClassicStorageChanges(byte @NotNull [] storage) {
        this.storage = storage;

        this.initialBytes  = null;
        this.initialDigest = null;
    }

    /**
     * Prepares a write to the storage: keeps a copy of the bytes the storage was created with before the first write changes them.
     */
    public void prepareWrite() {
        if (this.initialBytes == null) {
            this.initialBytes = this.storage.clone();
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes whether the storage is written whole, then the storage, or the digest of the bytes it was created with.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        boolean whole = this.storage.length <= DigestUtils.SHA_256_LENGTH ||
                        this.initialBytes != null && !Arrays.equals(this.storage, this.initialBytes);

        writer.writeBoolean(whole);

        if (whole) {
            writer.writeBytes(this.storage);
        } else {
            writer.writeBytes(this.getInitialDigest());
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Storage written as a digest gets the bytes it was created with back.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds storage of another size or the digest of other created bytes
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        if (reader.readBoolean()) {
            this.prepareWrite();
            reader.readBytes(this.storage);

            return;
        }

        byte[] digest = new byte[DigestUtils.SHA_256_LENGTH];

        reader.readBytes(digest);

        if (!Arrays.equals(digest, this.getInitialDigest())) {
            throw Exceptions.newIOException("The state snapshot holds {0} bytes of EUD storage created with other bytes than the game holds.",
                                            this.storage.length);
        }

        if (this.initialBytes != null) {
            System.arraycopy(this.initialBytes, 0, this.storage, 0, this.storage.length);

            this.initialBytes = null;
        }
    }

    /**
     * @return the SHA-256 digest of the bytes the storage was created with
     */
    private byte @NotNull [] getInitialDigest() {
        if (this.initialDigest == null) {
            this.initialDigest = DigestUtils.sha256(this.initialBytes != null ? this.initialBytes : this.storage);
        }

        return this.initialDigest;
    }
}
