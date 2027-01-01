package com.gitsirop.akencontrol

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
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

/**
 * First-stage AKEN Control shell.
 * It reads Android's public Bluetooth pairing/profile state only.
 * It does not claim to read earbud/case battery or control proprietary earbud features.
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
    private lateinit var batterySummary: TextView
    private lateinit var diagnosticsValue: TextView
    private val diagnosticLines = mutableListOf<String>()
    private var receiverRegistered = false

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
                    val level = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
                    addDiagnostic("Событие заряда: $name — ${if (level in 0..100) "$level%" else "значение недоступно"}")
                    refreshBatteryReading(device)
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
            text = "BETA  0.1"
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
        val batteryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        batteryRow.addView(batteryCard("L", "Левый"), weightedParams())
        batteryRow.addView(spaceView(9), LinearLayout.LayoutParams(dp(9), 1))
        batteryRow.addView(batteryCard("R", "Правый"), weightedParams())
        batteryRow.addView(spaceView(9), LinearLayout.LayoutParams(dp(9), 1))
        batteryRow.addView(batteryCard("▱", "Кейс"), weightedParams())
        page.addView(batteryRow)
        addSpace(page, 10)
        batterySummary = body("Данные Android о заряде: проверяем…", textMuted)
        page.addView(batterySummary)
        addSpace(page, 10)
        page.addView(body("Показатели пока не считываются: сначала нужно выяснить, передают ли A060 заряд через доступный Bluetooth-интерфейс. Цифры не подставляются искусственно.", textMuted))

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

    private fun batteryCard(symbol: String, caption: String): View {
        val box = card().apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(15), dp(8), dp(15)) }
        box.addView(TextView(this).apply {
            text = symbol
            textSize = 17f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })
        addSpace(box, 7)
        box.addView(TextView(this).apply {
            text = "—"
            textSize = 24f
            setTextColor(textMain)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
        })
        addSpace(box, 3)
        box.addView(TextView(this).apply {
            text = caption
            textSize = 11f
            setTextColor(textMuted)
            gravity = Gravity.CENTER
        })
        return box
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

    private fun refreshBatteryReading(device: BluetoothDevice? = null) {
        if (!::batterySummary.isInitialized) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            batterySummary.text = "Android не предоставляет публичное чтение Bluetooth-батареи на этой версии."
            return
        }
        if (!hasBluetoothConnectPermission()) {
            batterySummary.text = "Нет разрешения на чтение Bluetooth-состояния."
            return
        }
        try {
            val target = device ?: adapter?.bondedDevices?.firstOrNull {
                safeDeviceName(it).orEmpty().contains("A060", ignoreCase = true)
            }
            val level = target?.batteryLevel ?: -1
            batterySummary.text = if (level in 0..100) {
                "Данные Android о заряде A060: $level%. Это системное значение устройства; оно не обязательно разделяет левый и правый наушники и не показывает кейс."
            } else {
                "Android пока не предоставляет приложению значение заряда A060. События будут записываться ниже, если система их отправит."
            }
            addDiagnostic("Проверка batteryLevel: ${if (level in 0..100) "$level%" else "неизвестно (-1)"}.")
        } catch (error: SecurityException) {
            batterySummary.text = "Android запретил чтение Bluetooth-батареи."
            addDiagnostic("Ошибка доступа к заряду: SecurityException.")
        } catch (error: Exception) {
            batterySummary.text = "Не удалось прочитать заряд: ${error.localizedMessage ?: "неизвестная ошибка"}"
            addDiagnostic("Ошибка чтения заряда: ${error.javaClass.simpleName}.")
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
    }
}
