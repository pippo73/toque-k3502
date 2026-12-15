# Toque on the K3502: work status

December 2026. Work done on a real Carbone K3502, starting from Toque (`Wuki60/MrCuisineVibeConnect`,
commit `1300e19`). Protocol in [PROTOCOL.md](PROTOCOL.md), stock app functions in
[FEATURES.md](FEATURES.md).

## The robot

| Item | Value |
|---|---|
| Screen | 7", 1024x600, Android 7.1 (SDK 25), RK3128 SoC, 1 GB RAM |
| Base | 1700 W, scale, speed 0-10, 37-120 °C in the app (the manual says up to 180) |
| Serial | `/dev/ttyS1`, 9600 baud, readable and writable by every app (`crw-rw-rw-`) |
| Stock app | `com.kitchenidea.k31` ("Kitchen Idea"), the robot's launcher, tied to the Tuya cloud |
| Access | network ADB on port 5555, with root, no password; no reachable USB port |
| Root | AOSP `su` (`root:shell` 4750): works from adb, **not from apps** |
| Audio | speaker through Android (SoundPool; MediaPlayer from an app); no buzzer to drive |
| Lights | no controllable LED: the base's "logo light" command does nothing |

## Differences from Toque's robots

| Topic | Lidl robots (Connect, Smart) | K3502 | How it was solved |
|---|---|---|---|
| Protocol | a full frame every cycle | separate commands: parameters `08`, start `01 01 01`, reset `01 01 00`, heartbeat `0E` | stateful codec: sends parameters and start only when they change, heartbeat every second while running |
| Received frames | fixed length | variable length (status, weight) | own parser |
| Weight | in every frame | only with the scale open (`06 01 01`) | the scale opens with its page and closes when leaving it, then `01 01 00` like the stock app |
| Status rate | 5-10 per second | 1 per second | freshness and link-lost timeouts per robot |
| Temperature | levels of a table (37, 45, 50...) | exact degrees | `Capabilities.exactCelsius`: 37-120 °C to the degree, recipes included; safety rules use the level just below |
| Heat intensity | none | 0-10, suggested from the temperature | "Intensity" slider under the three cards of manual cooking |
| Speed | measured (Connect) | not measured | like the Smart: fixed stop delay |
| High speeds | 15 minutes | manual: 8-10 at most 2 minutes | limit per robot |
| Errors | Connect codes | error byte = E number of the manual (E01 lid...) | message with code and explanation |
| Turbo, reverse | yes | do not exist | hidden |
| Accessories | blade, whisk | also kneading blade (max 3) and sauté blade (max 2) | added with their limits |
| Root | needed for the serial port and to stop the stock app | apps have no root | serial opened without root; stock app disabled from adb |
| adb | Toque turns it off at start-up | the only way into the robot | never turned off on the K3502 |

## What was added to Toque

Commits on this repository's main branch, oldest first:

| Commit | What |
|---|---|
| `d0e6cb2` | K3502 support: codec, parser, robot profile, intensity, accessories, Italian translation |
| `5ae65a2` | Tandoor recipe source, user-installed CAs (proposed to Toque: PR #178) |
| `281d234` | 2-minute limit for speeds 8-10, E-code messages |
| `6d70a9a` | rootless serial bridge, network ADB left on |
| `11ebbb2` | "Real machine" check without root when the port opens without it |
| `5d55a12` | the machine loop no longer opens the serial port while shutting down (proposed to Toque: PR #177) |
| `46fc15d` | scale opened with its page, stale weight hidden, commands switch file in Toque's folder |
| `521d370` | per-degree temperatures |
| `69cbefd` | base reset after leaving the scale |
| `70e0f86`, `ec6c469` | Wi-Fi screen, ADB state read without root |
| `c8921ef` | time server in the settings, time sync without root |
| `266e68b` (twin: see log) | the stock app's 18 basic programs, adapted to Toque's safety rules |
| following commits | heating intensity as a flame in a taller cooking bar with a bigger Stop; program cards in alphabetical order, the focused one enlarged by 10% |
| following commits | Lidl recipes: the Connect (MC2.0) catalogue, with steps the K3502 cannot run as written adapted (see below) |
| following commits | Tandoor link: button to show or hide the token |
| following commits | updates come from this repository's releases, not Toque's (both are signed with Toque's public key) |
| merge of Toque 0.15.0 | keypad entry, end time, tare by lifting the lid, Portuguese, compact recipe filters; our PRs #176-#178 merged upstream |

The Italian translation is proposed to Toque separately (PR #176).

### The 18 basic programs

The stock app's programs (wash, smoothie, soup, steam, stew, risotto, yogurt...), with the stock app's
adjustable ranges. Where the stock values break Toque's rule of at most speed 3 while heating, they are
lowered: wash and freshness at speed 3, stir at speeds 0-3, and the soup stirs slowly until it is below
54 °C before blending (it stops without blending if it does not cool within 45 minutes). Waits for a
temperature (boiling, risotto) last at most 45 minutes; boiling is detected at 100 °C or above 90 °C held
for 60 seconds.

### Lidl recipes on the K3502

monsieur-cuisine.com only knows the Connect (MC2.0) and the Smart (MC3.0): the K3502 downloads the
Connect's catalogue. Steps it cannot run as written become manual steps:

| Recipe step | On the K3502 |
|---|---|
| Turbo | speed 10 for the step's time, at most 10 s |
| Reverse rotation | forwards, speed at most 1 |
| 125-130 °C | 120 °C, the K3502's maximum |
| Knead / Steam / Sauté | speed 3 / 120 °C blade still / 120 °C speed 1 |
| Smart programs (mixer, smoothie, sous-vide, slow cook, ferment) | speed 8 / 10 within 2 minutes; the others keep their temperature |

Recipes are judged cookable as adapted, so these no longer hide them.

## How it was tested

In phases, each one only after the previous:

1. **Study** of the stock app (decompiled) and capture of the frames from its log.
2. **Codec and tests** on the PC, with the real captures (`core/src/test/resources/k3502`).
3. **Toque read-only** on the robot: status, lid, temperature and base firmware correct, 0 invalid frames
   out of about 1000.
4. **Commands with an empty bowl**, one at a time: scale (1561 g for a 1561 g bottle), timed speed, heat
   and stop, lid opened while spinning (the base stops, Toque shows E01), high-speed limit. Then the same
   tests repeated after the fixes.
5. **Toque as home screen**, stock app disabled, checked across several reboots.
6. **Basic programs** on the robot: steam, boil (stopped by itself at boiling), risotto (moved on to
   96 °C), reheat. The long ones (stew, yogurt, full soup) were tested only against the simulated base.

With an empty bowl the temperature overshoots the target (43 °C set, 59 °C read): the stock app does the
same, it is the base's own regulation.

## Install and back to the stock app

See [INSTALL.md](INSTALL.md): [`tools/k3502/install.py`](../../tools/k3502/install.py) checks the robot,
installs Toque (read-only first, then as home screen) and can put the stock app back. Tested on one robot
only.

## Safety rules followed

- Never send `FD` (firmware update) or `06 01 02` (scale calibration) to the base: the command bytes are
  fixed in the code and covered by tests.
- First tests always with an empty bowl, with a person in front of the robot and a hand on the switch.
- The base stops by itself if it gets no heartbeat for about 10 seconds: a frozen app cannot leave the
  blade running.

## Still missing

- Full runs on the robot of the long programs (stew, yogurt, soup).
- An importer for the stock app's recipes (vendor content: to be read from your own robot, not
  redistributable).
- Durations over 99 minutes.
- Tests on the K3501 models (Necchi, Extralink).
- The scale cannot show what is already in the bowl: the base only has "enter and tare".
