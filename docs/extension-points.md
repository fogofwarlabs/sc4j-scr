# Extension points for variants

**English** | [한국어](extension-points.ko.md)

A variant is a mod built from the sources of the SC:R mod, with its own mod id and jar. [SC:R Enhanced](https://github.com/fogofwarlabs/sc4j-scr-enhanced) is a variant. The extension points are interfaces of the SC:R mod that a variant implements to add or change behaviour without a change to the sources of the SC:R mod.

- [Build of a variant](#build-of-a-variant)
- [Registration](#registration)
- [The points](#the-points)
- [Order of the calls](#order-of-the-calls)
- [Game plugins](#game-plugins)
- [Local client](#local-client)
- [Start countdown](#start-countdown)
- [Waiting for players](#waiting-for-players)
- [Simulation plugins](#simulation-plugins)
- [Added units and graphics](#added-units-and-graphics)
- [Stat modifiers](#stat-modifiers)
- [State of a plugin](#state-of-a-plugin)
- [Drawing with the HD renderer](#drawing-with-the-hd-renderer)
- [Identity](#identity)
- [Limits](#limits)

The Javadoc of each interface describes its methods.

## Build of a variant

The Gradle plugin `org.fogofwarlabs.sc4j.scr.patch` (`build-logic/`) builds a variant. The repository of the variant holds the SC:R mod in the folder `scr`, for example as a git submodule at a fixed commit.

| Path in the variant | Contents |
|---|---|
| `scr/` | the SC:R mod |
| `src/mod/` | classes and resources of the variant |
| `overlay/<module>/src/main/...` | files that replace a file of the SC:R mod or add one, such as the manifest `sc4j-mod.json` |
| `overlay.lock`, `overlay-base/` | hash and copy of the SC:R mod file that each overlay file replaces |

The build copies the main sources of the SC:R mod, puts the overlay over them and compiles the result together with `src/mod`. The classes of the variant can use every public class of the SC:R mod, and an overlay file can replace any class.

`settings.gradle` of the variant includes the build of the SC:R mod and its Gradle conventions, and takes the mod plugin of the engine version that the SC:R mod names:

```groovy
pluginManagement {
    includeBuild('scr/build-logic')
    repositories {
        mavenCentral()
    }
    def scrProperties = new Properties()
    file('scr/gradle.properties').withReader('UTF-8') { reader -> scrProperties.load(reader) }
    plugins {
        id 'org.fogofwarlabs.sc4j.mod' version scrProperties.getProperty('sc4jVersion')
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = 'my-variant'

includeBuild('scr')
```

While `sc4jVersion` is a snapshot version, both lists of repositories also need `https://central.sonatype.com/repository/maven-snapshots/`. `build.gradle` applies the two plugins in this order:

```groovy
plugins {
    id 'org.fogofwarlabs.sc4j.mod'
    id 'org.fogofwarlabs.sc4j.scr.patch'
}

sc4jMod {
    id = 'my-variant'
}
```

| Task | Effect |
|---|---|
| `cloneScrMod` | writes the main sources of the SC:R mod with the overlay into `build/clone`; runs before each compilation. It fails for a changed file of the SC:R mod, for an overlay file that `overlay.lock` does not record and for a recorded file that is no longer in the overlay |
| `overlayDiff` | prints, for each overlay file whose SC:R mod file changed, the change of the SC:R mod and the change of the overlay |
| `acceptOverlay` | records the present SC:R mod file of each overlay file in `overlay.lock` and `overlay-base/`. Run it after a file was added to the overlay or removed from it, and after a change was merged |
| `jar` | builds the jar of the variant |

| Way | After an update of `scr` |
|---|---|
| Extension point | the variant compiles as before while the interface is the same |
| Overlay | the build stops when a replaced file changed, until the change is merged into the overlay file |

An overlay changes what has no extension point. A variant can use both.

## Registration

An extension is a class with a public constructor without parameters. The resource `META-INF/services/<full name of the interface>` in `src/mod/resources` names it, one class per line.

- The order of the lines is the extension order.
- The SC:R mod creates each class once. A class that is named for several points has one instance.
- The SC:R mod itself names no extension.

## The points

| Interface | Package | Extends |
|---|---|---|
| `ScrDataExtension` | `org.fogofwarlabs.sc4j.scr.data.extension` | largest accepted scenario size, more file name extensions of maps |
| `ScrContentExtension` | `org.fogofwarlabs.sc4j.scr.game.extension` | installed data and the tables of each game: added unit types, weapons and graphics, changed values |
| `ScrSimulationExtension` | `org.fogofwarlabs.sc4j.scr.game.extension` | game definition, simulation plugins, EUD memory, pause rule, computers in the slots of humans, saved-game layouts |
| `ScrGameExtension` | `org.fogofwarlabs.sc4j.scr.game.extension` | presentation and local input of a game, through game plugins |
| `ScrNetworkExtension` | `org.fogofwarlabs.sc4j.scr.net.extension` | LAN join version, start countdown of the lobby, countdown of the waiting-for-players dialog, rules of Beacon.Link games that run on the engine |
| `ScrClientExtension` | `org.fogofwarlabs.sc4j.scr.client.extension` | shown map and chat texts, texts of dialog controls, caret keys of the chat line, slash commands, functions for external programs |

With several extensions of one point:

| Interface | Several extensions |
|---|---|
| `ScrDataExtension` | the largest scenario size applies; the map file extensions of all are used |
| `ScrContentExtension` | all are called in extension order; each finds the values of the previous ones |
| `ScrSimulationExtension` | all extend the definition and create their memory source and plugin; the first pause rule and the first saved-game layout apply; one extension is enough to allow computers in the slots of humans |
| `ScrGameExtension` | each creates its own plugin |
| `ScrNetworkExtension` | the first rules, the first start countdown and the first countdown of the waiting-for-players dialog apply; two different join versions are an error |
| `ScrClientExtension` | the first text presenter and the first text of a key apply; the commands and the control functions of all are registered; one extension is enough to allow the caret keys |

## Order of the calls

Start of a run:

1. `ScrClientExtension.createTextPresenter`
2. `ScrContentExtension.extendInstalledData`, after the installed data is loaded
3. `ScrSimulationExtension.extendDefinition`, after the SC:R simulation and the content are registered
4. `onRunOpened`
5. `onClientStarted`, if the run has a client
6. `ScrClientExtension.registerCommands`
7. `ScrClientExtension.registerControlFunctions`, if the client has a control (`--control`)

`onRunOpened`, `onClientStarted`, `onRunClosed` and `getLaunchOptions` are methods of `ScrRunListener`, which `ScrGameExtension` and `ScrSimulationExtension` extend. The game extensions are called first, then the simulation extensions. `onRunClosed` is called in reverse order. `getLaunchOptions` can be called before the run opens and more than once.

Creation of a game:

1. `ScrSimulationExtension.createMemorySource`
2. `ScrSimulationExtension.createPlugin`
3. `ScrGameExtension.createPlugin`
4. `ScrContentExtension.extendGameData`, before the settings of a Use Map Settings map apply

When the game closes, the SC:R mod closes the game plugins and then the simulation plugins, each in reverse extension order. A new game, a replay and a loaded saved game each have new plugins.

## Game plugins

`ScrGameExtension.createPlugin` returns a `ScrGamePlugin` or `null`. A game plugin changes what the local machine shows and receives the local input. It changes no simulation state.

`ScrGamePlugin` has the methods that every plugin receives: `onAddressSpaceCreated`, `onFramePlayed` and `close`. Each role is an interface that extends it:

| Role | Purpose | Several plugins of the role |
|---|---|---|
| `ScrInputPlugin` | keys, mouse buttons, mouse wheel over the map, chat lines, command card buttons, blocked camera input | an input goes to the plugins in order until one consumes it; one plugin is enough to block a camera input or to keep the pointer at the resume |
| `ScrImagePlugin` | graphics, frame and draw function of sprite images | first answer |
| `ScrTerrainPlugin` | pictures of terrain tiles, brightness of explored tiles | first answer |
| `ScrConsolePlugin` | visibility, placement, art and resource icons of the console | one plugin is enough to hide the console or to make the play view the whole height; else first answer |
| `ScrOverlayPlugin` | picture over the game screen, lists of shapes, texts and pictures | first picture; the lists of all plugins |
| `ScrSoundPlugin` | sound files of game sounds | first answer |
| `ScrMessagePlugin` | text of the pause and resume messages | first answer |
| `ScrWaitDialogPlugin` | lines and added controls of the waiting-for-players dialog | first line; a press goes to the plugins in order until one consumes it |
| `ScrTriggerPlugin` | observes the triggers and the executed trigger actions of the map | all plugins in order |

A plugin with several roles is one object that implements several interfaces. The extension returns it once:

```java
public final class DarkMapExtension implements ScrGameExtension {
    private static final class DarkMapPlugin implements ScrInputPlugin, ScrTerrainPlugin {
        private boolean dark;

        @Override
        public boolean onChatInput(String text) {
            if (!text.equals("dark")) {
                return false;
            }

            this.dark = !this.dark;

            return true;
        }

        @Override
        public int findExploredFogLevel() {
            return this.dark ? 0 : -1;
        }
    }

    @Override
    public ScrGamePlugin createPlugin(Game game) {
        return new DarkMapPlugin();
    }
}
```

The chat line `dark` switches the explored tiles that are not visible to black and back, only on the local machine.

`Game.getGamePlugins()` returns the plugins of a game, all of them and those of each role.

`ScrTriggerPlugin` is called while the triggers run:

- `onTriggerReached` is called once for each trigger that the evaluation of a player reaches, before its conditions are tested, also for a disabled trigger. The address is that of its conditions, the start of its record, in the classic memory layout, or 0 in a game that does not run its triggers from this memory.
- `onActionExecuted` is called once for each executed action, after it. An action that waits is reported once, when it ends. The place in the trigger and the type of the action are given.
- The triggers of a mission briefing are not reported.
- Rollback and replay seeking run frames again, and their triggers are reported again.

## Local client

`Game.getLocalClient()` returns the `ScrLocalClient` of a game: what the local machine shows, the local input, and the requests for the local player. `getGame` returns its game.

`ScrClientExtension` receives a supplier of the local client of the running game in two methods. The supplier of `registerControlFunctions` also returns that of the last game, until the next one is loaded or the session of the last one is closed:

| Method | Registers | Called |
|---|---|---|
| `registerCommands` | slash commands at the `ConsoleCommandRegistry` | once at the start of the client |
| `registerControlFunctions` | script functions (`addConsoleApi`) and protocol domains (`addDomain`) at the `ClientControl` of the engine | once at the start of a client with a control |

An external program calls these functions in the same way as the objects `memory` and `view` of the SC:R mod ([Client control](https://github.com/fogofwarlabs/sc4j/blob/main/docs/client-control.md)).

| Getter | Contents |
|---|---|
| `getLocalView`, `getLocalDisplay`, `getCameraZoom` | screen position, mouse position, last drawn game screen, zoom |
| `getLocalInterface`, `getLocalKeyStates`, `getLocalSelection` | mouse buttons, chat mode, keys, selection |
| `getMessageLines`, `getStatTextOverrides`, `getButtonStates` | message area, replaced `stat_txt` strings, command card buttons |
| `getModCommandSubmitter`, `getPauseRequester`, `getSaveRequester` | commands of the mod, pause and resume, saved game of a replay |

The values differ between the machines of a network game, so a simulation plugin does not decide by them. `getModCommandSubmitter`, `getPauseRequester`, `getSaveRequester` and `getCameraZoom` can return `null`, for example in a game without a client. The client and the session supply them after the plugins are created: a plugin reads them at each use.

## Start countdown

After the host starts a game, the native lobby counts 120 lobby steps before the game loads. A step takes at least 50 milliseconds, so the countdown takes about 6 seconds. `ScrNetworkExtension.findStartCountdownSteps` returns another number of steps (`0` or more) or `null` for 120 steps.

- `0` gives the shortest countdown. The lobby counts at least 8 steps, about 0.4 seconds. In this time the last requests of the players, the answers of the host and the game seed reach every player.
- Every client counts for itself. Clients with different countdowns do not start the same game. A variant with a start countdown therefore needs its own LAN join version ([Identity](#identity)) and changes it when it changes the countdown.
- The countdown applies to games on the local network and to Beacon.Link games with the native lobby. It also applies to saved games and before a mission briefing. The lobby shows its seconds.
- A room that runs on the engine keeps the countdown of 6 seconds.

## Waiting for players

In a game on the native session, the waiting-for-players dialog opens when the turns of a player are missing for 2.5 seconds, also while the player still loads the game. It counts down 45 seconds and then enables "Drop Players". `ScrNetworkExtension.findWaitCountdownSeconds` returns another countdown in seconds (`0` or more) or `null` for 45 seconds. The SC:R mod calls it once per started game.

- A dialog that opens within two minutes after the previous one closed starts two seconds below the last count of the previous one, at least at `0`.
- The countdown applies to the local client only. The clients of a game can have different countdowns.
- Every player can press the button when the countdown of its own client ends. A press drops the players that do not respond for all clients at the same turn; a player that still loads the game can be one of them. If fewer players respond than do not respond, or the local network is offline, the player who presses leaves the game instead.
- The lobby and the mission briefing do not use this countdown.
- A game that runs on the engine has the times of its rules (`ScrNetworkRules.getWaitingTimes`).

## Simulation plugins

`ScrSimulationExtension.createPlugin` returns a `ScrSimulationPlugin` or `null`. A simulation plugin takes part in the simulation and runs at the same place on every machine of a network game and in every replay.

| Methods | Purpose |
|---|---|
| `onFrameStarted` | called in each frame before the triggers |
| `onEvent` | called when something happens, such as `UnitCreatedEvent` or `UnitDiedEvent` |
| `decide` | changes the values of a decision: `OrderDecision`, `TargetAcquisitionDecision`, `WeaponDamageDecision` |
| `onModCommand` | receives a command that a player sent with the mod command submitter |
| `allowsSave`, `allowsReplay` | refuses saved games or the replay; one plugin is enough to refuse |

The events and the decisions are in the package `org.fogofwarlabs.sc4j.scr.game.extension.simulation`. A decision goes through all plugins in extension order. A plugin that changes the game because of an event does so at the next `onFrameStarted`. A plugin draws no numbers from the random generator of the game.

A game plugin changes the simulation only through a mod command: it sends the command with `getModCommandSubmitter()`, and the simulation plugins of all machines receive it in the same frame.

## Added units and graphics

`ScrContentExtension.extendInstalledData` adds unit types and graphics to the installed data, before the first game is created. The package `org.fogofwarlabs.sc4j.scr.content` holds their classes.

| Registration | Adds |
|---|---|
| `GameData.getAddedUnitTypes()` | unit types (`ScrAddedUnitType`) and weapons (`ScrAddedWeapon`) |
| `GameData.getAddedGraphics()` | images, sprites, flingies, iscripts, portraits, command icons and wireframes (`ScrAddedImage`, `ScrAddedSprite`, `ScrAddedFlingy`, `ScrAddedScript`, `ScrModPortrait`, `ScrModSheetFrame`, `ScrModWireframe`) |

A unit type starts with the values of a native type, and its builder changes them:

```java
@Override
public void extendInstalledData(GameData installed) {
    installed.getAddedUnitTypes().add(
            new ScrAddedUnitType.Builder(new UnitType(ContentId.of("my-variant", "scout-marine")), "Scout Marine",
                                         ScrUnits.TERRAN_MARINE, installed.getUnits())
                    .setValue(UnitsDat.MINERAL_COST, 75)
                    .setTrainButton(new ScrAddedUnitType.TrainButton(ScrUnits.TERRAN_BARRACKS, 5, 's', "Train Scout Marine"))
                    .build()
    );
}
```

- Each `add` method returns the id of the entry. An entry names another one by this id: an image the iscript (`ImagesDat.ISCRIPT`), a sprite the image (`SpritesDat.IMAGE`), a flingy the sprite (`FlingyDat.SPRITE`), a unit type the flingy (`UnitsDat.FLINGY_TYPE`).
- A unit type runs the build requirements of its base type, or its own `ScrRequirementScript`.
- `ScrAddedImage.Builder.setGraphics` gives an image its own frames: `ScrModGraphics` names a GRP file and optionally an anim file for HD and for HD2. Without them the image shows the frames of its base image.

`ImageFileWriterUtils` (package `org.fogofwarlabs.sc4j.scr.data.format.image`) writes these files from the pixels of a variant's own art:

| Method | File |
|---|---|
| `encodeGrp` | GRP file of SD frames with palette indices, at most 255 pixels wide and high |
| `encodeDxt5` | DDS file with one DXT5 texture, from RGBA pixels |
| `encodeAnim` | anim file with one entry: the frames and the DDS textures of its layers, such as `diffuse` and `teamcolor` |
| `encodeDdsGrp` | `.dds.grp` file with one DDS texture for each frame, for command icons and wireframes |

## Stat modifiers

A stat modifier of the engine changes a value of the units. `ScrSimulationExtension.extendDefinition` adds it to the content of the games:

```java
@Override
public void extendDefinition(GameDefinition.Builder definition) {
    definition.getContent().addModifier(Stat.HIT_POINTS, (query, value) -> query.getPlayer().getIndex() == 7 ? value * 2 : value);
}
```

The units of player 8 have twice the maximum hit points.

| Stat | Value that the modifier gets |
|---|---|
| `Stat.HIT_POINTS` | maximum hit points, in 1/256 points |
| `Stat.TOP_SPEED` | speed after the speed upgrades, Stim Packs and Ensnare, in 1/256 pixels per frame |
| `Stat.ACCELERATION` | acceleration after the same effects |
| `Stat.WEAPON_RANGE` | maximum range after the native bonuses, in pixels |
| `Stat.WEAPON_DAMAGE` | damage of a weapon after its upgrade, in points |
| `Stat.ARMOR`, `ScrStats.SHIELD_ARMOR` | armor after its upgrade, in 1/256 points |
| `Stat.SIGHT_RANGE`, `Stat.TARGET_ACQUISITION_RANGE` | range after its upgrade, in tiles |
| `ScrStats.MAXIMUM_ENERGY` | maximum energy after its upgrade, in 1/256 points; not for a hero |
| `ScrStats.HANGAR_CAPACITY` | number of Interceptors or Scarabs; only for a type with a hangar |
| `ScrStats.SPEED_UPGRADE`, `ScrStats.COOLDOWN_UPGRADE` | `1` with the native upgrade, else `0`; a result above `0` gives the unit the upgrade; only for a type that has a speed upgrade or always moves at its upgraded speed |

- A modifier of another engine stat, such as `Stat.WEAPON_COOLDOWN`, has no effect.
- `StatQuery.findUnit()` returns the unit. It returns `null` for `Stat.WEAPON_DAMAGE`.
- `StatQuery.findUnitType()` and, for a unit stat, `findSubject()` return `null` for a unit whose type the content does not have. EUD triggers can write such a type.
- A new speed or acceleration applies when the game recalculates the movement of the unit: `MovementSystem.recalculateSpeed(unit)`.
- The modifiers of several extensions run in extension order, each on the result of the previous one. A modifier runs several times a frame and changes no state.

A value for each unit, which a modifier reads, belongs in a column of the unit pool (`GameDefinition.Builder.addColumn`).

## State of a plugin

A game snapshot serves replay seeking and rollback. A plugin takes part in it with interfaces of the engine:

| Interface | Game plugin | Simulation plugin |
|---|---|---|
| `SnapshotContributor` | state that is the same on every machine | state between frames |
| `LocalSnapshotContributor` | state that depends on the local machine | - |
| `StateHashContributor` | - | state that the state hash covers |

- A game plugin without `SnapshotContributor` keeps its state when the game is restored.
- A simulation plugin without `SnapshotContributor` makes snapshots of the game impossible. A simulation plugin without state implements the interface and writes nothing.
- A saved game holds the state of a plugin only with a saved-game layout of the variant (`createSaveLayout`, `findSaveLayout`).

## Drawing with the HD renderer

Code of a variant that draws a scene with its own `HdSceneRenderer` loads the images first: `startPreload` starts the load, and `continuePreload`, called outside a scene, continues it until it returns `1`. Without the load, the renderer prepares an image in the background from its first use and does not draw it until it is ready. A single picture then lacks images.

## Identity

A variant with a `ScrSimulationExtension` runs games that the SC:R mod does not run. It needs a LAN join version other than that of the SC:R mod (`ScrNetworkExtension.findJoinVersion`); without one its LAN lobby does not open. A variant with a [start countdown](#start-countdown) needs one as well. The same applies to a variant whose `ScrContentExtension` adds entries or changes the tables and to one whose overlay changes the simulation; the SC:R mod does not check this. Only a variant that runs the same games as the SC:R mod can keep its LAN join version.

## Limits

- `ScrContentExtension` can add unit types, weapons, images, sprites, flingies, iscripts, portraits, command icons and wireframes. The numbers of orders, upgrades and technologies are fixed.
- The menu screens and the option dialogs have no extension point. An overlay changes them.
- Engine rooms (`ScrNetworkRules`) need Beacon.Link. LAN games keep the native lobby and session.
