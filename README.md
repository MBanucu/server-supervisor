# Server Supervisor

Small Android app that watches a server running inside Termux on the same phone
and starts its services again when they stop.

It is a foreground service. Every 15 seconds it probes `http://127.0.0.1:18082/`.
If the probe fails, it sends a Termux `RUN_COMMAND` intent that runs
`termux/check.sh`. The script starts `service-daemon` (runit) when it is not
running, then runs `sv up sshd tailscaled profile-site`. The same check also
runs every 2 minutes while the server is healthy.

## Screen

- Title and live status: service state, health, last healthy time, last repair time.
- `Start` / `Stop` the foreground service.
- `Repair now`: run the check script immediately.
- `Allow background (battery)`: ask Android to exempt the app from battery limits.

## Build

Build and sign on the phone in Termux (no Gradle, uses Termux aapt2, javac, d8,
apksigner and the Android SDK in `~/android-sdk`):

```sh
./build.sh
```

The APK is written to `out/supervisor.apk`.

## Install

```sh
adb install -r out/supervisor.apk
adb shell pm grant io.github.mbanucu.serversupervisor com.termux.permission.RUN_COMMAND
adb shell pm grant io.github.mbanucu.serversupervisor android.permission.POST_NOTIFICATIONS
adb shell dumpsys deviceidle whitelist +io.github.mbanucu.serversupervisor
```

Then open the app and press `Start`. Termux must have
`allow-external-apps = true` in `~/.termux/termux.properties`.

## Termux side

`termux/check.sh` is installed as `~/server-supervisor/check.sh`. It expects
runit services named `sshd`, `tailscaled`, and `profile-site` under
`$PREFIX/var/service`, and the dynamic profile site on `127.0.0.1:18082`.

## Limits

- The app cannot stop Android from killing apps. It restarts the server quickly
  after a kill.
- Boot start uses a `BOOT_COMPLETED` receiver that starts a `specialUse`
  foreground service.
