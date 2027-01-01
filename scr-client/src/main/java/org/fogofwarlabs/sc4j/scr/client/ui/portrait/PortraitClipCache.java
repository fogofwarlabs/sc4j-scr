package org.fogofwarlabs.sc4j.scr.client.ui.portrait;

import org.fogofwarlabs.sc4j.engine.client.video.VideoClip;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Keeps the decoded portrait clips used last, up to a number of frame bytes. A clip is loaded in the background; the bytes of a clip count once
 * its load ended. The clip used last stays also when it alone is larger than the limit. Used by one thread.
 */
final class PortraitClipCache {
    private static final int INITIAL_CAPACITY = 16;
    private static final float LOAD_FACTOR = 0.75f;

    /**
     * Holds a decoded clip and the path it was read from.
     */
    static final class Entry {
        private final @NotNull VideoClip clip;
        private final @NotNull String path;

        private final long byteCount;

        /**
         * Creates an {@link Entry} instance.
         *
         * @param clip the decoded clip
         * @param path the clip path
         */
        Entry(@NotNull VideoClip clip, @NotNull String path) {
            this.clip = clip;
            this.path = path;

            long bytes = 0;

            for (int index = 0; index < clip.getFrameCount(); index++) {
                bytes += clip.getFrame(index).length;
            }

            this.byteCount = bytes;
        }

        /**
         * @return the decoded clip
         */
        @NotNull VideoClip getClip() {
            return this.clip;
        }

        /**
         * @return the clip path
         */
        @NotNull String getPath() {
            return this.path;
        }

        /**
         * @return the bytes of the decoded frames
         */
        long getByteCount() {
            return this.byteCount;
        }
    }

    private static long getByteCount(@NotNull CompletableFuture<@Nullable Entry> load) {
        if (!load.isDone() || load.isCompletedExceptionally()) {
            return 0;
        }

        Entry entry = load.join();

        return entry == null ? 0 : entry.getByteCount();
    }


    private final long byteLimit;

    /**
     * The loads by key, the one used last at the end.
     */
    private final @NotNull Map<String, CompletableFuture<@Nullable Entry>> loads;

    /**
     * Creates a {@link PortraitClipCache} instance without clips.
     *
     * @param byteLimit the largest number of frame bytes to keep
     */
    PortraitClipCache(long byteLimit) {
        this.byteLimit = byteLimit;

        this.loads = new LinkedHashMap<>(INITIAL_CAPACITY, LOAD_FACTOR, true);
    }

    /**
     * @return the bytes of the decoded frames of the kept clips
     */
    long getByteCount() {
        long bytes = 0;

        for (CompletableFuture<@Nullable Entry> load : this.loads.values()) {
            bytes += getByteCount(load);
        }

        return bytes;
    }


    /**
     * Returns the load of a clip and starts it when the clip is not kept or its last load failed. The clip becomes the one used last.
     *
     * @param key    the key of the clip
     * @param loader starts the load, whose result is {@code null} for a clip without a file
     * @return the load
     */
    @NotNull CompletableFuture<@Nullable Entry> load(@NotNull String key, @NotNull Supplier<@NotNull CompletableFuture<@Nullable Entry>> loader) {
        CompletableFuture<@Nullable Entry> load = this.loads.get(key);

        if (load == null || load.isCompletedExceptionally()) {
            load = loader.get();

            this.loads.put(key, load);
        }

        this.trim();

        return load;
    }

    /**
     * Drops the clips not used for the longest time until the kept ones fit the limit. A running load and the clip used last stay.
     */
    void trim() {
        Iterator<CompletableFuture<@Nullable Entry>> iterator = this.loads.values().iterator();
        long bytes = this.getByteCount();

        for (int remaining = this.loads.size(); remaining > 1 && bytes > this.byteLimit; remaining--) {
            CompletableFuture<@Nullable Entry> load = iterator.next();

            if (load.isDone()) {
                bytes -= getByteCount(load);

                iterator.remove();
            }
        }
    }

    /**
     * Forgets a load, such as one that failed.
     *
     * @param load the load
     */
    void remove(@NotNull CompletableFuture<@Nullable Entry> load) {
        this.loads.values().remove(load);
    }

    /**
     * Drops every clip.
     */
    void clear() {
        this.loads.clear();
    }
}
