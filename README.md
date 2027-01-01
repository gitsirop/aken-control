# AKEN Control — Android companion app

Нативное Android-приложение на Kotlin для исследования возможностей AKEN A060.

## v0.4.0 — Audio Controls

- Добавлена карточка Audio Controls.
- Добавлены команды «Предыдущий трек», «Воспроизведение / пауза» и «Следующий трек» через стандартные Android media key events.
- Добавлен ползунок системной громкости мультимедиа.
- Добавлены кнопки уменьшения и увеличения системной громкости.
- Отображается текущий уровень системной громкости в процентах.
- В диагностический журнал записываются отправленные медиакоманды и изменения громкости.
- Сохранены общий индикатор заряда A060, Bluetooth-события, проверка SPP/RFCOMM и визуально отключённые неподтверждённые режимы ANC/Transparency.

## Important behavior notes

Media transport commands are dispatched to Android's current media-button consumer. The active music app must support media controls for Play/Pause/Previous/Next to work. The app does not directly control an A060 proprietary firmware protocol.

The volume slider and +/- buttons change Android's global music stream volume (`STREAM_MUSIC`). They do not create an independent hardware volume level inside the earbuds. With Bluetooth absolute-volume synchronization supported and enabled by the phone/headset, Android may synchronize this level to the Bluetooth device.

Track title and artist are not shown in this version because reading active media-session metadata generally requires notification-listener access or an app-specific media integration. No notification access is requested in v0.4.0.

ANC and Transparency remain unavailable in the UI until hardware support and a verified control protocol are established. The SPP test remains read-only and sends no data.

## Current capabilities

- Find the paired Bluetooth device A060.
- Check A2DP and HFP profile connection status.
- Display one overall battery value only when Android sends a valid battery-level event.
- Log Bluetooth connection and battery events.
- Test SPP/RFCOMM channel availability without sending payload data.
- Send standard media transport key events to the active Android media session.
- Adjust Android system music-stream volume.

## Not implemented

- Direct proprietary control of earbud touch gestures.
- ANC / Normal / Transparency switching.
- Independent left/right earbud or case battery levels.
- Verified BLE/GATT control or battery protocol.
- Track metadata display and active-media-session browsing.
- An equalizer built into or controlling the earbud firmware.

## Technical details

- Native Android / Kotlin
- `minSdk 26`
- `compileSdk 35`
- `targetSdk 35`
- JDK 17
- Android Gradle Plugin 8.7.3
- Kotlin Gradle Plugin 2.0.21
- Gradle 8.9 (GitHub Actions)
- `versionCode 7`, `versionName 0.4.0`

## Build APK with GitHub Actions

Workflow: `.github/workflows/build-apk.yml`. Push to `main` starts a build. A manual build can be started from Actions → Build AKEN Control APK → Run workflow. The APK is uploaded as a workflow artifact.

## Permissions

The app uses `BLUETOOTH_CONNECT` on Android 12+ and legacy Bluetooth permissions for Android 11 and older. It does not request notification access, microphone, contacts, location, or internet permissions.

## Version history

### v0.4.0

- Added basic Android media transport controls and system music volume controls.
- Preserved battery and Bluetooth diagnostics.

### v0.3.1

- Visually dimmed ANC and Transparency entries to indicate unconfirmed support.
- Kept Normal mode as the only available mode.
- Preserved SPP/RFCOMM read-only diagnostics and battery reporting.

### v0.3.0

- Added Audio Modes information section.
- Added safe SPP/RFCOMM availability check without sending commands.
- Confirmed RFCOMM channel availability on the tested A060; control protocol remains unknown.

### v0.2.2

- Replaced separate left/right/case battery tiles with one overall Bluetooth battery indicator.
- Displays a percentage only after Android sends a valid battery-level broadcast for A060.
- Keeps the last valid reading when Android later sends an unknown value (-1).

### v0.1.1

- First successful build of AKEN Control.
- Native Kotlin Android app with Bluetooth connectivity status.

## Disclaimer

Unofficial community project. Not affiliated with or endorsed by AKEN.
