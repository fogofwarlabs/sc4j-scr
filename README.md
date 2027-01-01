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
- [Control the client with an external program](#control-the-client-with-an-external-program)
- [Tests](#tests)
- [Repository layout](#repository-layout)
- [Documentation](#documentation)
- [Contributing](#contributing)
- [Releases](#releases)
- [Licence](#licence)

## Install

In the SC4J launcher, install the mod from the repository `fogofwarlabs/sc4j-scr`; the mod catalog lists it as StarCraft: Remastered.

The mod setting "StarCraft: Remastered folder" names the installation: the folder with `.build.info` and `x86_64/StarCraft.exe` (Windows) or `x86_64/StarCraft.app` (macOS). The launcher looks for it in the usual install locations and asks for it when it finds none. When the mod first reads the folder, SC4J asks whether it may; with "Always allow" it does not ask again.

The mod setting "StarCraft program" chooses between the 64-bit and the 32-bit StarCraft: Remastered for EUD maps that use a difference between the two. It applies to every game until the mod is closed; `--setting memoryLayout=x86` sets it for one run. Other maps play the same with both. In a game with several players, everyone needs the same choice on a map that uses the difference.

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
| `--ums <map>` | starts the map as a Use Map Settings single-player game after its briefing |
| `--skip-briefing` | starts without the briefing; only with `--ums` or `--join` |
| `--race <race>` | local race: `terran`, `zerg`, `protoss` or `random` (default: `terran`, with `--join` `random`) |
| `--computer <races>` | races of the computer slots, comma-separated |
| `--slot <number>` | slot of the local player, counted from `0` among the start locations of a melee map or the human slots of a Use Map Settings map (default: `0`) |
| `--game-speed <speed>` | game speed, `0` (Slowest) to `6` (Fastest, the default) |
| `--random-seed <number>` | random seed of the game (default: a seed from the clock) |
| `--name <name>` | name of the local player (default: `Player`; in a LAN game the name of the selected player ID, or `Guest`) |
| `--lan` | hosts the map of `--melee` or `--ums` as a LAN game and starts it when the players have joined; excludes `--slot` |
| `--lan-port <port>` | UDP port of the hosted LAN game (default: 6118) |
| `--lan-players <count>` | number of human players, the host included, with which the LAN game starts, `1` to `8` (default: the players of `--lan-slots` and the host, or 1) |
| `--lan-slots <name>:<slot>,...` | slots of players of the hosted LAN game by player name, for example `alice:2,bob:1`; a slot is the number of a player slot of the map, counted from `0` without the slots of the map's computers |

A game started with `--lan` runs with the rules of a multiplayer game. The lobby takes the local race and, in melee, the computer slots of `--computer`. If the map cannot be hosted, the port is in use or the room ends before the start of the game, the client ends with the reason and exit code 1.

With `--lan-slots` the host moves every listed player to its slot, in any order of joining, and starts the game when all of them are there. The host lists itself with its own `--name`. The names must be equal to the `--name` of the clients, also in upper and lower case. The last colon of an entry separates the slot, and a name with a comma cannot be listed. A player who is not listed gets a slot that no entry names, and the computers of `--computer` take other slots as well. A moved player keeps its race unless the map fixes the race of the slot. The joining clients need no option for this. In melee, and in a force with random start locations, the game distributes the players over the start locations when it starts, by the random seed. If the map does not have a listed slot, or the slot is closed or holds a computer, the host ends with the reason and exit code 1.

The runtime's `--join <host:port>`, before `--`, joins a LAN game in place of the main menu. A joining client uses `--name`, `--race` and `--skip-briefing`; the host sets the map, the computer players, the speed and the seed. The address `127.0.0.1` finds a game on the same computer. If other computers join the same game, use the network address of the host's computer on every client instead. A client that joins a game of its own computer in the menus uses a network address of the computer, not `127.0.0.1`. If no game is found at the address within 30 seconds, the join fails or the room ends before the start of the game, the client ends with the reason and exit code 1. Games of Beacon.Link are joined in the menus.

```powershell
.\gradlew.bat :run --args="-- --ums <map> --lan --lan-slots host:0,guest:2 --name host"
.\gradlew.bat :run --args="--join 127.0.0.1:6118 -- --name guest"
```

LAN games use every network interface of the computer. The runtime's `--setting lanBindAddress=<address>`, before `--`, limits the hosted, listed and joined LAN games to the interface with this IPv4 address; every client of the game needs an address that the others reach. With `127.0.0.1` on every client, the game stays on the computer.

A LAN game with a briefing starts when every player has pressed Start. A client with `--skip-briefing` reports this at once and then waits for the others.

The runtime's `--hidden`, before `--`, runs the client without showing its window and without sound; it needs the runtime's `--input-script <file>` or `--control <port>` as well. A hidden run continues after the end of the game to the score screen.

## Control the client with an external program

The runtime's option `--control <port>`, before `--`, opens a WebSocket through which an external program controls the client: it advances the game by ticks, sends key and mouse input, captures screenshots and runs JavaScript in the client. With port `0` the system chooses a free port; the runtime prints the address as `SC4J control: ws://...`.

```powershell
.\gradlew.bat :run --args="--control 0 --hidden -- --ums <map> --skip-briefing --random-seed 1"
```

Two arguments after `--` set the picture of the client and its screenshots. A controlled or hidden run uses the default options of the mod, not the saved ones, and does not save changes of them.

| Argument | Effect |
|---|---|
| `--window <width>x<height>` | size of the window for this run, also of a hidden one; at least `320x240` (default: `1280x720`) |
| `--renderer <graphics>` | `sd`, `hd2` (remastered graphics at half resolution) or `hd` (default: `hd`; `hd2` if the graphics device reports less than 1,500 MiB of video memory) |

The game is held before its first tick until the program advances it. A briefing before the game is not held: it waits for Start unless `--skip-briefing` is given. Controlled runs with the same map, map path, seed, input and memory writes have the same game state after every tick; an EUD map can read its own path. A held replay goes to an earlier or a later tick with the chat command `/seek <frame>`. `--control` excludes `--seek`, `--inspect-map` and `--focus-unit`.

A network game, started with `--lan` and `--join` or in the menus, is held and advanced in the same way. Each client holds only itself; the others wait for its turns and show the waiting dialog after 2.5 seconds. The time of a hold does not count for the waiting dialog of the held client.

Requests, events, errors and the script object `control` are described in the engine document [Client control](https://github.com/fogofwarlabs/sc4j/blob/main/docs/client-control.md). Scripts can also use two objects of this mod:

| Object | Use |
|---|---|
| `memory` | reads, searches and writes the classic StarCraft memory layout, which SC4J serves in every game, with or without EUD triggers |
| `view` | moves the view and converts between positions on the map, on the game screen and in the window |

The state of the game, such as units, players and resources, is read through `memory`; [Game memory for external programs](docs/control-memory.md) contains the addresses and the rules for reads and writes. `scr-control.d.ts` declares both objects, in `scr.jar` under `org/fogofwarlabs/sc4j/scr/client/control/`.

The event `Game.ended` contains the reason of the end. If the end stopped an advance, the response to `Game.advance` contains the same reason in `end`:

| `reason` | Meaning | `details` |
|---|---|---|
| `outcome` | the local player won, lost or drew | `result`: `victory`, `defeat` or `draw` |
| `finished` | the replay ended: its last tick ran, or its game ended before | |
| `eudFailure` | the map accessed an EUD address that StarCraft: Remastered does not support | `address`, and `code`: the number that the game's notice shows |
| `unsupported` | the game used a feature that SC4J does not support | `phase`: `load`, `start` or `tick`; `boundary`: the step of the game that failed, if known |
| `error` | the game failed | as for `unsupported` |
| `stalled` | a tick exceeded its time limit (`tickTimeLimit` of `Game.advance`) | as for `unsupported`, and `millis`: the limit; `player`: the slot of the player whose triggers or computer script ran; `address`: the address of a trigger |
| `dropped` | the client left an undecided network game because the connection to the other players was lost | |
| `left` | the game was left, for example by Restart Game | |

The triggers of an EUD map can form a cycle, and a computer script can jump back without a wait. Such a tick is ended at its next trigger or script command. `address` is present for triggers; it is the address of the conditions of the trigger that would run next. The two links of a trigger are the 8 bytes before this address. The trigger is one of the cycle, not necessarily the one with the wrong link. After the end, `memory` still reads the state of the unfinished tick. The limit does not end a tick that runs too long in another part of the game, or the loading of a game.

### Two clients in one LAN game

The program starts a host and a guest on the same computer and advances their game in steps of 100 ticks. After each step it compares the state hashes of the clients. It uses `startClient` and `connect` of the engine document [Client control](https://github.com/fogofwarlabs/sc4j/blob/main/docs/client-control.md), section 13.1.

```
node two-clients.mjs <install>\runtime\bin\sc4j-runtime.bat <install>\mods\scr.jar <map> <StarCraft: Remastered folder>
```

```js
const [runtime, mod, map, gameFolder] = process.argv.slice(2);
const start = (name, runtimeArguments, modArguments) => startClient(
    `"${runtime}" --mod "${mod}" --storage "${name}" --control 0 --hidden --setting gameFolder="${gameFolder}" --allow network ${runtimeArguments} -- --name ${name} --skip-briefing ${modArguments}`);
const clients = [start("host", "", `--ums "${map}" --lan --lan-players 2 --random-seed 1`), start("guest", "--join 127.0.0.1:6118", "")];
const calls = await Promise.all(clients.map(async client => connect(await client.address, (method, params) => console.log(method, params))));
const callAll = (method, params) => Promise.all(calls.map(call => call(method, params)));

try {
    await callAll("Game.enable");

    for (let step = 0; step < 10; step++) {
        const results = await callAll("Game.advance", {ticks: 100, timeLimit: 60000});
        const [host, guest] = await callAll("Game.getStateHash");

        console.log(results.map(result => result.stoppedBy), host.tick, host.sharedStateHash === guest.sharedStateHash);
    }
} finally {
    await Promise.allSettled(calls.map(call => call("Game.quit")));
}
```

- The first advance waits until the lobby has started the game.
- `--storage` gives each client its own folder; a guest without the map downloads it from the host into this folder.
- `--setting gameFolder=<folder>` names the StarCraft: Remastered installation and permits the clients to read it. `--allow network` permits them to use the network. An install with the folder in its settings, in which the user always allows both, needs neither.
- `sharedStateHash` is equal on every client after the same tick of the same game. It leaves out state that can differ between the clients, such as the marks of selected units and the memory of the triggers (switches, death counts).
- More clients join in the same way with a larger `--lan-players`. Without `--lan-slots` the slots depend on the order in which the players join, so the same seed gives the same game only with the same order.
- Several games on one computer need different values of `--lan-port`. The joining clients choose a free port if UDP port 6112 is in use.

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
| `sc4j.wasmtime.dir` | extracted wasmtime C API release of the platform, for the tests that run scripts |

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
| `build-logic/` | Gradle conventions of this build and of patch mods (`org.fogofwarlabs.sc4j.scr.patch`) |
| `docs/` | game memory for external programs, extension points, recorder file format, launcher art |
| `licenses/` | third-party licence texts |

## Documentation

| Document | Topic |
|---|---|
| [Game memory for external programs](docs/control-memory.md) | addresses and rules of the script object `memory` |
| [Extension points for variants](docs/extension-points.md) | interfaces that a mod built from the SC:R mod implements |
| [Client control](https://github.com/fogofwarlabs/sc4j/blob/main/docs/client-control.md) | control port of the SC4J runtime |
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
