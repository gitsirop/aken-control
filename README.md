# AKEN Control — Android companion app

Нативное Android-приложение на Kotlin для исследования и постепенного управления AKEN A060.

## Версия 0.2.0 — Battery diagnostics

- Сохранён тёмный интерфейс и проверка сопряжения A060.
- Отслеживаются изменения состояния Bluetooth Classic / A2DP / Headset.
- Добавлен экспериментальный слушатель системного Android-события `android.bluetooth.device.action.BATTERY_LEVEL_CHANGED`.
- События фильтруются по адресу сопряжённого устройства A060.
- Отображается только фактически полученное от системы значение уровня батареи.
- Добавлены счётчик событий и время последнего обновления.
- Отдельные уровни левого/правого наушника и кейса не имитируются.

## Важное ограничение батарейного API

Android содержит внутренний механизм хранения уровня заряда Bluetooth-устройства, но метод `BluetoothDevice.getBatteryLevel()` помечен в исходниках платформы как скрытый системный API (`@hide` / `@SystemApi`) и не является обычным публичным API для сторонних приложений. Поэтому приложение не вызывает его через reflection и не требует root.

В этой версии используется экспериментальный внутренний broadcast `android.bluetooth.device.action.BATTERY_LEVEL_CHANGED`. Он может не доставляться сторонним приложениям либо отличаться на разных версиях Android и прошивках MIUI. Если событие недоступно, приложение оставляет значение `—` и показывает, что данных нет. Это не означает, что A060 не передают заряд телефону — только то, что прошивка не предоставила событие приложению.

Даже если общий уровень заряда доступен, Android может сообщать одно агрегированное значение для гарнитуры. Раздельные L/R и заряд кейса требуют отдельных подтверждённых данных или фирменного протокола.

## Что пока НЕ реализовано

- Подтверждённое раздельное считывание заряда левого/правого наушника.
- Считывание заряда кейса.
- BLE/GATT-сканирование и чтение характеристик.
- Анализ протокола SPP и отправка фирменных команд.
- Управление ANC, сенсорами, эквалайзером или режимами A060.

## Технические параметры

- Native Android / Kotlin
- `minSdk 26`
- `compileSdk 35`
- `targetSdk 35`
- JDK 17
- Android Gradle Plugin 8.7.3
- Kotlin Gradle Plugin 2.0.21
- Gradle 8.9 (через GitHub Actions)

## Сборка APK через GitHub Actions

Workflow находится в `.github/workflows/build-apk.yml`. После push в `main` сборка запускается автоматически; её также можно запустить вручную через **Actions → Build AKEN Control APK → Run workflow**. APK публикуется как Artifact завершённого запуска.

## Разрешения

Используется `BLUETOOTH_CONNECT` на Android 12+ и устаревшие Bluetooth-разрешения для совместимости с Android 11 и ниже. Геолокация, контакты, микрофон и интернет не запрашиваются.

## Disclaimer

Unofficial community project. Not affiliated with or endorsed by AKEN.

## v0.2.1 — Bluetooth battery diagnostics

This version adds a diagnostic read of Android's public `BluetoothDevice.getBatteryLevel()` API (Android 9 / API 28 and newer) and listens for Bluetooth ACL connection events and the system battery-level-changed broadcast. The app displays the system-reported device battery value separately from the left/right earbud and charging-case indicators.

Important limitations:
- Android may return `-1` when the Bluetooth stack or headset does not expose a battery value to third-party apps.
- A reported device battery value may be an aggregate value. It is not proof of separate left/right readings.
- The charging-case battery is not expected to be available through the standard Bluetooth battery API.
- The diagnostic log records only events broadcast to this app while it is running; it is not a low-level Bluetooth packet capture.
