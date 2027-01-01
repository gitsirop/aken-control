# AKEN Control — Android companion app

Нативное Android-приложение на Kotlin для исследования возможностей AKEN A060.

## v0.3.0 — Audio Modes & SPP Research

- Добавлен раздел Audio Modes с описанием обычного воспроизведения, ANC и прозрачности.
- ANC и прозрачность намеренно помечены как неподтверждённые: приложение не отправляет фиктивные команды и не изображает переключение, которого пока не удалось проверить на A060.
- Добавлена read-only проверка стандартного Bluetooth Classic SPP/RFCOMM-канала.
- При проверке SPP приложение открывает соединение и сразу закрывает его, не отправляя никаких байтов или команд.
- Результат проверки отображается в интерфейсе и диагностическом журнале.
- Сохранены общий индикатор заряда Android и журнал Bluetooth-событий из v0.2.2.

## Важное уточнение по шумоподавлению

ANC (Active Noise Cancellation) уменьшает шум, который слышит пользователь. ENC (Environmental Noise Cancellation) обрабатывает шум микрофона для собеседника во время звонка. Это разные функции. В ответе продавца на карточке AKEN A060 на Ozon указано, что у описанной там версии нет ANC и есть только ENC. Характеристики разных карточек/партий могут отличаться, поэтому приложение не включает ANC или прозрачность без подтверждения конкретного протокола и реакции устройства.

## Как работает проверка SPP

В сведениях Bluetooth для A060 отображался UUID Serial Port Profile `00001101-0000-1000-8000-00805F9B34FB`. В v0.3.0 можно проверить, принимает ли устройство соединение RFCOMM по этому UUID. Успешное соединение подтверждает только доступность канала. Оно не доказывает, что устройство использует GAIA или другой известный протокол, и не раскрывает команды управления. Приложение не отправляет тестовые, неизвестные или потенциально изменяющие настройки пакеты.

Если проверка SPP не проходит, это не означает автоматически, что SPP отсутствует: прошивка может не предоставлять серверный RFCOMM-канал сторонним приложениям или использовать другой транспорт.

## Возможности приложения

- Поиск сопряжённого Bluetooth-устройства A060.
- Проверка подключений A2DP и HFP.
- Один общий уровень заряда, только если Android присылает действительное значение в Bluetooth-событии.
- Журнал подключений и событий изменения батареи.
- Информационная секция режимов звучания.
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
- `versionCode 5`, `versionName 0.3.0`

## Сборка APK через GitHub Actions

Workflow находится в `.github/workflows/build-apk.yml`. После push в `main` сборка запускается автоматически; её также можно запустить вручную через **Actions → Build AKEN Control APK → Run workflow**. APK публикуется как Artifact завершённого запуска.

## Разрешения

Используются `BLUETOOTH_CONNECT` на Android 12+ и устаревшие Bluetooth-разрешения для совместимости с Android 11 и ниже. Геолокация, контакты, микрофон и интернет не запрашиваются. Проверка SPP использует только уже сопряжённое устройство A060.

## История версий

### v0.3.0
- Added Audio Modes information section.
- Added safe SPP/RFCOMM availability check without sending commands.
- ANC and Transparency remain unavailable until hardware support and command protocol are verified.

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
