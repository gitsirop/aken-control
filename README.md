# AKEN Control — Android companion app

Unofficial native Android companion app for AKEN A060 wireless earbuds. Written in Kotlin.

## v0.4.1 — Privacy-first media controls

- Removed `NotificationListenerService` and all Notification Access requirements.
- Media transport uses Android `AudioManager.dispatchMediaKeyEvent()` with a proper ACTION_DOWN/ACTION_UP pair.
- Play/Pause, Previous and Next are sent as standard media keys to Android's current media-button consumer. The receiving player must support media-key events; Android does not guarantee every third-party player will react.
- System music volume is controlled through `AudioManager`.
- Added `MODIFY_AUDIO_SETTINGS` (normal permission; no runtime permission dialog) for media-volume controls.
- Kept Bluetooth device discovery/status, overall battery broadcast display, Bluetooth diagnostics and read-only SPP/RFCOMM probe.
- Kept the side drawer with repository/profile links and Player settings.
- The working Previous option sends the standard Previous media key immediately.
- The advanced “restart current track, then previous” option is shown as unavailable. Without reading another app's playback position or calling its private API, this behavior cannot be implemented reliably in a privacy-first app. A player may implement its own restart-on-previous behavior.

## Privacy and permissions

The app does **not** declare or use `NotificationListenerService`, Notification Access, `MediaSessionManager`, active media-session enumeration, microphone, contacts, storage, location, or Internet permissions.

Permissions used:

- `BLUETOOTH_CONNECT` on Android 12+ to inspect the paired A060 device and Bluetooth profiles.
- Legacy `BLUETOOTH` and `BLUETOOTH_ADMIN` on Android 11 and older.
- `MODIFY_AUDIO_SETTINGS` to control the system media volume. This is a normal Android permission and does not display a runtime permission prompt.

Media-key dispatch sends only standard playback key events. It does not read track title, artist, notifications, playback position, or media-session metadata.

## Known limitations

- Media-key commands are best-effort. The currently active player must register/handle media buttons. Some players or device firmwares may ignore app-dispatched media keys.
- The app cannot guarantee exact “first press rewinds to the beginning, next press skips back” behavior without playback-position access. The corresponding advanced option is therefore unavailable.
- The overall battery indicator displays only valid battery values broadcast by Android for the A060. Left/right earbuds and case are not independently reported.
- SPP/RFCOMM check opens and closes the channel without sending data. The proprietary control protocol remains unknown.
- ANC and Transparency are not confirmed for this hardware revision and remain unavailable in the UI.

## Technical details

- Native Android / Kotlin
- `minSdk 26`, `compileSdk 35`, `targetSdk 35`
- JDK 17
- Android Gradle Plugin 8.7.3
- Kotlin Gradle Plugin 2.0.21
- Gradle 8.9 via GitHub Actions
- `versionCode 8`, `versionName 0.4.1`

## Build

GitHub Actions workflow: `.github/workflows/build-apk.yml`. Push to `main` or run `Build AKEN Control APK` manually. Download the APK from the completed workflow's Artifact.

## Repository

https://github.com/gitsirop/aken-control

## Disclaimer

Unofficial community project. Not affiliated with or endorsed by AKEN.
