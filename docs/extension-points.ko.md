# 변형 모드용 확장 지점

[English](extension-points.md) | **한국어**

변형 모드는 SC:R 모드의 소스로 빌드하고 자체 모드 id와 jar를 가진 모드입니다. [SC:R Enhanced](https://github.com/fogofwarlabs/sc4j-scr-enhanced)가 변형 모드입니다. 확장 지점은 변형 모드가 구현하는 SC:R 모드의 인터페이스입니다. SC:R 모드의 소스를 바꾸지 않고 동작을 더하거나 바꿉니다.

- [변형 모드의 빌드](#변형-모드의-빌드)
- [등록](#등록)
- [확장 지점 목록](#확장-지점-목록)
- [호출 순서](#호출-순서)
- [게임 플러그인](#게임-플러그인)
- [로컬 클라이언트](#로컬-클라이언트)
- [시작 카운트다운](#시작-카운트다운)
- [플레이어 대기](#플레이어-대기)
- [시뮬레이션 플러그인](#시뮬레이션-플러그인)
- [추가 유닛과 그래픽](#추가-유닛과-그래픽)
- [stat modifier](#stat-modifier)
- [플러그인의 상태](#플러그인의-상태)
- [HD 렌더러로 그리기](#hd-렌더러로-그리기)
- [식별](#식별)
- [제한](#제한)

각 메서드의 설명은 인터페이스의 Javadoc에 있습니다.

## 변형 모드의 빌드

Gradle 플러그인 `org.fogofwarlabs.sc4j.scr.patch`(`build-logic/`)가 변형 모드를 빌드합니다. 변형 모드의 저장소는 `scr` 폴더에 SC:R 모드를 둡니다. 예를 들어 커밋을 고정한 git 서브모듈로 둡니다.

| 변형 모드의 경로 | 내용 |
|---|---|
| `scr/` | SC:R 모드 |
| `src/mod/` | 변형 모드의 클래스와 리소스 |
| `overlay/<module>/src/main/...` | SC:R 모드의 파일을 대체하거나 추가하는 파일. 예: 매니페스트 `sc4j-mod.json` |
| `overlay.lock`, `overlay-base/` | 각 오버레이 파일이 대체하는 SC:R 모드 파일의 해시와 사본 |

빌드는 SC:R 모드의 메인 소스를 복사하고, 그 위에 오버레이를 덮은 뒤, `src/mod`와 함께 컴파일합니다. 변형 모드의 클래스는 SC:R 모드의 모든 public 클래스를 쓸 수 있고, 오버레이 파일은 어떤 클래스든 대체할 수 있습니다.

변형 모드의 `settings.gradle`은 SC:R 모드의 빌드와 그 Gradle 규칙을 포함하고, SC:R 모드가 지정한 엔진 버전의 모드 플러그인을 씁니다.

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

`sc4jVersion`이 스냅샷 버전이면 두 저장소 목록에 `https://central.sonatype.com/repository/maven-snapshots/`도 필요합니다. `build.gradle`은 두 플러그인을 이 순서로 적용합니다.

```groovy
plugins {
    id 'org.fogofwarlabs.sc4j.mod'
    id 'org.fogofwarlabs.sc4j.scr.patch'
}

sc4jMod {
    id = 'my-variant'
}
```

| 태스크 | 효과 |
|---|---|
| `cloneScrMod` | 오버레이를 덮은 SC:R 모드의 메인 소스를 `build/clone`에 씀. 컴파일할 때마다 먼저 실행. SC:R 모드의 파일이 바뀌었거나, 오버레이 파일이 `overlay.lock`에 없거나, 기록된 파일이 오버레이에 더 이상 없으면 실패 |
| `overlayDiff` | SC:R 모드의 파일이 바뀐 오버레이 파일마다 SC:R 모드의 변경과 오버레이의 변경을 출력 |
| `acceptOverlay` | 각 오버레이 파일에 해당하는 현재 SC:R 모드 파일을 `overlay.lock`과 `overlay-base/`에 기록. 오버레이에 파일을 추가하거나 뺀 뒤, 그리고 변경을 병합한 뒤에 실행 |
| `jar` | 변형 모드의 jar를 빌드 |

| 방법 | `scr`를 업데이트한 뒤 |
|---|---|
| 확장 지점 | 인터페이스가 같으면 변형 모드가 그대로 컴파일됨 |
| 오버레이 | 대체한 파일이 바뀌었으면, 그 변경을 오버레이 파일에 병합할 때까지 빌드가 멈춤 |

확장 지점이 없는 부분은 오버레이로 바꿉니다. 둘을 함께 쓸 수 있습니다.

## 등록

확장은 매개변수 없는 public 생성자를 가진 클래스입니다. `src/mod/resources`의 리소스 `META-INF/services/<인터페이스의 전체 이름>`에 한 줄에 하나씩 클래스 이름을 적습니다.

- 줄의 순서가 확장 순서입니다.
- SC:R 모드는 각 클래스를 한 번 생성합니다. 여러 확장 지점에 적힌 클래스도 인스턴스는 하나입니다.
- SC:R 모드 자체에는 등록된 확장이 없습니다.

## 확장 지점 목록

| 인터페이스 | 패키지 | 확장 대상 |
|---|---|---|
| `ScrDataExtension` | `org.fogofwarlabs.sc4j.scr.data.extension` | 허용하는 최대 시나리오 크기, 맵 파일 확장자 추가 |
| `ScrContentExtension` | `org.fogofwarlabs.sc4j.scr.game.extension` | 설치된 데이터와 각 게임의 표: 추가 유닛 종류, 무기, 그래픽, 바꾼 값 |
| `ScrSimulationExtension` | `org.fogofwarlabs.sc4j.scr.game.extension` | 게임 정의, 시뮬레이션 플러그인, EUD 메모리, 일시 정지 규칙, 사람 슬롯의 컴퓨터, 저장된 게임의 배치 |
| `ScrGameExtension` | `org.fogofwarlabs.sc4j.scr.game.extension` | 게임 플러그인을 통한 게임의 표시와 로컬 입력 |
| `ScrNetworkExtension` | `org.fogofwarlabs.sc4j.scr.net.extension` | LAN 참가 버전, 로비의 시작 카운트다운, 플레이어 대기 대화 상자의 카운트다운, 엔진에서 실행하는 Beacon.Link 게임의 규칙 |
| `ScrClientExtension` | `org.fogofwarlabs.sc4j.scr.client.extension` | 표시하는 맵 텍스트와 채팅 텍스트, 대화 상자 컨트롤의 텍스트, 채팅 줄의 커서 키, 슬래시 명령, 외부 프로그램용 함수 |

한 확장 지점에 확장이 여러 개일 때:

| 인터페이스 | 확장이 여러 개일 때 |
|---|---|
| `ScrDataExtension` | 가장 큰 시나리오 크기를 적용하고, 맵 파일 확장자는 모두 사용 |
| `ScrContentExtension` | 확장 순서대로 모두 호출하고, 각 확장은 앞 확장이 쓴 값을 읽음 |
| `ScrSimulationExtension` | 모두 정의를 확장하고 메모리 소스와 플러그인을 생성. 일시 정지 규칙과 저장된 게임의 배치는 첫 번째 것을 적용. 사람 슬롯의 컴퓨터는 확장 하나만 허용해도 됨 |
| `ScrGameExtension` | 각자 플러그인을 생성 |
| `ScrNetworkExtension` | 첫 번째 규칙, 첫 번째 시작 카운트다운, 플레이어 대기 대화 상자의 첫 번째 카운트다운을 적용. 참가 버전 두 개가 서로 다르면 오류 |
| `ScrClientExtension` | 텍스트 presenter와 키의 텍스트는 첫 번째 것을 적용. 명령과 제어 함수는 모두 등록. 커서 키는 확장 하나만 허용해도 됨 |

## 호출 순서

실행 시작:

1. `ScrClientExtension.createTextPresenter`
2. `ScrContentExtension.extendInstalledData`: 설치된 데이터를 읽은 뒤
3. `ScrSimulationExtension.extendDefinition`: SC:R 시뮬레이션과 콘텐츠를 등록한 뒤
4. `onRunOpened`
5. `onClientStarted`: 실행에 클라이언트가 있을 때
6. `ScrClientExtension.registerCommands`
7. `ScrClientExtension.registerControlFunctions`: 클라이언트에 제어(`--control`)가 있을 때

`onRunOpened`, `onClientStarted`, `onRunClosed`, `getLaunchOptions`는 `ScrRunListener`의 메서드이고, `ScrGameExtension`과 `ScrSimulationExtension`이 이 인터페이스를 확장합니다. 게임 확장을 먼저, 시뮬레이션 확장을 다음에 호출합니다. `onRunClosed`는 역순으로 호출합니다. `getLaunchOptions`는 실행이 열리기 전에도, 여러 번 호출될 수 있습니다.

게임 생성:

1. `ScrSimulationExtension.createMemorySource`
2. `ScrSimulationExtension.createPlugin`
3. `ScrGameExtension.createPlugin`
4. `ScrContentExtension.extendGameData`: Use Map Settings 맵의 설정을 적용하기 전

게임이 닫힐 때 SC:R 모드는 게임 플러그인을 닫고 나서 시뮬레이션 플러그인을 닫습니다. 각각 확장 순서의 역순입니다. 새 게임, 리플레이, 불러온 저장 게임은 각각 새 플러그인을 가집니다.

## 게임 플러그인

`ScrGameExtension.createPlugin`은 `ScrGamePlugin` 또는 `null`을 반환합니다. 게임 플러그인은 로컬 컴퓨터가 표시하는 것을 바꾸고 로컬 입력을 받습니다. 시뮬레이션 상태는 바꾸지 않습니다.

`ScrGamePlugin`에는 모든 플러그인이 받는 메서드 `onAddressSpaceCreated`, `onFramePlayed`, `close`가 있습니다. 역할마다 이를 확장하는 인터페이스가 있습니다.

| 역할 | 용도 | 같은 역할의 플러그인이 여러 개일 때 |
|---|---|---|
| `ScrInputPlugin` | 키, 마우스 버튼, 맵 위의 마우스 휠, 채팅 줄, 명령 카드 버튼, 카메라 입력 차단 | 한 플러그인이 입력을 소비할 때까지 순서대로 전달. 카메라 입력 차단과 재개 때 포인터 유지는 플러그인 하나로 충분 |
| `ScrImagePlugin` | 스프라이트 이미지의 그래픽, 프레임, 그리기 함수 | 첫 번째 답 |
| `ScrTerrainPlugin` | 지형 타일의 그림, 탐험한 타일의 밝기 | 첫 번째 답 |
| `ScrConsolePlugin` | 콘솔의 표시 여부, 배치, 그림, 자원 아이콘 | 콘솔을 숨기거나 플레이 화면을 전체 높이로 하는 것은 플러그인 하나로 충분. 나머지는 첫 번째 답 |
| `ScrOverlayPlugin` | 게임 화면 위의 그림, 도형·텍스트·그림 목록 | 그림은 첫 번째 것, 목록은 모든 플러그인의 것 |
| `ScrSoundPlugin` | 게임 사운드의 파일 | 첫 번째 답 |
| `ScrMessagePlugin` | 일시 정지와 재개 메시지의 텍스트 | 첫 번째 답 |
| `ScrWaitDialogPlugin` | 플레이어 대기 대화 상자의 줄과 추가한 컨트롤 | 줄은 첫 번째 것. 누름은 한 플러그인이 소비할 때까지 순서대로 전달 |
| `ScrTriggerPlugin` | 맵의 트리거와 실행된 트리거 액션을 관찰 | 모든 플러그인을 순서대로 호출 |

역할이 여러 개인 플러그인은 인터페이스 여러 개를 구현하는 객체 하나입니다. 확장은 이 객체를 한 번 반환합니다.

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

채팅 줄 `dark`는 탐험했지만 보이지 않는 타일을 로컬 컴퓨터에서만 검은색으로 바꾸거나 되돌립니다.

`Game.getGamePlugins()`는 게임의 플러그인을 전체와 역할별로 반환합니다.

`ScrTriggerPlugin`은 트리거가 실행되는 동안 호출됩니다.

- `onTriggerReached`는 한 플레이어의 평가가 도달한 트리거마다 조건을 검사하기 전에 한 번 호출됩니다. 비활성 트리거도 포함합니다. 주소는 클래식 메모리 배치에서 그 트리거의 조건, 곧 레코드가 시작하는 주소이고, 트리거를 이 메모리에서 실행하지 않는 게임에서는 0입니다.
- `onActionExecuted`는 실행된 액션마다 실행 뒤에 한 번 호출됩니다. 기다리는 액션은 끝날 때 한 번 알립니다. 트리거 안의 위치와 액션의 종류를 줍니다.
- 임무 브리핑의 트리거는 알리지 않습니다.
- 롤백과 리플레이 탐색은 프레임을 다시 실행하므로 그 프레임의 트리거도 다시 알립니다.

## 로컬 클라이언트

`Game.getLocalClient()`는 게임의 `ScrLocalClient`를 반환합니다. 로컬 컴퓨터가 표시하는 것, 로컬 입력, 로컬 플레이어를 위한 요청이 들어 있습니다. `getGame`은 그 게임을 반환합니다.

`ScrClientExtension`은 두 메서드에서 실행 중인 게임의 로컬 클라이언트를 주는 supplier를 받습니다. `registerControlFunctions`의 supplier는 다음 게임을 불러오거나 마지막 게임의 세션이 닫힐 때까지 마지막 게임의 로컬 클라이언트도 줍니다.

| 메서드 | 등록 대상 | 호출 |
|---|---|---|
| `registerCommands` | `ConsoleCommandRegistry`의 슬래시 명령 | 클라이언트가 시작할 때 한 번 |
| `registerControlFunctions` | 엔진 `ClientControl`의 스크립트 함수(`addConsoleApi`)와 프로토콜 도메인(`addDomain`) | 제어가 있는 클라이언트가 시작할 때 한 번 |

외부 프로그램은 이 함수를 SC:R 모드의 객체 `memory`, `view`와 같은 방법으로 호출합니다([클라이언트 제어](https://github.com/fogofwarlabs/sc4j/blob/main/docs/client-control.ko.md)).

| Getter | 내용 |
|---|---|
| `getLocalView`, `getLocalDisplay`, `getCameraZoom` | 화면 위치, 마우스 위치, 마지막으로 그린 게임 화면, 확대 |
| `getLocalInterface`, `getLocalKeyStates`, `getLocalSelection` | 마우스 버튼, 채팅 모드, 키, 선택 |
| `getMessageLines`, `getStatTextOverrides`, `getButtonStates` | 메시지 영역, 바꾼 `stat_txt` 문자열, 명령 카드 버튼 |
| `getModCommandSubmitter`, `getPauseRequester`, `getSaveRequester` | 모드의 명령, 일시 정지와 재개, 리플레이의 저장 게임 |

이 값은 네트워크 게임의 컴퓨터마다 다르므로 시뮬레이션 플러그인은 이 값으로 결정하지 않습니다. `getModCommandSubmitter`, `getPauseRequester`, `getSaveRequester`, `getCameraZoom`은 `null`을 반환할 수 있습니다. 예를 들어 클라이언트가 없는 게임에서 그렇습니다. 클라이언트와 세션은 플러그인을 생성한 뒤에 이 값을 제공하므로, 플러그인은 쓸 때마다 읽습니다.

## 시작 카운트다운

호스트가 게임을 시작하면 네이티브 로비는 로비 스텝 120개를 센 뒤 게임을 불러옵니다. 스텝 하나는 50밀리초 이상이므로 카운트다운은 약 6초입니다. `ScrNetworkExtension.findStartCountdownSteps`는 다른 스텝 수(`0` 이상)를 반환하거나, 120스텝을 쓰려면 `null`을 반환합니다.

- `0`은 가장 짧은 카운트다운입니다. 로비는 최소 8스텝, 약 0.4초를 셉니다. 이 시간 동안 플레이어들의 마지막 요청, 호스트의 응답, 게임 seed가 모든 플레이어에게 도착합니다.
- 클라이언트마다 스스로 카운트다운을 셉니다. 카운트다운이 서로 다른 클라이언트는 같은 게임을 시작하지 못합니다. 그래서 시작 카운트다운이 있는 변형 모드는 다른 LAN 참가 버전이 필요하며([식별](#식별)), 카운트다운을 바꾸면 이 버전도 바꿉니다.
- 카운트다운은 로컬 네트워크 게임과 네이티브 로비를 쓰는 Beacon.Link 게임에 적용됩니다. 저장된 게임과 미션 브리핑 전에도 적용됩니다. 로비는 이 카운트다운의 초를 표시합니다.
- 엔진에서 실행하는 방은 6초 카운트다운을 유지합니다.

## 플레이어 대기

네이티브 세션의 게임에서는 한 플레이어의 턴이 2.5초 동안 오지 않으면 플레이어 대기 대화 상자가 열립니다. 그 플레이어가 아직 게임을 불러오는 중일 때도 같습니다. 대화 상자는 45초를 센 뒤 "Drop Players"를 활성화합니다. `ScrNetworkExtension.findWaitCountdownSeconds`는 다른 카운트다운을 초 단위(`0` 이상)로 반환하거나, 45초를 쓰려면 `null`을 반환합니다. SC:R 모드는 시작한 게임마다 한 번 호출합니다.

- 이전 대화 상자가 닫힌 뒤 2분 안에 다시 열린 대화 상자는 이전 대화 상자의 마지막 값보다 2초 적은 값에서 시작하며, `0`보다 작아지지 않습니다.
- 카운트다운은 로컬 클라이언트에만 적용됩니다. 한 게임의 클라이언트끼리 카운트다운이 달라도 됩니다.
- 모든 플레이어는 자기 클라이언트의 카운트다운이 끝나면 버튼을 누를 수 있습니다. 누르면 응답하지 않는 플레이어가 모든 클라이언트에서 같은 턴에 제외되며, 아직 게임을 불러오는 플레이어도 제외될 수 있습니다. 응답하는 플레이어가 응답하지 않는 플레이어보다 적거나 로컬 네트워크가 오프라인이면 대신 버튼을 누른 플레이어가 게임을 나갑니다.
- 로비와 미션 브리핑은 이 카운트다운을 사용하지 않습니다.
- 엔진에서 실행하는 게임은 규칙의 시간(`ScrNetworkRules.getWaitingTimes`)을 사용합니다.

## 시뮬레이션 플러그인

`ScrSimulationExtension.createPlugin`은 `ScrSimulationPlugin` 또는 `null`을 반환합니다. 시뮬레이션 플러그인은 시뮬레이션에 참여하며, 네트워크 게임의 모든 컴퓨터와 모든 리플레이에서 같은 위치에 실행됩니다.

| 메서드 | 용도 |
|---|---|
| `onFrameStarted` | 매 프레임 트리거 전에 호출 |
| `onEvent` | `UnitCreatedEvent`, `UnitDiedEvent` 같은 일이 일어날 때 호출 |
| `decide` | `OrderDecision`, `TargetAcquisitionDecision`, `WeaponDamageDecision`의 값을 변경 |
| `onModCommand` | 플레이어가 mod command submitter로 보낸 명령을 받음 |
| `allowsSave`, `allowsReplay` | 저장이나 리플레이를 거부. 플러그인 하나만 거부해도 됨 |

event와 decision은 패키지 `org.fogofwarlabs.sc4j.scr.game.extension.simulation`에 있습니다. decision은 확장 순서대로 모든 플러그인을 거칩니다. event 때문에 게임을 바꾸는 플러그인은 다음 `onFrameStarted`에서 바꿉니다. 플러그인은 게임의 난수 생성기에서 수를 뽑지 않습니다.

게임 플러그인은 mod command로만 시뮬레이션을 바꿉니다. `getModCommandSubmitter()`로 명령을 보내면 모든 컴퓨터의 시뮬레이션 플러그인이 같은 프레임에 받습니다.

## 추가 유닛과 그래픽

`ScrContentExtension.extendInstalledData`는 첫 게임을 생성하기 전에 설치된 데이터에 유닛 종류와 그래픽을 추가합니다. 해당 클래스는 패키지 `org.fogofwarlabs.sc4j.scr.content`에 있습니다.

| 등록처 | 추가 대상 |
|---|---|
| `GameData.getAddedUnitTypes()` | 유닛 종류(`ScrAddedUnitType`)와 무기(`ScrAddedWeapon`) |
| `GameData.getAddedGraphics()` | 이미지, 스프라이트, flingy, iscript, 초상화, 명령 아이콘, 와이어프레임(`ScrAddedImage`, `ScrAddedSprite`, `ScrAddedFlingy`, `ScrAddedScript`, `ScrModPortrait`, `ScrModSheetFrame`, `ScrModWireframe`) |

유닛 종류는 원본 종류의 값으로 시작하고, 빌더가 그 값을 바꿉니다.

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

- 각 `add` 메서드는 항목의 id를 반환합니다. 항목은 이 id로 다른 항목을 가리킵니다. 이미지는 iscript(`ImagesDat.ISCRIPT`)를, 스프라이트는 이미지(`SpritesDat.IMAGE`)를, flingy는 스프라이트(`FlingyDat.SPRITE`)를, 유닛 종류는 flingy(`UnitsDat.FLINGY_TYPE`)를 가리킵니다.
- 유닛 종류는 기반 종류의 생산 조건을 쓰거나 자체 `ScrRequirementScript`를 씁니다.
- `ScrAddedImage.Builder.setGraphics`는 이미지에 자체 프레임을 줍니다. `ScrModGraphics`는 GRP 파일을 지정하고, 선택적으로 HD와 HD2의 anim 파일을 지정합니다. 없으면 이미지는 기반 이미지의 프레임을 표시합니다.

`ImageFileWriterUtils`(패키지 `org.fogofwarlabs.sc4j.scr.data.format.image`)는 변형 모드 자체 그림의 픽셀로 이 파일들을 만듭니다.

| 메서드 | 파일 |
|---|---|
| `encodeGrp` | 팔레트 인덱스로 된 SD 프레임의 GRP 파일. 너비와 높이는 최대 255픽셀 |
| `encodeDxt5` | RGBA 픽셀로 만든 DXT5 텍스처 하나의 DDS 파일 |
| `encodeAnim` | 항목 하나의 anim 파일. 프레임과 `diffuse`, `teamcolor` 같은 레이어의 DDS 텍스처 |
| `encodeDdsGrp` | 프레임마다 DDS 텍스처가 하나인 `.dds.grp` 파일. 명령 아이콘과 와이어프레임용 |

## stat modifier

엔진의 stat modifier는 유닛의 값을 바꿉니다. `ScrSimulationExtension.extendDefinition`에서 게임의 콘텐츠에 추가합니다.

```java
@Override
public void extendDefinition(GameDefinition.Builder definition) {
    definition.getContent().addModifier(Stat.HIT_POINTS, (query, value) -> query.getPlayer().getIndex() == 7 ? value * 2 : value);
}
```

플레이어 8의 유닛은 최대 체력이 두 배입니다.

| stat | modifier가 받는 값 |
|---|---|
| `Stat.HIT_POINTS` | 최대 체력, 1/256점 단위 |
| `Stat.TOP_SPEED` | 속도 업그레이드, 스팀팩, 인스네어를 적용한 속도, 프레임당 1/256픽셀 단위 |
| `Stat.ACCELERATION` | 같은 효과를 적용한 가속도 |
| `Stat.WEAPON_RANGE` | 원본의 보너스를 더한 최대 사거리, 픽셀 단위 |
| `Stat.WEAPON_DAMAGE` | 업그레이드를 적용한 무기의 공격력, 점 단위 |
| `Stat.ARMOR`, `ScrStats.SHIELD_ARMOR` | 업그레이드를 적용한 방어력, 1/256점 단위 |
| `Stat.SIGHT_RANGE`, `Stat.TARGET_ACQUISITION_RANGE` | 업그레이드를 적용한 범위, 타일 단위 |
| `ScrStats.MAXIMUM_ENERGY` | 업그레이드를 적용한 최대 에너지, 1/256점 단위. 영웅에는 적용하지 않음 |
| `ScrStats.HANGAR_CAPACITY` | 인터셉터나 스캐럽의 수. 격납고가 있는 종류에만 적용 |
| `ScrStats.SPEED_UPGRADE`, `ScrStats.COOLDOWN_UPGRADE` | 원본의 업그레이드가 있으면 `1`, 없으면 `0`. 결과가 `0`보다 크면 유닛이 그 업그레이드를 가짐. 속도 업그레이드가 있거나 항상 업그레이드된 속도로 움직이는 종류에만 적용 |

- `Stat.WEAPON_COOLDOWN` 같은 다른 엔진 stat의 modifier는 효과가 없습니다.
- `StatQuery.findUnit()`은 유닛을 반환합니다. `Stat.WEAPON_DAMAGE`에서는 `null`을 반환합니다.
- 콘텐츠에 없는 종류의 유닛에서는 `StatQuery.findUnitType()`이 `null`을 반환하고, 유닛 stat이면 `findSubject()`도 `null`을 반환합니다. EUD 트리거가 그런 종류를 쓸 수 있습니다.
- 바뀐 속도와 가속도는 게임이 유닛의 이동을 다시 계산할 때 적용됩니다: `MovementSystem.recalculateSpeed(unit)`.
- 확장이 여러 개면 modifier는 확장 순서대로 실행되고, 각각 앞 modifier의 결과를 받습니다. modifier는 한 프레임에 여러 번 실행되며 상태를 바꾸지 않습니다.

modifier가 읽는 유닛별 값은 유닛 풀의 컬럼에 둡니다(`GameDefinition.Builder.addColumn`).

## 플러그인의 상태

게임 스냅샷은 리플레이 탐색과 롤백에 쓰입니다. 플러그인은 엔진의 인터페이스로 스냅샷에 참여합니다.

| 인터페이스 | 게임 플러그인 | 시뮬레이션 플러그인 |
|---|---|---|
| `SnapshotContributor` | 모든 컴퓨터에서 같은 상태 | 프레임 사이에 유지하는 상태 |
| `LocalSnapshotContributor` | 로컬 컴퓨터에 따라 다른 상태 | - |
| `StateHashContributor` | - | 상태 해시에 들어가는 상태 |

- `SnapshotContributor`가 없는 게임 플러그인은 게임을 복원해도 자기 상태를 그대로 유지합니다.
- `SnapshotContributor`가 없는 시뮬레이션 플러그인이 있으면 게임의 스냅샷을 만들 수 없습니다. 상태가 없는 시뮬레이션 플러그인도 이 인터페이스를 구현하고 아무것도 쓰지 않습니다.
- 저장된 게임은 변형 모드의 저장 배치(`createSaveLayout`, `findSaveLayout`)가 있을 때만 플러그인의 상태를 담습니다.

## HD 렌더러로 그리기

자체 `HdSceneRenderer`로 장면을 그리는 변형 모드의 코드는 먼저 이미지를 읽습니다. `startPreload`로 시작하고, 장면 밖에서 `continuePreload`를 `1`을 반환할 때까지 호출합니다. 미리 읽지 않으면 렌더러는 이미지를 처음 쓸 때부터 백그라운드에서 준비하고, 준비될 때까지 그리지 않습니다. 그러면 한 장만 그린 그림에는 이미지가 빠집니다.

## 식별

`ScrSimulationExtension`이 있는 변형 모드는 SC:R 모드가 실행하지 않는 게임을 실행합니다. SC:R 모드와 다른 LAN 참가 버전(`ScrNetworkExtension.findJoinVersion`)이 필요하며, 없으면 LAN 로비가 열리지 않습니다. [시작 카운트다운](#시작-카운트다운)이 있는 변형 모드에도 필요합니다. `ScrContentExtension`이 항목을 추가하거나 표를 바꾸는 변형 모드와, 오버레이로 시뮬레이션을 바꾸는 변형 모드도 마찬가지입니다. SC:R 모드는 이를 검사하지 않습니다. SC:R 모드와 같은 게임을 실행하는 변형 모드만 SC:R 모드의 LAN 참가 버전을 그대로 쓸 수 있습니다.

## 제한

- `ScrContentExtension`은 유닛 종류, 무기, 이미지, 스프라이트, flingy, iscript, 초상화, 명령 아이콘, 와이어프레임을 추가할 수 있습니다. 명령(order), 업그레이드, 기술의 수는 고정입니다.
- 메뉴 화면과 옵션 대화 상자에는 확장 지점이 없습니다. 오버레이로 바꿉니다.
- 엔진 방(`ScrNetworkRules`)에는 Beacon.Link가 필요합니다. LAN 게임은 네이티브 로비와 세션을 유지합니다.
