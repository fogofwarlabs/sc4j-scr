<h1 align="center">
  <img src="docs/branding/icon.svg" alt="SC:R 로고" width="160">
  <br>
  SC:R
</h1>

<p align="center">스타크래프트: 리마스터를 SC4J 모드로.</p>

<p align="center">
  <a href="https://github.com/fogofwarlabs/sc4j-scr/releases"><img src="https://img.shields.io/github/v/release/fogofwarlabs/sc4j-scr" alt="Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-blue" alt="License: Apache-2.0"></a>
</p>

<p align="center"><a href="README.md">English</a> | <b>한국어</b></p>

---

SC:R 모드는 스타크래프트: 리마스터를 [SC4J](https://github.com/fogofwarlabs/sc4j/blob/main/README.ko.md)에서 실행합니다. 모드 id는 `scr`, jar는 `scr.jar`입니다. 게임 데이터는 사용자 본인의 스타크래프트: 리마스터 설치본에서 읽습니다.

지원하는 게임 빌드: 스타크래프트: 리마스터 1.23.10.13515.

- [설치](#설치)
- [소스에서 빌드](#소스에서-빌드)
- [맵 시작](#맵-시작)
- [외부 프로그램으로 클라이언트 제어하기](#외부-프로그램으로-클라이언트-제어하기)
- [테스트](#테스트)
- [저장소 구성](#저장소-구성)
- [문서](#문서)
- [기여](#기여)
- [릴리즈](#릴리즈)
- [라이선스](#라이선스)

## 설치

SC4J 런처에서 저장소 `fogofwarlabs/sc4j-scr`의 모드를 설치합니다. 모드 카탈로그에는 스타크래프트: 리마스터로 올라 있습니다.

모드 설정 "스타크래프트: 리마스터 폴더"는 설치본을 가리킵니다. `.build.info`와 `x86_64/StarCraft.exe`(Windows) 또는 `x86_64/StarCraft.app`(macOS)이 있는 폴더입니다. 런처는 보통 설치되는 위치에서 이 폴더를 찾고, 찾지 못하면 묻습니다. 모드가 이 폴더를 처음 읽을 때 SC4J가 허용할지 묻고, "항상 허용"을 켜면 다시 묻지 않습니다.

모드 설정 "스타크래프트 프로그램"은 EUD 맵이 64비트와 32비트 스타크래프트: 리마스터의 차이를 이용할 때 어느 쪽으로 실행할지 정합니다. 모드를 닫을 때까지 모든 게임에 적용되며, `--setting memoryLayout=x86`으로 한 번의 실행에만 정할 수도 있습니다. 다른 맵은 어느 쪽에서도 똑같이 진행됩니다. 여러 명이 하는 게임에서 이 차이를 이용하는 맵은 모두 같은 버전을 골라야 합니다.

스타크래프트: 리마스터는 Linux 버전이 없습니다. Linux에서는 Wine, Proton 또는 Lutris로 만든 설치본이나 설치 폴더의 복사본을 씁니다. SC4J는 폴더를 직접 읽으므로 실행에 Wine이 필요하지 않습니다.

## 소스에서 빌드

빌드에는 JDK 25가 필요합니다. 명령은 저장소 루트에서 실행하며, Linux와 macOS에서는 `.\gradlew.bat` 대신 `./gradlew`를, 경로에는 `/`를 씁니다.

```powershell
git clone https://github.com/fogofwarlabs/sc4j-scr.git
cd sc4j-scr
.\gradlew.bat build
```

엔진 버전은 `gradle.properties`의 `sc4jVersion`이며 Maven Central에서 가져옵니다(스냅샷 버전은 그 스냅샷 저장소에서). `../sc4j`나 `-Psc4j.engine.dir=<폴더>`에 엔진 체크아웃이 있으면 그것을 대신 쓰고, `-Psc4j.engine.local=false`이면 배포된 엔진을 씁니다.

Gradle 속성 `sc4j.data`는 그것이 필요한 태스크에 스타크래프트: 리마스터 설치본을 알려 줍니다. Gradle 사용자 폴더(Windows는 `%USERPROFILE%\.gradle`, Linux와 macOS는 `~/.gradle`)의 `gradle.properties`에 `sc4j.data=<폴더>`(슬래시 사용)로 쓰거나, `-Psc4j.data=<폴더>`, CI에서는 `ORG_GRADLE_PROJECT_sc4j.data`로 설정합니다.

| 명령 | 결과 |
|---|---|
| `.\gradlew.bat jar` | `build/libs/scr.jar` |
| `..\sc4j\gradlew.bat -p ..\sc4j devInstall` | 엔진 개발용 설치본 `../sc4j/build/dev-install/` |
| `.\gradlew.bat installMod` | `scr.jar`를 그 개발용 설치본 또는 `-Psc4j.install=<폴더>`의 `mods/`에 복사 |
| `.\gradlew.bat :run` | 그 설치본의 사용자 데이터로 `scr.jar` 실행, 설치본이 없으면 `build/sc4j-run/`의 것으로 실행 |
| `..\sc4j\gradlew.bat -p ..\sc4j runDevLauncher` | 개발용 설치본의 런처 열기 |

설치본에 `userdata/shared-settings.json`이 아직 없으면 `installMod`가 `sc4j.data`를 스타크래프트: 리마스터 폴더로 넣어 이 파일을 만듭니다.

## 맵 시작

모드 인수는 런타임 명령줄의 `--` 뒤에 씁니다. 예: `.\gradlew.bat :run --args="-- --melee <map> --computer zerg,protoss"`.

| 인수 | 효과 |
|---|---|
| `--melee <map>` | 맵을 밀리 싱글 플레이 게임으로 시작. `--lan`이 없으면 `--computer`가 필요 |
| `--ums <map>` | 맵을 브리핑 뒤에 Use Map Settings 싱글 플레이 게임으로 시작 |
| `--skip-briefing` | 브리핑 없이 시작. `--ums`나 `--join`과 함께만 사용 |
| `--race <race>` | 로컬 종족: `terran`, `zerg`, `protoss`, `random`(기본값: `terran`, `--join`과 함께 쓰면 `random`) |
| `--computer <races>` | 컴퓨터 슬롯의 종족, 쉼표로 구분 |
| `--slot <number>` | 로컬 플레이어의 슬롯. 밀리 맵의 시작 지점이나 Use Map Settings 맵의 사람 슬롯을 `0`부터 센 번호(기본값: `0`) |
| `--game-speed <speed>` | 게임 속도, `0`(Slowest)부터 `6`(Fastest, 기본값)까지 |
| `--random-seed <number>` | 게임의 난수 시드(기본값: 시계에서 정한 시드) |
| `--name <name>` | 로컬 플레이어의 이름(기본값: `Player`, LAN 게임에서는 선택한 플레이어 ID의 이름, 없으면 `Guest`) |
| `--lan` | `--melee`나 `--ums`의 맵을 LAN 게임으로 열고 플레이어가 모두 참가하면 시작. `--slot`과 함께 쓸 수 없음 |
| `--lan-port <port>` | LAN 게임을 여는 UDP 포트(기본값: 6118) |
| `--lan-players <count>` | LAN 게임을 시작하는 사람 플레이어 수. 호스트를 포함해 `1`부터 `8`까지(기본값: `--lan-slots`의 플레이어와 호스트의 수, 없으면 1) |
| `--lan-slots <name>:<slot>,...` | 여는 LAN 게임에서 플레이어 이름별 슬롯. 예: `alice:2,bob:1`. 슬롯은 맵의 컴퓨터 슬롯을 빼고 플레이어 슬롯을 `0`부터 센 번호 |

`--lan`으로 시작한 게임은 멀티플레이 게임의 규칙으로 진행됩니다. 로비는 로컬 종족과, 밀리에서는 `--computer`의 컴퓨터 슬롯을 받습니다. 맵으로 게임을 열 수 없거나, 포트가 사용 중이거나, 게임이 시작하기 전에 방이 끝나면 클라이언트는 이유를 출력하고 종료 코드 1로 끝납니다.

`--lan-slots`를 쓰면 호스트가 목록의 플레이어를 참가 순서와 관계없이 각자의 슬롯으로 옮기고, 모두 그 슬롯에 있으면 게임을 시작합니다. 호스트 자신은 자신의 `--name`으로 목록에 씁니다. 이름은 클라이언트의 `--name`과 대소문자까지 같아야 합니다. 항목의 마지막 콜론 뒤가 슬롯이며, 쉼표가 있는 이름은 목록에 쓸 수 없습니다. 목록에 없는 플레이어는 목록에 쓰지 않은 슬롯을 받고, `--computer`의 컴퓨터도 다른 슬롯에 들어갑니다. 옮긴 플레이어의 종족은 맵이 슬롯의 종족을 고정하지 않으면 그대로입니다. 참가하는 클라이언트에는 이를 위한 옵션이 필요 없습니다. 밀리와 시작 위치가 무작위인 세력에서는 게임이 시작할 때 난수 시드에 따라 플레이어를 시작 위치에 나눕니다. 목록의 슬롯이 맵에 없거나, 닫혀 있거나, 컴퓨터가 있으면 호스트는 이유를 출력하고 종료 코드 1로 끝납니다.

`--` 앞에 쓰는 런타임의 `--join <host:port>`는 메인 메뉴 대신 LAN 게임에 참가합니다. 참가하는 클라이언트에는 `--name`, `--race`, `--skip-briefing`을 쓸 수 있습니다. 맵, 컴퓨터 플레이어, 게임 속도, 시드는 호스트가 정합니다. 주소 `127.0.0.1`은 같은 컴퓨터의 게임을 찾습니다. 다른 컴퓨터도 같은 게임에 참가하면 모든 클라이언트에 호스트 컴퓨터의 네트워크 주소를 씁니다. 메뉴에서 같은 컴퓨터의 게임에 참가하는 클라이언트는 `127.0.0.1`이 아니라 컴퓨터의 네트워크 주소를 씁니다. 30초 안에 그 주소에서 게임을 찾지 못하거나, 참가에 실패하거나, 게임이 시작하기 전에 방이 끝나면 클라이언트는 이유를 출력하고 종료 코드 1로 끝납니다. Beacon.Link 게임은 메뉴에서 참가합니다.

```powershell
.\gradlew.bat :run --args="-- --ums <map> --lan --lan-slots host:0,guest:2 --name host"
.\gradlew.bat :run --args="--join 127.0.0.1:6118 -- --name guest"
```

LAN 게임은 컴퓨터의 모든 네트워크 인터페이스를 씁니다. `--` 앞에 쓰는 런타임의 `--setting lanBindAddress=<address>`는 열고, 찾고, 참가하는 LAN 게임을 이 IPv4 주소의 인터페이스로 제한합니다. 게임의 모든 클라이언트는 서로 닿는 주소를 써야 합니다. 모든 클라이언트가 `127.0.0.1`을 쓰면 게임은 컴퓨터 안에서만 진행됩니다.

브리핑이 있는 LAN 게임은 모든 플레이어가 Start를 누르면 시작합니다. `--skip-briefing`을 쓴 클라이언트는 바로 준비를 알리고 다른 플레이어를 기다립니다.

`--` 앞에 쓰는 런타임의 `--hidden`은 창과 소리 없이 클라이언트를 실행합니다. 런타임의 `--input-script <file>`이나 `--control <port>`가 필요합니다. 숨김 실행은 게임이 끝난 뒤 점수 화면까지 진행됩니다.

## 외부 프로그램으로 클라이언트 제어하기

런타임 옵션 `--control <port>`를 `--` 앞에 쓰면 외부 프로그램이 클라이언트를 제어하는 WebSocket이 열립니다. 프로그램은 게임을 틱 단위로 진행하고, 키와 마우스 입력을 보내고, 스크린샷을 받고, 클라이언트에서 JavaScript를 실행할 수 있습니다. 포트가 `0`이면 시스템이 빈 포트를 고릅니다. 런타임은 주소를 `SC4J control: ws://...`로 출력합니다.

```powershell
.\gradlew.bat :run --args="--control 0 --hidden -- --ums <map> --skip-briefing --random-seed 1"
```

`--` 뒤의 두 인수는 클라이언트의 화면과 스크린샷을 정합니다. 제어하는 실행과 숨김 실행은 저장된 옵션이 아니라 모드의 기본 옵션을 쓰며, 바꾼 옵션을 저장하지 않습니다.

| 인수 | 효과 |
|---|---|
| `--window <width>x<height>` | 이번 실행의 창 크기. 숨긴 창에도 적용하며 최소 `320x240`(기본값: `1280x720`) |
| `--renderer <graphics>` | `sd`, `hd2`(절반 해상도의 리마스터 그래픽), `hd`(기본값: `hd`, 그래픽 장치가 알리는 비디오 메모리가 1,500 MiB보다 작으면 `hd2`) |

게임은 첫 틱 전에 정지해 있으며 프로그램의 진행 요청으로 진행됩니다. 게임 전의 브리핑은 정지하지 않으며, `--skip-briefing`을 쓰지 않으면 Start를 기다립니다. `--control` 실행은 맵과 맵 경로, 시드, 입력, 메모리 쓰기가 같으면 매 틱의 게임 상태가 같습니다. EUD 맵은 자신의 경로를 읽을 수 있습니다. 정지한 리플레이는 채팅 명령 `/seek <frame>`으로 앞이나 뒤의 틱으로 이동합니다. `--control`은 `--seek`, `--inspect-map`, `--focus-unit`과 함께 쓸 수 없습니다.

`--lan`과 `--join`이나 메뉴로 시작한 네트워크 게임도 같은 방식으로 정지하고 진행합니다. 각 클라이언트는 자신만 정지합니다. 다른 클라이언트는 그 클라이언트의 턴을 기다리며 2.5초 뒤에 대기 창을 표시합니다. 정지한 시간은 정지한 클라이언트의 대기 창을 여는 시간에 포함되지 않습니다.

요청, 이벤트, 오류와 스크립트 객체 `control`은 엔진 문서 [클라이언트 제어](https://github.com/fogofwarlabs/sc4j/blob/main/docs/client-control.ko.md)에 있습니다. 스크립트에서는 이 모드의 객체 두 개도 쓸 수 있습니다.

| 객체 | 용도 |
|---|---|
| `memory` | 클래식 스타크래프트 메모리 배치를 읽고 검색하고 씀. SC4J는 EUD 트리거가 없는 게임을 포함한 모든 게임에서 이 배치를 제공 |
| `view` | 화면을 옮기고 맵, 게임 화면, 창의 좌표를 서로 변환 |

유닛, 플레이어, 자원 같은 게임 상태는 `memory`로 읽습니다. 주소와 읽기, 쓰기의 규칙은 [외부 프로그램용 게임 메모리](docs/control-memory.ko.md)에 있습니다. 두 객체의 선언은 `scr.jar`의 `org/fogofwarlabs/sc4j/scr/client/control/scr-control.d.ts`에 있습니다.

이벤트 `Game.ended`에 종료 이유가 들어 있습니다. 게임 종료로 진행이 중단되면 `Game.advance` 응답의 `end`에도 같은 이유가 들어 있습니다.

| `reason` | 뜻 | `details` |
|---|---|---|
| `outcome` | 로컬 플레이어의 승리, 패배, 무승부 | `result`: `victory`, `defeat`, `draw` 중 하나 |
| `finished` | 리플레이가 끝남: 마지막 틱까지 진행됐거나 그 전에 게임이 끝남 | |
| `eudFailure` | 맵이 스타크래프트: 리마스터가 지원하지 않는 EUD 주소에 접근함 | `address`와 `code`(게임의 알림에 나오는 번호) |
| `unsupported` | 게임이 SC4J가 지원하지 않는 기능을 씀 | `phase`: `load`, `start`, `tick` 중 하나. `boundary`: 실패한 게임 단계(알 수 있을 때) |
| `error` | 게임이 실패함 | `unsupported`와 같음 |
| `stalled` | 틱이 시간 제한(`Game.advance`의 `tickTimeLimit`)을 넘음 | `unsupported`의 값과 `millis`: 제한. `player`: 트리거나 컴퓨터 스크립트가 실행 중이던 플레이어의 슬롯. `address`: 트리거의 주소 |
| `dropped` | 승패가 정해지지 않은 네트워크 게임에서 다른 플레이어와 연결이 끊겨 클라이언트가 게임에서 나감 | |
| `left` | 게임에서 나감(예: 게임 재시작) | |

EUD 맵의 트리거는 순환할 수 있고, 컴퓨터 스크립트는 대기 없이 이전 위치로 돌아갈 수 있습니다. 이런 틱은 다음 트리거나 스크립트 명령에서 중단됩니다. `address`는 트리거일 때만 있으며, 다음에 실행될 트리거의 조건 주소입니다. 이 주소 바로 앞의 8바이트가 그 트리거의 링크 두 개입니다. 이 트리거는 순환에 속한 트리거 중 하나이며, 링크가 잘못된 트리거가 아닐 수 있습니다. 게임이 끝난 뒤에도 `memory`로 중단된 틱의 상태를 읽을 수 있습니다. 게임의 다른 부분에서 오래 걸리는 틱과 게임을 불러오는 작업은 중단되지 않습니다.

### LAN 게임 하나의 두 클라이언트

이 프로그램은 같은 컴퓨터에서 호스트와 참가자를 시작하고 두 클라이언트의 게임을 100틱씩 진행합니다. 진행할 때마다 두 클라이언트의 상태 해시를 비교합니다. 엔진 문서 [클라이언트 제어](https://github.com/fogofwarlabs/sc4j/blob/main/docs/client-control.ko.md) 13.1절의 `startClient`와 `connect`를 씁니다.

```
node two-clients.mjs <설치본>\runtime\bin\sc4j-runtime.bat <설치본>\mods\scr.jar <맵> <스타크래프트: 리마스터 폴더>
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

- 첫 진행 요청은 로비가 게임을 시작할 때까지 기다립니다.
- `--storage`는 클라이언트마다 폴더를 따로 정합니다. 맵이 없는 참가자는 호스트에게서 이 폴더로 맵을 내려받습니다.
- `--setting gameFolder=<folder>`는 스타크래프트: 리마스터 설치본을 지정하고 클라이언트가 읽도록 허용합니다. `--allow network`는 네트워크 사용을 허용합니다. 설정에 폴더가 있고 사용자가 두 권한을 항상 허용한 설치본에서는 둘 다 필요하지 않습니다.
- 같은 게임의 같은 틱에서는 `sharedStateHash`가 모든 클라이언트에서 같습니다. 선택한 유닛의 표시나 트리거의 메모리(스위치, 데스 수)처럼 클라이언트마다 다를 수 있는 상태는 들어가지 않습니다.
- 클라이언트를 더 참가시키려면 `--lan-players`를 늘리고 같은 방법으로 시작합니다. `--lan-slots`를 쓰지 않으면 슬롯은 참가한 순서에 따라 달라지므로, 같은 시드로 같은 게임을 얻으려면 순서도 같아야 합니다.
- 한 컴퓨터에서 게임을 여러 개 실행하려면 `--lan-port`를 서로 다르게 정합니다. 참가하는 클라이언트는 UDP 6112 포트가 사용 중이면 빈 포트를 씁니다.

## 테스트

| 명령 | 실행 | 필요 |
|---|---|---|
| `.\gradlew.bat build` | 단위 테스트와 검사 | 없음 |
| `.\gradlew.bat integrationTest` | `@RequiresInstallation` 테스트, GPU 테스트 | `sc4j.data`, GPU(`-Psc4j.render.smoke=false`면 GPU 테스트 건너뜀) |
| `.\gradlew.bat corpusTest` | `@CorpusTest` 장시간 실행 | `sc4j.data`와 아래 폴더. 폴더가 없는 테스트는 건너뜀 |

| 속성 | 폴더 |
|---|---|
| `sc4j.replays` | 리플레이 코퍼스 루트(`sc4j.replays.limit`: 파싱할 파일 수) |
| `sc4j.maps` | 큰 EUD 맵을 포함한 맵 |
| `sc4j.corpus` | 코퍼스 조사가 재생하는 리플레이 |
| `sc4j.wasmtime.dir` | 스크립트를 실행하는 테스트에 쓰는, 압축을 푼 플랫폼용 wasmtime C API 릴리즈 |

## 저장소 구성

| 경로 | 내용 |
|---|---|
| `scr-data` | 데이터 파일, 콘텐츠 표, 추가 유닛 확장 API |
| `scr-game` | 유닛, 명령, 전투, 컴퓨터 플레이어, 트리거, 리플레이, 저장된 게임 |
| `scr-render` | 게임 화면 렌더러 |
| `scr-net` | LAN과 Beacon.Link 플레이 |
| `scr-client` | 클라이언트: 메뉴, 게임 화면, 오디오, 리플레이 재생 |
| `scr-benchmark` | JMH 벤치마크(`scr.jar`에 없음) |
| `sc-recorder` | 스타크래프트: 리마스터용 프레임 기록기(`scr.jar`에 없음) |
| `mod.properties` | `scr.jar`의 모듈과 컴파일러 인자 |
| `build-logic/` | 이 빌드와 패치 모드의 Gradle 규칙(`org.fogofwarlabs.sc4j.scr.patch`) |
| `docs/` | 외부 프로그램용 게임 메모리, 확장 지점, 기록기 파일 형식, 런처 그림 |
| `licenses/` | 서드파티 라이선스 전문 |

## 문서

| 문서 | 주제 |
|---|---|
| [외부 프로그램용 게임 메모리](docs/control-memory.ko.md) | 스크립트 객체 `memory`의 주소와 규칙 |
| [변형 모드용 확장 지점](docs/extension-points.ko.md) | SC:R 모드로 빌드한 모드가 구현하는 인터페이스 |
| [클라이언트 제어](https://github.com/fogofwarlabs/sc4j/blob/main/docs/client-control.ko.md) | SC4J 런타임의 제어 포트 |
| [SCRECBIN 형식](docs/sc-recorder-format.ko.md) | `sc-recorder`의 파일 형식과 캡처 |
| [브랜딩](docs/branding/README.ko.md) | 런처 아이콘과 배너, PNG 내보내기 |
| [모드 제작 가이드](https://github.com/fogofwarlabs/sc4j/blob/main/docs/mod-guide.ko.md) | SC4J 모드 만들기 |

## 기여

엔진의 [기여 안내](https://github.com/fogofwarlabs/sc4j/blob/main/CONTRIBUTING.ko.md)를 따릅니다. 설치본이 있으면 `integrationTest`도 실행합니다. 게임 데이터나 거기서 뽑아낸 것은 커밋하지 않습니다.

## 릴리즈

`develop`에서 `gradle.properties`에 `version=X.Y.Z`와 릴리즈된 `sc4jVersion`을 정합니다. `develop`에서 `main`으로 가는 ``Release version `X.Y.Z` `` 제목의 풀 리퀘스트를 merge commit으로 병합합니다. `main`에 푸시되면 `scr.jar`와 `scr.jar.sha256`이 붙은 GitHub 릴리즈 `vX.Y.Z`가 만들어집니다.

## 라이선스

[Apache License 2.0](LICENSE). 서드파티 자료: [NOTICE](NOTICE), [`licenses/`](licenses/).

StarCraft는 Blizzard Entertainment, Inc.의 상표입니다. SC4J는 Blizzard Entertainment와 제휴하거나 승인받지 않았습니다.
