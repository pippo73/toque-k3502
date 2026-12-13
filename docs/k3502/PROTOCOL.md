# K3502 cooking robot: protocol between the app and the motor base

Reconstructed in December 2026 from the stock app `com.kitchenidea.k31` (decompiled) and from system log
captures taken while using the robot. Tuya tokens and keys removed. The recorded frames (serial bytes only)
are in [`core/src/test/resources/k3502`](../../core/src/test/resources/k3502), extracted with
[`tools/k3502/extract_frames.py`](../../tools/k3502/extract_frames.py); the full logs are not published.

## Link

- Serial port `/dev/ttyS1`, 9600 baud, 8N1. Only the stock app opens it.
- The stock app writes every frame it sends (`onDataSent`) and receives (`onDataReceived`) to the system
  log (tag `LogX`), plus the decoded status frame (`handleMcuData mcuData={...}`).

## Frame format

`A5 5A <cmd> <len> <data: len bytes> <checksum>`

The checksum is the sum of all preceding bytes (header included), modulo 256.

## Commands from the app to the base

Full table from the code (`IMcuControl.IFeatures` and `ILength`, builders in `McuUtil`).
"Seen" = the frame appears in the captures.

| Cmd | Len | Data | Meaning | Seen |
|---|---|---|---|---|
| `01` | 1 | `00` | reset: stop and end of program (the app uses it as stop) | yes |
| `01` | 1 | `01` | start or resume | yes |
| `01` | 1 | `02` | pause | yes |
| `01` | 1 | `03` | base sleep, when the screen goes to sleep | yes |
| `01` | 1 | `04` | base wake, right after sleep | yes |
| `02` | 3 | `hh mm ss` | time only | no |
| `03` | 1 | `VV` | speed only | no |
| `03` | 2 | `DD VV` | direction and speed (`directionControl`) | no |
| `04` | 1 | `TT` | temperature only | no |
| `05` | 1 | `PP` | power only | no |
| `06` | 1 | `00` / `01` / `02` | scale: leave / enter or tare / **calibration, never send it** | yes (`00`, `01`) |
| `08` | 6 | `hh mm ss VV TT PP` | all parameters at once; the stock UI always sends time `00 00 00` | yes |
| `0A` | 1 | `01` / `10` | open / close dust cover (probably not on this model) | no |
| `0B` | 1 | `01` / `00` | lock / unlock the lid | no |
| `0C` | 1 | `00` / `01` / `02` | logo light on / off / blinking; **`02` tried: no visible effect and unchanged status frame, the K3502 has no logo light** | no |
| `0D` | 1 | `0-7` | logo angle | no |
| `0E` | 1 | `01` | **heartbeat**: sent with every status frame in which the base is in state 1 or 6. If it is missing for about 9-10 s the base stops with error 19 (E19) | yes |
| `10` | 1 | `01` / `02` | safe mode on / off | no |
| `FD` | 4 | size | **starts a firmware update of the base: never send it** | no |

Speed: the byte goes from 0 to 11 (`ISpeed` = 0..11). **Speed on screen = byte - 1**: the screen shows 1
with `02`, 3 with `04`, 10 with `0B`. Speed 0 on screen ("Keep warm") is sent as byte `00`. The manual UI
does not use byte `01` ("L" in the code).

Every command is sent **three times in a row** within the same millisecond (three calls to
`sendCmdToMcu`); the heartbeat only once. The app also repeats parameters and start until the base status
matches (`checkRunArgs`). The heartbeat goes out about once a second during cooking, never in pause.

## Status from the base (one frame per second)

`A5 5A 07 11` + 17 bytes + checksum:

| Byte | Field | Example |
|---|---|---|
| 0 | state: 0 stopped, 1 running, 2 paused, **5 safety stop** (lid or bowl), 6 seen at start-up (treated as running) | `01` |
| 1-3 | elapsed time h m s (the base counts up) | `00 00 15` |
| 4 | set speed | `02` |
| 5 | set temperature | `28` (40 °C) |
| 6 | set power | `02` |
| 7 | real bowl temperature (drops when the bowl is removed: sensor disconnected) | `2F` (47 °C) |
| 8-9 | product number | `0D AE` (3502) |
| 10 | vendor version | `0C` |
| 11 | version | `03` |
| 12 | software version | `28` |
| 13 | voltage | `78` (120) |
| 14 | bowl present (also 0 with the lid open) | `01` |
| 15 | bowl locked | `01` |
| 16 | error: `01` lid open, `02` bowl removed, `13` (19, E19) missing heartbeat; the app adds its own (see below) | `00` |

Bytes 14 and 15 always change together: with the lid open or the bowl removed both are `00`. The base has
a single safety switch and cannot tell the two cases apart.

The decoder (`decodeCommandByK30`) confirms the table byte by byte. It is used for frames with more than
10 data bytes; shorter ones are weight frames.

## Weight from the base

`A5 5A 09 04` + 4 bytes + checksum (`decodeWeightByK25`, also used for the K30):

| Byte | Field |
|---|---|
| 0 | bowl present |
| 1 | sign: `00` positive, `01` negative |
| 2-3 | grams |

- Checked: a 1.5 l water bottle gives `01 00 06 1C` = 1564 g; after tare `01 00 00 00`; with the bowl
  removed `00 01 03 E7` = -999, an "out of range" value.
- Right after tare the weight wobbles by a few tens of grams, even below zero.
- With the scale open the base sends weight frames instead of status frames, about 10 per second.
- From the code: `ff ff 01`..`ff ff 03` are the calibration steps and `ff ff ff` / `ff ff fe` its result.

## Errors raised by the app

- **E11**: real bowl temperature above 90 °C with speed above 5 (`isHighTempAndSpeed`). The app also
  refuses to start in this condition.
- The app refuses to start when speed, temperature and power are all zero.
- Checks on voltage (roughly between 120 and 190) and on temperature above 90 °C in the decoder: the exact
  conditions are not clear from the compiled code.
- UI: above 90 °C the speed stays between 0 and 4 on screen (byte at most `05`), with the message "When
  the temperature is above 90 degrees, the speed must be between 0 and 4". The base itself accepts
  whatever it receives.

## Limits per speed (`McuProtocol`, from the code)

| Speed (byte) | Max temperature | Max time |
|---|---|---|
| 0-1 | 180 °C | 12 hours |
| 2-5 | 100 °C | 60 minutes |
| 6-11 | 60 °C | 5 minutes |

In practice the 90 °C rule above is what matters; this table has not been checked further. The power
suggested for each temperature is in [FEATURES.md](FEATURES.md).

## What matters for an alternative UI

- **The app keeps the time.** The base counts elapsed time but never ends the program by itself: the app
  sends the stop.
- With an empty bowl, 40 °C and power 2 the bowl temperature rose from 31 to 48 °C in one minute.
- **The heartbeat is a presence check.** While cooking the app sends `0E 01 01` about once a second.
  With the app frozen (SIGSTOP, no frame sent) the base went on for about 9-10 s, then stopped by itself:
  state `05`, error `13` (19), time counter stopped. When resumed, the app sent pause and showed "E19
  device_unknown_error". Capture: `03-missing-heartbeat-E19.tsv.gz`. So a frozen UI cannot leave the base
  running for more than ~10 s, and a new UI must send the heartbeat every second or the base stops with
  E19.
- **When the stock app restarts** (e.g. after `am force-stop`: it is the launcher, Android restarts it
  within milliseconds) it sends `08` with all parameters at zero, and the blade stops. The base however
  stays in state 1 at speed 0 until someone sends the reset.
- **The base protects lid and bowl.** Opening the lid or removing the bowl makes the base go to state `05`
  with error `01` or `02` on its own, in the same frame that reports it; the app then sends pause and,
  once the lid is closed again, reset.
- Temperature and time limits per speed and the E11 error are enforced by the app: a new UI has to apply
  them itself.
- Programs ("Keep warm") are not in the base: the app sends an `08` frame (speed 0, 80 °C, power 2) and
  start, and counts the program time itself (one hour).
- **Start-up.** There is no opening handshake: the app opens `/dev/ttyS1` about 25 s after power-on and
  the base sends its status frame once a second on its own, starting from state `00` with all parameters
  at zero. In the first seconds the app sends nothing: six attempts happen before the port is open and fail
  (`sendResult=false`), then nothing until the first user command. Capture: `05-startup.tsv.gz`.
- **App configuration** (`assets`, read at start-up): `mcuModel` k30, `maxTemp` 120, `noL` true (speed
  "L" hidden: this is why speed on screen = byte - 1), `ttys` `/dev/ttyTL` (the file does not exist: the
  app uses `/dev/ttyS1` anyway), `apiType` tuya. The real UI temperature limit is therefore 120 °C, not the
  180 °C of the table in the code.
- **Multi-step programs** (3 steps of 30 s). The app sends `08` and start only once at the beginning. At
  each step change it sends only a new `08` with the step's parameters, without stopping the base and
  without a new start: the base stays in state 1 and resets its time counter. The heartbeat goes on without
  gaps. At the end the app sends the reset `01 01 00`. Steps follow each other automatically. Frames:
  `08 .. 03 00 00` (speed 2), `08 .. 05 00 00` (speed 4), `08 .. 02 28 02` (speed 1, 40 °C, power 2), then
  `01 01 00`. Capture: `04-three-step-program.tsv.gz`.
- Not checked: turbo (no button), reverse rotation, delayed start (not in the UI).

Stock UI functions and the app's safety limits: [FEATURES.md](FEATURES.md).
