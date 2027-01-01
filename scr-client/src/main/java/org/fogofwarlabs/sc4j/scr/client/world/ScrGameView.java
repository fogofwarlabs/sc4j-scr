package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.PlayerView;
import org.fogofwarlabs.sc4j.engine.client.view.ProjectileView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.DirectionResolution;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayer;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.input.RememberedResources;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownTextUtils;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrImageAnimation;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrImageSheet;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonDefinition;
import org.fogofwarlabs.sc4j.scr.game.ability.TransportCargo;
import org.fogofwarlabs.sc4j.scr.game.ability.UnitSpells;
import org.fogofwarlabs.sc4j.scr.game.combat.UnitTargeting;
import org.fogofwarlabs.sc4j.scr.game.extension.*;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.map.ScrTerrainGrid;
import org.fogofwarlabs.sc4j.scr.game.movement.FlingyMotionUtils;
import org.fogofwarlabs.sc4j.scr.game.order.UnitOrderEligibility;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.path.PathPool;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.ImageScriptPreview;
import org.fogofwarlabs.sc4j.scr.game.presentation.ScrButtonStates;
import org.fogofwarlabs.sc4j.scr.game.presentation.StatTextOverrides;
import org.fogofwarlabs.sc4j.scr.game.production.ScrPlacementRules;
import org.fogofwarlabs.sc4j.scr.game.production.ScrRequirementSystem;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpritePool;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.TerrainContours;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStatTextRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicWireframeRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.DrawnSpriteRows;
import org.fogofwarlabs.sc4j.scr.game.unit.*;
import org.fogofwarlabs.sc4j.scr.game.visibility.LocalVision;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.function.IntUnaryOperator;

/**
 * Shows a running SC:R game to the client as the engine's {@link GameView}. The general part reads the SC:R state the engine systems of the game
 * expose (players with their slots' presentation, the relations, the map's terrain, visibility, minerals and gas, supply): units are the units
 * of the active creation list of the SC:R unit pool, with bounds from their sprite position and {@code units.dat} dimensions (as the unit finder
 * reads them); the placement rules are the native placement test ({@link ScrPlacementRules}). SC:R has no unit facets on the view: its console
 * shows the native placement and status panels from its own state. The SC:R part gives the HUD (console, command card, status panel, minimap,
 * portraits, observer panels) the SC:R game's data and read-side services; the HUD reaches the game through this view and changes it only
 * through commands and its own presentation state.
 * <p>
 * The local player is the player of the game's local slot. The viewed player is the player of the game's local vision ({@link LocalVision}), which
 * holds the masks the fog, the minimap and the drawn and picked units read; the vision dialog of a replay sets the same vision. The player whose
 * console a replay viewer shows is the console's own choice.
 */
public final class ScrGameView implements GameView {
    private static final int NO_POOL_INDEX = 0;
    private static final @NotNull List<@NotNull ResourceKind> RESOURCE_KINDS = List.of(ScrResources.MINERALS, ScrResources.GAS);
    /**
     * The player colours by display colour index ({@code tunit.pcx} row), packed {@code 0xRRGGBB}: red, blue, teal, purple, orange, brown,
     * white, yellow, green, pale yellow, tan and azure; slot {@code n} starts with colour {@code n}.
     */
    private static final int @NotNull [] PLAYER_COLORS = {0xF40404, 0x0C48CC, 0x2CB494, 0x88409C, 0xF88C14, 0x703014, 0xCCE0D0, 0xFCFC38,
                                                          0x088008, 0xFCFC7C, 0xECC4B0, 0x4068D4};
    /**
     * The headings of SC:R units: the 256 steps of the native facing.
     */
    private static final @NotNull DirectionResolution HEADINGS = new DirectionResolution(FlingyMotionUtils.DIRECTION_FULL_TURN);
    /**
     * The visual frame of a unit view: SC:R draws its units from their sprites' images, not from an engine visual state.
     */
    private static final int NO_VISUAL_FRAME = 0;

    /**
     * Reads one SC:R unit for the view.
     */
    public final class ScrUnitView implements UnitView {
        private final @NotNull Unit unit;

        private ScrUnitView(@NotNull Unit unit) {
            this.unit = unit;
        }

        /**
         * @return the unit
         */
        @Override
        public org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit getUnit() {
            return this.unit;
        }

        /**
         * @return the unit's type, or {@code null} for a free pool slot
         */
        @Override
        public @Nullable UnitType findType() {
            return this.unit.findType();
        }

        /**
         * @return the owner, or {@code null} for a free pool slot
         */
        @Override
        public @Nullable Player findOwner() {
            return ScrGameView.this.findPlayer(this.unit.getOwnerIndex());
        }

        /**
         * @return the world x of the position
         */
        @Override
        public int getX() {
            Sprite sprite = this.unit.getSpriteOrNull();

            return sprite != null ? (short) sprite.getX() : this.unit.getPositionX();
        }

        /**
         * @return the world y of the position
         */
        @Override
        public int getY() {
            Sprite sprite = this.unit.getSpriteOrNull();

            return sprite != null ? (short) sprite.getY() : this.unit.getPositionY();
        }

        /**
         * @return the left edge of the bounds
         */
        @Override
        public int getLeft() {
            return this.getX() - (short) ScrGameView.this.getUnitTypes().getDimensionLeft(this.unit.getUnitId());
        }

        /**
         * @return the top edge of the bounds
         */
        @Override
        public int getTop() {
            return this.getY() - (short) ScrGameView.this.getUnitTypes().getDimensionUp(this.unit.getUnitId());
        }

        /**
         * @return the right edge of the bounds, inclusive
         */
        @Override
        public int getRight() {
            return this.getX() + (short) ScrGameView.this.getUnitTypes().getDimensionRight(this.unit.getUnitId());
        }

        /**
         * @return the bottom edge of the bounds, inclusive
         */
        @Override
        public int getBottom() {
            return this.getY() + (short) ScrGameView.this.getUnitTypes().getDimensionDown(this.unit.getUnitId());
        }

        /**
         * @return {@code true} if the unit is placed on the map, {@code false} otherwise
         */
        @Override
        public boolean isPlaced() {
            Sprite sprite = this.unit.getSpriteOrNull();

            return sprite != null && (sprite.getFlags() & Sprite.FLAG_HIDDEN) == 0;
        }

        /**
         * @return the current order type, or {@code null} if the unit has no order
         */
        @Override
        public @Nullable OrderType findOrderType() {
            return this.unit.getOrderType();
        }

        /**
         * @return the unit the current order aims at, or {@code null} if the order has no target unit
         */
        @Override
        public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit findOrderTarget() {
            return this.unit.getOrderTargetUnit();
        }

        /**
         * @return the direction the unit faces, in the resolution of the simulation's motion model
         * @implSpec The unit's native facing, one of 256 steps.
         */
        @Override
        public @NotNull Direction getHeading() {
            return HEADINGS.get(this.unit.getHeading());
        }

        /**
         * @return {@code true} if the unit moves, {@code false} otherwise
         * @implSpec {@code true} while the unit's current speed is not zero.
         */
        @Override
        public boolean isMoving() {
            return this.unit.getCurrentSpeed() != 0;
        }

        /**
         * @return {@code null}
         */
        @Override
        public @Nullable VisualType findVisualType() {
            return null;
        }

        /**
         * @return {@code 0}
         */
        @Override
        public int getVisualFrame() {
            return NO_VISUAL_FRAME;
        }
    }

    private final @NotNull Game game;
    private final @NotNull ScrPlacementRules placementRules;
    /**
     * The installation's resources the installed {@code stat_txt} table is read from, or {@code null} to read none.
     */
    private final @Nullable ScrResourceProvider installedResources;

    private final @NotNull List<org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit> units;
    private final @NotNull List<org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit> unitList;
    private final @NotNull List<org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit> dyingUnits;
    private final @NotNull List<org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit> dyingUnitList;

    private @Nullable ScrUnitView @NotNull [] unitViews;
    private @Nullable PlayerView @NotNull [] playerViews;
    /**
     * The terrain of a game without a map model: a snapshot of its tiles and buildability, taken once.
     */
    private @Nullable GameTerrain terrainSnapshot;

    private @NotNull ScrTextPresenter textPresenter;
    private @NotNull Locale textTarget;

    /**
     * The installed {@code stat_txt} table the committed table is compared with ({@link #isStatTextChanged}), once read; {@code null}
     * before the first comparison and when it cannot be read.
     */
    private byte @Nullable [] installedStatTextTable;
    private boolean installedStatTextTableRead;

    /**
     * Creates a {@link ScrGameView} instance that shows the map's texts as they are and reads no installed file, so no
     * {@code stat_txt} string counts as changed ({@link #isStatTextChanged}).
     *
     * @param game the SC:R game
     */
    public ScrGameView(@NotNull Game game) {
        this(game, null);
    }

    /**
     * Creates a {@link ScrGameView} instance that shows the map's texts as they are.
     *
     * @param game               the SC:R game
     * @param installedResources the installation's resources the installed {@code stat_txt} table is read from, or {@code null} to read none
     */
    public ScrGameView(@NotNull Game game, @Nullable ScrResourceProvider installedResources) {
        this.game               = game;
        this.placementRules     = new ScrPlacementRules(game, new RememberedResources(this));
        this.installedResources = installedResources;

        this.units         = new ArrayList<>();
        this.unitList      = Collections.unmodifiableList(this.units);
        this.dyingUnits    = new ArrayList<>();
        this.dyingUnitList = Collections.unmodifiableList(this.dyingUnits);

        this.unitViews       = new ScrUnitView[0];
        this.playerViews     = new PlayerView[0];
        this.terrainSnapshot = null;

        this.textPresenter = ScrTextPresenter.UNCHANGED;
        this.textTarget    = Locale.ROOT;

        this.installedStatTextTable     = null;
        this.installedStatTextTableRead = false;
    }

    /**
     * Returns the SC:R game data of the shown game.
     *
     * @return the SC:R game data: the type tables of the game
     * @throws NullPointerException if the game was built without game data
     */
    public @NotNull GameData requireGameData() {
        return this.game.requireGameData();
    }

    /**
     * @return the map of the game
     */
    public @NotNull GameMap getMap() {
        return this.game.getMap();
    }

    /**
     * Returns the width of the map the world and the minimap show: the map's current width ({@link GameMap#getWidth}), limited to {@code 1} through
     * {@link GameMap#MAXIMUM_DIMENSION}.
     *
     * @return the shown width in tiles
     */
    public int getShownMapWidth() {
        return Math.clamp(this.getMap().getWidth(), 1, GameMap.MAXIMUM_DIMENSION);
    }

    /**
     * Returns the height of the map the world and the minimap show: the map's current height ({@link GameMap#getHeight}), limited to {@code 1}
     * through {@link GameMap#MAXIMUM_DIMENSION}.
     *
     * @return the shown height in tiles
     */
    public int getShownMapHeight() {
        return Math.clamp(this.getMap().getHeight(), 1, GameMap.MAXIMUM_DIMENSION);
    }

    /**
     * Finds the tile of the map for a tile of the shown map.
     *
     * @param tileIndex the row-major tile index in the shown size ({@link #getShownMapWidth})
     * @return the row-major tile index in the map's current size
     */
    public int getMapTileIndex(int tileIndex) {
        int shownWidth = this.getShownMapWidth();
        int mapWidth = this.getMap().getWidth();

        return shownWidth == mapWidth ? tileIndex : tileIndex / shownWidth * mapWidth + tileIndex % shownWidth;
    }

    /**
     * @return the player table of the game
     */
    public @NotNull PlayerTable getPlayerTable() {
        return this.game.getPlayerTable();
    }

    /**
     * @return the unit system of the game: the unit pool and the unit finder
     */
    public @NotNull UnitSystem getUnitSystem() {
        return this.game.getUnitSystem();
    }

    /**
     * @return the unit queries of the game
     */
    public @NotNull UnitQueries getUnitQueries() {
        return this.game.getUnitQueries();
    }

    /**
     * @return the unit targeting rules of the game
     */
    public @NotNull UnitTargeting getUnitTargeting() {
        return this.game.getUnitTargeting();
    }

    /**
     * @return the local vision of the game
     */
    public @NotNull LocalVision getLocalVision() {
        return this.game.getLocalVision();
    }

    /**
     * @return the requirement system of the game
     */
    public @NotNull ScrRequirementSystem getRequirements() {
        return this.game.getRequirements();
    }

    /**
     * @return the order eligibility tests of the game
     */
    public @NotNull UnitOrderEligibility getUnitOrderEligibility() {
        return this.game.getUnitOrderEligibility();
    }

    /**
     * @return the cargo of the game's transports, read only
     */
    public @NotNull TransportCargo getUnitTransport() {
        return this.game.getUnitTransport();
    }

    /**
     * @return the spell rules of the game
     */
    public @NotNull UnitSpells getUnitSpells() {
        return this.game.getUnitSpells();
    }

    /**
     * @return the energy limits of the game's units, read only
     */
    public @NotNull UnitEnergyLimits getUnitInitializer() {
        return this.game.getUnitInitializer();
    }

    /**
     * Tests whether a player can pay for a unit, as the native production gate does.
     *
     * @param player      the player slot
     * @param unitType    the unit type id
     * @param checkSupply whether supply is tested
     * @param showError   whether a failure shows its error
     * @return {@code true} if the player can pay for the unit, {@code false} otherwise
     */
    public boolean testUnitCost(int player, int unitType, boolean checkSupply, boolean showError) {
        return this.game.getCostTests().testUnit(this.game, player, unitType, checkSupply, showError);
    }

    /**
     * Returns the shown name of a unit type: the map's name for it, if the map renames it, as a map text of the view's text presenter
     * ({@link #setTextPresenter}).
     *
     * @param unitType the unit type id
     * @return the map's name as shown, or {@code null} if the map keeps the type's own name
     */
    public @Nullable String getUnitDisplayName(int unitType) {
        String name = this.game.getUnitDisplayName(unitType);

        return name == null ? null : this.presentMapText(name);
    }

    /**
     * @return {@code true} if the view's text presenter changes map texts ({@link ScrTextPresenter#presentsMapTexts}), {@code false} otherwise
     */
    public boolean presentsMapTexts() {
        return this.textPresenter.presentsMapTexts();
    }

    /**
     * Returns the text a map text shows ({@link ShownTextUtils#presentMapText}).
     *
     * @param text the map text
     * @return the shown text
     */
    public @NotNull String presentMapText(@NotNull String text) {
        return ShownTextUtils.presentMapText(this.textPresenter, text, this.textTarget);
    }

    /**
     * @return the settings the game started with, or {@code null} for a game without settings
     */
    public @Nullable GameSettings getGameSettings() {
        return this.game.getGameSettings();
    }

    /**
     * @return {@code true} if the game is a team game ({@link Game#isTeamGame()}), {@code false} otherwise
     */
    public boolean isTeamGame() {
        return this.game.isTeamGame();
    }

    /**
     * @return the frame state of the game, or {@code null} before the first frame
     */
    public @Nullable GameFrame getGameFrame() {
        return this.game.getFrame();
    }

    /**
     * @return the number of turn steps since the game started
     */
    public int getTurnCount() {
        return this.game.getTurnCount();
    }

    /**
     * @return the cheat flags of the game
     */
    public int getCheatFlags() {
        return this.game.getCheatFlags();
    }

    /**
     * @return the game context: the setup values the game started with
     */
    public @NotNull GameContext getGameContext() {
        return this.game.getGameContext();
    }

    /**
     * @return the selection the game's commands act on, or {@code null} before it exists
     */
    public @Nullable UnitSelection getSelection() {
        return this.game.getSelection();
    }

    /**
     * @return the trigger context of the game, or {@code null} for a game without triggers
     */
    public @Nullable ScrTriggerContext getTriggerContext() {
        return this.game.getTriggerContext();
    }

    /**
     * @return {@code true} if every simulation plugin of the game allows a save ({@link Game#isSaveAllowed()}), {@code false} otherwise
     */
    public boolean isSaveAllowed() {
        return this.game.isSaveAllowed();
    }

    /**
     * Returns a read-only view of the game's EUD memory ({@link Game#getMemoryView()}). Call it on the thread that runs the game. The view is
     * valid until the next tick.
     *
     * @return the read-only view
     * @throws UnsupportedOperationException if the game has no unit accounting or a player colour lies outside the remapping tables
     * @throws NullPointerException          if the game was built without game data
     */
    public @NotNull ClassicMemoryReader getMemoryView() {
        return this.game.getMemoryView();
    }

    /**
     * @return the frame the game shows, the SC:R frame counter
     */
    public int getCurrentFrame() {
        return this.game.getCurrentFrame();
    }

    /**
     * @return the number of turn markers the command dispatch has passed, for diagnostics
     */
    public int getCommandDispatchMarkerCount() {
        return this.game.getCommandDispatchMarkerCount();
    }

    /**
     * @return the state of the game's random generator, for diagnostics
     */
    public int getRandomState() {
        return this.game.getRandom().getState();
    }

    /**
     * @return the non-zero value while the game's random generator is enabled, {@code 0} otherwise, for diagnostics
     */
    public int getRandomEnabled() {
        return this.game.getRandom().getEnabled();
    }

    /**
     * @return the number of values the game's random generator produced, for diagnostics
     */
    public int getRandomCallCount() {
        return this.game.getRandom().getTotalRandomCounts();
    }

    /**
     * @return the visibility rows of the drawn sprites, which the world view fills when it collects the sprites
     */
    public @NotNull DrawnSpriteRows getDrawnSpriteRows() {
        return this.game.getInterfaceLink().getDrawnSpriteRows();
    }

    /**
     * @return the sprite pool of the game, whose sprites the world view draws, or {@code null} before it exists
     */
    public @Nullable SpritePool getSpritePool() {
        return this.game.getSpriteSystem().getSpritePool();
    }

    /**
     * @return the plugins of the mod's game extensions, of all roles and of each role
     */
    public @NotNull ScrGamePlugins getGamePlugins() {
        return this.game.getGamePlugins();
    }

    /**
     * @return {@code true} if the game has plugins of the mod's game extensions, {@code false} otherwise
     */
    public boolean hasPlugins() {
        return this.game.getGamePlugins().getPlugins().length != 0;
    }

    /**
     * Finds the graphics a sprite image draws instead of its installed GRP: the first sheet a plugin of the game gives
     * ({@link ScrImagePlugin#findImageSheet}).
     *
     * @param image an image of a drawn sprite
     * @return the frames the image draws, or {@code null} for its installed graphics
     */
    public @Nullable ScrImageSheet findImageSheet(@NotNull SpriteImage image) {
        for (ScrImagePlugin plugin : this.game.getGamePlugins().getImagePlugins()) {
            ScrImageSheet sheet = plugin.findImageSheet(image);

            if (sheet != null) {
                return sheet;
            }
        }

        return null;
    }

    /**
     * Finds the HD graphics a sprite image draws instead of its installed anim: the first anims a plugin of the game gives
     * ({@link ScrImagePlugin#findImageAnimation}).
     *
     * @param image an image of a drawn sprite
     * @return the anims the image draws, or {@code null} for its installed anim
     */
    public @Nullable ScrImageAnimation findImageAnimation(@NotNull SpriteImage image) {
        for (ScrImagePlugin plugin : this.game.getGamePlugins().getImagePlugins()) {
            ScrImageAnimation animation = plugin.findImageAnimation(image);

            if (animation != null) {
                return animation;
            }
        }

        return null;
    }

    /**
     * Finds the image type whose installed graphics a sprite image draws instead of its own: the first image type a plugin of the game gives
     * ({@link ScrImagePlugin#findImageTypeId}).
     *
     * @param image an image of a drawn sprite
     * @return the image type, or {@code -1} for the image's own
     */
    public int findImageTypeId(@NotNull SpriteImage image) {
        for (ScrImagePlugin plugin : this.game.getGamePlugins().getImagePlugins()) {
            int imageType = plugin.findImageTypeId(image);

            if (imageType >= 0) {
                return imageType;
            }
        }

        return -1;
    }

    /**
     * Finds the frame a sprite image draws instead of its own: the first frame a plugin of the game gives ({@link ScrImagePlugin#findImageFrame}).
     *
     * @param image an image of a drawn sprite
     * @return the frame index, or {@code -1} for the image's own frame
     */
    public int findImageFrame(@NotNull SpriteImage image) {
        for (ScrImagePlugin plugin : this.game.getGamePlugins().getImagePlugins()) {
            int frame = plugin.findImageFrame(image);

            if (frame >= 0) {
                return frame;
            }
        }

        return -1;
    }

    /**
     * Finds the draw function a sprite image draws with instead of its own: the first draw function a plugin of the game gives
     * ({@link ScrImagePlugin#findImageDrawFunction}).
     *
     * @param image an image of a drawn sprite
     * @return the draw function, or {@code -1} for the image's own
     */
    public int findImageDrawFunction(@NotNull SpriteImage image) {
        for (ScrImagePlugin plugin : this.game.getGamePlugins().getImagePlugins()) {
            int drawFunction = plugin.findImageDrawFunction(image);

            if (drawFunction >= 0) {
                return drawFunction;
            }
        }

        return -1;
    }

    /**
     * Finds the picture a terrain megatile draws instead of its installed one: the first picture a plugin of the game gives
     * ({@link ScrTerrainPlugin#findTerrainTile}).
     *
     * @param megatile the megatile index of a drawn tile
     * @return the palette indices, or {@code null} for the installed picture
     */
    public byte @Nullable [] findTerrainTile(int megatile) {
        for (ScrTerrainPlugin plugin : this.game.getGamePlugins().getTerrainPlugins()) {
            byte[] picture = plugin.findTerrainTile(megatile);

            if (picture != null) {
                return picture;
            }
        }

        return null;
    }

    /**
     * Finds the picture a terrain megatile draws instead of its installed one in the HD and HD2 graphics: the first picture a plugin of the game
     * gives ({@link ScrTerrainPlugin#findTerrainTilePicture}).
     *
     * @param megatile the megatile index of a drawn tile
     * @return the picture, or {@code null} for the picture of {@link #findTerrainTile} or the installed one
     */
    public @Nullable Picture findTerrainTilePicture(int megatile) {
        for (ScrTerrainPlugin plugin : this.game.getGamePlugins().getTerrainPlugins()) {
            Picture picture = plugin.findTerrainTilePicture(megatile);

            if (picture != null) {
                return picture;
            }
        }

        return null;
    }

    /**
     * Finds the fog level of explored tiles that are not visible: the first level a plugin of the game gives
     * ({@link ScrTerrainPlugin#findExploredFogLevel}).
     *
     * @return the level, {@code 0} to {@code 255}, or {@code -1} for the native level
     */
    public int findExploredFogLevel() {
        for (ScrTerrainPlugin plugin : this.game.getGamePlugins().getTerrainPlugins()) {
            int level = plugin.findExploredFogLevel();

            if (level >= 0) {
                return level;
            }
        }

        return -1;
    }

    /**
     * Finds the picture drawn over the game screen and its console: the first overlay a plugin of the game gives
     * ({@link ScrOverlayPlugin#findScreenOverlay}).
     *
     * @return the overlay, or {@code null} for none
     */
    public @Nullable ScrScreenOverlay findScreenOverlay() {
        for (ScrOverlayPlugin plugin : this.game.getGamePlugins().getOverlayPlugins()) {
            ScrScreenOverlay overlay = plugin.findScreenOverlay();

            if (overlay != null) {
                return overlay;
            }
        }

        return null;
    }

    /**
     * @return {@code true} if a plugin of the game hides the console ({@link ScrConsolePlugin#isConsoleHidden}), {@code false} otherwise
     */
    public boolean isConsoleHidden() {
        for (ScrConsolePlugin plugin : this.game.getGamePlugins().getConsolePlugins()) {
            if (plugin.isConsoleHidden()) {
                return true;
            }
        }

        return false;
    }

    /**
     * @return {@code true} if a plugin of the game makes the play view the whole game screen height ({@link ScrConsolePlugin#isPlayViewFullHeight}),
     *         {@code false} otherwise
     */
    public boolean isPlayViewFullHeight() {
        for (ScrConsolePlugin plugin : this.game.getGamePlugins().getConsolePlugins()) {
            if (plugin.isPlayViewFullHeight()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Finds the resource icons the console draws: the first sheet a plugin of the game gives ({@link ScrConsolePlugin#findResourceIcons}).
     *
     * @return the indexed sheet, or {@code null} for the installed icons
     */
    public @Nullable SpriteSheet findResourceIcons() {
        for (ScrConsolePlugin plugin : this.game.getGamePlugins().getConsolePlugins()) {
            SpriteSheet icons = plugin.findResourceIcons();

            if (icons != null) {
                return icons;
            }
        }

        return null;
    }

    /**
     * Finds how the console is placed: the first placement a plugin of the game gives ({@link ScrConsolePlugin#findConsolePlacement}).
     *
     * @return the placement, or {@code null} for the installed console
     */
    public @Nullable ScrConsolePlacement findConsolePlacement() {
        for (ScrConsolePlugin plugin : this.game.getGamePlugins().getConsolePlugins()) {
            ScrConsolePlacement placement = plugin.findConsolePlacement();

            if (placement != null) {
                return placement;
            }
        }

        return null;
    }

    /**
     * Returns whether the game's plugins hide a readout of the console: a plugin hides the console ({@link #isConsoleHidden}), or the console
     * placement hides the readout ({@link ScrConsolePlacement#isReadoutHidden}).
     *
     * @param readout the readout
     * @return {@code true} if the readout is hidden, {@code false} otherwise
     */
    public boolean isReadoutHidden(ScrConsolePlacement.@NotNull Readout readout) {
        if (this.isConsoleHidden()) {
            return true;
        }

        ScrConsolePlacement placement = this.findConsolePlacement();

        return placement != null && placement.isReadoutHidden(readout);
    }

    /**
     * Returns whether the game's plugins hide a dialog of the console: a plugin hides the console ({@link #isConsoleHidden}), or the console
     * placement hides the dialog ({@link ScrConsolePlacement#isDialogHidden}).
     *
     * @param dialog the dialog
     * @return {@code true} if the dialog is hidden, {@code false} otherwise
     */
    public boolean isDialogHidden(ScrConsolePlacement.@NotNull Dialog dialog) {
        if (this.isConsoleHidden()) {
            return true;
        }

        ScrConsolePlacement placement = this.findConsolePlacement();

        return placement != null && placement.isDialogHidden(dialog);
    }

    /**
     * @param input a kind of the local player's camera input
     * @return {@code true} if a plugin of the game blocks the input ({@link ScrInputPlugin#isCameraInputBlocked}), {@code false} otherwise
     */
    public boolean isCameraInputBlocked(@NotNull ScrCameraInput input) {
        for (ScrInputPlugin plugin : this.game.getGamePlugins().getInputPlugins()) {
            if (plugin.isCameraInputBlocked(input)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Finds the text a plugin shows for a {@code stat_txt} string ({@link StatTextOverrides}).
     *
     * @param id the one-based string ID
     * @return the text, or {@code null} if no plugin overrides the string
     */
    public @Nullable String findStatTextOverride(int id) {
        return this.game.getInterfaceLink().getStatTextOverrides().find(id);
    }

    /**
     * Finds the frame shown for a wireframe frame ({@link ScrTriggerContext#findShownWireframe}).
     *
     * @param sheet the wireframe sheet
     * @param frame the wireframe frame
     * @return the shown frame, the frame itself unless the game's triggers changed its picture
     */
    public int findShownWireframe(ClassicWireframeRegion.@NotNull Sheet sheet, int frame) {
        ScrTriggerContext triggers = this.game.getTriggerContext();

        return triggers == null ? frame : triggers.findShownWireframe(sheet, frame);
    }

    /**
     * Tests whether the {@code stat_txt} table the game's EUD emulation committed ({@link GameContext#getStatTextTable}) holds other
     * bytes for a string than the installed table it copies: the bytes from the string's start, and for a string whose type byte is
     * {@code 0} also the text after it. The installed table is read from the installation's resources on the first call.
     *
     * @param stringId the one-based string ID
     * @return {@code true} if a committed table changes the string, {@code false} otherwise or without a readable installed table
     */
    public boolean isStatTextChanged(int stringId) {
        GameContext context = this.game.getGameContext();
        byte[] head = context.getStatTextBytes(stringId, 0);

        if (head == null) {
            return false;
        }

        if (!this.installedStatTextTableRead) {
            this.installedStatTextTableRead = true;

            try {
                this.installedStatTextTable = this.installedResources == null ? null : this.installedResources.readFile(ClassicStatTextRegion.FILE);
            } catch (IOException exception) {
                this.installedStatTextTable = null;
            }
        }

        byte[] installed = this.installedStatTextTable;

        if (installed == null) {
            return false;
        }

        if (!Arrays.equals(head, GameContext.readStatTextBytes(installed, stringId, 0))) {
            return true;
        }

        if (head.length != 1) {
            return false;
        }

        byte[] text = context.getStatTextBytes(stringId, ButtonDefinition.TEXT_START);

        return !Arrays.equals(text, GameContext.readStatTextBytes(installed, stringId, ButtonDefinition.TEXT_START));
    }

    /**
     * @return the local command card state the game plugins set: the plugin button states and the requested button set
     */
    public @NotNull ScrButtonStates getButtonStates() {
        return this.game.getInterfaceLink().getButtonStates();
    }

    /**
     * Passes a command card button input to the game's plugins in extension order until one consumes it ({@link ScrInputPlugin#onButtonInput}).
     *
     * @param input the button input
     * @return {@code true} if a plugin consumed the input, {@code false} otherwise
     */
    public boolean deliverButtonInput(@NotNull ScrButtonInput input) {
        for (ScrInputPlugin plugin : this.game.getGamePlugins().getInputPlugins()) {
            if (plugin.onButtonInput(input)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Finds the picture the console draws instead of an installed art file: the first picture a plugin of the game gives
     * ({@link ScrConsolePlugin#findConsoleArt}).
     *
     * @param art the art file
     * @return the picture, or {@code null} for the installed file
     */
    public @Nullable Picture findConsoleArt(@NotNull ScrConsoleArt art) {
        for (ScrConsolePlugin plugin : this.game.getGamePlugins().getConsolePlugins()) {
            Picture picture = plugin.findConsoleArt(art);

            if (picture != null) {
                return picture;
            }
        }

        return null;
    }

    /**
     * Finds the picture the console draws for a resource icon: the first picture a plugin of the game gives
     * ({@link ScrConsolePlugin#findResourceIconPicture}).
     *
     * @param icon the resource icon frame
     * @return the picture, or {@code null} for the icon of {@link #findResourceIcons} or the installed icon
     */
    public @Nullable Picture findResourceIconPicture(int icon) {
        for (ScrConsolePlugin plugin : this.game.getGamePlugins().getConsolePlugins()) {
            Picture picture = plugin.findResourceIconPicture(icon);

            if (picture != null) {
                return picture;
            }
        }

        return null;
    }

    /**
     * Finds the sound file a played sound event plays: the first file a plugin of the game gives ({@link ScrSoundPlugin#findSoundFile}).
     *
     * @param soundId the sound id of a played sound event
     * @return the sound file, or {@code null} for the sound table entry
     */
    public byte @Nullable [] findSoundFile(int soundId) {
        for (ScrSoundPlugin plugin : this.game.getGamePlugins().getSoundPlugins()) {
            byte[] file = plugin.findSoundFile(soundId);

            if (file != null) {
                return file;
            }
        }

        return null;
    }

    /**
     * Passes the commands of one space of every plugin's draw list ({@link ScrOverlayPlugin#findDrawList}) to a painter, in extension order.
     *
     * @param space   the space
     * @param painter the painter
     */
    public void paintDrawLists(ScrDrawList.@NotNull Space space, ScrDrawList.@NotNull Painter painter) {
        for (ScrOverlayPlugin plugin : this.game.getGamePlugins().getOverlayPlugins()) {
            ScrDrawList list = plugin.findDrawList();

            if (list != null) {
                list.paint(space, painter);
            }
        }
    }

    /**
     * Checks whether a plugin's draw list ({@link ScrOverlayPlugin#findDrawList}) has a command in a space.
     *
     * @param space the space
     * @return {@code true} if a plugin's draw list has a command in the space, {@code false} otherwise
     */
    public boolean hasDrawCommands(ScrDrawList.@NotNull Space space) {
        for (ScrOverlayPlugin plugin : this.game.getGamePlugins().getOverlayPlugins()) {
            ScrDrawList list = plugin.findDrawList();

            if (list != null && list.getCount(space) > 0) {
                return true;
            }
        }

        return false;
    }

    /**
     * @return the path pool of the game, whose paths the debug overlay draws, or {@code null} before it exists
     */
    public @Nullable PathPool getPathPool() {
        return this.game.getPathSystem().getPathPool();
    }

    /**
     * @return the terrain contours of the game, whose regions the debug overlay draws, or {@code null} before they exist
     */
    public @Nullable TerrainContours getTerrainContours() {
        return this.game.getPathSystem().getTerrainContours();
    }

    /**
     * Creates an iscript preview of a map placement in an isolated world copied from the game's data, map shape and random state. The caller
     * closes the preview ({@link ImageScriptPreview#close()}).
     *
     * @param placement the placement to preview
     * @return the created {@link ImageScriptPreview} instance
     */
    public @NotNull ImageScriptPreview createImageScriptPreview(@NotNull ChkUnit placement) {
        return new ImageScriptPreview(this.game, placement);
    }

    /**
     * Checks whether this view shows a game.
     *
     * @param shown the game
     * @return {@code true} if this view shows the game, {@code false} otherwise
     */
    public boolean shows(@NotNull Game shown) {
        return this.game == shown;
    }

    /**
     * Sets how the view shows the map's texts, such as the map's unit names.
     *
     * @param presenter how the client shows map texts
     * @param target    the text language of the client
     */
    public void setTextPresenter(@NotNull ScrTextPresenter presenter, @NotNull Locale target) {
        this.textPresenter = presenter;
        this.textTarget    = target;
    }


    /**
     * @return the game time in ticks
     * @implSpec The SC:R frame counter ({@link Game#getCurrentFrame()}).
     */
    @Override
    public int getGameTime() {
        return this.game.getCurrentFrame();
    }

    /**
     * @return the players of the game in slot order
     */
    @Override
    public @NotNull List<@NotNull Player> getPlayers() {
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = this.game.getEngineGame();
        List<Player> players = new ArrayList<>(engineGame.getPlayerCount());

        for (int index = 0; index < engineGame.getPlayerCount(); index++) {
            players.add(engineGame.getPlayer(index));
        }

        return players;
    }

    /**
     * Returns the player this client plays, who gives the commands. It stays the same for the session; the player whose sight the client shows
     * is the viewed player ({@link #findViewedPlayer()}).
     *
     * @return the player this client plays, or {@code null} for an observer or a replay viewer
     * @implSpec The player of the local human of the game, which a map may change.
     */
    @Override
    public @Nullable Player findLocalPlayer() {
        UnitSelection selection = this.game.getSelection();

        return selection != null && !this.getLocalVision().isReplayOrObserver() ? this.findPlayer(selection.getLocalPlayerIndex()) : null;
    }

    /**
     * Finds the player whose sight the client shows: the fog, the minimap and the drawn and picked units follow it.
     *
     * @return the viewed player, or {@code null} to show everything without fog
     * @implSpec The one player of the game's local vision ({@link LocalVision#getViewMask}). The vision of no player, of several players
     *         together and a revealed map give {@code null}; the vision's own masks tell them apart.
     */
    @Override
    public @Nullable Player findViewedPlayer() {
        LocalVision vision = this.getLocalVision();
        int mask = vision.getViewMask();

        if (Integer.bitCount(mask) != 1 || vision.isReplayOrObserver() && vision.isRevealed()) {
            return null;
        }

        return this.findPlayer(Integer.numberOfTrailingZeros(mask));
    }

    /**
     * Sets the player whose sight the client shows, for example the player a replay's viewer follows. The local player stays the same.
     *
     * @param player the player, or {@code null} to show everything without fog
     * @throws IllegalArgumentException      if the player's slot is not one of the eight playable slots
     * @throws UnsupportedOperationException if the view keeps the local player's sight
     * @implSpec Accepts the choice as the vision dialog does ({@link LocalVision#acceptDialog}): the player alone, or every player with the map
     *         revealed. An observer's map is never revealed, so {@code null} shows an observer the sight of every player. A player out of the game
     *         has no sight in a replay. A game of the local player keeps the local player's sight.
     */
    @Override
    public void setViewedPlayer(@Nullable Player player) {
        LocalVision vision = this.getLocalVision();

        if (!vision.isReplayOrObserver()) {
            throw Exceptions.newUnsupportedOperationException("A game shows the sight of its local player only.");
        }

        if (player == null) {
            vision.acceptDialog(LocalVision.ALL_PLAYERS, true);

            return;
        }

        if (player.getIndex() >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("Player {0} has no sight to show; the playable slots end at {1}.",
                                                         player.getIndex(), PlayerTable.PLAYABLE_PLAYER_SLOTS - 1);
        }

        vision.acceptDialog(1 << player.getIndex(), false);
    }

    /**
     * Finds the engine player of a player slot.
     *
     * @param index the player slot
     * @return the player, or {@code null} if the game has no player in the slot
     */
    public @Nullable Player findPlayer(int index) {
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = this.game.getEngineGame();

        return index >= 0 && index < engineGame.getPlayerCount() ? engineGame.getPlayer(index) : null;
    }

    /**
     * Returns the presentation of a player: faction, team, colour and controller.
     *
     * @param player the player
     * @return the player's view
     * @implSpec The faction, team and controller of the player's setup slot and the colour chosen for the game: the SC:R player's display colour
     *         index; a colour index outside the standard colours, or a player without an SC:R player, gives the default colour of its slot.
     */
    @Override
    public @NotNull PlayerView getPlayerView(@NotNull Player player) {
        int index = player.getIndex();

        if (index >= this.playerViews.length) {
            this.playerViews = Arrays.copyOf(this.playerViews, Math.max(index + 1, this.game.getEngineGame().getPlayerCount()));
        }

        org.fogofwarlabs.sc4j.scr.game.player.Player scrPlayer = this.game.getPlayerTable().getPlayer(index);
        int colorIndex = scrPlayer != null ? scrPlayer.getColor() : -1;
        PlayerView view = this.playerViews[index];

        if (view == null || view.getColorIndex() != colorIndex) {
            PlayerSlot slot = this.game.getEngineGame().findSlot(player);
            int color = colorIndex >= 0 && colorIndex < PLAYER_COLORS.length ? PLAYER_COLORS[colorIndex]
                                                                             : PLAYER_COLORS[Math.floorMod(index, PLAYER_COLORS.length)];

            view = new PlayerView(player, slot != null ? slot.findFaction() : null, slot != null ? slot.getTeam() : Team.of(0),
                                  slot != null ? slot.getControllerKind() : ControllerKind.NEUTRAL, colorIndex, color);

            this.playerViews[index] = view;
        }

        return view;
    }

    /**
     * @return the relations of the players: allies, enemies and shared vision
     */
    @Override
    public @NotNull PlayerRelations getRelations() {
        return this.game.getEngineGame().getRelations();
    }

    /**
     * Finds the rules of where buildings may stand.
     *
     * @return the placement rules
     * @implSpec The native placement test of the game as the placement preview runs it, with the remembered resources of this view
     *         ({@link ScrPlacementRules}, {@link RememberedResources}).
     */
    @Override
    public @NotNull ScrPlacementRules findPlacementRules() {
        return this.placementRules;
    }

    /**
     * Returns the terrain of the game. It changes while the game runs ({@link GameTerrain#addListener}); its map terrain is the map as loaded
     * ({@link GameTerrain#getMapTerrain()}).
     *
     * @return the terrain of the game
     * @implSpec The engine game's terrain, whose layers read the game's tiles and tile flags; a game without a map model shows a snapshot of its
     *         tiles and buildability ({@link ScrTerrainGrid#createTileTerrainGrid()}), taken once.
     */
    @Override
    public @NotNull GameTerrain getTerrain() {
        GameTerrain terrain = this.game.getEngineGame().findTerrain();

        if (terrain != null) {
            return terrain;
        }

        GameTerrain snapshot = this.terrainSnapshot;

        if (snapshot == null) {
            TerrainGrid grid = this.game.getTerrain().createTileTerrainGrid();

            grid.seal();

            snapshot             = new GameTerrain(grid);
            this.terrainSnapshot = snapshot;
        }

        return snapshot;
    }

    /**
     * Creates an {@link IntUnaryOperator} instance that reads the game's tile IDs by row-major tile index of the shown map
     * ({@link #getShownMapWidth}) through the {@link TerrainLayerKey#TILE} layer of its terrain ({@link #getTerrain}), which has the loaded size;
     * once the game changed the map's size, it reads them from the map. The reader reads at every call, so it shows the tile changes of a running
     * game.
     *
     * @return the created {@link IntUnaryOperator} instance
     * @throws IllegalArgumentException if the terrain has no tile layer
     */
    public @NotNull IntUnaryOperator createTileReader() {
        TerrainLayer tileLayer = this.getTerrain().getLayer(TerrainLayerKey.TILE);
        int columnCount = tileLayer.getGrid().getColumnCount();
        GameMap map = this.getMap();

        return tileIndex -> map.isResized() ? map.getTileId(this.getMapTileIndex(tileIndex))
                                            : tileLayer.get(tileIndex % columnCount, tileIndex / columnCount);
    }

    /**
     * Returns the units of the game in pool order. A view may refill the same list at the next call.
     *
     * @return the units at the time of the call, a read-only list
     * @implSpec The active creation list of the SC:R unit pool, in list order.
     */
    @Override
    public @NotNull List<org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit> getUnits() {
        UnitPool pool = this.game.getUnitSystem().getUnitPool();

        this.units.clear();

        if (pool != null) {
            for (int poolIndex = pool.getFirstCreatedIndex(true); poolIndex != NO_POOL_INDEX; poolIndex = pool.getNextCreatedIndex(poolIndex)) {
                this.units.add(pool.getUnit(poolIndex));
            }
        }

        return this.unitList;
    }

    /**
     * Returns the dying units ({@link UnitLifecycleState#DYING}) in the order they died. They keep their owner,
     * type, position and visual until their slot is freed, are not among {@link #getUnits()} and are never found by {@link #findUnits} or
     * {@link #findUnitAt}. A view may refill the same list at the next call.
     *
     * @return the dying units at the time of the call, a read-only list
     * @implSpec The retired slots of the engine unit pool: the SC:R units on the native dead list until their death animation ends.
     */
    @Override
    public @NotNull List<org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit> getDyingUnits() {
        EntityPool<org.fogofwarlabs.sc4j.engine.entity.Unit> pool = this.game.getEngineGame().getPool(org.fogofwarlabs.sc4j.engine.entity.Unit.KIND);

        this.dyingUnits.clear();

        for (org.fogofwarlabs.sc4j.engine.entity.Unit unit = pool.findFirstRetired(); unit != null; unit = pool.findNextRetired(unit)) {
            this.dyingUnits.add(unit);
        }

        return this.dyingUnitList;
    }

    /**
     * Returns the read-only state of a unit.
     *
     * @param unit the unit
     * @return the unit's view
     * @implSpec The view of the unit's pool slot, created on first use; the unit is an SC:R unit of the game.
     */
    @Override
    public @NotNull ScrUnitView getUnitView(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        int index = unit.getIndex();

        if (index >= this.unitViews.length) {
            UnitPool pool = this.game.getUnitSystem().getUnitPool();
            ScrUnitView[] views = new ScrUnitView[Math.max(index, pool != null ? pool.getCapacity() : 0) + 1];

            System.arraycopy(this.unitViews, 0, views, 0, this.unitViews.length);
            this.unitViews = views;
        }

        ScrUnitView view = this.unitViews[index];

        if (view == null || view.unit != unit) {
            view = new ScrUnitView(Unit.of(unit));

            this.unitViews[index] = view;
        }

        return view;
    }

    /**
     * Returns the projectiles in flight in pool order. A view may refill the same list at the next call.
     *
     * @return an empty list
     */
    @Override
    public @NotNull List<@NotNull ProjectileView> getProjectiles() {
        return List.of();
    }

    /**
     * Finds the placed units whose bounds overlap a world rectangle, edges inclusive, through the game's spatial index, in its order.
     *
     * @param left   the left edge
     * @param top    the top edge
     * @param right  the right edge
     * @param bottom the bottom edge
     * @param result the collection the found units are added to
     * @implSpec Scans the units in creation list order.
     */
    @Override
    public void findUnits(int left, int top, int right, int bottom, @NotNull Collection<org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit> result) {
        for (org.fogofwarlabs.sc4j.engine.entity.Unit unit : this.getUnits()) {
            ScrUnitView view = this.getUnitView(unit);

            if (view.isPlaced() && view.getLeft() <= right && view.getRight() >= left && view.getTop() <= bottom && view.getBottom() >= top) {
                result.add(unit);
            }
        }
    }

    /**
     * Finds the placed unit whose bounds hold a world position and whose bottom edge is lowest, the first in pool order among equals.
     *
     * @param x the world x
     * @param y the world y
     * @return the unit, or {@code null} if no unit holds the position
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit findUnitAt(int x, int y) {
        org.fogofwarlabs.sc4j.engine.entity.Unit found = null;
        int foundBottom = Integer.MIN_VALUE;

        for (org.fogofwarlabs.sc4j.engine.entity.Unit unit : this.getUnits()) {
            ScrUnitView view = this.getUnitView(unit);

            if (view.isPlaced() && x >= view.getLeft() && x <= view.getRight() && y >= view.getTop() && y <= view.getBottom() &&
                (found == null || view.getBottom() > foundBottom)) {
                found       = unit;
                foundBottom = view.getBottom();
            }
        }

        return found;
    }

    /**
     * Checks whether a player currently sees a world position.
     *
     * @param player the player
     * @param x      the world x
     * @param y      the world y
     * @return {@code true} if the player sees the position, {@code false} otherwise
     */
    @Override
    public boolean isVisible(@NotNull Player player, int x, int y) {
        return this.game.getEngineGame().getSystem(VisibilitySystem.KEY).isVisible(player, x, y);
    }

    /**
     * Checks whether a player has ever seen a world position.
     *
     * @param player the player
     * @param x      the world x
     * @param y      the world y
     * @return {@code true} if the position is explored, {@code false} otherwise
     */
    @Override
    public boolean isExplored(@NotNull Player player, int x, int y) {
        return this.game.getEngineGame().getSystem(VisibilitySystem.KEY).isExplored(player, x, y);
    }

    /**
     * Checks whether a player sees a unit.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the player sees the unit, {@code false} otherwise
     */
    @Override
    public boolean isUnitVisible(@NotNull Player player, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        return this.game.getEngineGame().getSystem(VisibilitySystem.KEY).isUnitVisible(player, unit);
    }

    /**
     * @return the resource kinds the resource bar shows, in their order
     * @implSpec Minerals and gas.
     */
    @Override
    public @NotNull List<@NotNull ResourceKind> getResourceKinds() {
        return RESOURCE_KINDS;
    }

    /**
     * Returns the amount of a resource a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @return the amount
     */
    @Override
    public int getResourceAmount(@NotNull Player player, @NotNull ResourceKind resourceKind) {
        return this.game.getEngineGame().getSystem(EconomySystem.KEY).getAmount(player, resourceKind);
    }

    /**
     * @return the capacity kinds the resource bar shows, in content order
     */
    @Override
    public @NotNull List<@NotNull CapacityKind> getCapacityKinds() {
        return this.game.getEngineGame().getContent().getDefinition().getTypes(CapacityKind.KIND).getTypes();
    }

    /**
     * Returns the capacity of a kind a player's units use.
     *
     * @param player the player
     * @param kind   the capacity kind
     * @return the used capacity
     * @implSpec The supply the SC:R economy counts for the race of the player's slot.
     */
    @Override
    public int getCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind) {
        return this.game.getEngineGame().getSystem(EconomySystem.KEY).getCapacityUsed(player, kind, this.getPlayerView(player).findFaction());
    }

    /**
     * Returns the capacity of a kind a player's units provide.
     *
     * @param player the player
     * @param kind   the capacity kind
     * @return the provided capacity
     * @implSpec The supply the SC:R economy counts for the race of the player's slot.
     */
    @Override
    public int getCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind) {
        return this.game.getEngineGame().getSystem(EconomySystem.KEY).getCapacityProvided(player, kind, this.getPlayerView(player).findFaction());
    }

    private @NotNull ScrUnitTypeView getUnitTypes() {
        return this.game.requireGameData().getUnitTypes();
    }
}
