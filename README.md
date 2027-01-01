# AKEN Control — Android companion app

Нативное Android-приложение на Kotlin для исследования возможностей AKEN A060.

## v0.3.1 — Disabled audio-mode presentation

- Сохранён раздел Audio Modes из v0.3.0.
- Обычный режим остаётся визуально активным как единственный подтверждённый режим воспроизведения.
- ANC и «Прозрачность» остаются видимыми, но приглушены и визуально обозначены как недоступные, пока поддержка конкретной аппаратной версии A060 и команды переключения не подтверждены.
- Метки неподтверждённых режимов переведены в нейтральное оформление вместо предупреждающего акцента.
- Сохранены общий индикатор заряда Android, журнал Bluetooth-событий и read-only проверка SPP/RFCOMM.

## v0.3.0 — Audio Modes & SPP Research

- Добавлен раздел Audio Modes с описанием обычного воспроизведения, ANC и прозрачности.
- ANC и прозрачность помечены как неподтверждённые: приложение не отправляет фиктивные команды.
- Добавлена read-only проверка стандартного Bluetooth Classic SPP/RFCOMM-канала.
- При проверке SPP приложение открывает соединение и сразу закрывает его, не отправляя байты или команды.
- На тестовом AKEN A060 SPP RFCOMM-канал открылся. Это подтверждает доступность канала, но не определяет протокол управления и не доказывает наличие команд ANC/Transparency.
- Сохранены общий индикатор заряда Android и журнал Bluetooth-событий из v0.2.2.

## Важное уточнение по шумоподавлению

ANC (Active Noise Cancellation) уменьшает шум, который слышит пользователь. ENC (Environmental Noise Cancellation) обрабатывает шум микрофона для собеседника во время звонка. Это разные функции. Наличие ENC не подтверждает наличие ANC. Приложение не включает ANC или прозрачность без подтверждения конкретного протокола и реакции устройства.

## Как работает проверка SPP

В сведениях Bluetooth для A060 отображался UUID Serial Port Profile `00001101-0000-1000-8000-00805F9B34FB`. Проверка открывает RFCOMM-соединение по этому UUID и сразу закрывает его. Успешное соединение подтверждает только доступность канала. Оно не доказывает, что устройство использует GAIA или другой известный протокол, и не раскрывает команды управления. Приложение не отправляет тестовые, неизвестные или потенциально изменяющие настройки пакеты.

Если проверка SPP не проходит, это не означает автоматически, что SPP отсутствует: прошивка может не предоставлять серверный RFCOMM-канал сторонним приложениям или использовать другой транспорт.

## Возможности приложения

- Поиск сопряжённого Bluetooth-устройства A060.
- Проверка подключений A2DP и HFP.
- Один общий уровень заряда, только если Android присылает действительное значение в Bluetooth-событии.
- Журнал подключений и событий изменения батареи.
- Информационная секция режимов звучания с визуальным состоянием доступности.
- Read-only проверка SPP/RFCOMM без отправки команд.

## Что пока не реализовано

- Реальное переключение ANC / Normal / Transparency.
- Подтверждённая отправка фирменных команд наушникам.
- Раздельный заряд левого/правого наушника и кейса.
- Подтверждённое чтение/управление через BLE/GATT.
- Эквалайзер на стороне наушников.

Эти функции зависят от аппаратной версии A060 и неизвестного пока протокола управления. Эквалайзер в приложении сам по себе не может создать аппаратное ANC или режим прозрачности.

## Технические параметры

- Native Android / Kotlin
- `minSdk 26`
- `compileSdk 35`
- `targetSdk 35`
- JDK 17
- Android Gradle Plugin 8.7.3
- Kotlin Gradle Plugin 2.0.21
- Gradle 8.9 (через GitHub Actions)
- `versionCode 6`, `versionName 0.3.1`

## Сборка APK через GitHub Actions

Workflow находится в `.github/workflows/build-apk.yml`. После push в `main` сборка запускается автоматически; её также можно запустить вручную через **Actions → Build AKEN Control APK → Run workflow**. APK публикуется как Artifact завершённого запуска.

## Разрешения

Используются `BLUETOOTH_CONNECT` на Android 12+ и устаревшие Bluetooth-разрешения для совместимости с Android 11 и ниже. Геолокация, контакты, микрофон и интернет не запрашиваются. Проверка SPP использует только уже сопряжённое устройство A060.

## История версий

### v0.3.1
- Visually dimmed ANC and Transparency entries to indicate that support is unconfirmed and these modes are unavailable.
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
- Keeps Bluetooth diagnostics for connection and battery events.

### v0.1.1
- First successful build of AKEN Control.
- Native Kotlin Android app with Bluetooth connectivity status.

## Disclaimer

Unofficial community project. Not affiliated with or endorsed by AKEN.
