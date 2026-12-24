package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.residency.MissAction;
import org.fogofwarlabs.sc4j.engine.client.render.residency.Residency;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPolicies;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPolicy;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadSettings;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedGraphics;
import org.fogofwarlabs.sc4j.scr.data.format.dat.ImagesDat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.SequencedMap;
import java.util.concurrent.locks.LockSupport;

/**
 * Shares the textures of the HD images across scenes: all resident after a load ({@link #startLoad}), else uploaded at their first use within a
 * budget that the images used least recently leave. The sheets of override anims have a budget of their own, also in a loaded set.
 * <p>
 * The images are prepared in the background and uploaded through an {@link UploadService}: the client's, shared with its other uploads, or one of
 * the set's own, which commits on the render thread only. A load covers the installed images and the images the mods add after them
 * ({@link ScrAddedGraphics}, as registered in the anims' resource provider when the load starts).
 */
public final class HdImageSet implements AutoCloseable {
    /**
     * The shift that converts mebibytes to bytes.
     */
    public static final int MEBIBYTE_SHIFT = 20;
    /**
     * The number of image IDs the set holds textures for: the WORD ID space of the installed images ({@link ImagesDat#IMAGE_COUNT}) and of the
     * images a mod adds after them ({@link ScrAddedGraphics}).
     */
    static final int IMAGE_ID_COUNT = ScrAddedGraphics.LAST_ID + 1;

    private static final @NotNull Logger LOGGER = Logger.of(HdImageSet.class);

    /**
     * The texture-memory budget of streamed images at the HD and HD2 qualities.
     */
    private static final long HD_TEXTURE_BUDGET = 1024L << MEBIBYTE_SHIFT;
    private static final long HD2_TEXTURE_BUDGET = 384L << MEBIBYTE_SHIFT;
    /**
     * The texture-memory budget of override sheets ({@link #acquireSheet}) at the HD and HD2 qualities.
     */
    private static final long HD_SHEET_BUDGET = 256L << MEBIBYTE_SHIFT;
    private static final long HD2_SHEET_BUDGET = 96L << MEBIBYTE_SHIFT;
    /**
     * The override sheets kept without textures after the frame of their last use, being prepared or evicted; the one used least recently is
     * dropped first.
     */
    private static final int MAXIMUM_IDLE_SHEETS = 16;
    /**
     * The failed override sheets kept, which are not prepared again; the one used least recently is dropped first.
     */
    private static final int MAXIMUM_FAILED_SHEETS = ResidencyPool.MAXIMUM_FAILURES;
    /**
     * The wait between two looks for prepared images while the render thread uploads a load.
     */
    private static final long LOAD_POLL_NANOSECONDS = 200_000;

    /**
     * What runs before an upload outside a frame, where no scene has a batch.
     */
    private static final @NotNull Runnable NO_BATCH = () -> {
    };

    /**
     * The names of the set's residency pools.
     */
    private static final @NotNull String IMAGE_POOL_NAME = "hd-images";
    private static final @NotNull String SHEET_POOL_NAME = "hd-override-sheets";


    private final @NotNull HdAnimations animations;
    private boolean lighting;

    private final @NotNull UploadService uploads;
    private final boolean ownsUploads;
    private final @NotNull Residency residency;

    /**
     * The images by ID, each at the lowest ID that shares its anim, {@code null} until used or loaded, and the pool that tracks them.
     */
    private final @Nullable HdImageEntry @NotNull [] images;
    private @NotNull ResidencyPool imagePool;
    /**
     * The override sheets, the one used least recently first, and the pool that tracks them.
     */
    private final @NotNull SequencedMap<SpriteSheet, HdImageEntry> sheets;
    private final @NotNull ResidencyPool sheetPool;

    /**
     * What an acquire of an image does when it is not resident.
     */
    private @NotNull MissAction missAction;

    /**
     * Whether the images are kept resident (a load was started): no eviction.
     */
    private boolean resident;
    private boolean loading;
    /**
     * The images a load covers, from id {@code 0}: the installed images and the added images registered when the load started.
     */
    private int loadImageCount;

    /**
     * The commit time of the upload service when the load started, and the commit time of the load.
     */
    private long loadStartNanoseconds;
    private long loadUploadNanoseconds;

    /**
     * Creates an {@link HdImageSet} instance without images that uploads through an upload service of its own on the render thread: at the
     * start of a frame, during a scene and in {@link #continueLoad(long)}.
     *
     * @param work       the scope the upload service's work scope is opened in
     * @param animations the anims of the quality and skin
     * @param lighting   whether the images are uploaded for the lit path
     * @param device     the graphics device of the render thread
     * @throws IllegalStateException if the scope is closed
     */
    public HdImageSet(@NotNull WorkScope work, @NotNull HdAnimations animations, boolean lighting, @NotNull GraphicsDevice device) {
        this(UploadService.open(device, work, UploadSettings.builder().setSharedContextUsed(false).build()), true, animations, lighting);
    }

    /**
     * Creates an {@link HdImageSet} instance without images that uploads through the client's upload service, whose frame commits the client
     * runs ({@link UploadService#commitOnRenderThread}).
     *
     * @param uploads    the upload service, not owned by the set
     * @param animations the anims of the quality and skin
     * @param lighting   whether the images are uploaded for the lit path
     */
    public HdImageSet(@NotNull UploadService uploads, @NotNull HdAnimations animations, boolean lighting) {
        this(uploads, false, animations, lighting);
    }

    private HdImageSet(@NotNull UploadService uploads, boolean ownsUploads, @NotNull HdAnimations animations, boolean lighting) {
        boolean full = animations.getQuality() == HdRenderAssets.Quality.HD;

        this.animations = animations;
        this.lighting   = lighting;

        this.uploads     = uploads;
        this.ownsUploads = ownsUploads;
        this.residency   = new Residency(uploads);

        this.missAction = MissAction.WAIT;

        this.images    = new HdImageEntry[IMAGE_ID_COUNT];
        this.imagePool = this.createImagePool(false);
        this.sheets    = new LinkedHashMap<>();
        this.sheetPool = this.residency.createPool(SHEET_POOL_NAME, ResidencyPolicies.budgeted(full ? HD_SHEET_BUDGET : HD2_SHEET_BUDGET, false));

        this.sheetPool.setMissAction(MissAction.DEFER);

        this.resident       = false;
        this.loading        = false;
        this.loadImageCount = ImagesDat.IMAGE_COUNT;

        this.loadStartNanoseconds  = 0L;
        this.loadUploadNanoseconds = 0L;
    }

    /**
     * @return the anims of the set
     */
    public @NotNull HdAnimations getAnimations() {
        return this.animations;
    }

    /**
     * @return the asset quality
     */
    public HdRenderAssets.@NotNull Quality getQuality() {
        return this.animations.getQuality();
    }

    /**
     * @return {@code true} if the images are uploaded for the lit path, {@code false} otherwise
     */
    public boolean isLighting() {
        return this.lighting;
    }

    /**
     * @return {@code true} if a load started by {@link #startLoad()} is still incomplete, {@code false} otherwise
     */
    public boolean isLoading() {
        return this.loading;
    }

    /**
     * @return {@code true} if every image has been loaded and stays resident, {@code false} otherwise
     */
    public boolean isLoaded() {
        return this.resident && !this.loading;
    }

    /**
     * @return the number of images the load covers: the installed images and the added images registered when it started
     */
    public int getLoadImageCount() {
        return this.loadImageCount;
    }

    /**
     * @return the load progress from {@code 0} to {@code 1}, {@code 0} when no load was started
     */
    public float getLoadProgress() {
        if (!this.resident) {
            return 0;
        }

        return this.loading ? this.imagePool.getProgress() : 1;
    }

    /**
     * @return the commit time of the upload service during the load, in nanoseconds
     */
    public long getLoadUploadNanoseconds() {
        return this.loadUploadNanoseconds;
    }

    /**
     * @return the number of images the load has passed
     */
    public int getLoadedImageCount() {
        return (int) (this.getLoadProgress() * this.loadImageCount);
    }

    /**
     * @return the anim texture bytes currently uploaded, override sheets included
     */
    public long getTextureBytes() {
        return this.residency.getResidentBytes();
    }

    /**
     * @param image the image ID
     * @return the frame placement of an image that has been read, or {@code null} before
     */
    @Nullable SpriteLayout findLayout(int image) {
        HdImageEntry entry = this.images[this.animations.getSharedImage(image)];

        return entry == null ? null : entry.findLayout();
    }

    /**
     * Sets whether the images are uploaded for the lit path. A change releases every image; a loaded set starts loading again and needs
     * {@link #continueLoad(long)} before drawing.
     *
     * @param lighting {@code true} for the lit path's layers
     */
    public void setLighting(boolean lighting) {
        if (lighting == this.lighting) {
            return;
        }

        boolean loaded = this.resident;

        this.lighting = lighting;

        this.releaseImages(loaded);
        this.releaseSheets();

        if (loaded) {
            this.startLoad();
        }
    }


    /**
     * Creates the pool of the images: every image resident from its start, or a budget that keeps the images of the current frame.
     *
     * @param resident {@code true} to keep every image resident, {@code false} for the budget
     * @return the created pool
     */
    private @NotNull ResidencyPool createImagePool(boolean resident) {
        long budget = this.getQuality() == HdRenderAssets.Quality.HD ? HD_TEXTURE_BUDGET : HD2_TEXTURE_BUDGET;
        ResidencyPolicy policy = resident ? ResidencyPolicies.residentAtOpen() : ResidencyPolicies.budgeted(budget, true);
        ResidencyPool pool = this.residency.createPool(IMAGE_POOL_NAME, policy);

        pool.setDefaultRoles(HdSheetRoles.getRoles(this.lighting));
        pool.setMissAction(this.missAction);

        return pool;
    }

    /**
     * Releases every image, cancels their uploads and opens the pool of the images again.
     *
     * @param resident {@code true} to keep the images resident from now on, {@code false} for the budget
     */
    private void releaseImages(boolean resident) {
        this.imagePool.close();

        Arrays.fill(this.images, null);

        this.loading   = false;
        this.resident  = resident;
        this.imagePool = this.createImagePool(resident);
    }

    /**
     * Starts loading every image: the installed images and the images the mods added to the anims' resource provider so far
     * ({@link ScrAddedGraphics}); afterwards the images stay resident. A loaded set loads only the images added since.
     * <p>
     * The images are read at once, before the first {@link #continueLoad(long)}.
     */
    public void startLoad() {
        if (!this.resident) {
            this.releaseImages(true);
        }

        if (!this.loading) {
            this.loadStartNanoseconds  = this.uploads.getStatistics().getCommitNanoseconds();
            this.loadUploadNanoseconds = 0;
        }

        this.loadImageCount = ImagesDat.IMAGE_COUNT + this.animations.getResources().getAddedGraphics().getImages().size();

        for (int image = 0; image < this.loadImageCount; image++) {
            // An image sharing a lower image's anim loads with that image.
            if (this.animations.getSharedImage(image) == image) {
                this.getEntry(image);
            }
        }

        this.loading = this.imagePool.getPendingCount() > 0;
    }

    /**
     * Advances the load started by {@link #startLoad()}. Call it outside a scene on the render thread. While the upload service has a commit
     * thread, it only takes in the images that thread uploaded; else it uploads prepared images here.
     *
     * @param budgetNanoseconds the upload time after which the call returns
     * @return the load progress from {@code 0} to {@code 1} ({@code 1} when complete or when no load was started)
     */
    public float continueLoad(long budgetNanoseconds) {
        if (!this.loading) {
            return 1;
        }

        long deadline = System.nanoTime() + budgetNanoseconds;
        long remaining = budgetNanoseconds;

        while (!this.uploads.commitOnRenderThread(remaining) && !this.uploads.hasCommitThread()) {
            LockSupport.parkNanos(LOAD_POLL_NANOSECONDS);

            remaining = deadline - System.nanoTime();

            if (remaining <= 0) {
                break;
            }
        }

        this.residency.beginFrame();

        this.loadUploadNanoseconds = this.uploads.getStatistics().getCommitNanoseconds() - this.loadStartNanoseconds;

        if (this.imagePool.getPendingCount() == 0) {
            this.loading = false;

            this.logLoadFailures();
        }

        return this.getLoadProgress();
    }

    private void logLoadFailures() {
        for (int image = 0; image < this.loadImageCount; image++) {
            HdImageEntry entry = this.images[image];
            IOException failure = entry == null ? null : entry.findFailure();

            if (failure != null) {
                LOGGER.warning("HD image {0} is unavailable: {1}", image, failure.getMessage());
            }
        }
    }

    /**
     * Stops a running load and releases every image; the set is empty and not resident again.
     */
    public void cancelLoad() {
        this.releaseImages(false);
        this.releaseSheets();

        this.loadUploadNanoseconds = 0;
    }

    /**
     * Begins a frame of a scene that draws the images.
     *
     * @param streaming    {@code true} to skip an image that is not uploaded yet or past the frame's upload time, {@code false} to wait for it
     * @param beforeUpload runs before an upload or an eviction during the frame (the scene flushes its batch)
     */
    void beginFrame(boolean streaming, @NotNull Runnable beforeUpload) {
        this.missAction = streaming ? MissAction.DEFER : MissAction.WAIT;

        this.imagePool.setMissAction(this.missAction);
        this.imagePool.setBeforeCommit(beforeUpload);
        this.sheetPool.setBeforeCommit(beforeUpload);

        if (this.ownsUploads) {
            this.uploads.commitOnRenderThread(streaming ? this.uploads.getSettings().getFrameCommitBudget().toNanos() : Long.MAX_VALUE);
        }

        this.residency.beginFrame();
    }

    /**
     * Ends the frame after its last draw.
     */
    void endFrame() {
        this.residency.endFrame();
        this.dropIdleSheets();

        this.imagePool.setBeforeCommit(NO_BATCH);
        this.sheetPool.setBeforeCommit(NO_BATCH);
    }

    /**
     * Returns the textures of an image for the set's path, uploading them if needed. During a load, the call waits for the image also while
     * streaming.
     *
     * @param image the image ID
     * @return the textures, or {@code null} while a streamed image is not ready
     * @throws IOException if the image has no HD anim or cannot be prepared
     */
    @Nullable HdImageTextures acquire(int image) throws IOException {
        return this.acquire(image, this.lighting);
    }

    /**
     * Returns an image's diffuse-layer textures ({@link #acquire(int)}), which a lit set uploads beside the image's lit layers.
     *
     * @param image the image ID
     * @return the textures, or {@code null} while a streamed image is not ready
     * @throws IOException if the image has no HD anim or cannot be prepared
     */
    @Nullable HdImageTextures acquireDiffuse(int image) throws IOException {
        return this.acquire(image, false);
    }

    private @Nullable HdImageTextures acquire(int image, boolean lighting) throws IOException {
        if (image < 0 || image >= IMAGE_ID_COUNT) {
            throw Exceptions.newIOException("Invalid image identifier: {0}", image);
        }

        HdImageEntry entry = this.getEntry(this.animations.getSharedImage(image));
        HdImageTextures textures = entry.acquire(lighting, this.loading ? MissAction.WAIT : this.missAction);
        IOException failure = textures == null ? entry.findFailure() : null;

        if (failure != null) {
            throw Exceptions.newIOException(failure, "HD image {0} is unavailable: {1}", image, failure.getMessage());
        }

        return textures;
    }

    private @NotNull HdImageEntry getEntry(int image) {
        HdImageEntry entry = this.images[image];

        if (entry == null) {
            entry              = new HdImageEntry(this.imagePool, HdSheetSource.ofImage(this.animations, image));
            this.images[image] = entry;
        }

        return entry;
    }

    /**
     * Returns the textures of an override sheet, uploading them once the sheet is prepared; the call never waits. Past the override budget, the
     * sheets used least recently release their textures, also in a loaded set. A sheet that cannot be prepared is logged once and gives no
     * textures.
     *
     * @param sheet the sprite sheet of an override anim
     * @return the textures, or {@code null} while the sheet is not prepared or uploaded yet, or when its preparation failed
     */
    @Nullable HdImageTextures acquireSheet(@NotNull SpriteSheet sheet) {
        HdImageEntry entry = this.sheets.get(sheet);

        if (entry == null) {
            entry = new HdImageEntry(this.sheetPool, HdSheetSource.ofSheet(sheet));
        }

        this.sheets.putLast(sheet, entry);

        HdImageTextures textures = entry.acquire(this.lighting, this.sheetPool.getMissAction());
        IOException failure = textures == null ? entry.takeFailure() : null;

        if (failure != null) {
            LOGGER.warning("An HD override sheet is unavailable: {0}", failure.getMessage());
        }

        return textures;
    }

    /**
     * Releases the textures of every override sheet.
     */
    void releaseSheets() {
        for (HdImageEntry entry : this.sheets.values()) {
            entry.close();
        }

        this.sheets.clear();
    }

    /**
     * Drops the failed override sheets except the {@link #MAXIMUM_FAILED_SHEETS} used last, and the others that hold no textures and were not used
     * in the current frame except the {@link #MAXIMUM_IDLE_SHEETS} used last.
     */
    private void dropIdleSheets() {
        Iterator<HdImageEntry> newestFirst = this.sheets.sequencedValues().reversed().iterator();
        int failedCount = 0;
        int idleCount = 0;

        while (newestFirst.hasNext()) {
            HdImageEntry entry = newestFirst.next();
            boolean dropped = false;

            if (entry.findFailure() != null) {
                dropped = ++failedCount > MAXIMUM_FAILED_SHEETS;
            } else if (!entry.isResident() && entry.getLastUsedFrame() != this.residency.getFrame()) {
                dropped = ++idleCount > MAXIMUM_IDLE_SHEETS;
            }

            if (dropped) {
                newestFirst.remove();
                entry.close();
            }
        }
    }


    /**
     * Cancels the uploads and releases the textures, and closes the upload service if the set owns it, which waits for the running preparations.
     */
    @Override
    public void close() {
        this.residency.close();

        if (this.ownsUploads) {
            this.uploads.close();
        }
    }
}
