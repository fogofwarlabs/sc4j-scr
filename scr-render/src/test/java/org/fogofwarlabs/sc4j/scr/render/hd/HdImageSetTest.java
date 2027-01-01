package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.LogSink;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadSettings;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.dat.ImagesDat;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.ScrLayerRoles;
import org.fogofwarlabs.sc4j.scr.render.HiddenContextScenario;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests that {@link HdImageSet} keeps streamed lit and diffuse textures within the texture budget, keeps every image after a load, uploads an
 * override sheet without waiting, reports a failed one once, and releases its textures when the path changes, a load is cancelled and it closes.
 */
@RequiresInstallation
final class HdImageSetTest {
    /**
     * The system property that enables the GPU checks and the message of a skipped check.
     */
    private static final @NotNull String RENDER_SMOKE_PROPERTY = "sc4j.render.smoke";
    private static final @NotNull String RENDER_SMOKE_MESSAGE = "Pass -Psc4j.render.smoke=true to run the GPU check.";
    /**
     * The width and height of the hidden window in pixels.
     */
    private static final int SIZE = 64;
    /**
     * The texture budget of streamed HD2 images in megabytes, and the shift that converts megabytes to bytes.
     */
    private static final long HD2_TEXTURE_BUDGET_MEGABYTES = 384L;
    private static final int MEGABYTE_SHIFT = 20;

    private static final int MARINE_IMAGE = 239;
    private static final long WAIT_MILLISECONDS = 10_000;
    private static final long LOAD_WAIT_MILLISECONDS = 120_000;
    private static final long LOAD_BUDGET_NANOSECONDS = 16_000_000L;

    /**
     * The override sheets of a check, more than the set keeps without textures, and the number it keeps.
     */
    private static final int SHEET_COUNT = 20;
    private static final int KEPT_SHEET_COUNT = 16;
    /**
     * The frames drawn after every override sheet failed.
     */
    private static final int SETTLED_FRAMES = 3;

    private static final @NotNull Runnable NO_BATCH = () -> {
    };

    /**
     * Holds the zero blocks of one level, whose reads wait until a latch opens.
     */
    private static final class HeldContent implements ByteContent {
        private final @NotNull CountDownLatch readable;

        private HeldContent(@NotNull CountDownLatch readable) {
            this.readable = readable;
        }

        /**
         * @return the number of bytes
         */
        @Override
        public long getByteSize() {
            return HdImageEntryTest.LEVEL_BYTES;
        }

        /**
         * Finds the resident bytes, which a reader takes without a copy.
         *
         * @return {@code null}, the bytes are given at each read
         */
        @Override
        public @Nullable MemorySegment findSegment() {
            return null;
        }


        /**
         * Reads the bytes into a segment.
         *
         * @param context     the context of the read
         * @param destination receives the bytes from its start
         * @throws IOException if the wait for the latch is interrupted
         */
        @Override
        public void readInto(@NotNull ContentReadContext context, @NotNull MemorySegment destination) throws IOException {
            try {
                this.readable.await();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();

                throw Exceptions.newIOException(exception, "The read was interrupted.");
            }

            destination.asSlice(0, HdImageEntryTest.LEVEL_BYTES).fill((byte) 0);
        }
    }

    private static @NotNull UploadService openUploads() {
        return UploadService.open(new ImageGraphicsDevice(1, 1), TestWorkUtils.getScope(), UploadSettings.createDefault());
    }

    private static @NotNull HdImageSet createSet(@NotNull CascStorage storage, @NotNull UploadService uploads) throws IOException {
        return new HdImageSet(uploads, HdAnimations.load(ScrResourceProvider.borrow(storage), HdRenderAssets.Quality.HD2, null), true);
    }

    /**
     * Draws a frame of override sheets that are not resident.
     */
    private static void drawSheets(@NotNull HdImageSet images, @NotNull List<@NotNull SpriteSheet> sheets) {
        images.beginFrame(NO_BATCH);

        for (SpriteSheet sheet : sheets) {
            Assertions.assertNull(images.acquireSheet(sheet));
        }

        images.endFrame();
    }

    /**
     * Draws frames of one image until it is uploaded, in the last frame its lit or forward textures and then its diffuse layer.
     *
     * @param images       the images
     * @param image        the image id
     * @param beforeUpload runs before an upload during a frame
     * @return the textures of the image
     * @throws IOException if the image has no HD anim
     */
    private static @NotNull HdImageTextures drawImage(@NotNull HdImageSet images, int image, @NotNull Runnable beforeUpload) throws IOException {
        long deadline = System.currentTimeMillis() + WAIT_MILLISECONDS;

        while (true) {
            images.beginFrame(beforeUpload);

            try {
                HdImageTextures textures = images.acquire(image);

                if (textures != null && images.acquireDiffuse(image) != null) {
                    return textures;
                }
            } finally {
                images.endFrame();
            }

            Assertions.assertTrue(System.currentTimeMillis() < deadline, "the image is not uploaded in time");
            Thread.yield();
        }
    }

    private static void finishLoad(@NotNull HdImageSet images) {
        long deadline = System.currentTimeMillis() + LOAD_WAIT_MILLISECONDS;

        while (images.isLoading()) {
            Assertions.assertTrue(System.currentTimeMillis() < deadline, "the images are not loaded in time");

            images.continueLoad(LOAD_BUDGET_NANOSECONDS);
        }

        Assertions.assertTrue(images.isLoaded());
        Assertions.assertEquals(1, images.getLoadProgress());
    }

    private static void failUpload() {
        Assertions.fail("A loaded set uploads nothing during a frame.");
    }

    @Test
    void streamed_lit_and_diffuse_textures_stay_within_the_texture_budget() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        HiddenContextScenario.run(SIZE, SIZE, "HD texture budget verification", device -> {
            try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
                 HdImageSet images = new HdImageSet(TestWorkUtils.getScope(),
                                                    HdAnimations.load(ScrResourceProvider.borrow(storage), HdRenderAssets.Quality.HD2, null),
                                                    true, device)) {
                long budget = HD2_TEXTURE_BUDGET_MEGABYTES << MEGABYTE_SHIFT;
                long largestResidentBytes = 0;

                // One image per frame, its lit layers and then its diffuse layer: textures of older frames make room for the new ones.
                for (int image = 0; image < ImagesDat.IMAGE_COUNT; image++) {
                    try {
                        drawImage(images, image, NO_BATCH);
                    } catch (IOException exception) {
                        // An image without an HD anim uploads nothing.
                        continue;
                    }

                    long residentBytes = images.getTextureBytes();

                    largestResidentBytes = Math.max(largestResidentBytes, residentBytes);
                    Assertions.assertTrue(residentBytes <= budget, "image " + image + ": " + (residentBytes >> MEGABYTE_SHIFT) + " MB resident");
                }

                Assertions.assertTrue(largestResidentBytes > budget / 2,
                                      "the images fill the budget: " + (largestResidentBytes >> MEGABYTE_SHIFT) + " MB");
            }
        });
    }

    @Test
    void images_and_override_sheets_should_be_released_when_the_path_changes_and_at_the_close() throws IOException, InterruptedException {
        ImageGraphicsDevice device = new ImageGraphicsDevice(1, 1);
        AtomicInteger flushes = new AtomicInteger();

        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             ContentReadContext context = ContentReadContext.open()) {
            HdAnimations animations = HdAnimations.load(ScrResourceProvider.borrow(storage), HdRenderAssets.Quality.HD2, null);
            SpriteSheet override = animations.loadSheet(MARINE_IMAGE, context);

            Assertions.assertNotNull(override);

            try (HdImageSet images = new HdImageSet(TestWorkUtils.getScope(), animations, false, device)) {
                Assertions.assertNull(images.findLayout(MARINE_IMAGE));

                HdImageTextures forward = drawImage(images, MARINE_IMAGE, flushes::incrementAndGet);
                int uploadFlushes = flushes.get();

                images.beginFrame(flushes::incrementAndGet);

                Assertions.assertSame(forward, images.acquire(MARINE_IMAGE));
                Assertions.assertEquals(uploadFlushes, flushes.get(), "a resident image uploads nothing");
                Assertions.assertSame(forward.layout, images.findLayout(MARINE_IMAGE));

                HdImageTextures drawn = images.acquireSheet(override);
                long deadline = System.currentTimeMillis() + WAIT_MILLISECONDS;

                images.endFrame();

                while (drawn == null) {
                    Assertions.assertTrue(System.currentTimeMillis() < deadline, "the override sheet is not uploaded in time");
                    Thread.sleep(1);

                    images.beginFrame(flushes::incrementAndGet);
                    drawn = images.acquireSheet(override);
                    images.endFrame();
                }

                Assertions.assertEquals(images.getTextureBytes(), device.getMemory().getTextureBytes());
                Assertions.assertTrue(images.getTextureBytes() > 0);

                images.setLighting(true);

                Assertions.assertEquals(0, device.getMemory().getTextureBytes(), "the other path's textures are released");

                Assertions.assertTrue(drawImage(images, MARINE_IMAGE, NO_BATCH).lightingData);
            }

            Assertions.assertEquals(0, device.getMemory().getTextureBytes(), "a closed set holds no textures");
        }
    }

    @Test
    void load_should_keep_every_image_until_it_is_cancelled_and_start_again_for_the_other_path() throws IOException {
        BlockTextureDevice device = new BlockTextureDevice();

        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute())) {
            HdAnimations animations = HdAnimations.load(ScrResourceProvider.borrow(storage), HdRenderAssets.Quality.HD2, null);

            try (HdImageSet images = new HdImageSet(TestWorkUtils.getScope(), animations, false, device.getDevice())) {
                Assertions.assertEquals(1, images.continueLoad(LOAD_BUDGET_NANOSECONDS), "no load was started");

                images.startLoad();

                Assertions.assertTrue(images.isLoading());
                Assertions.assertFalse(images.isLoaded());

                finishLoad(images);

                long forwardBytes = images.getTextureBytes();

                Assertions.assertEquals(ImagesDat.IMAGE_COUNT, images.getLoadedImageCount());
                Assertions.assertTrue(forwardBytes > 0);
                Assertions.assertEquals(forwardBytes, device.getTextureBytes());

                images.beginFrame(HdImageSetTest::failUpload);

                Assertions.assertNotNull(images.acquire(MARINE_IMAGE), "a loaded image is resident");

                images.endFrame();
                images.startLoad();

                Assertions.assertTrue(images.isLoaded(), "a loaded set has nothing left to load");

                images.setLighting(true);

                Assertions.assertTrue(images.isLoading());
                Assertions.assertEquals(0, device.getTextureBytes(), "the other path's textures are released");

                finishLoad(images);

                images.beginFrame(HdImageSetTest::failUpload);

                HdImageTextures lit = images.acquire(MARINE_IMAGE);

                images.endFrame();

                Assertions.assertNotNull(lit);
                Assertions.assertTrue(lit.lightingData);
                Assertions.assertTrue(images.getTextureBytes() > forwardBytes);

                images.setLighting(false);

                while (images.getTextureBytes() == 0) {
                    images.continueLoad(LOAD_BUDGET_NANOSECONDS);
                }

                images.cancelLoad();

                Assertions.assertFalse(images.isLoading());
                Assertions.assertFalse(images.isLoaded());
                Assertions.assertEquals(0, images.getLoadProgress());
                Assertions.assertEquals(0, images.getTextureBytes());
                Assertions.assertEquals(0, device.getTextureBytes(), "a cancelled load holds no textures");

                drawImage(images, MARINE_IMAGE, NO_BATCH);

                Assertions.assertTrue(images.getTextureBytes() > 0, "the set uploads a drawn image after a cancelled load");
            }
        }

        Assertions.assertEquals(0, device.getTextureBytes(), "a closed set holds no textures");
    }

    @Test
    void failed_override_sheets_should_be_prepared_and_logged_once_while_they_are_drawn() throws IOException, InterruptedException {
        AtomicInteger warnings = new AtomicInteger();
        LogSink sink = (level, line) -> {
            if (line.contains("override sheet")) {
                warnings.incrementAndGet();
            }
        };
        List<SpriteSheet> sheets = new ArrayList<>();

        for (int index = 0; index < SHEET_COUNT; index++) {
            sheets.add(HdImageEntryTest.createSheet(0, ScrLayerRoles.BRIGHT, LayerRoles.TEAM_MASK));
        }

        Logging.addSink(sink);

        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             UploadService uploads = openUploads();
             HdImageSet images = createSet(storage, uploads)) {
            long deadline = System.currentTimeMillis() + WAIT_MILLISECONDS;

            while (uploads.getStatistics().getFailedCount() < SHEET_COUNT) {
                Assertions.assertTrue(System.currentTimeMillis() < deadline, "the override sheets have not failed in time");
                Thread.sleep(1);

                drawSheets(images, sheets);
            }

            for (int frame = 0; frame < SETTLED_FRAMES; frame++) {
                drawSheets(images, sheets);
            }

            Assertions.assertTrue(uploads.isIdle());
            Assertions.assertEquals(SHEET_COUNT, uploads.getStatistics().getFailedCount(), "a failed sheet is not prepared again");
            Assertions.assertEquals(SHEET_COUNT, warnings.get(), "each failed sheet is logged once");
        } finally {
            Logging.removeSink(sink);
        }
    }

    @Test
    void override_sheets_that_are_not_drawn_should_be_cancelled_past_the_kept_ones() throws IOException, InterruptedException {
        CountDownLatch readable = new CountDownLatch(1);
        List<SpriteSheet> sheets = new ArrayList<>();

        for (int index = 0; index < SHEET_COUNT; index++) {
            sheets.add(HdImageEntryTest.createSheet(new HeldContent(readable), 0, LayerRoles.COLOR));
        }

        try (CascStorage storage = CascStorage.open(LocalFolder.of(ExternalInput.INSTALLATION.getPath()), TestWorkUtils.getCompute());
             UploadService uploads = openUploads();
             HdImageSet images = createSet(storage, uploads)) {
            try {
                drawSheets(images, sheets);
                drawSheets(images, List.of());
            } finally {
                readable.countDown();
            }

            long deadline = System.currentTimeMillis() + WAIT_MILLISECONDS;

            while (!uploads.commitOnRenderThread(Long.MAX_VALUE)) {
                Assertions.assertTrue(System.currentTimeMillis() < deadline, "the override sheets are not uploaded in time");
                Thread.sleep(1);
            }

            Assertions.assertEquals(KEPT_SHEET_COUNT, uploads.getStatistics().getCommittedCount());
        }
    }
}
