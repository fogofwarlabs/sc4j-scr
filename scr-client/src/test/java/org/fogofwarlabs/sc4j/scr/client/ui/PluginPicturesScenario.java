package org.fogofwarlabs.sc4j.scr.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadSettings;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceType;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Runs {@link PluginPictures} on a device without a window. No picture is loaded by a key.
 */
public final class PluginPicturesScenario implements AutoCloseable {
    /**
     * Refuses every load.
     */
    private static final class NoResources implements ResourceProvider {
        @Override
        public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) {
            throw Exceptions.newUnsupportedOperationException("The resource {0} is not loaded by a test.", key);
        }
    }


    private final @NotNull UploadService uploads;
    private final @NotNull PluginPictures pictures;

    /**
     * Creates a {@link PluginPicturesScenario} instance.
     *
     * @param canvas the canvas that draws the textures
     * @param device the device of the textures
     */
    public PluginPicturesScenario(@NotNull Canvas canvas, @NotNull GraphicsDevice device) {
        this.uploads  = UploadService.open(device, TestWorkUtils.getScope(), UploadSettings.createDefault());
        this.pictures = new PluginPictures(canvas, new NoResources(), this.uploads);
    }

    /**
     * @return the pictures
     */
    public @NotNull PluginPictures getPictures() {
        return this.pictures;
    }

    @Override
    public void close() {
        this.pictures.close();
        this.uploads.close();
    }
}
