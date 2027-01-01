# AKEN Control — Android companion app

Нативное Android-приложение на Kotlin для исследования возможностей AKEN A060.

## v0.4.2 — Separate Play and Pause controls

- Replaced the combined Play/Pause toggle with two independent controls: Play and Pause.
- Kept Previous, Next, and system media-volume controls.
- Removed the previous-track behaviour settings because the setting could not reliably override the active player's own Previous handling.
- Kept the settings screen as a placeholder for future options.
- Removed the legacy media-access service and its manifest registration.
- Kept Bluetooth device status, the overall battery value received from Android, the Bluetooth event log, and the read-only SPP/RFCOMM check.

## Audio control behaviour

AKEN Control sends standard Android media key events through `AudioManager.dispatchMediaKeyEvent()`:

- Play: `KEYCODE_MEDIA_PLAY`
- Pause: `KEYCODE_MEDIA_PAUSE`
- Previous: `KEYCODE_MEDIA_PREVIOUS`
- Next: `KEYCODE_MEDIA_NEXT`

Each command is sent as an `ACTION_DOWN` / `ACTION_UP` pair. A player must support the corresponding media-key command to react to it. The app does not read the current track, playback position, or playback state, and it cannot guarantee that every third-party player will handle every command identically.

The volume controls change the Android system music stream (`STREAM_MUSIC`), not a separate proprietary volume setting inside the earbuds.

## Bluetooth features

- Finds the paired AKEN A060 device.
- Checks A2DP and HFP profile connection state.
- Displays a single overall battery percentage only when Android reports a valid value for A060.
- Logs Bluetooth connection and battery events.
- Tests whether the standard SPP/RFCOMM channel can be opened, without sending data or commands.
- Shows Normal, ANC, and Transparency information. ANC and Transparency remain unavailable until support and a device command are confirmed.

## Permissions and privacy

The app requests only the Bluetooth permissions needed to inspect the paired A060 device and `MODIFY_AUDIO_SETTINGS` to control the system media volume. It does not declare Internet, microphone, contacts, location, or storage permissions. No account or network connection is used by the app.

## Technical details

- Native Android / Kotlin
- `minSdk 26`
- `compileSdk 35`
- `targetSdk 35`
- JDK 17
- Android Gradle Plugin 8.7.3
- Kotlin Gradle Plugin 2.0.21
- Gradle 8.9 through GitHub Actions
- `versionCode 9`, `versionName 0.4.2`

## Build APK with GitHub Actions

The workflow is in `.github/workflows/build-apk.yml`. A push to `main` starts a build automatically. It can also be started manually from Actions → Build AKEN Control APK → Run workflow. The APK is uploaded as an artifact when the build succeeds.

## Version history

### v0.4.2

- Split Play and Pause into separate Android media-key commands.
- Removed the legacy media-access service and obsolete player settings.
- Preserved track navigation, system volume, Bluetooth battery reporting, and SPP diagnostics.

### v0.4.1

- Added the side drawer and initial audio controls.
- Added Bluetooth battery and SPP diagnostics.

### v0.3.1

- Visually dimmed ANC and Transparency entries while support remains unconfirmed.

### v0.3.0

- Added Audio Modes information and a read-only SPP/RFCOMM availability check.

### v0.2.2

- Added the overall Bluetooth battery indicator and event log.

### v0.1.1

- First successful build of AKEN Control.

## Disclaimer

Unofficial community project. Not affiliated with or endorsed by AKEN.
