# SCRECBIN 0.1 file format

**English** | [한국어](sc-recorder-format.ko.md)

SCRECBIN is the file format of the frame recorder `sc-recorder`. A file holds the observed state of a StarCraft: Remastered game, frame by frame, as typed samples.

- [Conventions](#conventions)
- [File structure](#file-structure)
- [Fixed header](#fixed-header)
- [Metadata](#metadata)
- [Chunk header](#chunk-header)
- [FRAME payload](#frame-payload)
- [Samples](#samples)
- [DIGEST payload](#digest-payload)
- [END payload](#end-payload)
- [Bounds and validation](#bounds-and-validation)
- [Capture](#capture)
- [Commands](#commands)

## Conventions

| Item | Rule |
|---|---|
| Version | only 0.1 is read and written |
| Byte order | little-endian |
| Range | counts, times and frame numbers in u64 fields lie in `0..Long.MAX_VALUE` |
| All ones | a u64 with every bit set (`-1`) means none or unknown |
| Schema | the format version defines every sample payload; the file holds no field list and no per-sample version |
| Module offset | an address relative to the base of the StarCraft: Remastered executable module |

## File structure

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

Selected identifiers are unique and increasing.

## Fixed header

32 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 8 | ASCII `SCRECBIN` |
| 8 | 2 | major = 0 |
| 10 | 2 | minor = 1 |
| 12 | 4 | totalHeaderBytes |
| 16 | 4 | featureFlags = 0 |
| 20 | 4 | selectedSampleCount |
| 24 | 4 | metadataBytes |
| 28 | 4 | header CRC32C |

Then selectedSampleCount u32 identifiers and metadataBytes of metadata, without padding:

```text
totalHeaderBytes = 32 + 4 * selectedSampleCount + metadataBytes
```

The header CRC32C covers the whole header with bytes 28..31 set to zero.

## Metadata

A sequence of entries until metadataBytes end. Entry: tag u16, flags u16 (bit 0 REQUIRED), payloadBytes u32, payload.

| Tag | Payload |
|---|---|
| 1 | producer version, strict UTF-8, at most 4096 bytes |
| 2 | executable SHA-256, 32 bytes |
| 3 | requested replay SHA-256, 32 bytes |
| 4 | loaded replay evidence, u8: 0 unavailable, 1 loaded header matched, 2 mismatched |
| 5 | sampling method, u16: 0 caller-provided values, 1 read-only external marker polling |
| 6 | polling interval in nanoseconds, u64 |
| 7 | coverage requirements, u32 flags (table below) |
| 8 | permitted digest algorithm, u16: 1 = SHA-256 |
| 9 | expected first and last frame, two u64 values; all ones means unknown |

| Coverage flag | Requires |
|---|---|
| 1 | no gaps between observed frames, within the observed or expected boundaries |
| 2 | every sample observation available |
| 4 | every frame marker-stable |
| 8 | known expected first and last frames, both observed |

Unknown flags, a duplicate known tag, an unknown REQUIRED tag or a payload of the wrong size fail; an unknown optional tag is skipped. Without tag 8 the file holds no DIGEST observations. The writer always writes tags 7 and 9 and marks every entry REQUIRED.

## Chunk header

24 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 2 | kind: 1 FRAME, 2 END |
| 2 | 2 | chunkFlags = 0 |
| 4 | 4 | payloadBytes |
| 8 | 8 | sequence, starting at 0 |
| 16 | 4 | chunk CRC32C |
| 20 | 4 | reserved = 0 |

The chunk CRC32C covers bytes 0..15, bytes 20..23 and the payload, in that order.

## FRAME payload

Prefix, 24 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 8 | observedFrame |
| 8 | 8 | elapsedNanoseconds since the capture start, taken before the frame's samples are read |
| 16 | 4 | sampleCount, equal to selectedSampleCount |
| 20 | 4 | consistency: 0 UNVERIFIED, 1 MARKER_STABLE, 2 TORN |

Frame numbers increase strictly and may have gaps; elapsed times do not decrease.

Then one observation per selected sample, in identifier order, without padding. Observation header, 18 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 4 | sampleIdentifier |
| 4 | 1 | storageMode: 0 VALUES, 1 DIGEST, 2 NONE |
| 5 | 1 | status: 0 AVAILABLE, 1 READ_FAILED, 2 TORN, 3 NOT_ATTEMPTED |
| 6 | 8 | sampledFrame; all ones when unavailable |
| 14 | 4 | payloadBytes |

| Status | Storage mode | Payload | sampledFrame |
|---|---|---|---|
| AVAILABLE | VALUES | the sample values | at most observedFrame |
| AVAILABLE | DIGEST | 32 bytes | at most observedFrame |
| any other | NONE | none | all ones |

## Samples

The `SampleReader` and `SampleWriter` of each `SampleDefinition` define the payload: field order, integer widths, flags of optional values and bounds of collections.

| Identifier | Name | Model | Comparison |
|---|---|---|---|
| 1 | players | PlayersSample | yes |
| 2 | units | UnitsSample | yes |
| 3 | random | RandomSample | yes |
| 4 | frame | FrameStateSample | yes |
| 5 | random-counters | RandomCountersSample | yes |
| 6 | locations | LocationsSample | yes |
| 7 | lists | UnitListsSample | yes |
| 8 | context | ContextSample | no |
| 9 | triggers | TriggersSample | yes |
| 10 | eud | EudSample | yes |
| 11 | eud-hosts | EudHostsSample | yes |
| 12 | ai | AiSample | no |
| 13 | camera | CameraSample | no |
| 14 | sync | SyncSample | no |
| 15 | tiles | TilesSample | no |
| 16 | runtime-random | RuntimeRandomSample | no |

Comparison samples are those of `SampleDefinitions.getComparisonDefinitions`. The others are for diagnosis only: context, ai, camera and sync hold client, render or process state; tiles and runtime-random hold state that the C runtime random generator of each machine decides (creep tile variants).

Players, units and locations are ordered by identifier, EUD regions by virtual key. A unit identifier is its pool slot index plus one; 0 means no unit. Visible and hidden unit lists keep the game's traversal order.

In comparison samples, process addresses are normalized, so equal game states give equal payloads. The other samples are normalized only as far as the table says; the memory images in context, ai and sync can hold further process addresses.

| Sample | Normalization |
|---|---|
| units | The order target pointer becomes a unit identifier. The type-dependent union of a unit becomes a kind byte and a u64. SCV, Drone, Probe, Nuclear Silo and Nydus Canal: the unit pointer as unit identifier (kind 1; all ones when it addresses no pool slot). Ghost, Sarah Kerrigan, Samir Duran, Alexei Stukov, Infested Duran and Pylon: pointer presence 0 or 1 (kind 2). Other types: the four raw words (kind 0). |
| eud, eud-hosts | Emulator, virtual table and host pointers, and pointer-valued words of object, node and host-head bytes, become 2^62 plus their module offset (inside the executable image) or 2^61 (any other pointer). Zero stays zero. |
| context | In the memory image, the map or replay path (260 bytes at 0xC4C) and the screen tile (4 bytes at 0xE0) are zero. |
| ai | The region table pointer becomes presence 0 or 1. In a region row, the pointers at 32, 40 and 56 become offsets from the unit pool, those at 64 and 72 module offsets. The address of a unit AI record becomes a module offset. Zero stays zero. |
| sync | The first QWORD of the sprite vector block becomes an offset from the unit pool. Zero stays zero. |

tiles:

- The payload is the map width and height (u16 each), then width * height tile WORDs in row-major order.

runtime-random:

- The payload is a u32 row count, then per thread its order (u16) and its C runtime `rand` state (u32).
- The order is the thread's rank by creation time in the latest thread listing; the initial thread is 0.
- Threads without readable C runtime data are left out. When a listed thread loses its data, the threads are listed again for the next sample, so the order of later threads can change.
- The sample fails (status READ_FAILED) when no thread has readable data, or when a listed thread still refers to its data block but the block holds no C runtime data.

eud and eud-hosts:

- Without an EUD emulator, eud holds only the emulator mode and eud-hosts no regions.
- The sample fails (status READ_FAILED) when memory that it has to read through a pointer cannot be read.
- The low 16 bits of a region's type decide what eud-hosts records of its host: a u32 value for 4 and 0x24, the first 64 bytes (the host head) for 2, nothing otherwise.

## DIGEST payload

32 bytes: the raw SHA-256 of

```text
ASCII SCREC-STATE (11 bytes)
formatMajor u16 = 0
formatMinor u16 = 1
sampleIdentifier u32
canonical VALUES payload
```

`SampleDigester` computes the digest from sample values. `Frame.getSample` fails on a digest-only observation; its `SampleObservation` gives the digest.

## END payload

Prefix, 64 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 8 | committed frameCount |
| 8 | 8 | first observed frame; all ones when none |
| 16 | 8 | last observed frame; all ones when none |
| 24 | 4 | termination: 0 NORMAL, 1 CANCELLED, 2 TIMEOUT, 3 FAILED |
| 28 | 4 | quality flags: bit 0 requirements satisfied |
| 32 | 8 | missing frame count |
| 40 | 8 | unavailable sample count |
| 48 | 8 | torn frame count |
| 56 | 4 | missing range count |
| 60 | 4 | reserved = 0 |

Then the missing ranges as first and last u64 pairs: inclusive, ordered, disjoint and coalesced. Missing frames lie between observed frames and, where the expected first or last frame is known, between it and the observed frames.

END is the last chunk. `RecordReader.readNextFrame` returns null only after a valid END and the end of the file. A file without END is truncated; closing a `RecordWriter` before `finish` writes no END.

## Bounds and validation

- The header has at most 1 MiB, a chunk payload at most 64 MiB, and a file 1..4096 selected samples. Each sample has a fixed maximum payload size.
- Sizes and counts are checked before memory is allocated for them.
- The reader checks CRCs, flags, reserved values, the sequence, identifiers, the exact length of every payload, and the END values against the frames. It fails on the first violation and on an unknown sample identifier.
- After an I/O failure the writer accepts no more frames; the output is partial.

## Capture

The recorder only reads the game's memory. It runs on Windows and supports StarCraft: Remastered 1.23.10.13515.

1. It waits at most 60 seconds for the replay or game to begin. With `--replay`, the loaded replay must be that file.
2. It runs every sampler `--warm-up N` times (default 3, at most 100) and discards the results.
3. It polls the frame counter in a busy loop, or every N microseconds with `--poll-us N` (at most 1000000).
4. When the counter changes to a selected frame, it waits at most 8 ms for the end of the frame's trigger pass.
5. It samples every selected sample between two reads of the frame counter and of the random block (state, total, gate and counters). The gate is clear outside the simulation of a frame.

A pass is consistent when the frame counter and the random block are unchanged and the gate is clear. When the counter changed, the frame is lost. Any other inconsistent pass is repeated, up to 40 passes in all; a frame that stays inconsistent is written as TORN (strict coverage) or dropped (tolerant coverage).

| Option | Effect |
|---|---|
| `--coverage strict` (default) | requires available samples, marker-stable frames and no gaps, and in replay mode the expected boundaries (flags 1, 2, 4, 8) |
| `--coverage tolerant` | requires available samples and marker-stable frames (flags 2, 4); lost and dropped frames are missing frames |
| `--dense-frames N --stride K` | records the first N frames, then the first observed frame at or after each multiple of K, and every frame from the expected last frame (defaults 0 and 1: every frame); a stride above 1 leaves gaps, which strict coverage does not accept |
| `--frames A..B` | records only frames A to B; `--dense-frames` counts from A |
| `--preset test` | comparison samples, DIGEST storage, tolerant coverage, `--dense-frames 2400 --stride 24`, `--playback-speed X4`; explicit options override it |
| `--playback-speed X1`, `X2`, `X4`, `X8`, `MAX` | playback speed of a launched game |
| `--sound off\|on` | sound of a launched game (default `off`) |

## Commands

Build the recorder with `.\gradlew.bat :sc-recorder:installDist` and run it with `sc-recorder\build\install\sc-recorder\bin\sc-recorder.bat <command> <options>`.

| Command | Effect |
|---|---|
| `record --replay FILE.rep --executable StarCraft.exe` | launches the game on a copy of the replay, records it and closes the game; no other `StarCraft.exe` may be running |
| `record --replay FILE.rep --process-id N` | records `FILE.rep`, which the running game must play |
| `record [--process-id N] [--mode replay\|game]` | records the running game (`--process-id`, or the only running `StarCraft.exe`) |
| `validate FILE` | checks a recording; exits 0 (valid and complete), 3 (valid, partial) or 1 (invalid) |
| `inspect FILE` | prints the metadata, samples, frame counts and missing ranges |
| `list` | lists the sample names and their models |
| `show NAME` | prints a sample's identifier and data class |
| `check --file StarCraft.exe` | checks that the executable is the supported build |

| Record option | Effect |
|---|---|
| `--sample NAME` | selects a sample; repeatable; required unless `--preset test` is given |
| `--storage values\|digest` | storage mode of available samples (default `values`) |
| `--mode replay\|game` | records a replay or a game (default `replay`) |
| `--out DIR` | output folder (default `recordings`) |
| `--timeout-seconds N` | time limit of the capture, including the start (default 7200, at most 86400) |

`record` writes `sc-record-<time>.partial` in the output folder and renames it to `.screc` when the recording is complete: termination NORMAL and requirements satisfied. With `--replay` the output is a folder `session-<time>-<replay hash prefix>` that also holds the replay copy `input.rep` and `game-launch.log`. Next to the recording, `record` writes `<recording file>.json` with the build, the options and the capture statistics. `record` exits 0 when complete, 3 when the requirements are not met, 2 on an abnormal termination and 1 on a failure.
