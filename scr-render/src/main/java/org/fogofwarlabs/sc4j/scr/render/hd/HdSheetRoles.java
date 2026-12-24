package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.FrameValues;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleKind;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleSet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SheetLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.ScrFrameProperties;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.ScrLayerRoles;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Declares the layer roles the HD images are drawn with. The forward path draws the diffuse and team colour layers. The lit path draws the
 * bright layer with the team colour and the {@link #LIGHTING_LAYERS}, and the {@link #UNLIT} layer where lighting data is missing.
 */
final class HdSheetRoles {
    /**
     * The diffuse layer of the lit path, which only the sheets that need it have ({@link #addUnlitLayer}).
     */
    static final @NotNull LayerRole UNLIT = new LayerRole("unlit", RoleKind.COLOR);

    /**
     * The emissive, normal, specular and AO/depth layer roles of the lit path.
     */
    static final @NotNull LayerRole @NotNull [] LIGHTING_LAYERS = {
            ScrLayerRoles.EMISSIVE, ScrLayerRoles.NORMAL, ScrLayerRoles.SPECULAR, ScrLayerRoles.AO_DEPTH
    };
    /**
     * The positions of the normal, specular and AO/depth layers in {@link #LIGHTING_LAYERS}.
     */
    static final int LIGHTING_NORMAL = 1;
    static final int LIGHTING_SPECULAR = 2;
    static final int LIGHTING_AO_DEPTH = 3;

    /**
     * The roles each path uploads.
     */
    private static final @NotNull RoleSet FORWARD_ROLES = RoleSet.of(LayerRoles.COLOR, LayerRoles.TEAM_MASK);
    private static final @NotNull RoleSet LIT_ROLES = RoleSet.of(ScrLayerRoles.BRIGHT, UNLIT, LayerRoles.TEAM_MASK,
                                                                 ScrLayerRoles.EMISSIVE, ScrLayerRoles.NORMAL, ScrLayerRoles.SPECULAR,
                                                                 ScrLayerRoles.AO_DEPTH);

    /**
     * @param lighting {@code true} for the lit path, {@code false} for the forward path
     * @return the roles the path uploads
     */
    static @NotNull RoleSet getRoles(boolean lighting) {
        return lighting ? LIT_ROLES : FORWARD_ROLES;
    }

    /**
     * Adds the {@link #UNLIT} layer to a sheet that the lit path draws from its diffuse layer: a sheet without a bright layer, without one of the
     * normal, specular and AO/depth layers, or with a frame that has no lighting data ({@link ScrFrameProperties#isUnlit}).
     *
     * @param sheet the sprite sheet of an HD anim
     * @return the sheet with the added layer, or the sheet itself when every frame has lighting data
     * @throws IOException if the sheet has no diffuse layer
     */
    static @NotNull SpriteSheet addUnlitLayer(@NotNull SpriteSheet sheet) throws IOException {
        SheetLayer diffuse = sheet.findLayer(LayerRoles.COLOR);

        if (diffuse == null) {
            throw Exceptions.newIOException("The HD sprite sheet has no diffuse layer.");
        }

        if (sheet.hasLayer(ScrLayerRoles.BRIGHT) && sheet.hasLayer(ScrLayerRoles.NORMAL) && sheet.hasLayer(ScrLayerRoles.SPECULAR) &&
            sheet.hasLayer(ScrLayerRoles.AO_DEPTH) && !hasUnlitFrame(sheet)) {
            return sheet;
        }

        return sheet.withLayer(new SheetLayer(UNLIT, diffuse.getStorage(), diffuse.getSwizzle()));
    }

    private static boolean hasUnlitFrame(@NotNull SpriteSheet sheet) {
        FrameValues<Integer> flags = sheet.getLayout().getValues(ScrFrameProperties.FLAGS);

        for (int frame = 0; frame < flags.getFrameCount(); frame++) {
            if (ScrFrameProperties.isUnlit(flags.get(frame))) {
                return true;
            }
        }

        return false;
    }

    private HdSheetRoles() {
    }
}
