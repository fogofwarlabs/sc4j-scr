package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.engine.client.render.SampledTexture;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.fogofwarlabs.sc4j.engine.resource.graphics.FrameValues;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.ScrFrameProperties;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.ScrLayerRoles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the resident textures of one HD image as a path draws them: diffuse (bright in the lit path), team colour and, for the lit path,
 * emissive, normal, specular and AO/depth, with the frame placement of its anim. The textures belong to the image's residency pool.
 */
final class HdImageTextures {
    /**
     * The frame placement of the image's anim.
     */
    final @NotNull SpriteLayout layout;
    /**
     * The flags of the frames.
     */
    final @NotNull FrameValues<Integer> frameFlags;

    /**
     * The sprite texture: the diffuse layer, or in the lit path the bright layer where the anim has one.
     */
    final @NotNull SampledTexture spriteTexture;
    /**
     * The team colour mask texture, or {@code null} when the anim has none.
     */
    final @Nullable SampledTexture teamColorTexture;
    /**
     * The emissive, normal, specular and AO/depth textures of the lit path ({@code null} for an absent layer), the same array for every draw of the
     * image.
     */
    final @Nullable SampledTexture @NotNull [] lightingTextures;
    /**
     * The texture of lit-path frames without lighting data: the diffuse layer, or {@code null} when every frame has lighting data.
     */
    final @Nullable SampledTexture unlitTexture;
    /**
     * Whether the bright, normal, specular and AO/depth layers are all present.
     */
    final boolean lightingData;

    /**
     * The atlas width in scale-{@code 4} frame units.
     */
    final float atlasWidth;
    /**
     * The atlas height in scale-{@code 4} frame units.
     */
    final float atlasHeight;

    /**
     * Creates an {@link HdImageTextures} instance over the resident textures of a path's roles ({@link HdSheetRoles#getRoles}).
     *
     * @param textures the resident textures
     * @param lighting {@code true} for the lit path, {@code false} for the forward path
     */
    HdImageTextures(@NotNull SheetTextures textures, boolean lighting) {
        SampledTexture bright = lighting ? textures.findTexture(ScrLayerRoles.BRIGHT) : null;
        SampledTexture diffuse = textures.findTexture(lighting ? HdSheetRoles.UNLIT : LayerRoles.COLOR);

        this.layout     = textures.getLayout();
        this.frameFlags = this.layout.getValues(ScrFrameProperties.FLAGS);

        this.lightingTextures = new SampledTexture[HdSheetRoles.LIGHTING_LAYERS.length];

        for (int layer = 0; layer < this.lightingTextures.length; layer++) {
            this.lightingTextures[layer] = lighting ? textures.findTexture(HdSheetRoles.LIGHTING_LAYERS[layer]) : null;
        }

        this.spriteTexture    = bright != null ? bright : textures.getTexture(lighting ? HdSheetRoles.UNLIT : LayerRoles.COLOR);
        this.teamColorTexture = textures.findTexture(LayerRoles.TEAM_MASK);
        this.unlitTexture     = diffuse;
        this.lightingData     = bright != null &&
                                this.lightingTextures[HdSheetRoles.LIGHTING_NORMAL] != null &&
                                this.lightingTextures[HdSheetRoles.LIGHTING_SPECULAR] != null &&
                                this.lightingTextures[HdSheetRoles.LIGHTING_AO_DEPTH] != null;

        this.atlasWidth  = this.layout.getAtlasWidth();
        this.atlasHeight = this.layout.getAtlasHeight();
    }
}
