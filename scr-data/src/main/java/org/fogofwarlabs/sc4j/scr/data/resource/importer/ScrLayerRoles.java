package org.fogofwarlabs.sc4j.scr.data.resource.importer;

import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleKind;
import org.jetbrains.annotations.NotNull;

/**
 * Declares the layer roles of the HD anim layers that only SC:R reads. The {@code diffuse} layer has the role {@link LayerRoles#COLOR} and the
 * {@code teamcolor} layer the role {@link LayerRoles#TEAM_MASK}.
 */
public final class ScrLayerRoles {
    /**
     * The colour of the sprite drawn with lighting: the anim's {@code bright} layer.
     */
    public static final @NotNull LayerRole BRIGHT = new LayerRole("bright", RoleKind.COLOR);
    /**
     * The light the sprite emits: the anim's {@code emissive} layer.
     */
    public static final @NotNull LayerRole EMISSIVE = new LayerRole("emissive", RoleKind.COLOR);
    /**
     * The surface normals: the anim's {@code normal} layer.
     */
    public static final @NotNull LayerRole NORMAL = new LayerRole("normal", RoleKind.DATA);
    /**
     * The specular values: the anim's {@code specular} layer.
     */
    public static final @NotNull LayerRole SPECULAR = new LayerRole("specular", RoleKind.DATA);
    /**
     * The ambient occlusion and depth values: the anim's {@code ao_depth} layer.
     */
    public static final @NotNull LayerRole AO_DEPTH = new LayerRole("ao_depth", RoleKind.DATA);

    private ScrLayerRoles() {
    }
}
