package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.residency.MissAction;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextureOptions;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds one HD image or override anim in a residency pool, with its textures as the forward and the lit path draw them. The textures are
 * uploaded with linear sampling at level {@code 0} only.
 */
final class HdImageEntry {
    private static final @NotNull SheetTextureOptions TEXTURE_OPTIONS = SheetTextureOptions.of(TextureSampling.LINEAR).withMaximumLevels(1);

    private final @NotNull ResidencyPool pool;
    private final @NotNull HdSheetSource source;
    private final @NotNull ResidentSheet sheet;

    /**
     * The resident textures that {@link #forwardTextures} and {@link #litTextures} were made of.
     */
    private @Nullable SheetTextures residentTextures;
    private @Nullable HdImageTextures forwardTextures;
    private @Nullable HdImageTextures litTextures;

    private boolean failureTaken;

    /**
     * Creates an {@link HdImageEntry} instance that the pool tracks.
     *
     * @param pool   the pool
     * @param source the source of the image's sheet
     */
    HdImageEntry(@NotNull ResidencyPool pool, @NotNull HdSheetSource source) {
        this.pool   = pool;
        this.source = source;
        this.sheet  = pool.trackSheet(source, TEXTURE_OPTIONS);

        this.residentTextures = null;
        this.forwardTextures  = null;
        this.litTextures      = null;

        this.failureTaken = false;
    }

    /**
     * @return the frame placement of the image, or {@code null} until its anim has been read
     */
    @Nullable SpriteLayout findLayout() {
        return this.sheet.findLayout();
    }

    /**
     * @return {@code true} if a texture of the image is resident, {@code false} otherwise
     */
    boolean isResident() {
        return this.sheet.isResident();
    }

    /**
     * @return the residency frame of the last acquire, {@code -1} before the first
     */
    long getLastUsedFrame() {
        return this.sheet.getLastUsedFrame();
    }

    /**
     * @return why the image has no textures, or {@code null} if its load and its last upload did not fail
     */
    @Nullable IOException findFailure() {
        IOException failure = this.source.findFailure();

        return failure != null ? failure : this.pool.findFailure(this.sheet);
    }

    /**
     * Takes the failure of the image ({@link #findFailure}) for a report: the first call that finds one gives it, later calls give none.
     *
     * @return the failure, or {@code null} if the image has not failed or its failure was taken
     */
    @Nullable IOException takeFailure() {
        IOException failure = this.failureTaken ? null : this.findFailure();

        this.failureTaken |= failure != null;

        return failure;
    }


    /**
     * Returns the textures of a path, uploading the missing ones. An image whose load failed is not loaded again.
     *
     * @param lighting {@code true} for the lit path's textures, {@code false} for the forward path's
     * @param action   whether the call waits for the upload
     * @return the textures, or {@code null} while they are not resident or when the image failed ({@link #findFailure})
     */
    @Nullable HdImageTextures acquire(boolean lighting, @NotNull MissAction action) {
        SheetTextures found = this.source.findFailure() == null ? this.sheet.acquire(HdSheetRoles.getRoles(lighting), action) : null;

        if (found == null) {
            return null;
        }

        if (found != this.residentTextures) {
            this.residentTextures = found;
            this.forwardTextures  = null;
            this.litTextures      = null;
        }

        HdImageTextures textures = lighting ? this.litTextures : this.forwardTextures;

        if (textures == null) {
            textures = new HdImageTextures(found, lighting);

            if (lighting) {
                this.litTextures = textures;
            } else {
                this.forwardTextures = textures;
            }
        }

        return textures;
    }

    /**
     * Stops tracking the image, cancels its upload and releases its textures.
     */
    void close() {
        this.sheet.close();
    }
}
