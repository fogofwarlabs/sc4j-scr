package org.fogofwarlabs.sc4j.scr.client.ui.portrait;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.video.VideoClip;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/**
 * Tests that the clip cache keeps the clips used last within its byte limit, never drops a running load or the clip used last, and loads a
 * dropped or failed clip again.
 */
final class PortraitClipCacheTest {
    private static final int CLIP_BYTES = 4;
    private static final long BYTE_LIMIT = 2 * CLIP_BYTES;
    private static final long FRAME_MILLISECONDS = 100;

    private static PortraitClipCache.@NotNull Entry createEntry(@NotNull String path, int bytes) {
        return new PortraitClipCache.Entry(new VideoClip(1, 1, new byte[][]{new byte[bytes]}, new long[]{FRAME_MILLISECONDS}), path);
    }

    private static @NotNull CompletableFuture<PortraitClipCache.@Nullable Entry> load(@NotNull PortraitClipCache cache, @NotNull String key) {
        return cache.load(key, () -> CompletableFuture.completedFuture(createEntry(key, CLIP_BYTES)));
    }

    private static void assertKept(@NotNull PortraitClipCache cache, @NotNull String key) {
        cache.load(key, () -> {
            throw Exceptions.newAssertionError("The clip {0} was dropped.", key);
        });
    }

    @Test
    void clip_not_used_for_the_longest_time_is_dropped() {
        PortraitClipCache cache = new PortraitClipCache(BYTE_LIMIT);
        CompletableFuture<PortraitClipCache.@Nullable Entry> second;

        load(cache, "first");

        second = load(cache, "second");

        assertKept(cache, "first");
        load(cache, "third");

        Assertions.assertEquals(BYTE_LIMIT, cache.getByteCount());

        assertKept(cache, "first");
        assertKept(cache, "third");

        Assertions.assertNotSame(second, load(cache, "second"), "A dropped clip loads again");
        Assertions.assertEquals(BYTE_LIMIT, cache.getByteCount());
    }

    @Test
    void clip_used_last_stays_above_the_limit() {
        PortraitClipCache cache = new PortraitClipCache(BYTE_LIMIT);

        load(cache, "small");
        cache.load("large", () -> CompletableFuture.completedFuture(createEntry("large", (int) BYTE_LIMIT + 1)));

        Assertions.assertEquals(BYTE_LIMIT + 1, cache.getByteCount());
        assertKept(cache, "large");
    }

    @Test
    void running_load_stays_and_counts_once_it_ended() {
        PortraitClipCache cache = new PortraitClipCache(BYTE_LIMIT);
        CompletableFuture<PortraitClipCache.@Nullable Entry> running = new CompletableFuture<>();

        cache.load("running", () -> running);
        load(cache, "first");
        load(cache, "second");
        load(cache, "third");

        Assertions.assertEquals(BYTE_LIMIT, cache.getByteCount());
        Assertions.assertSame(running, cache.load("running", CompletableFuture::new));

        running.complete(createEntry("running", CLIP_BYTES));
        cache.trim();

        Assertions.assertEquals(BYTE_LIMIT, cache.getByteCount());
        assertKept(cache, "running");
        assertKept(cache, "third");
    }

    @Test
    void failed_load_starts_again() {
        PortraitClipCache cache = new PortraitClipCache(BYTE_LIMIT);

        cache.load("clip", () -> CompletableFuture.failedFuture(new IOException("clip")));

        Assertions.assertEquals(0, cache.getByteCount());
        Assertions.assertFalse(load(cache, "clip").isCompletedExceptionally());
        assertKept(cache, "clip");
    }
}
