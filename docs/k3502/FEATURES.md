# K3502: functions of the stock UI

Inventory of what the stock app (`com.kitchenidea.k31` 0.3.39) offers, from the robot's screens and from
the APK code (December 2026). It serves as a requirements list for a replacement UI. Frame format:
[PROTOCOL.md](PROTOCOL.md).

Protocol status legend:
- **known**: frame seen in a capture and decoded;
- **in code**: the command class exists in the app, but the frame has not been captured;
- **unknown**: not yet known how the app does it.

## 1. Screens and functions

| Area | What it offers | Commands to the base | Status |
|---|---|---|---|
| Manual mode | time, speed, temperature, power (0-10), start, pause, stop | `08` parameters, `01` start/pause/stop | **known** |
| Scale (own screen) | weight in grams, "Tare" button, back arrow | `06 01 01` on entry and on every "Tare", `06 01 00` on exit; weight in frame `09` | **known** |
| Manual mode | turbo | no button; speed goes up to 10 on screen (byte `0B`) | not in the UI |
| Basic functions (18 programs) | see section 2 | frame `08` + start `01`, time counted by the app | **known** for "Keep warm" |
| Cloud recipes | 1726 on screen, 981 in the robot's database, English and Spanish only | steps = `08` frames with the recipe's values, time counted by the app | **known**: see section 6 |
| Your creations | hand-written recipes: title, ingredients, servings, steps with parameters | like recipes | **known**: same database, type 3 |
| History | list of past cooks, dated 1970-01 because the robot has no clock | none | UI only |
| Favourites | marked recipes | none | UI only |

## 1b. Settings

| Item | What it probably does | Involves the base? |
|---|---|---|
| Language | UI language | no |
| Wi-Fi connection | choose the Wi-Fi network | no |
| Connect smart APP | pairing with the Tuya phone app (QR `m.smart321.com`) | no |
| "Selected" | badly translated item, content not seen | to be opened |
| Sleep time | delay before the screen turns off | yes: the app sends `01 01 03` (sleep) then `01 01 04` (wake) |
| Brightness | screen brightness | no |
| Temperature unit | °C or °F | no: frames always carry °C (40 °C = `0x28`) |
| Device information | app and firmware versions | the base data already arrive in the status frame (product, versions, voltage) |
| Factory reset | back to factory settings | maybe `CmdReset`; not tried: it would also erase the Wi-Fi setup |

A replacement UI really needs only Wi-Fi, screen brightness and sleep, and the information page.

## 2. Basic functions

Cleaning, stew, smoothie, keep warm, refresh, reheat, quick soup, boil, chop, yogurt, sauté, risotto, stir,
porridge, knead, rice porridge, steam, soup.

Checked on "Keep warm" (speed 0, 80 °C, power 2, one hour): the base has no programs of its own. The app
sends a single `08` frame with the step's parameters and start, then counts the time itself. A program is
therefore a list of steps (time, speed, temperature, power) run by the app; multi-step programs send a new
`08` at each step (see [PROTOCOL.md](PROTOCOL.md)).

## 3. Commands in the app

Classes in `com.kitchen.device.cmd`. The "Frame" column tells what was seen in a capture from what comes
from the code. Full code table in [PROTOCOL.md](PROTOCOL.md).

| Class | Probable function | Frame |
|---|---|---|
| `CmdAllArgs` | all parameters at once | `08 06 00 00 00 VV TT PP` |
| `CmdStart` | start / resume | `01 01 01` |
| `CmdPause` | pause | `01 01 02` |
| `CmdCookEnd` | end of cooking / stop | `01 01 00` (reset) |
| `CmdCancelCookEnd` | cancel end of cooking | - |
| `CmdSpeed`, `CmdTemp`, `CmdTime`, `CmdPower` | single parameter | from code: `03`, `04`, `02`, `05` |
| `CmdWeight`, `CmdWeightPeel`, `CmdWeightQuit` | scale: enter, tare, leave | from code: `06 01 01`, `06 01 01`, `06 01 00` |
| `CmdReserve` | delayed start | not in the UI: never sent |
| `CmdCalibration` | calibration (states `DEMARCATE_1..3`) | from code: `06 01 02`, **never send it** |
| `CmdCancelError`, `CmdReset` | cancel error, reset | from code: reset = `01 01 00` |
| `CmdSleep`, `CmdWake` | base sleep and wake | from code: `01 01 03`, `01 01 04` |
| `CmdUpdate` | base firmware update, `FD 04` | **never send it** |
| (`McuDataHandler.pingPong`) | heartbeat, about once a second while cooking | `0E 01 01` |

## 4. Safety limits enforced by the app

From `McuProtocol` (decoded by hand from the bytecode). These are limits of the app, not of the base: a
replacement UI has to reproduce them.

Maximum temperature by speed (`changePowerReturnTemperatureBySpeed`, value of byte VV):

| Speed (byte) | Max temperature |
|---|---|
| 0-1 | 180 °C |
| 2-5 | 100 °C |
| 6-11 | 60 °C |

Power suggested for a temperature (`changeTemperatureReturnPower`):

| Temperature | Power |
|---|---|
| 37-39 °C | 2 |
| 40-49 °C | 4 |
| 50-59 °C | 5 |
| 60-69 °C | 6 |
| 70-79 °C | 7 |
| 80-89 °C | 8 |
| 90-180 °C | 10 |

This is only a suggestion: in manual mode the power can always be set from 0 to 10, at any temperature
(`updatePowerList(0, 10)`). Only recipes can narrow it (`LimitCondition`).

Other rules:
- the stop when the time runs out is sent by the app; the base never stops by itself;
- the speed byte goes from 0 to 11 (0 stopped, 1 "L" slow, hidden in the UI);
- maximum time by speed (`changeSpeedReturnTime`): 12 hours up to 1, 60 minutes from 2 to 5, 5 minutes
  from 6 to 11;
- error E11: bowl above 90 °C with speed above 5; start is also refused with all parameters at zero.

## 5. Captures

Taken with the stock UI, recording `logcat -v time -s LogX:V`, with an empty bowl (or half a litre of water
when heating). Recent `adb` versions do not connect to the robot's adbd (Android 7 drops the handshake
without checksum): use a client that computes the checksum ([miniadb.py](../../tools/k3502/miniadb.py)) or
an old `adb`.

Results, all in [PROTOCOL.md](PROTOCOL.md):

- speed up to 10 on screen, rule screen = byte - 1;
- scale, weight format confirmed with a 1564 g bottle;
- "Keep warm": program run by the app;
- above 90 °C speed stays between 0 and 4 (UI limit);
- lid open or bowl removed: the base stops by itself (state `05`, errors `01` and `02`);
- screen sleep: sleep `01 01 03` and wake `01 01 04`;
- delayed start: not available;
- multi-step program: a new `08` per step, without stopping or restarting the base; reset at the end;
- start-up: no handshake, the base sends its status on its own; the app writes nothing until the user acts;
- standby: when the screen turns off Android goes into deep sleep (CPU and clock stopped, Wi-Fi
  disconnected); on wake the app sends `01 01 04` and Wi-Fi reconnects in about 2 s. No Wake on LAN and no
  wake through adb;
- heartbeat: without it the base stops by itself after 9-10 s with E19.

## 6. Recipes (the app's database)

Read from the robot, read-only. The database and photos are vendor content: **they are not in this
repository**, only their structure is described here.

- **Where:** Room database `/data/data/com.kitchenidea.k31/databases/recipe.db`. At the factory the app
  imports it from `/sdcard/TlycImage/recipe.db`.
- **Photos:** `/sdcard/TlycImage`, 950 files, 235 MB (947 images and three JSON indexes). All covers are
  there (939 of 939): `imageUrl` points to `images.tuyacn.com`, but the file name is the same locally.
- **Languages:** English (728) and Spanish (733) only, plus one user creation.

| Table | Rows | Content |
|---|---|---|
| `RecipeEntity` | 981 | id, type (0 Tuya recipe 959, 4 basic function 21, 3 user creation 1), favourite, name, categories |
| `RecipeLangEntity` | 1462 | per language: name, `recipeSimple` (JSON summary), `recipeDetail` (full JSON recipe) |
| `CategoryEntity` | 16 | 8 categories in English and Spanish |
| `CookedEntity`, `OpEntity` | 0 | history and operations to send to the cloud, empty |

`recipeDetail` holds `ingredientList` (free text, e.g. "500 ml water") and `stepList`. Each step:

| Field | Meaning |
|---|---|
| `type` | 0 instruction to read, 1 cooking (rare 2, 3, 5: not studied) |
| `speed` | speed byte of frame `08` (speed on screen + 1) |
| `temperature` | °C |
| `power` | power 0-10 |
| `time` | seconds |
| `desc` | step text |
| `limitCondition` | limits shown to the user (speed 0-11, 0-180 °C, power 0-10, time up to 12 hours) |

Example, "Cauliflower with White Sauce": chop at speed byte 9 for 30 s, then boil at 100 °C power 10 for
900 s. Basic functions (type 4) have an empty name in the database: the app takes it from elsewhere.
