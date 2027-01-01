package org.fogofwarlabs.sc4j.scr.client.ui;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.residency.Residency;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPolicies;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.jetbrains.annotations.NotNull;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Provides the textures of the pictures that the plugins of a game draw, through a {@link PictureRenderer}. A texture is uploaded at the first use of
 * its picture. Textures that the current frame does not use are released when the textures exceed {@value #TEXTURE_BYTES} bytes; their pictures
 * are uploaded again at their next use. A picture is drawn as its colour layer: a team colour mask has no effect.
 */
public final class PluginPictures implements AutoCloseable {
    private static final @NotNull String POOL_NAME = "plugin pictures";
    private static final long TEXTURE_BYTES = 128L << 20;

    private final @NotNull Residency residency;
    private final @NotNull PictureRenderer renderer;

    /**
     * The colour layers of the pictures with a team colour mask, as pictures without one.
     */
    private final @NotNull Map<@NotNull Picture, @NotNull Picture> unmaskedPictures;

    /**
     * Creates a {@link PluginPictures} instance without textures.
     *
     * @param canvas    the canvas that draws the textures
     * @param resources the resources of the client
     * @param uploads   the upload service of the canvas's device
     */
    public PluginPictures(@NotNull Canvas canvas, @NotNull ResourceProvider resources, @NotNull UploadService uploads) {
        this.residency = new Residency(uploads);

        ResidencyPool pool = this.residency.createPool(POOL_NAME, ResidencyPolicies.budgeted(TEXTURE_BYTES, true));

        this.renderer = new PictureRenderer(canvas, resources, pool, TextureSampling.PICTURE);

        this.unmaskedPictures = new IdentityHashMap<>();
    }

    /**
     * Returns the texture of a picture, uploading it if it is not on the device.
     *
     * @param picture the picture
     * @return the texture, valid until the next call of {@link #beginFrame()}
     */
    public @NotNull Texture getTexture(@NotNull Picture picture) {
        Picture drawn = picture.findTeamMask() == null
                        ? picture
                        : this.unmaskedPictures.computeIfAbsent(picture, masked -> new Picture(masked.getColor()));

        return this.renderer.getTexture(drawn, PictureRenderer.NO_TEAM_COLOR);
    }

    /**
     * Ends the previous frame and begins the next one. The textures used from this call on are kept until the next call.
     */
    public void beginFrame() {
        this.residency.endFrame();
        this.residency.beginFrame();
    }

    /**
     * Disposes resources: releases every texture.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.renderer::close,
                this.residency::close
        );

        this.unmaskedPictures.clear();
    }
}
