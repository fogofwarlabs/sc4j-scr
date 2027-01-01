# SCRECBIN 0.1 파일 형식

[English](sc-recorder-format.md) | **한국어**

SCRECBIN은 프레임 기록기 `sc-recorder`의 파일 형식입니다. 스타크래프트: 리마스터 게임의 관찰된 상태를 프레임마다 타입이 있는 샘플로 담습니다.

- [규칙](#규칙)
- [파일 구조](#파일-구조)
- [고정 헤더](#고정-헤더)
- [메타데이터](#메타데이터)
- [청크 헤더](#청크-헤더)
- [FRAME 페이로드](#frame-페이로드)
- [샘플](#샘플)
- [DIGEST 페이로드](#digest-페이로드)
- [END 페이로드](#end-페이로드)
- [한계와 검증](#한계와-검증)
- [캡처](#캡처)
- [명령](#명령)

## 규칙

| 항목 | 규칙 |
|---|---|
| 버전 | 0.1만 읽고 씀 |
| 바이트 순서 | 리틀엔디언 |
| 범위 | u64 필드의 개수, 시간, 프레임 번호는 `0..Long.MAX_VALUE` 안에 있음 |
| 모든 비트 1 | 모든 비트가 1인 u64(`-1`)는 없음 또는 알 수 없음 |
| 스키마 | 형식 버전이 모든 샘플 페이로드를 정함. 파일에는 필드 목록도 샘플별 버전도 없음 |
| 모듈 오프셋 | 스타크래프트: 리마스터 실행 파일 모듈의 베이스 기준 주소 |

## 파일 구조

```text
Fixed header
Selected sample identifiers
Metadata
FRAME chunk, sequence 0
FRAME chunk, sequence 1
...
END chunk, next sequence
End of file
```

선택한 식별자는 중복이 없고 증가합니다.

## 고정 헤더

32바이트:

| 오프셋 | 폭 | 필드 |
|---|---|---|
| 0 | 8 | ASCII `SCRECBIN` |
| 8 | 2 | major = 0 |
| 10 | 2 | minor = 1 |
| 12 | 4 | totalHeaderBytes |
| 16 | 4 | featureFlags = 0 |
| 20 | 4 | selectedSampleCount |
| 24 | 4 | metadataBytes |
| 28 | 4 | header CRC32C |

그다음 u32 식별자 selectedSampleCount개와 메타데이터 metadataBytes바이트가 패딩 없이 옵니다.

```text
totalHeaderBytes = 32 + 4 * selectedSampleCount + metadataBytes
```

헤더 CRC32C는 바이트 28..31을 0으로 두고 헤더 전체로 계산합니다.

## 메타데이터

metadataBytes가 끝날 때까지 항목이 이어집니다. 항목: tag u16, flags u16(비트 0 REQUIRED), payloadBytes u32, 페이로드.

| 태그 | 페이로드 |
|---|---|
| 1 | 생성기 버전, strict UTF-8, 최대 4096바이트 |
| 2 | 실행 파일 SHA-256, 32바이트 |
| 3 | 요청한 리플레이 SHA-256, 32바이트 |
| 4 | 불러온 리플레이 근거, u8: 0 사용할 수 없음, 1 불러온 헤더 일치, 2 불일치 |
| 5 | 샘플링 방식, u16: 0 호출자가 준 값, 1 읽기 전용 외부 마커 폴링 |
| 6 | 폴링 간격(나노초), u64 |
| 7 | 커버리지 요구 사항, u32 플래그(아래 표) |
| 8 | 허용하는 다이제스트 알고리즘, u16: 1 = SHA-256 |
| 9 | 예상 첫 프레임과 마지막 프레임, u64 값 둘. 모든 비트 1은 알 수 없음 |

| 커버리지 플래그 | 요구 |
|---|---|
| 1 | 관찰했거나 예상한 경계 안에서 관찰된 프레임 사이에 빈틈 없음 |
| 2 | 모든 샘플 관찰을 사용할 수 있음 |
| 4 | 모든 프레임이 마커 안정 |
| 8 | 예상 첫 프레임과 마지막 프레임을 알고, 둘 다 관찰함 |

모르는 플래그, 알려진 태그의 중복, 모르는 REQUIRED 태그, 크기가 틀린 페이로드는 실패하고, 모르는 선택 태그는 건너뜁니다. 태그 8이 없으면 파일에 DIGEST 관찰이 없습니다. 쓰기 쪽은 태그 7과 9를 항상 쓰고 모든 항목을 REQUIRED로 표시합니다.

## 청크 헤더

24바이트:

| 오프셋 | 폭 | 필드 |
|---|---|---|
| 0 | 2 | kind: 1 FRAME, 2 END |
| 2 | 2 | chunkFlags = 0 |
| 4 | 4 | payloadBytes |
| 8 | 8 | sequence, 0부터 시작 |
| 16 | 4 | chunk CRC32C |
| 20 | 4 | reserved = 0 |

청크 CRC32C는 바이트 0..15, 바이트 20..23, 페이로드 순서로 계산합니다.

## FRAME 페이로드

앞부분, 24바이트:

| 오프셋 | 폭 | 필드 |
|---|---|---|
| 0 | 8 | observedFrame |
| 8 | 8 | 캡처 시작부터의 elapsedNanoseconds, 프레임의 샘플을 읽기 전에 잼 |
| 16 | 4 | sampleCount, selectedSampleCount와 같음 |
| 20 | 4 | consistency: 0 UNVERIFIED, 1 MARKER_STABLE, 2 TORN |

프레임 번호는 엄격하게 증가하며 빈틈이 있을 수 있습니다. 경과 시간은 줄지 않습니다.

그다음 선택한 샘플마다 관찰 하나가 식별자 순서로 패딩 없이 옵니다. 관찰 헤더, 18바이트:

| 오프셋 | 폭 | 필드 |
|---|---|---|
| 0 | 4 | sampleIdentifier |
| 4 | 1 | storageMode: 0 VALUES, 1 DIGEST, 2 NONE |
| 5 | 1 | status: 0 AVAILABLE, 1 READ_FAILED, 2 TORN, 3 NOT_ATTEMPTED |
| 6 | 8 | sampledFrame. 사용할 수 없으면 모든 비트 1 |
| 14 | 4 | payloadBytes |

| 상태 | 저장 방식 | 페이로드 | sampledFrame |
|---|---|---|---|
| AVAILABLE | VALUES | 샘플 값 | observedFrame 이하 |
| AVAILABLE | DIGEST | 32바이트 | observedFrame 이하 |
| 그 밖 | NONE | 없음 | 모든 비트 1 |

## 샘플

각 `SampleDefinition`의 `SampleReader`와 `SampleWriter`가 페이로드를 정합니다. 필드 순서, 정수 폭, 선택 값 플래그, 컬렉션 한계가 여기에 있습니다.

| 식별자 | 이름 | 모델 | 비교 |
|---|---|---|---|
| 1 | players | PlayersSample | 예 |
| 2 | units | UnitsSample | 예 |
| 3 | random | RandomSample | 예 |
| 4 | frame | FrameStateSample | 예 |
| 5 | random-counters | RandomCountersSample | 예 |
| 6 | locations | LocationsSample | 예 |
| 7 | lists | UnitListsSample | 예 |
| 8 | context | ContextSample | 아니요 |
| 9 | triggers | TriggersSample | 예 |
| 10 | eud | EudSample | 예 |
| 11 | eud-hosts | EudHostsSample | 예 |
| 12 | ai | AiSample | 아니요 |
| 13 | camera | CameraSample | 아니요 |
| 14 | sync | SyncSample | 아니요 |
| 15 | tiles | TilesSample | 아니요 |
| 16 | runtime-random | RuntimeRandomSample | 아니요 |

비교 샘플은 `SampleDefinitions.getComparisonDefinitions`의 샘플입니다. 나머지는 진단에만 씁니다. context, ai, camera, sync는 클라이언트, 렌더, 프로세스 상태를, tiles와 runtime-random은 컴퓨터마다 C 런타임 난수 생성기가 정하는 상태(크립 타일 변형)를 담습니다.

플레이어, 유닛, 로케이션은 식별자 순서이고, EUD 영역은 가상 키 순서입니다. 유닛 식별자는 풀 슬롯 인덱스에 1을 더한 값이며, 0은 유닛 없음입니다. 보이는 유닛 목록과 숨은 유닛 목록은 게임의 순회 순서를 유지합니다.

비교 샘플의 프로세스 주소는 정규화되므로 같은 게임 상태는 같은 페이로드를 줍니다. 나머지 샘플은 표에 적힌 만큼만 정규화되며, context, ai, sync의 메모리 이미지에는 다른 프로세스 주소가 있을 수 있습니다.

| 샘플 | 정규화 |
|---|---|
| units | 명령 대상 포인터는 유닛 식별자가 됩니다. 유닛 타입에 따라 달라지는 공용체는 종류 바이트와 u64가 됩니다. SCV, Drone, Probe, Nuclear Silo, Nydus Canal: 유닛 포인터를 유닛 식별자로(종류 1, 풀 슬롯을 가리키지 않으면 모든 비트 1). Ghost, Sarah Kerrigan, Samir Duran, Alexei Stukov, Infested Duran, Pylon: 포인터 존재 여부 0 또는 1(종류 2). 그 밖의 타입: 원래 워드 넷(종류 0). |
| eud, eud-hosts | 에뮬레이터, 가상 테이블, 호스트 포인터, 그리고 객체, 노드, 호스트 헤드 바이트의 포인터 값 워드는 2^62 더하기 모듈 오프셋(실행 파일 이미지 안) 또는 2^61(그 밖의 포인터)이 됩니다. 0은 0으로 남습니다. |
| context | 메모리 이미지에서 맵이나 리플레이 경로(0xC4C부터 260바이트)와 화면 타일(0xE0부터 4바이트)은 0입니다. |
| ai | 영역 테이블 포인터는 존재 여부 0 또는 1이 됩니다. 영역 행에서 32, 40, 56의 포인터는 유닛 풀 기준 오프셋이, 64와 72의 포인터는 모듈 오프셋이 됩니다. 유닛 AI 레코드 주소는 모듈 오프셋이 됩니다. 0은 0으로 남습니다. |
| sync | 스프라이트 벡터 블록의 첫 QWORD는 유닛 풀 기준 오프셋이 됩니다. 0은 0으로 남습니다. |

tiles:

- 페이로드는 맵 너비와 높이(각 u16), 그다음 행 우선 순서의 타일 WORD 너비 * 높이 개입니다.

runtime-random:

- 페이로드는 u32 행 수, 그다음 스레드마다 순서(u16)와 C 런타임 `rand` 상태(u32)입니다.
- 순서는 최근 스레드 목록에서 생성 시각에 따른 순위이며, 처음 스레드는 0입니다.
- 읽을 수 있는 C 런타임 데이터가 없는 스레드는 빠집니다. 목록에 있던 스레드의 데이터가 없어지면 다음 샘플에서 스레드 목록을 다시 만들므로, 나중에 생긴 스레드의 순서가 바뀔 수 있습니다.
- 어느 스레드에도 읽을 수 있는 데이터가 없거나, 목록에 있는 스레드가 여전히 자기 데이터 블록을 가리키는데 그 블록이 C 런타임 데이터가 아니면 샘플이 실패합니다(상태 READ_FAILED).

eud와 eud-hosts:

- EUD 에뮬레이터가 없으면 eud에는 에뮬레이터 모드만 있고 eud-hosts에는 영역이 없습니다.
- 포인터를 따라가 읽어야 하는 메모리를 읽을 수 없으면 샘플이 실패합니다(상태 READ_FAILED).
- eud-hosts가 영역의 호스트에서 기록하는 것은 영역 타입의 하위 16비트로 정해집니다. 4와 0x24는 u32 값, 2는 처음 64바이트(호스트 헤드)이고, 그 밖은 기록하지 않습니다.

## DIGEST 페이로드

32바이트: 다음의 SHA-256 원본 바이트입니다.

```text
ASCII SCREC-STATE (11 bytes)
formatMajor u16 = 0
formatMinor u16 = 1
sampleIdentifier u32
canonical VALUES payload
```

`SampleDigester`는 샘플 값으로 다이제스트를 계산합니다. 다이제스트만 있는 관찰에서 `Frame.getSample`은 실패하고, 그 `SampleObservation`이 다이제스트를 줍니다.

## END 페이로드

앞부분, 64바이트:

| 오프셋 | 폭 | 필드 |
|---|---|---|
| 0 | 8 | 확정된 frameCount |
| 8 | 8 | 처음 관찰된 프레임. 없으면 모든 비트 1 |
| 16 | 8 | 마지막 관찰된 프레임. 없으면 모든 비트 1 |
| 24 | 4 | termination: 0 NORMAL, 1 CANCELLED, 2 TIMEOUT, 3 FAILED |
| 28 | 4 | 품질 플래그: 비트 0 요구 사항 만족 |
| 32 | 8 | 빠진 프레임 수 |
| 40 | 8 | 사용할 수 없는 샘플 수 |
| 48 | 8 | 찢어진 프레임 수 |
| 56 | 4 | 빠진 범위 수 |
| 60 | 4 | reserved = 0 |

그다음 빠진 범위가 첫/마지막 u64 쌍으로 옵니다. 양 끝을 포함하고, 정렬되어 있고, 겹치지 않고, 이어지는 범위는 합쳐져 있습니다. 빠진 프레임은 관찰된 프레임 사이에 있거나, 예상 첫 프레임이나 마지막 프레임을 알 때는 그 프레임과 관찰된 프레임 사이에 있습니다.

END는 마지막 청크입니다. `RecordReader.readNextFrame`은 올바른 END와 파일 끝 뒤에만 null을 반환합니다. END가 없는 파일은 잘린 것이며, `finish` 전에 `RecordWriter`를 닫으면 END를 쓰지 않습니다.

## 한계와 검증

- 헤더는 최대 1 MiB, 청크 페이로드는 최대 64 MiB이고, 파일의 선택한 샘플은 1..4096개입니다. 샘플마다 정해진 최대 페이로드 크기가 있습니다.
- 크기와 개수는 메모리를 할당하기 전에 확인합니다.
- 읽기 쪽은 CRC, 플래그, 예약 값, 시퀀스, 식별자, 모든 페이로드의 정확한 길이를 검사하고 END 값을 프레임과 대조합니다. 처음 어긋나는 곳이나 모르는 샘플 식별자에서 실패합니다.
- 입출력 실패 뒤 쓰기 쪽은 프레임을 더 받지 않으며, 출력은 부분 출력입니다.

## 캡처

기록기는 게임 메모리를 읽기만 합니다. Windows에서 실행되며 스타크래프트: 리마스터 1.23.10.13515를 지원합니다.

1. 리플레이나 게임이 시작될 때까지 최대 60초 기다립니다. `--replay`를 쓰면 게임이 불러온 리플레이가 그 파일이어야 합니다.
2. 모든 샘플러를 `--warm-up N`번(기본값 3, 최대 100) 실행하고 결과를 버립니다.
3. 프레임 카운터를 쉬지 않고 반복해서, 또는 `--poll-us N`이면 N마이크로초(최대 1000000)마다 폴링합니다.
4. 카운터가 선택한 프레임으로 바뀌면 그 프레임의 트리거 처리가 끝날 때까지 최대 8 ms 기다립니다.
5. 프레임 카운터와 난수 블록(상태, 합계, 게이트, 카운터)을 두 번 읽는 사이에 선택한 샘플을 모두 샘플링합니다. 게이트는 프레임을 시뮬레이션하지 않을 때 꺼져 있습니다.

프레임 카운터와 난수 블록이 바뀌지 않았고 게이트가 꺼져 있으면 일관된 패스입니다. 카운터가 바뀌면 그 프레임은 놓친 것입니다. 그 밖의 일관되지 않은 패스는 모두 합쳐 최대 40번까지 다시 하며, 끝까지 일관되지 않은 프레임은 TORN으로 쓰거나(strict 커버리지) 버립니다(tolerant 커버리지).

| 옵션 | 효과 |
|---|---|
| `--coverage strict`(기본값) | 사용할 수 있는 샘플, 마커 안정 프레임, 빈틈 없음, 리플레이 모드에서는 예상 경계를 요구(플래그 1, 2, 4, 8) |
| `--coverage tolerant` | 사용할 수 있는 샘플과 마커 안정 프레임을 요구(플래그 2, 4). 놓치거나 버린 프레임은 빠진 프레임이 됨 |
| `--dense-frames N --stride K` | 처음 N개 프레임, 그다음 K의 배수마다 그 이후 처음 관찰된 프레임, 예상 마지막 프레임부터 모든 프레임을 기록(기본값 0과 1: 모든 프레임). 1보다 큰 stride는 빈틈을 남기며 strict 커버리지는 이를 받아들이지 않음 |
| `--frames A..B` | 프레임 A부터 B까지만 기록. `--dense-frames`는 A부터 셈 |
| `--preset test` | 비교 샘플, DIGEST 저장, tolerant 커버리지, `--dense-frames 2400 --stride 24`, `--playback-speed X4`. 명시한 옵션이 우선 |
| `--playback-speed X1`, `X2`, `X4`, `X8`, `MAX` | 기록기가 실행한 게임의 재생 속도 |
| `--sound off\|on` | 기록기가 실행한 게임의 소리(기본값 `off`) |

## 명령

기록기는 `.\gradlew.bat :sc-recorder:installDist`로 빌드하고 `sc-recorder\build\install\sc-recorder\bin\sc-recorder.bat <명령> <옵션>`으로 실행합니다.

| 명령 | 효과 |
|---|---|
| `record --replay FILE.rep --executable StarCraft.exe` | 리플레이 복사본으로 게임을 실행해 기록하고 게임을 닫음. 다른 `StarCraft.exe`가 실행 중이면 안 됨 |
| `record --replay FILE.rep --process-id N` | `FILE.rep`을 재생하는, 실행 중인 게임을 기록 |
| `record [--process-id N] [--mode replay\|game]` | 실행 중인 게임(`--process-id`, 또는 실행 중인 유일한 `StarCraft.exe`)을 기록 |
| `validate FILE` | 기록을 검사. 0(올바르고 완성됨), 3(올바르지만 부분적), 1(올바르지 않음)로 종료 |
| `inspect FILE` | 메타데이터, 샘플, 프레임 수, 빠진 범위를 출력 |
| `list` | 샘플 이름과 모델을 나열 |
| `show NAME` | 샘플의 식별자와 데이터 클래스를 출력 |
| `check --file StarCraft.exe` | 실행 파일이 지원하는 빌드인지 검사 |

| 기록 옵션 | 효과 |
|---|---|
| `--sample NAME` | 샘플 선택. 여러 번 쓸 수 있음. `--preset test`가 없으면 필요 |
| `--storage values\|digest` | 사용할 수 있는 샘플의 저장 방식(기본값 `values`) |
| `--mode replay\|game` | 리플레이 또는 게임을 기록(기본값 `replay`) |
| `--out DIR` | 출력 폴더(기본값 `recordings`) |
| `--timeout-seconds N` | 시작을 포함한 캡처의 제한 시간(기본값 7200, 최대 86400) |

`record`는 출력 폴더에 `sc-record-<time>.partial`을 쓰고, 기록이 완성되면(termination NORMAL이고 요구 사항 만족) `.screc`로 이름을 바꿉니다. `--replay`를 쓰면 출력은 `session-<time>-<리플레이 해시 앞부분>` 폴더이며, 리플레이 복사본 `input.rep`와 `game-launch.log`도 이 폴더에 있습니다. `record`는 기록 옆에 빌드, 옵션, 캡처 통계를 담은 `<기록 파일>.json`도 씁니다. `record`는 완성되면 0, 요구 사항을 만족하지 못하면 3, 비정상 종료면 2, 실패면 1로 종료합니다.
