package org.fogofwarlabs.sc4j.scr.render.hd;

import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.residency.MissAction;
import org.fogofwarlabs.sc4j.engine.client.render.residency.Residency;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPolicies;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadSettings;
import org.fogofwarlabs.sc4j.engine.resource.graphics.BlockStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SheetLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.ScrFrameProperties;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.ScrLayerRoles;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests which layers of a sheet {@link HdImageEntry} uploads for the forward and the lit path, and that a sheet that cannot be drawn fails once.
 */
final class HdImageEntryTest {
    private static final int SIZE = 4;
    /**
     * The bytes of one layer's level in a sheet.
     */
    static final long LEVEL_BYTES = TexelFormat.BC3.getDataSize(SIZE, SIZE);
    /**
     * The bytes of one uploaded layer, decoded by the software device.
     */
    private static final long LAYER_BYTES = SIZE * SIZE * 4;
    private static final long BUDGET_BYTES = 1L << 20;
    private static final int UNLIT_FLAG = 8;
    private static final long WAIT_MILLISECONDS = 10_000;

    private static final @NotNull LayerRole @NotNull [] ALL_LAYERS = {
            LayerRoles.COLOR, LayerRoles.TEAM_MASK, ScrLayerRoles.BRIGHT, ScrLayerRoles.EMISSIVE, ScrLayerRoles.NORMAL, ScrLayerRoles.SPECULAR,
            ScrLayerRoles.AO_DEPTH
    };

    /**
     * Creates a sheet of one frame whose layers hold zero blocks.
     *
     * @param frameFlags the flags of the frame
     * @param roles      the roles of the layers
     * @return the created sheet
     */
    static @NotNull SpriteSheet createSheet(int frameFlags, @NotNull LayerRole @NotNull ... roles) {
        return createSheet(ByteContent.copyOf(new byte[Math.toIntExact(LEVEL_BYTES)]), frameFlags, roles);
    }

    /**
     * Creates a sheet of one frame whose layers share the bytes of their level.
     *
     * @param content    the {@link #LEVEL_BYTES} bytes of the level
     * @param frameFlags the flags of the frame
     * @param roles      the roles of the layers
     * @return the created sheet
     */
    static @NotNull SpriteSheet createSheet(@NotNull ByteContent content, int frameFlags, @NotNull LayerRole @NotNull ... roles) {
        List<SheetLayer> layers = new ArrayList<>();

        for (LayerRole role : roles) {
            layers.add(SheetLayer.of(role, BlockStorage.of(TexelFormat.BC3, SIZE, SIZE, List.of(content))));
        }

        return new SpriteSheet(SpriteLayout.builder(SIZE, SIZE, SIZE, SIZE)
                                           .addFrame(new SpriteFrame(0, 0, SIZE, SIZE, 0, 0))
                                           .setValue(ScrFrameProperties.FLAGS, 0, frameFlags)
                                           .build(),
                               layers);
    }


    private final @NotNull UploadService uploads = UploadService.open(new ImageGraphicsDevice(1, 1), TestWorkUtils.getScope(),
                                                                       UploadSettings.createDefault());
    private final @NotNull Residency residency = new Residency(this.uploads);
    private final @NotNull ResidencyPool pool = this.residency.createPool("images", ResidencyPolicies.budgeted(BUDGET_BYTES, true));

    @AfterEach
    void closeUploads() {
        this.residency.close();
        this.uploads.close();
    }

    private @NotNull HdImageEntry track(@NotNull SpriteSheet sheet) {
        return new HdImageEntry(this.pool, HdSheetSource.ofSheet(sheet));
    }

    private static @NotNull HdImageTextures acquire(@NotNull HdImageEntry entry, boolean lighting) {
        HdImageTextures textures = entry.acquire(lighting, MissAction.WAIT);

        Assertions.assertNotNull(textures);

        return textures;
    }

    @Test
    void forward_path_should_upload_the_diffuse_and_team_colour_layers_only() {
        HdImageTextures textures = acquire(this.track(createSheet(0, ALL_LAYERS)), false);

        Assertions.assertNotNull(textures.teamColorTexture);
        Assertions.assertFalse(textures.lightingData);
        Assertions.assertEquals(2 * LAYER_BYTES, this.pool.getResidentBytes());
    }

    @Test
    void lit_path_should_upload_the_diffuse_layer_only_where_lighting_data_is_missing() {
        HdImageTextures lit = acquire(this.track(createSheet(0, ALL_LAYERS)), true);
        long litBytes = this.pool.getResidentBytes();
        HdImageTextures partlyLit = acquire(this.track(createSheet(UNLIT_FLAG, ALL_LAYERS)), true);
        long partlyLitBytes = this.pool.getResidentBytes() - litBytes;
        HdImageTextures plain = acquire(this.track(createSheet(0, LayerRoles.COLOR, LayerRoles.TEAM_MASK)), true);

        Assertions.assertTrue(lit.lightingData);
        Assertions.assertNull(lit.unlitTexture);
        Assertions.assertEquals((ALL_LAYERS.length - 1) * LAYER_BYTES, litBytes);

        Assertions.assertTrue(partlyLit.lightingData);
        Assertions.assertNotNull(partlyLit.unlitTexture);
        Assertions.assertNotSame(partlyLit.spriteTexture, partlyLit.unlitTexture);
        Assertions.assertEquals(ALL_LAYERS.length * LAYER_BYTES, partlyLitBytes);

        Assertions.assertFalse(plain.lightingData);
        Assertions.assertSame(plain.spriteTexture, plain.unlitTexture);
        Assertions.assertEquals(litBytes + partlyLitBytes + 2 * LAYER_BYTES, this.pool.getResidentBytes());
    }

    @Test
    void forward_textures_of_a_lit_image_should_add_its_diffuse_layer_and_share_the_team_colour() {
        HdImageEntry entry = this.track(createSheet(0, ALL_LAYERS));
        HdImageTextures lit = acquire(entry, true);
        long litBytes = this.pool.getResidentBytes();
        HdImageTextures forward = acquire(entry, false);

        Assertions.assertSame(lit.teamColorTexture, forward.teamColorTexture);
        Assertions.assertNotSame(lit.spriteTexture, forward.spriteTexture);
        Assertions.assertEquals(litBytes + LAYER_BYTES, this.pool.getResidentBytes());
        Assertions.assertSame(forward, acquire(entry, false));
    }

    @Test
    void sheet_without_a_diffuse_layer_should_fail_and_not_be_loaded_again() {
        HdImageEntry entry = this.track(createSheet(0, ScrLayerRoles.BRIGHT, LayerRoles.TEAM_MASK));

        Assertions.assertNull(entry.acquire(true, MissAction.WAIT));
        Assertions.assertNotNull(entry.findFailure());
        Assertions.assertNull(entry.acquire(true, MissAction.WAIT));
        Assertions.assertEquals(1, this.uploads.getStatistics().getFailedCount());
        Assertions.assertEquals(0, this.pool.getResidentBytes());
    }

    @Test
    void failure_that_arrives_between_two_acquires_should_be_taken_once() throws InterruptedException {
        HdImageEntry entry = this.track(createSheet(0, ScrLayerRoles.BRIGHT, LayerRoles.TEAM_MASK));
        long deadline = System.currentTimeMillis() + WAIT_MILLISECONDS;

        Assertions.assertNull(entry.takeFailure());
        Assertions.assertNull(entry.acquire(true, MissAction.DEFER));

        while (this.pool.getPendingCount() > 0) {
            Assertions.assertTrue(System.currentTimeMillis() < deadline, "the sheet has not failed in time");
            Thread.sleep(1);

            this.residency.beginFrame();
        }

        Assertions.assertNull(entry.acquire(true, MissAction.DEFER));
        Assertions.assertNotNull(entry.takeFailure());
        Assertions.assertNull(entry.takeFailure());
        Assertions.assertNotNull(entry.findFailure());
    }
}
