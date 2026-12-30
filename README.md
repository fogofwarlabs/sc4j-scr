<h1 align="center">
  <img src="docs/branding/icon.svg" alt="SC:R logo" width="160">
  <br>
  SC:R
</h1>

<p align="center">StarCraft: Remastered as an SC4J mod.</p>

<p align="center">
  <a href="https://github.com/fogofwarlabs/sc4j-scr/releases"><img src="https://img.shields.io/github/v/release/fogofwarlabs/sc4j-scr" alt="Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-blue" alt="License: Apache-2.0"></a>
</p>

<p align="center"><b>English</b> | <a href="README.ko.md">한국어</a></p>

---

The SC:R mod runs StarCraft: Remastered on [SC4J](https://github.com/fogofwarlabs/sc4j). Its id is `scr` and its jar `scr.jar`. It reads the game data from the user's own StarCraft: Remastered installation.

Supported game build: StarCraft: Remastered 1.23.10.13515.

- [Install](#install)
- [Build from source](#build-from-source)
- [Start a map](#start-a-map)
- [Tests](#tests)
- [Repository layout](#repository-layout)
- [Documentation](#documentation)
- [Contributing](#contributing)
- [Releases](#releases)
- [Licence](#licence)

## Install

In the SC4J launcher, install the mod from the repository `fogofwarlabs/sc4j-scr`; the mod catalog lists it as StarCraft: Remastered.

The mod setting "StarCraft: Remastered folder" names the installation: the folder with `.build.info` and `x86_64/StarCraft.exe` (Windows) or `x86_64/StarCraft.app` (macOS). The launcher looks for it in the usual install locations and asks for it when it finds none. When the mod first reads the folder, SC4J asks whether it may; with "Always allow" it does not ask again.

StarCraft: Remastered has no Linux version. On Linux, use an installation made with Wine, Proton or Lutris, or a copy of an installation folder. SC4J reads the folder itself and needs no Wine to run.

## Build from source

Building needs JDK 25. Run the commands from the repository root; on Linux and macOS use `./gradlew` instead of `.\gradlew.bat` and `/` in paths.

```powershell
git clone https://github.com/fogofwarlabs/sc4j-scr.git
cd sc4j-scr
.\gradlew.bat build
```

The engine version is `sc4jVersion` in `gradle.properties`, resolved from Maven Central (snapshot versions from its snapshot repository). An engine checkout at `../sc4j`, or at `-Psc4j.engine.dir=<folder>`, takes its place; `-Psc4j.engine.local=false` uses the published engine instead.

The Gradle property `sc4j.data` names the StarCraft: Remastered installation for the tasks that need it. Set it as `sc4j.data=<folder>` (forward slashes) in `gradle.properties` of the Gradle user home (`%USERPROFILE%\.gradle` on Windows, `~/.gradle` on Linux and macOS), with `-Psc4j.data=<folder>`, or in CI with `ORG_GRADLE_PROJECT_sc4j.data`.

| Command | Result |
|---|---|
| `.\gradlew.bat jar` | `build/libs/scr.jar` |
| `..\sc4j\gradlew.bat -p ..\sc4j devInstall` | engine development install in `../sc4j/build/dev-install/` |
| `.\gradlew.bat installMod` | copies `scr.jar` into `mods/` of that development install, or of `-Psc4j.install=<folder>` |
| `.\gradlew.bat :run` | runs `scr.jar` with the user data of that install, or of `build/sc4j-run/` when there is none |
| `..\sc4j\gradlew.bat -p ..\sc4j runDevLauncher` | opens the launcher of the development install |

When the install has no `userdata/shared-settings.json` yet, `installMod` creates it with `sc4j.data` as the StarCraft: Remastered folder.

## Start a map

Mod arguments follow `--` on the runtime command line, for example `.\gradlew.bat :run --args="-- --melee <map> --computer zerg,protoss"`.

| Argument | Effect |
|---|---|
| `--melee <map>` | starts the map as a melee single-player game; needs `--computer` unless `--lan` is given |
| `--ums <map>` | starts the map as a Use Map Settings single-player game |
| `--race <race>` | local race: `terran`, `zerg`, `protoss` or `random` |
| `--computer <races>` | races of the computer slots, comma-separated |
| `--game-speed <speed>` | game speed, `0` (Slowest) to `6` (Fastest) |
| `--lan` | hosts the map as a LAN game on UDP port 6118 and starts it once the lobby's start checks pass; excludes `--slot` and `--name` |

A game started with `--lan` runs with the rules of a multiplayer game. The lobby takes the local race and, in melee, the computer slots of `--computer`. A map the client cannot host shows the create game error, then the LAN game list.

The runtime's `--hidden`, before `--`, runs the client without showing its window and without sound; it needs `--smoke`, `--frames <count>` or the runtime's `--input-script <file>`. A hidden run with an input script plays on as a player's game does, through the end of the game and the score screen.

## Tests

| Command | Runs | Needs |
|---|---|---|
| `.\gradlew.bat build` | unit tests and checks | nothing |
| `.\gradlew.bat integrationTest` | `@RequiresInstallation` tests, GPU tests | `sc4j.data`, a GPU (`-Psc4j.render.smoke=false` skips the GPU tests) |
| `.\gradlew.bat corpusTest` | `@CorpusTest` long runs | `sc4j.data` and the folders below; a test without its folder is skipped |

| Property | Folder |
|---|---|
| `sc4j.replays` | replay corpus root (`sc4j.replays.limit`: files to parse) |
| `sc4j.maps` | maps, including large EUD maps |
| `sc4j.corpus` | replays that the corpus survey plays |

## Repository layout

| Path | Contents |
|---|---|
| `scr-data` | data files, content tables, extension API for added units |
| `scr-game` | units, orders, combat, computer players, triggers, replays, saved games |
| `scr-render` | game screen renderer |
| `scr-net` | LAN and Beacon.Link play |
| `scr-client` | client: menus, game screen, audio, replay playback |
| `scr-benchmark` | JMH benchmarks (not in `scr.jar`) |
| `sc-recorder` | frame recorder for StarCraft: Remastered (not in `scr.jar`) |
| `mod.properties` | modules and compiler arguments of `scr.jar` |
| `build-logic/` | Gradle conventions |
| `docs/` | recorder file format, launcher art |
| `licenses/` | third-party licence texts |

## Documentation

| Document | Topic |
|---|---|
| [SCRECBIN format](docs/sc-recorder-format.md) | file format and capture of `sc-recorder` |
| [Branding](docs/branding/README.md) | launcher icon and banners, PNG export |
| [Mod author guide](https://github.com/fogofwarlabs/sc4j/blob/main/docs/mod-guide.md) | making an SC4J mod |

## Contributing

Follow the engine's [contributing guide](https://github.com/fogofwarlabs/sc4j/blob/main/CONTRIBUTING.md). Run `integrationTest` when you have the installation. Do not commit game data or anything extracted from it.

## Releases

On `develop`, set `version=X.Y.Z` and a released `sc4jVersion` in `gradle.properties`. Merge a pull request from `develop` into `main` titled ``Release version `X.Y.Z` `` with a merge commit. The push to `main` creates the GitHub release `vX.Y.Z` with `scr.jar` and `scr.jar.sha256`.

## Licence

[Apache License 2.0](LICENSE). Third-party material: [NOTICE](NOTICE), [`licenses/`](licenses/).

StarCraft is a trademark of Blizzard Entertainment, Inc. SC4J is not affiliated with or endorsed by Blizzard Entertainment.
