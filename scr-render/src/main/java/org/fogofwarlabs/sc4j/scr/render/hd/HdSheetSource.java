package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.residency.SheetSource;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Loads the sprite sheet of an HD image or of an override anim with the layers the paths draw ({@link HdSheetRoles#addUnlitLayer}), and
 * remembers why it has none.
 */
final class HdSheetSource implements SheetSource {
    /**
     * Creates an {@link HdSheetSource} instance of an image's anim, read in the context that reads its layers.
     *
     * @param animations the anims of the quality and skin
     * @param image      the image ID
     * @return the created {@link HdSheetSource} instance
     */
    static @NotNull HdSheetSource ofImage(@NotNull HdAnimations animations, int image) {
        return new HdSheetSource(context -> {
            SpriteSheet sheet = animations.loadSheet(image, context);

            if (sheet == null) {
                throw Exceptions.newIOException("Image {0} has no HD anim.", image);
            }

            return sheet;
        });
    }

    /**
     * Creates an {@link HdSheetSource} instance of an override anim's sheet.
     *
     * @param sheet the sprite sheet
     * @return the created {@link HdSheetSource} instance
     */
    static @NotNull HdSheetSource ofSheet(@NotNull SpriteSheet sheet) {
        return new HdSheetSource(SheetSource.of(sheet));
    }


    private final @NotNull SheetSource source;

    private volatile @Nullable IOException failure;

    private HdSheetSource(@NotNull SheetSource source) {
        this.source = source;

        this.failure = null;
    }

    /**
     * @return the failure of the load, or {@code null} if the sheet has not failed to load
     */
    @Nullable IOException findFailure() {
        return this.failure;
    }


    /**
     * Loads the sheet on a preparation thread.
     *
     * @param context the context of the preparation, which then reads the sheet's layers
     * @return the sheet
     * @throws IOException if the image has no HD anim, the sheet cannot be read or has no diffuse layer
     */
    @Override
    public @NotNull SpriteSheet loadSheet(@NotNull ContentReadContext context) throws IOException {
        try {
            return HdSheetRoles.addUnlitLayer(this.source.loadSheet(context));
        } catch (IOException exception) {
            this.failure = exception;

            throw exception;
        }
    }
}
