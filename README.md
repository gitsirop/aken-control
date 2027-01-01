# AKEN Control — Android companion app

Нативное Android-приложение на Kotlin для исследования возможностей AKEN A060.

## v0.4.1 — Media Session Controls, Player Settings & Navigation Drawer

- Исправлено управление воспроизведением: команды Play/Pause/Previous/Next отправляются напрямую активной Android MediaSession через `MediaController.TransportControls`, а не только через `AudioManager.dispatchMediaKeyEvent()`.
- Добавлен системный экран для включения доступа к уведомлениям. Этот доступ нужен Android API для получения списка активных медиасессий.
- Приложение использует активную медиасессию для отправки команд. Текст уведомлений не сохраняется и не отображается.
- Добавлен выбор поведения команды «Предыдущий трек»: переключать сразу или сначала возвращать текущий трек к началу, а следующее нажатие направлять на предыдущий трек.
- Добавлено боковое меню, которое открывается кнопкой в белом круге в шапке или свайпом вправо от левого края экрана.
- В боковом меню добавлены ссылки на GitHub-репозиторий и профиль автора, а также переход в настройки.
- В настройках добавлен раздел «Плеер» с сохранением выбранного поведения предыдущего трека.
- Сохранены общий индикатор заряда A060, Bluetooth-диагностика, проверка SPP/RFCOMM и визуально недоступные режимы ANC/Transparency.

## Управление медиаплеером и доступ

Для прямого обращения к активным медиасессиям Android требует включённый `NotificationListenerService`. После нажатия «Разрешить управление плеером» пользователь должен самостоятельно включить доступ для AKEN Control в системных настройках. Этот доступ на уровне Android потенциально позволяет приложению получать уведомления; AKEN Control использует `MediaSessionManager` только для поиска активных медиасессий и `MediaController` для управляющих команд. Приложение не сохраняет и не показывает текст уведомлений.

Если доступ не включён, команды воспроизведения не отправляются, а приложение объясняет, что нужно сделать. После включения доступа запусти музыку в LANE или другом медиаплеере и вернись в AKEN Control.

Некоторые плееры могут не предоставлять все команды через свою медиасессию. В частности, режим «Сначала перезапустить трек» требует поддержки действия `ACTION_SEEK_TO`. Если плеер её не предоставляет, приложение выполняет обычный переход к предыдущему треку и сообщает об ограничении.

Громкость по-прежнему управляется через системный поток Android `STREAM_MUSIC`, а не через проприетарный протокол прошивки наушников.

## Settings: Previous track behavior

- `immediate`: каждый тап вызывает `skipToPrevious()`.
- `restart_first`: если активный плеер сообщает позицию более 3 секунд и поддерживает seek, первый тап вызывает `seekTo(0)`. Повторный тап по тому же треку вызывает `skipToPrevious()`.
- Настройка сохраняется локально в SharedPreferences.

## Current capabilities

- Find the paired Bluetooth device A060.
- Check A2DP and HFP profile connection status.
- Display one overall battery value only when Android supplies a valid battery-level event.
- Log Bluetooth connection and battery events.
- Test SPP/RFCOMM channel availability without sending payload data.
- Show informational audio modes; ANC and Transparency are not enabled without a verified device protocol.
- Control active Android media sessions (requires user-enabled notification access).
- Adjust Android system music-stream volume.
- Side navigation drawer with project links and player settings.

## Not implemented

- Direct proprietary control of earbud touch gestures.
- ANC / Normal / Transparency switching.
- Independent left/right earbud or case battery levels.
- Verified BLE/GATT or SPP control protocol.
- Equalizer built into or controlling the earbud firmware.
- Power on/off control of the earbuds.

## Technical details

- Native Android / Kotlin
- `minSdk 26`
- `compileSdk 35`
- `targetSdk 35`
- JDK 17
- Android Gradle Plugin 8.7.3
- Kotlin Gradle Plugin 2.0.21
- Gradle 8.9 (GitHub Actions)
- `versionCode 8`, `versionName 0.4.1`

## Build APK with GitHub Actions

Workflow: `.github/workflows/build-apk.yml`. Push to `main` starts a build. A manual build can be started from Actions → Build AKEN Control APK → Run workflow. The APK is uploaded as a workflow artifact.

## Permissions

- `BLUETOOTH_CONNECT` on Android 12+ and legacy Bluetooth permissions on Android 11 and older.
- Optional notification access: user-enabled in Android settings. Required only for reading active media-session controllers. Android's notification access is broader than media controls; the app's code does not persist notification content.
- No microphone, contacts, location, or internet permissions are requested.

## Version history

### v0.4.1

- Replaced media-key event dispatch with direct Android MediaSession control.
- Added notification-listener access flow for active media sessions.
- Added configurable previous-track behavior.
- Added a swipe-capable side drawer, GitHub links, and player settings.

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
- Native Kotlin app with Bluetooth connectivity status.

## Disclaimer

Unofficial community project. Not affiliated with or endorsed by AKEN.
