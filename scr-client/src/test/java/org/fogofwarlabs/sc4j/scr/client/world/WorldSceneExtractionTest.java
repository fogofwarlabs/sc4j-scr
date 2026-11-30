package org.fogofwarlabs.sc4j.scr.client.world;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the cloak draw functions of seen and unseen cloaked images and the fog level of explored tiles of {@link WorldSceneExtraction}.
 */
final class WorldSceneExtractionTest {
    /**
     * The cloak views of a sprite: none, seen through detection and unseen.
     */
    private static final int CLOAK_VIEW_NONE = 0;
    private static final int CLOAK_VIEW_VISIBLE = 1;
    private static final int CLOAK_VIEW_HIDDEN = 2;
    /**
     * The default fog level of visible tiles and its native explored level, half of it.
     */
    private static final int DEFAULT_VISIBLE_LEVEL = 31;
    private static final int NATIVE_EXPLORED_LEVEL = 15;
    /**
     * The level a plugin gives for no level of its own.
     */
    private static final int NO_PLUGIN_LEVEL = -1;
    private static final int PLUGIN_LEVEL = 200;

    @Test
    void get_view_modifier_should_use_visible_draw_functions_for_seen_cloaked_images() {
        // Modifiers 2..4 become 5..7 and normal images become 6.
        Assertions.assertEquals(5, WorldSceneExtraction.getViewModifier(2, CLOAK_VIEW_VISIBLE, false));
        Assertions.assertEquals(6, WorldSceneExtraction.getViewModifier(3, CLOAK_VIEW_VISIBLE, false));
        Assertions.assertEquals(7, WorldSceneExtraction.getViewModifier(4, CLOAK_VIEW_VISIBLE, false));
        Assertions.assertEquals(6, WorldSceneExtraction.getViewModifier(0, CLOAK_VIEW_VISIBLE, false));
        Assertions.assertEquals(10, WorldSceneExtraction.getViewModifier(10, CLOAK_VIEW_VISIBLE, false), "shadows keep their draw function");
        // A seen burrowed sprite draws normally.
        Assertions.assertEquals(0, WorldSceneExtraction.getViewModifier(3, CLOAK_VIEW_VISIBLE, true));
    }

    @Test
    void get_view_modifier_should_keep_shared_draw_functions_for_unseen_cloaked_images() {
        // Modifiers 5..7 become 2..4; a burrowed sprite draws 0, 2 and 4 as 3.
        Assertions.assertEquals(3, WorldSceneExtraction.getViewModifier(3, CLOAK_VIEW_HIDDEN, false));
        Assertions.assertEquals(2, WorldSceneExtraction.getViewModifier(5, CLOAK_VIEW_HIDDEN, false));
        Assertions.assertEquals(0, WorldSceneExtraction.getViewModifier(0, CLOAK_VIEW_HIDDEN, false));
        Assertions.assertEquals(3, WorldSceneExtraction.getViewModifier(0, CLOAK_VIEW_HIDDEN, true));
        Assertions.assertEquals(3, WorldSceneExtraction.getViewModifier(3, CLOAK_VIEW_NONE, false), "units without detection keep their images");
    }

    @Test
    void explored_fog_level_should_be_half_of_the_visible_level_without_a_plugin_level() {
        Assertions.assertEquals(NATIVE_EXPLORED_LEVEL, WorldSceneExtraction.getExploredFogLevel(DEFAULT_VISIBLE_LEVEL, NO_PLUGIN_LEVEL));
        Assertions.assertEquals(0, WorldSceneExtraction.getExploredFogLevel(0, NO_PLUGIN_LEVEL));
        Assertions.assertEquals(0x7F, WorldSceneExtraction.getExploredFogLevel(0xFF, NO_PLUGIN_LEVEL), "the visible level is a BYTE");
    }

    @Test
    void explored_fog_level_should_be_the_plugin_level_when_a_plugin_gives_one() {
        Assertions.assertEquals(0, WorldSceneExtraction.getExploredFogLevel(DEFAULT_VISIBLE_LEVEL, 0), "level 0 draws explored tiles black");
        Assertions.assertEquals(PLUGIN_LEVEL, WorldSceneExtraction.getExploredFogLevel(DEFAULT_VISIBLE_LEVEL, PLUGIN_LEVEL));
        Assertions.assertEquals(DEFAULT_VISIBLE_LEVEL, WorldSceneExtraction.getExploredFogLevel(0, DEFAULT_VISIBLE_LEVEL),
                                "the plugin level does not follow the visible level");
    }
}
