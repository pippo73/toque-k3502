# Installing Toque K3502

> **Tested on one robot only.** This procedure has been carried out on a single Carbone K3502 (Panama
> market) that had **never been connected to the internet nor paired with the Tuya app**, with the stock
> app `com.kitchenidea.k31` 0.3.39 on Android 7.1. Other units, the K3501 models (Necchi Chef Genio,
> Extralink) and robots that have been online or received updates may behave differently. The installer
> checks what it can and stops at the first difference, but you use it at your own risk. Reports of other
> robots, good or bad, are welcome as issues.

## What you need

- The robot on a Wi-Fi network you control, and its IP address (from your router's list of clients).
  To keep the stock app away from the Tuya cloud, as on the tested robot, use a network **without internet
  access** for this first connection (a guest network with internet blocked, or a separate access point).
  What happens to a robot that has already reached Tuya has not been tested.
- A computer on the same network with **Python 3**. No `adb` needed: recent `adb` versions fail with the
  robot's old adbd, so the installer speaks the ADB protocol itself.
- The Toque K3502 APK: build it with `./gradlew :app:assembleDebug` (it ends up in
  `app/build/outputs/apk/debug/app-debug.apk`).

The robot's adbd accepts **one client at a time**: close any other ADB tool before starting.

## Steps

1. **Check** (changes nothing):

   ```
   python tools/k3502/install.py check <robot-ip>
   ```

   All four lines must say `ok`: Android 7.1, stock app present, serial port `/dev/ttyS1` open to all
   apps, root from adb. If one says `NO`, stop here and open an issue with the output.

2. **Install read-only first**: Toque reads the base (status, lid, temperature) but never sends it
   anything, and the stock app stays the home screen.

   ```
   python tools/k3502/install.py install <robot-ip> --apk app-debug.apk --read-only --keep-stock-home \
       --timezone Europe/Rome --ntp pool.ntp.org
   ```

   In Toque choose the robot (Carbone K3502) and the *Real machine* mode, then open *Motor base diagnostics*:
   temperature, lid and bowl must match reality. Note: while Toque holds the serial port the stock app
   cannot use the base.

3. **Full install**: Toque commands the base and becomes the home screen; the stock app is disabled
   (not uninstalled), so the Tuya cloud is no longer used.

   ```
   python tools/k3502/install.py install <robot-ip> --apk app-debug.apk --timezone Europe/Rome --ntp pool.ntp.org
   ```

4. **First tests with an empty bowl**, with a hand on the power switch: the scale page (it opens and
   tares by itself), then a 10-second run at speed 1 without heat, then a short heat test. Opening the lid
   must stop the base and show E01.

The installer asks for confirmation before changing anything and lists what it will do; `--yes` skips
the question.

## Back to the stock app

```
python tools/k3502/install.py restore <robot-ip>
```

It enables the stock app, makes it the home screen again and disables Toque (which stays installed).

## Security

The robot ships with **network ADB on port 5555, with root and no password**. The installer relies on it
and does not change it (there is no USB port to fall back on). Anyone on the same network can take full
control of the robot: keep it on a network you trust.
