package com.gitsirop.akencontrol

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.UUID

/**
 * AKEN Control companion app for the AKEN A060 Bluetooth headset.
 * Battery is displayed only when Android supplies a valid system broadcast value.
 * The single value is not represented as separate earbud/case percentages.
 */
class MainActivity : Activity() {

    private val background = Color.rgb(11, 13, 14)
    private val panel = Color.rgb(25, 29, 30)
    private val panelAlt = Color.rgb(33, 38, 39)
    private val textMain = Color.rgb(242, 244, 239)
    private val textMuted = Color.rgb(155, 164, 158)
    private val accent = Color.rgb(182, 243, 106)
    private val warning = Color.rgb(255, 202, 112)

    private lateinit var bluetoothManager: BluetoothManager
    private var adapter: BluetoothAdapter? = null
    private var a2dp: BluetoothA2dp? = null
    private var headset: BluetoothHeadset? = null
    private var profileRequestsStarted = false

    private lateinit var connectionValue: TextView
    private lateinit var connectionDetail: TextView
    private lateinit var deviceNameValue: TextView
    private lateinit var pairedValue: TextView
    private lateinit var refreshButton: Button
    private lateinit var batteryValue: TextView
    private lateinit var batterySummary: TextView
    private var targetDeviceAddress: String? = null
    private var latestBatteryLevel: Int? = null
    private var latestBatteryDeviceName: String = "A060"
    private lateinit var diagnosticsValue: TextView
    private val diagnosticLines = mutableListOf<String>()
    private var receiverRegistered = false
    private lateinit var sppStatusValue: TextView
    private lateinit var sppProbeButton: Button
    @Volatile private var sppProbeInProgress = false
    @Volatile private var activeSppSocket: BluetoothSocket? = null
    private var sppProbeThread: Thread? = null

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            val name = device?.let { safeDeviceName(it) } ?: "Bluetooth"
            when (intent.action) {
                "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED" -> {
                    val level = intent.getIntExtra(
                        "android.bluetooth.device.extra.BATTERY_LEVEL",
                        -1
                    )
                    val isTargetDevice = device != null &&
                        (targetDeviceAddress == null || device.address == targetDeviceAddress) &&
                        (safeDeviceName(device).orEmpty().contains("A060", ignoreCase = true) ||
                            device.address == targetDeviceAddress)
                    if (isTargetDevice) refreshBatteryReading(device, level)
                    else addDiagnostic("Событие заряда проигнорировано: устройство не A060.")
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> addDiagnostic("Устройство подключено: $name")
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> addDiagnostic("Устройство отключено: $name")
                BluetoothDevice.ACTION_ACL_DISCONNECT_REQUESTED -> addDiagnostic("Запрошено отключение: $name")
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dp = proxy as? BluetoothA2dp
                BluetoothProfile.HEADSET -> headset = proxy as? BluetoothHeadset
            }
            refreshBluetoothState()
        }

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dp = null
                BluetoothProfile.HEADSET -> headset = null
            }
            refreshBluetoothState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = background
        window.navigationBarColor = background
        window.decorView.systemUiVisibility = 0

        bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        adapter = bluetoothManager.adapter
        buildInterface()
        registerBluetoothReceiver()
        addDiagnostic("Диагностика запущена. Android API ${Build.VERSION.SDK_INT}.")

        if (hasBluetoothConnectPermission()) {
            requestBluetoothProfiles()
            refreshBluetoothState()
        } else {
            requestBluetoothPermission()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::connectionValue.isInitialized && hasBluetoothConnectPermission()) {
            requestBluetoothProfiles()
            refreshBluetoothState()
            refreshBatteryReading()
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            try { unregisterReceiver(bluetoothReceiver) } catch (_: IllegalArgumentException) { }
            receiverRegistered = false
        }
        try {
            activeSppSocket?.close()
        } catch (_: IOException) {
        }
        sppProbeThread?.interrupt()
        try {
            a2dp?.let { adapter?.closeProfileProxy(BluetoothProfile.A2DP, it) }
            headset?.let { adapter?.closeProfileProxy(BluetoothProfile.HEADSET, it) }
        } catch (_: SecurityException) {
            // The system may revoke access while the activity is closing.
        }
        super.onDestroy()
    }

    private fun buildInterface() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(this@MainActivity.background)
            isFillViewport = true
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(30))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "AKEN  /  CONTROL"
            setTextColor(textMain)
            textSize = 12f
            letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val version = TextView(this).apply {
            text = "VERSION  0.3.1"
            setTextColor(accent)
            textSize = 10f
            letterSpacing = 0.10f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setBackground(rounded(accent, 0x2233, dp(20).toFloat()))
        }
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(version)
        page.addView(header)

        addSpace(page, 34)
        page.addView(label("ВАШЕ УСТРОЙСТВО"))
        addSpace(page, 7)
        page.addView(title("AKEN A060", 31f))
        addSpace(page, 5)
        page.addView(body("Компаньон для беспроводных наушников", textMuted))
        addSpace(page, 23)

        val deviceCard = card()
        val deviceTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val earbudGlyph = TextView(this).apply {
            text = "◖  ◗"
            textSize = 31f
            setTextColor(accent)
            gravity = Gravity.CENTER
            setBackground(rounded(panelAlt, 0xFFFFFFFF.toInt(), dp(20).toFloat()))
            setPadding(dp(15), dp(12), dp(15), dp(12))
        }
        val deviceText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        deviceText.addView(title("A060", 19f))
        deviceText.addView(body("Профиль Bluetooth-аудио", textMuted))
        deviceTop.addView(earbudGlyph)
        deviceTop.addView(deviceText, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(15) })
        deviceCard.addView(deviceTop)
        addSpace(deviceCard, 20)
        deviceCard.addView(divider())
        addSpace(deviceCard, 17)
        deviceCard.addView(label("СОЕДИНЕНИЕ"))
        addSpace(deviceCard, 7)
        connectionValue = title("Проверяем…", 22f)
        deviceCard.addView(connectionValue)
        addSpace(deviceCard, 4)
        connectionDetail = body("Получаем состояние Bluetooth-профилей.", textMuted)
        deviceCard.addView(connectionDetail)
        addSpace(deviceCard, 18)
        deviceCard.addView(label("ИМЯ В СИСТЕМЕ"))
        addSpace(deviceCard, 5)
        deviceNameValue = body("A060", textMain)
        deviceCard.addView(deviceNameValue)
        page.addView(deviceCard)

        addSpace(page, 25)
        page.addView(label("ЗАРЯД АККУМУЛЯТОРА"))
        addSpace(page, 11)
        val batteryPanel = card().apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }
        batteryPanel.addView(label("ОБЩИЙ ПОКАЗАТЕЛЬ A060"))
        addSpace(batteryPanel, 7)
        batteryValue = title("—", 38f).apply { gravity = Gravity.CENTER }
        batteryPanel.addView(batteryValue)
        addSpace(batteryPanel, 5)
        batteryPanel.addView(body("Заряд Bluetooth-устройства", textMuted).apply { gravity = Gravity.CENTER })
        page.addView(batteryPanel)
        addSpace(page, 10)
        batterySummary = body("Ожидаем системное событие изменения заряда.", textMuted)
        page.addView(batterySummary)

        addSpace(page, 24)

        // Mode controls are intentionally informational until a verified A060 command protocol is known.
        val audioModesCard = card()
        audioModesCard.addView(label("AUDIO MODES"))
        addSpace(audioModesCard, 8)
        audioModesCard.addView(title("Режимы звучания", 18f))
        addSpace(audioModesCard, 6)
        audioModesCard.addView(body(
            "Пока доступно обычное Bluetooth-воспроизведение. Команды ANC и прозрачности для этой аппаратной версии A060 ещё не подтверждены.",
            textMuted
        ))
        addSpace(audioModesCard, 12)
        audioModesCard.addView(modeInfoRow(
            "Обычный режим",
            "Стандартное воспроизведение без подтверждённых дополнительных режимов.",
            "БАЗОВЫЙ",
            true
        ))
        audioModesCard.addView(divider())
        audioModesCard.addView(modeInfoRow(
            "Шумоподавление ANC",
            "Не включаем: наличие ANC и команда переключения не подтверждены.",
            "НЕ ПОДТВЕРЖДЕНО",
            false
        ))
        audioModesCard.addView(divider())
        audioModesCard.addView(modeInfoRow(
            "Прозрачность",
            "Передача внешнего звука через микрофоны пока не подтверждена.",
            "НЕ ПОДТВЕРЖДЕНО",
            false
        ))
        addSpace(audioModesCard, 10)
        audioModesCard.addView(body(
            "Важно: ENC подавляет окружающий шум в микрофоне во время звонка. Это не ANC для прослушивания и не режим прозрачности.",
            warning
        ))
        page.addView(audioModesCard)

        addSpace(page, 20)
        val protocolCard = card()
        protocolCard.addView(label("PROTOCOL RESEARCH"))
        addSpace(protocolCard, 8)
        protocolCard.addView(title("Проверка Bluetooth SPP", 17f))
        addSpace(protocolCard, 6)
        protocolCard.addView(body(
            "В сведениях A060 отображается профиль SPP. Проверка попробует открыть стандартный RFCOMM-канал и сразу закрыть его. Никакие команды или данные на наушники не отправляются.",
            textMuted
        ))
        addSpace(protocolCard, 10)
        sppStatusValue = body("Проверка ещё не выполнялась.", textMuted)
        protocolCard.addView(sppStatusValue)
        addSpace(protocolCard, 10)
        sppProbeButton = actionButton("Проверить доступность SPP", false) {
            startSppProbe()
        }
        protocolCard.addView(sppProbeButton)
        page.addView(protocolCard)

        addSpace(page, 24)
        page.addView(label("БЫСТРЫЕ ДЕЙСТВИЯ"))
        addSpace(page, 10)
        refreshButton = actionButton("Обновить состояние", true) {
            if (!hasBluetoothConnectPermission()) {
                requestBluetoothPermission()
            } else {
                requestBluetoothProfiles()
                refreshBluetoothState()
                refreshBatteryReading()
            }
        }
        page.addView(refreshButton)
        addSpace(page, 9)
        page.addView(actionButton("Открыть настройки Bluetooth", false) {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        })

        addSpace(page, 25)
        val note = card()
        note.addView(label("ЧТО ДАЛЬШЕ"))
        addSpace(note, 8)
        note.addView(title("Исследование функций A060", 17f))
        addSpace(note, 6)
        note.addView(body("Следующий этап — проверить доступные GATT-сервисы и выяснить, существует ли собственный протокол для заряда, сенсорного управления и дополнительных режимов. Пока это не подтверждено.", textMuted))
        page.addView(note)

        addSpace(page, 20)
        val diagnosticsCard = card()
        diagnosticsCard.addView(label("BLUETOOTH DIAGNOSTICS"))
        addSpace(diagnosticsCard, 8)
        diagnosticsCard.addView(title("Журнал событий", 17f))
        addSpace(diagnosticsCard, 7)
        diagnosticsValue = body("Ожидание событий Bluetooth…", textMuted)
        diagnosticsCard.addView(diagnosticsValue)
        addSpace(diagnosticsCard, 10)
        diagnosticsCard.addView(actionButton("Очистить журнал", false) {
            diagnosticLines.clear()
            updateDiagnosticView()
            addDiagnostic("Журнал очищен.")
        })
        page.addView(diagnosticsCard)

        addSpace(page, 22)
        pairedValue = body("Локальная проверка. Интернет-протоколы и аккаунты не используются.", textMuted)
        page.addView(pairedValue)

        scroll.addView(page)
        setContentView(scroll)
    }


    private fun registerBluetoothReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECT_REQUESTED)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(bluetoothReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else {
                @Suppress("DEPRECATION")
                registerReceiver(bluetoothReceiver, filter)
            }
            receiverRegistered = true
            addDiagnostic("Подписка на Bluetooth-события зарегистрирована.")
        } catch (error: Exception) {
            addDiagnostic("Не удалось зарегистрировать приёмник: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    /**
     * Displays a battery percentage only when Android actually supplies it
     * through the broadcast extra. BluetoothDevice.batteryLevel/getBatteryLevel
     * is hidden from the public Android SDK and must not be called here.
     */
    private fun refreshBatteryReading(
        device: BluetoothDevice? = null,
        reportedLevel: Int? = null
    ) {
        if (!::batterySummary.isInitialized || !::batteryValue.isInitialized) return

        if (!hasBluetoothConnectPermission()) {
            batterySummary.text = "Нет разрешения на чтение Bluetooth-состояния."
            return
        }

        if (device != null) {
            targetDeviceAddress = device.address
            safeDeviceName(device)?.let { latestBatteryDeviceName = it }
        }

        if (reportedLevel == null) {
            renderBatteryValue()
            return
        }

        if (reportedLevel in 0..100) {
            latestBatteryLevel = reportedLevel
            if (device != null) {
                latestBatteryDeviceName = safeDeviceName(device) ?: "A060"
            }
            renderBatteryValue()
            addDiagnostic("Получено событие заряда: $latestBatteryDeviceName — $reportedLevel%.")
        } else {
            batterySummary.text =
                "Получено событие заряда, но Android передал неизвестное значение ($reportedLevel). " +
                "Последнее достоверное значение сохранено."
            addDiagnostic("Событие заряда от $latestBatteryDeviceName: неизвестное значение ($reportedLevel).")
        }
    }

    private fun renderBatteryValue() {
        val level = latestBatteryLevel
        if (level == null) {
            batteryValue.text = "—"
            batterySummary.text =
                "Ожидаем системное событие изменения заряда. " +
                "Прямой запрос уровня заряда недоступен через публичный Android API."
        } else {
            batteryValue.text = "$level%"
            batterySummary.text =
                "Последнее значение от Android для $latestBatteryDeviceName. " +
                "Это общий показатель Bluetooth-устройства, не отдельный заряд каждого наушника или кейса."
        }
    }

    private fun addDiagnostic(message: String) {
        val stamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        diagnosticLines.add("[$stamp] $message")
        while (diagnosticLines.size > 60) diagnosticLines.removeAt(0)
        if (::diagnosticsValue.isInitialized) updateDiagnosticView()
    }

    private fun updateDiagnosticView() {
        diagnosticsValue.text = diagnosticLines.takeLast(30).joinToString("\n").ifBlank { "Журнал пуст." }
    }

    private fun requestBluetoothProfiles() {
        if (profileRequestsStarted || !hasBluetoothConnectPermission()) return
        val btAdapter = adapter ?: return
        if (!btAdapter.isEnabled) return
        profileRequestsStarted = true
        try {
            btAdapter.getProfileProxy(this, profileListener, BluetoothProfile.A2DP)
            btAdapter.getProfileProxy(this, profileListener, BluetoothProfile.HEADSET)
        } catch (_: SecurityException) {
            profileRequestsStarted = false
            showPermissionMessage()
        }
    }

    private fun refreshBluetoothState() {
        if (!::connectionValue.isInitialized) return
        val btAdapter = adapter
        if (btAdapter == null) {
            setConnection("Bluetooth недоступен", "Телефон не сообщил о Bluetooth-адаптере.", false)
            return
        }
        if (!hasBluetoothConnectPermission()) {
            setConnection("Нужно разрешение", "Разреши доступ к ближайшим Bluetooth-устройствам.", false)
            return
        }
        try {
            if (!btAdapter.isEnabled) {
                setConnection("Bluetooth выключен", "Включи Bluetooth в настройках телефона.", false)
                deviceNameValue.text = "—"
                pairedValue.text = "Нет доступа к состоянию устройств, пока Bluetooth выключен."
                return
            }

            val pairedDevices = btAdapter.bondedDevices.orEmpty()
            val target = pairedDevices.firstOrNull { device ->
                val name = safeDeviceName(device).orEmpty()
                name.equals("A060", ignoreCase = true) || name.contains("A060", ignoreCase = true)
            }

            if (target == null) {
                setConnection("A060 не найден", "Сначала сопряги наушники с телефоном в системных настройках Bluetooth.", false)
                deviceNameValue.text = "Не найдено среди сопряжённых"
                pairedValue.text = "Сопряжённых Bluetooth-устройств: ${pairedDevices.size}."
                return
            }

            val name = safeDeviceName(target) ?: "A060"
            targetDeviceAddress = target.address
            deviceNameValue.text = name
            val a2dpConnected = isConnectedByProfile(a2dp, target)
            val headsetConnected = isConnectedByProfile(headset, target)
            val anyProfileReady = a2dp != null || headset != null

            when {
                a2dpConnected && headsetConnected -> setConnection("Подключены", "Доступны музыка и профиль телефонных звонков.", true)
                a2dpConnected -> setConnection("Подключены", "Мультимедийное аудио активно. Профиль звонков отдельно не подтверждён.", true)
                headsetConnected -> setConnection("Частично подключены", "Подключён профиль телефонных звонков; мультимедийный профиль не подтверждён.", true)
                anyProfileReady -> setConnection("Сопряжены, не подключены", "A060 сохранены в телефоне, но активное аудиоподключение не обнаружено.", false)
                else -> setConnection("Устройство сопряжено", "Bluetooth-профили ещё загружаются. Нажми «Обновить состояние».", false)
            }
            pairedValue.text = "Сопряжённых устройств: ${pairedDevices.size}. AKEN A060 найден."
            refreshBatteryReading(target)
        } catch (_: SecurityException) {
            setConnection("Нет разрешения", "Android ограничил чтение данных Bluetooth.", false)
        } catch (error: Exception) {
            setConnection("Не удалось прочитать состояние", error.localizedMessage ?: "Неизвестная ошибка Bluetooth.", false)
        }
    }

    private fun isConnectedByProfile(profile: BluetoothProfile?, device: BluetoothDevice): Boolean {
        if (profile == null) return false
        return try {
            profile.getConnectedDevices().any { it.address == device.address }
        } catch (_: SecurityException) {
            false
        }
    }

    private fun safeDeviceName(device: BluetoothDevice): String? = try {
        device.name
    } catch (_: SecurityException) {
        null
    }

    private fun setConnection(value: String, detail: String, connected: Boolean) {
        connectionValue.text = value
        connectionValue.setTextColor(if (connected) accent else if (value.contains("разреш", true)) warning else textMain)
        connectionDetail.text = detail
    }

    private fun hasBluetoothConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun requestBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBluetoothConnectPermission()) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQUEST_BLUETOOTH_CONNECT)
        } else {
            refreshBluetoothState()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BLUETOOTH_CONNECT) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                requestBluetoothProfiles()
                refreshBluetoothState()
                refreshBatteryReading()
            } else {
                showPermissionMessage()
                setConnection("Доступ не разрешён", "Без разрешения Android приложение не может читать статус Bluetooth.", false)
            }
        }
    }

    private fun showPermissionMessage() {
        Toast.makeText(this, "Разреши доступ к ближайшим устройствам Bluetooth", Toast.LENGTH_LONG).show()
    }

    private fun modeInfoRow(
        modeName: String,
        detail: String,
        status: String,
        isAvailable: Boolean
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            // Unverified modes remain visible for context, but look disabled.
            alpha = if (isAvailable) 1.0f else 0.42f
            contentDescription = if (isAvailable) {
                "$modeName — доступен"
            } else {
                "$modeName — недоступен: поддержка не подтверждена"
            }
        }
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        copy.addView(title(modeName, 15f))
        addSpace(copy, 3)
        copy.addView(body(detail, textMuted))
        val state = TextView(this).apply {
            text = status
            textSize = 9f
            letterSpacing = 0.04f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (isAvailable) this@MainActivity.background else textMuted)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackground(
                rounded(
                    if (isAvailable) accent else Color.rgb(42, 48, 47),
                    0xFFFFFFFF.toInt(),
                    dp(12).toFloat()
                )
            )
        }
        row.addView(copy, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(state, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8)
        })
        return row
    }

    /**
     * Read-only SPP availability probe. It opens the standard RFCOMM SPP channel,
     * sends no payload, and closes the socket immediately. A successful connection
     * confirms only that the channel is reachable, not which commands the earbuds use.
     */
    private fun startSppProbe() {
        if (!hasBluetoothConnectPermission()) {
            sppStatusValue.text = "Нужно разрешение Bluetooth. Разреши доступ и повтори проверку."
            requestBluetoothPermission()
            return
        }
        if (sppProbeInProgress) return

        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            sppStatusValue.text = "Включи Bluetooth и подключи AKEN A060 перед проверкой."
            addDiagnostic("Проверка SPP не запущена: Bluetooth выключен или недоступен.")
            return
        }

        val target = try {
            btAdapter.bondedDevices.firstOrNull { device ->
                device.address == targetDeviceAddress ||
                    safeDeviceName(device).orEmpty().contains("A060", ignoreCase = true)
            }
        } catch (_: SecurityException) {
            null
        }

        if (target == null) {
            sppStatusValue.text = "A060 не найден среди сопряжённых устройств."
            addDiagnostic("Проверка SPP не запущена: A060 не найден.")
            return
        }

        sppProbeInProgress = true
        sppProbeButton.isEnabled = false
        sppStatusValue.text = "Проверяем RFCOMM SPP-канал…"
        addDiagnostic("Начата read-only проверка SPP для A060. Данные не отправляются.")

        val worker = Thread({
            var socket: BluetoothSocket? = null
            var connected = false
            var result = ""
            try {
                socket = target.createRfcommSocketToServiceRecord(SPP_UUID)
                activeSppSocket = socket
                socket.connect()
                connected = socket.isConnected
                result = if (connected) {
                    "SPP RFCOMM-канал открылся. Никакие команды не отправлялись; протокол управления ещё нужно определить."
                } else {
                    "Сокет создан, но соединение не подтвердилось."
                }
            } catch (error: SecurityException) {
                result = "Нет разрешения Android на Bluetooth-подключение: ${error.message ?: "доступ запрещён"}."
            } catch (error: IOException) {
                result = "SPP RFCOMM не открылся: ${error.message ?: error.javaClass.simpleName}."
            } catch (error: Exception) {
                result = "Ошибка проверки SPP: ${error.message ?: error.javaClass.simpleName}."
            } finally {
                try {
                    socket?.close()
                } catch (_: IOException) {
                }
                activeSppSocket = null
                sppProbeInProgress = false
                val finalResult = result
                val wasConnected = connected
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && ::sppStatusValue.isInitialized) {
                        sppStatusValue.text = finalResult
                        if (::sppProbeButton.isInitialized) sppProbeButton.isEnabled = true
                        addDiagnostic(
                            if (wasConnected) {
                                "SPP RFCOMM доступен. Тест завершён без отправки данных."
                            } else {
                                "Проверка SPP завершилась без соединения: $finalResult"
                            }
                        )
                    }
                }
            }
        }, "AKEN-SPP-Probe")
        sppProbeThread = worker
        worker.start()
    }

    private fun actionButton(text: String, primary: Boolean, action: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (primary) this@MainActivity.background else textMain)
            setBackground(rounded(if (primary) accent else panelAlt, 0xFFFFFFFF.toInt(), dp(16).toFloat()))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52))
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        setBackground(rounded(panel, 0xFFFFFFFF.toInt(), dp(22).toFloat()))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun label(value: String): TextView = TextView(this).apply {
        text = value
        setTextColor(textMuted)
        textSize = 10f
        letterSpacing = 0.14f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun title(value: String, size: Float): TextView = TextView(this).apply {
        text = value
        setTextColor(textMain)
        textSize = size
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun body(value: String, color: Int): TextView = TextView(this).apply {
        text = value
        setTextColor(color)
        textSize = 13f
        setLineSpacing(dp(2).toFloat(), 1f)
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(Color.rgb(54, 60, 59))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
    }

    private fun addSpace(parent: LinearLayout, heightDp: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(heightDp)))
    }

    private fun spaceView(widthDp: Int): View = View(this)

    private fun weightedParams() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun rounded(color: Int, stroke: Int, radius: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        setCornerRadius(radius)
        if (stroke != 0xFFFFFFFF.toInt()) setStroke(dp(1), stroke)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_BLUETOOTH_CONNECT = 410
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
