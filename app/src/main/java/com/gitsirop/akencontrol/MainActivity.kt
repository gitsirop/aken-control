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
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.media.MediaMetadata
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.UUID

/**
 * AKEN Control companion app for AKEN A060.
 * Media transport uses Android MediaSession / MediaController APIs.
 * Volume controls the system music stream. These are standard Android
 * controls, not proprietary earbud configuration commands.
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
    private lateinit var audioManager: AudioManager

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

    private lateinit var volumeValue: TextView
    private lateinit var volumeSeekBar: SeekBar
    private lateinit var mediaStatusValue: TextView
    private lateinit var mediaAccessStatus: TextView
    private lateinit var mediaAccessButton: Button
    private var updatingVolumeUi = false

    private lateinit var rootContainer: FrameLayout
    private lateinit var drawerScrim: View
    private lateinit var drawerPanel: LinearLayout
    private lateinit var settingsScreen: FrameLayout
    private var drawerOpen = false
    private var settingsVisible = false
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var previousTrackMode: String = PREVIOUS_MODE_IMMEDIATE
    private var previousImmediateRow: LinearLayout? = null
    private var previousRestartRow: LinearLayout? = null
    private var previousImmediateMark: TextView? = null
    private var previousRestartMark: TextView? = null
    private var restartedTrackIdentity: String? = null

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
                ACTION_BATTERY_LEVEL_CHANGED -> {
                    val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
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
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        previousTrackMode = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(PREF_PREVIOUS_TRACK_MODE, PREVIOUS_MODE_IMMEDIATE)
            ?: PREVIOUS_MODE_IMMEDIATE

        buildInterface()
        registerBluetoothReceiver()
        addDiagnostic("Диагностика запущена. Android API ${Build.VERSION.SDK_INT}.")

        if (hasBluetoothConnectPermission()) {
            requestBluetoothProfiles()
            refreshBluetoothState()
        } else {
            requestBluetoothPermission()
        }
        refreshVolumeUi()
    }

    override fun onResume() {
        super.onResume()
        setVolumeControlStream(AudioManager.STREAM_MUSIC)
        if (::connectionValue.isInitialized && hasBluetoothConnectPermission()) {
            requestBluetoothProfiles()
            refreshBluetoothState()
            refreshBatteryReading()
        }
        if (::volumeSeekBar.isInitialized) refreshVolumeUi()
        if (::mediaAccessStatus.isInitialized) refreshMediaAccessUi()
    }

    override fun onBackPressed() {
        when {
            settingsVisible -> hideSettingsScreen()
            drawerOpen -> closeDrawer()
            else -> super.onBackPressed()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            touchStartX = ev.rawX
            touchStartY = ev.rawY
        }
        val result = super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP) {
            val dx = ev.rawX - touchStartX
            val dy = ev.rawY - touchStartY
            val threshold = dp(76).toFloat()
            if (kotlin.math.abs(dx) > threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f) {
                if (!drawerOpen && !settingsVisible && touchStartX <= dp(28)) {
                    openDrawer()
                } else if (drawerOpen && dx < -threshold) {
                    closeDrawer()
                }
            }
        }
        return result
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(bluetoothReceiver)
            } catch (_: IllegalArgumentException) {
            }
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
            text = "0.4.1"
            setTextColor(textMuted)
            textSize = 10f
            letterSpacing = 0.08f
            setPadding(dp(8), dp(6), dp(10), dp(6))
        }
        val menuButton = TextView(this).apply {
            text = "☰"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(this@MainActivity.background)
            setBackground(rounded(Color.WHITE, 0, dp(24).toFloat()))
            contentDescription = "Открыть боковое меню"
            isClickable = true
            isFocusable = true
            setOnClickListener { openDrawer() }
        }
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(version)
        header.addView(menuButton, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginStart = dp(8) })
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
        addSpace(page, 22)

        // New v0.4.0 section: Android media transport and system music volume.
        val audioControlsCard = card()
        audioControlsCard.addView(label("AUDIO CONTROLS"))
        addSpace(audioControlsCard, 8)
        audioControlsCard.addView(title("Управление воспроизведением", 18f))
        addSpace(audioControlsCard, 6)
        audioControlsCard.addView(body(
            "Команды отправляются активному медиаплееру Android. Работа с A060 зависит от текущего Bluetooth-аудиомаршрута.",
            textMuted
        ))
        addSpace(audioControlsCard, 14)
        val transportRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        transportRow.addView(transportButton("|◀", "Предыдущий трек") {
            dispatchPreviousTrack()
        }, weightedParams().apply { marginEnd = dp(6) })
        transportRow.addView(transportButton("▶Ⅱ", "Воспроизведение / пауза") {
            dispatchPlayPause()
        }, weightedParams().apply { marginStart = dp(3); marginEnd = dp(3) })
        transportRow.addView(transportButton("▶|", "Следующий трек") {
            dispatchNextTrack()
        }, weightedParams().apply { marginStart = dp(6) })
        audioControlsCard.addView(transportRow)
        addSpace(audioControlsCard, 16)
        audioControlsCard.addView(divider())
        addSpace(audioControlsCard, 13)
        volumeValue = body("Громкость мультимедиа", textMain)
        audioControlsCard.addView(volumeValue)
        addSpace(audioControlsCard, 5)
        val volumeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        volumeRow.addView(transportButton("−", "Уменьшить громкость") {
            adjustMusicVolume(AudioManager.ADJUST_LOWER)
        }, LinearLayout.LayoutParams(dp(48), dp(46)))
        volumeSeekBar = SeekBar(this).apply {
            max = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && !updatingVolumeUi) setMusicVolumeFromPercent(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    refreshVolumeUi()
                }
            })
        }
        volumeRow.addView(volumeSeekBar, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
            marginStart = dp(7)
            marginEnd = dp(7)
        })
        volumeRow.addView(transportButton("+", "Увеличить громкость") {
            adjustMusicVolume(AudioManager.ADJUST_RAISE)
        }, LinearLayout.LayoutParams(dp(48), dp(46)))
        audioControlsCard.addView(volumeRow)
        addSpace(audioControlsCard, 5)
        mediaStatusValue = body("Команды будут отправляться напрямую активной медиасессии Android.", textMuted)
        audioControlsCard.addView(mediaStatusValue)
        addSpace(audioControlsCard, 9)
        mediaAccessStatus = body(
            "Для выбора активного плеера Android нужен специальный доступ к уведомлениям. Он требуется системному API медиасессий.",
            textMuted
        )
        audioControlsCard.addView(mediaAccessStatus)
        addSpace(audioControlsCard, 8)
        mediaAccessButton = actionButton("Настроить доступ к плееру", false) {
            openNotificationAccessSettings()
        }
        audioControlsCard.addView(mediaAccessButton)
        page.addView(audioControlsCard)
        addSpace(page, 22)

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
        sppProbeButton = actionButton("Проверить доступность SPP", false) { startSppProbe() }
        protocolCard.addView(sppProbeButton)
        page.addView(protocolCard)
        addSpace(page, 24)

        page.addView(label("БЫСТРЫЕ ДЕЙСТВИЯ"))
        addSpace(page, 10)
        refreshButton = actionButton("Обновить состояние", true) {
            if (!hasBluetoothConnectPermission()) requestBluetoothPermission()
            else {
                requestBluetoothProfiles()
                refreshBluetoothState()
                refreshBatteryReading()
                refreshVolumeUi()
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
        note.addView(body(
            "Управление музыкой и системной громкостью работает через Android. Следующий этап — выяснить, существуют ли фирменные команды для сенсорного управления и дополнительных режимов A060.",
            textMuted
        ))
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

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(this@MainActivity.background)
        }
        rootContainer.addView(scroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        buildDrawerOverlay()
        buildSettingsScreen()
        setContentView(rootContainer)
    }

    private fun buildDrawerOverlay() {
        drawerScrim = View(this).apply {
            setBackgroundColor(Color.argb(168, 0, 0, 0))
            alpha = 0f
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }
        rootContainer.addView(drawerScrim, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val screenWidth = resources.displayMetrics.widthPixels
        val drawerWidth = minOf(dp(320), screenWidth - dp(52)).coerceAtLeast(dp(260))
        drawerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(34), dp(18), dp(22))
            setBackground(rounded(panel, 0, dp(24).toFloat()))
            isClickable = true
            visibility = View.GONE
            translationX = -drawerWidth.toFloat()
        }
        val drawerHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val drawerBrand = TextView(this).apply {
            text = "AKEN  /  CONTROL"
            setTextColor(textMain)
            textSize = 12f
            letterSpacing = 0.14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val closeButton = TextView(this).apply {
            text = "×"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(this@MainActivity.background)
            setBackground(rounded(Color.WHITE, 0, dp(24).toFloat()))
            contentDescription = "Закрыть меню"
            setOnClickListener { closeDrawer() }
        }
        drawerHeader.addView(drawerBrand, LinearLayout.LayoutParams(0, -2, 1f))
        drawerHeader.addView(closeButton, LinearLayout.LayoutParams(dp(40), dp(40)))
        drawerPanel.addView(drawerHeader)
        addSpace(drawerPanel, 28)
        drawerPanel.addView(label("ПРОЕКТ"))
        addSpace(drawerPanel, 10)
        drawerPanel.addView(drawerLink("Исходный репозиторий", "github.com/gitsirop/aken-control") {
            openExternalUrl(REPOSITORY_URL)
        })
        addSpace(drawerPanel, 8)
        drawerPanel.addView(drawerLink("Профиль GitHub", "github.com/gitsirop") {
            openExternalUrl(GITHUB_PROFILE_URL)
        })
        drawerPanel.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        drawerPanel.addView(divider())
        addSpace(drawerPanel, 16)
        drawerPanel.addView(actionButton("Настройки", true) {
            showSettingsScreen()
        })
        addSpace(drawerPanel, 8)
        drawerPanel.addView(body("AKEN Control · 0.4.1", textMuted))
        rootContainer.addView(drawerPanel, FrameLayout.LayoutParams(
            drawerWidth,
            ViewGroup.LayoutParams.MATCH_PARENT,
            Gravity.START
        ))
    }

    private fun buildSettingsScreen() {
        settingsScreen = FrameLayout(this).apply {
            setBackgroundColor(this@MainActivity.background)
            visibility = View.GONE
            isClickable = true
        }
        val settingsScroll = ScrollView(this).apply {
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
        val back = TextView(this).apply {
            text = "‹"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(textMain)
            setBackground(rounded(panelAlt, 0, dp(16).toFloat()))
            setOnClickListener { hideSettingsScreen() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
        val heading = title("Настройки", 25f)
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
        page.addView(header)
        addSpace(page, 30)
        page.addView(label("ПЛЕЕР"))
        addSpace(page, 9)
        val playerCard = card()
        playerCard.addView(title("Предыдущий трек", 18f))
        addSpace(playerCard, 6)
        playerCard.addView(body(
            "Выбери, как AKEN Control должна обрабатывать нажатие «Предыдущий трек». Настройка применяется поверх стандартного поведения кнопки плеера, если его медиасессия поддерживает перемотку.",
            textMuted
        ))
        addSpace(playerCard, 14)
        previousImmediateRow = previousModeOption(
            "immediate",
            "Переключать сразу",
            "Каждое нажатие сразу отправляет команду перехода к предыдущему треку."
        )
        previousRestartRow = previousModeOption(
            "restart_first",
            "Сначала перезапустить трек",
            "Первое нажатие возвращает текущий трек к началу. Следующее нажатие переключает на предыдущий."
        )
        playerCard.addView(previousImmediateRow)
        playerCard.addView(divider())
        playerCard.addView(previousRestartRow)
        page.addView(playerCard)
        addSpace(page, 14)
        page.addView(body(
            "Примечание: для прямого управления активным плеером Android попросит включить доступ к уведомлениям. AKEN Control использует его для получения активной медиасессии и отправки команд воспроизведения; содержимое уведомлений приложение не сохраняет.",
            textMuted
        ))
        settingsScroll.addView(page)
        settingsScreen.addView(settingsScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        rootContainer.addView(settingsScreen, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        updatePreviousModeUi()
    }

    private fun previousModeOption(mode: String, heading: String, detail: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(13), dp(10), dp(13))
            isClickable = true
            isFocusable = true
            setOnClickListener { setPreviousTrackMode(mode) }
        }
        val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        text.addView(title(heading, 15f))
        addSpace(text, 4)
        text.addView(body(detail, textMuted))
        val mark = TextView(this).apply {
            textSize = 23f
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(4), 0)
        }
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(mark, LinearLayout.LayoutParams(dp(36), dp(36)))
        if (mode == PREVIOUS_MODE_IMMEDIATE) previousImmediateMark = mark else previousRestartMark = mark
        return row
    }

    private fun updatePreviousModeUi() {
        val immediateSelected = previousTrackMode == PREVIOUS_MODE_IMMEDIATE
        previousImmediateRow?.setBackground(rounded(
            if (immediateSelected) panelAlt else Color.TRANSPARENT,
            0,
            dp(14).toFloat()
        ))
        previousRestartRow?.setBackground(rounded(
            if (!immediateSelected) panelAlt else Color.TRANSPARENT,
            0,
            dp(14).toFloat()
        ))
        previousImmediateMark?.apply {
            text = if (immediateSelected) "●" else "○"
            setTextColor(if (immediateSelected) accent else textMuted)
        }
        previousRestartMark?.apply {
            text = if (!immediateSelected) "●" else "○"
            setTextColor(if (!immediateSelected) accent else textMuted)
        }
    }

    private fun setPreviousTrackMode(mode: String) {
        if (mode != PREVIOUS_MODE_IMMEDIATE && mode != PREVIOUS_MODE_RESTART_FIRST) return
        previousTrackMode = mode
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putString(PREF_PREVIOUS_TRACK_MODE, mode)
            .apply()
        restartedTrackIdentity = null
        updatePreviousModeUi()
        addDiagnostic(if (mode == PREVIOUS_MODE_IMMEDIATE) {
            "Поведение «Предыдущий трек»: переключать сразу."
        } else {
            "Поведение «Предыдущий трек»: сначала перезапуск текущего трека."
        })
        Toast.makeText(this, "Настройка сохранена", Toast.LENGTH_SHORT).show()
    }

    private fun showSettingsScreen() {
        closeDrawerImmediately()
        settingsVisible = true
        settingsScreen.visibility = View.VISIBLE
        settingsScreen.alpha = 0f
        settingsScreen.animate().alpha(1f).setDuration(160).start()
        updatePreviousModeUi()
    }

    private fun hideSettingsScreen() {
        settingsVisible = false
        settingsScreen.visibility = View.GONE
    }

    private fun openDrawer() {
        if (!::drawerPanel.isInitialized || drawerOpen || settingsVisible) return
        drawerOpen = true
        drawerScrim.visibility = View.VISIBLE
        drawerScrim.alpha = 0f
        drawerPanel.visibility = View.VISIBLE
        drawerScrim.animate().alpha(1f).setDuration(180).start()
        drawerPanel.animate().translationX(0f).setDuration(220).start()
    }

    private fun closeDrawer() {
        if (!::drawerPanel.isInitialized || !drawerOpen) return
        drawerOpen = false
        drawerPanel.animate().translationX(-drawerPanel.width.toFloat()).setDuration(200).withEndAction {
            drawerPanel.visibility = View.GONE
        }.start()
        drawerScrim.animate().alpha(0f).setDuration(180).withEndAction {
            drawerScrim.visibility = View.GONE
        }.start()
    }

    private fun closeDrawerImmediately() {
        if (!::drawerPanel.isInitialized) return
        drawerOpen = false
        drawerPanel.animate().cancel()
        drawerPanel.translationX = -drawerPanel.width.toFloat()
        drawerPanel.visibility = View.GONE
        drawerScrim.animate().cancel()
        drawerScrim.alpha = 0f
        drawerScrim.visibility = View.GONE
    }

    private fun drawerLink(titleText: String, subtitle: String, action: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(10), dp(12))
            background = rounded(panelAlt, 0, dp(14).toFloat())
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        row.addView(title(titleText, 15f))
        addSpace(row, 3)
        row.addView(body(subtitle, textMuted))
        return row
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
        }
    }

    private fun registerBluetoothReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_BATTERY_LEVEL_CHANGED)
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

    private fun refreshBatteryReading(device: BluetoothDevice? = null, reportedLevel: Int? = null) {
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
            if (device != null) latestBatteryDeviceName = safeDeviceName(device) ?: "A060"
            renderBatteryValue()
            addDiagnostic("Получено событие заряда: $latestBatteryDeviceName — $reportedLevel%.")
        } else {
            batterySummary.text = "Получено событие заряда, но Android передал неизвестное значение ($reportedLevel). Последнее достоверное значение сохранено."
            addDiagnostic("Событие заряда от $latestBatteryDeviceName: неизвестное значение ($reportedLevel).")
        }
    }

    private fun renderBatteryValue() {
        val level = latestBatteryLevel
        if (level == null) {
            batteryValue.text = "—"
            batterySummary.text = "Ожидаем системное событие изменения заряда. Прямой запрос уровня заряда недоступен через публичный Android API."
        } else {
            batteryValue.text = "$level%"
            batterySummary.text = "Последнее значение от Android для $latestBatteryDeviceName. Это общий показатель Bluetooth-устройства, не отдельный заряд каждого наушника или кейса."
        }
    }

    private fun hasNotificationListenerAccess(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        return enabled.split(":").mapNotNull { ComponentName.unflattenFromString(it) }
            .any { component ->
                component.packageName == packageName &&
                    component.className == AkenNotificationListener::class.java.name
            }
    }

    private fun refreshMediaAccessUi() {
        if (!::mediaAccessStatus.isInitialized || !::mediaAccessButton.isInitialized) return
        if (hasNotificationListenerAccess()) {
            mediaAccessStatus.text = "Доступ к медиасессиям включён. AKEN Control может обращаться к активному плееру Android."
            mediaAccessButton.text = "Проверить активный плеер"
            mediaAccessButton.setOnClickListener {
                val controller = findActiveMediaController()
                if (controller == null) {
                    mediaStatusValue.text = "Активная медиасессия не найдена. Сначала запусти воспроизведение в плеере."
                } else {
                    mediaStatusValue.text = "Найден активный плеер: ${controller.packageName}. Управление готово."
                }
            }
        } else {
            mediaAccessStatus.text = "Для прямого управления разными плеерами Android нужен доступ к уведомлениям. Он позволяет получить список активных медиасессий. Содержимое уведомлений приложение не сохраняет."
            mediaAccessButton.text = "Разрешить управление плеером"
            mediaAccessButton.setOnClickListener { openNotificationAccessSettings() }
        }
    }

    private fun openNotificationAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (error: Exception) {
            mediaStatusValue.text = "Не удалось открыть настройки доступа: ${error.localizedMessage ?: error.javaClass.simpleName}."
        }
    }

    private fun findActiveMediaController(): MediaController? {
        if (!hasNotificationListenerAccess()) return null
        return try {
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val sessions = manager.getActiveSessions(
                ComponentName(this, AkenNotificationListener::class.java)
            )
            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull { controller ->
                    val state = controller.playbackState?.state
                    state == PlaybackState.STATE_PAUSED ||
                        state == PlaybackState.STATE_BUFFERING ||
                        state == PlaybackState.STATE_CONNECTING
                }
                ?: sessions.firstOrNull { it.metadata != null }
                ?: sessions.firstOrNull()
        } catch (error: SecurityException) {
            addDiagnostic("Нет доступа к активным медиасессиям: ${error.message ?: "доступ запрещён"}.")
            null
        } catch (error: Exception) {
            addDiagnostic("Не удалось получить медиасессии: ${error.message ?: error.javaClass.simpleName}.")
            null
        }
    }

    private fun runMediaAction(actionName: String, action: (MediaController) -> Unit) {
        if (!hasNotificationListenerAccess()) {
            mediaStatusValue.text = "Сначала включи доступ к уведомлениям для AKEN Control, чтобы приложение могло управлять активным медиаплеером."
            addDiagnostic("Команда «$actionName» не выполнена: нет доступа к медиасессиям.")
            Toast.makeText(this, "Нужно разрешить управление медиаплеером", Toast.LENGTH_LONG).show()
            return
        }
        val controller = findActiveMediaController()
        if (controller == null) {
            mediaStatusValue.text = "Активный медиаплеер не найден. Запусти музыку в LANE или другом плеере и повтори команду."
            addDiagnostic("Команда «$actionName» не выполнена: активная медиасессия не найдена.")
            return
        }
        try {
            action(controller)
        } catch (error: Exception) {
            mediaStatusValue.text = "Плеер ${controller.packageName} не принял команду «$actionName»: ${error.localizedMessage ?: error.javaClass.simpleName}."
            addDiagnostic("Ошибка команды «$actionName»: ${error.message ?: error.javaClass.simpleName}.")
        }
    }

    private fun dispatchPlayPause() {
        runMediaAction("Воспроизведение / пауза") { controller ->
            val state = controller.playbackState?.state
            val isPlaying = state == PlaybackState.STATE_PLAYING ||
                state == PlaybackState.STATE_BUFFERING ||
                state == PlaybackState.STATE_CONNECTING
            if (isPlaying) {
                controller.transportControls.pause()
                mediaStatusValue.text = "Команда «Пауза» отправлена плееру ${controller.packageName}."
                addDiagnostic("Пауза отправлена плееру ${controller.packageName}.")
            } else {
                controller.transportControls.play()
                mediaStatusValue.text = "Команда «Воспроизведение» отправлена плееру ${controller.packageName}."
                addDiagnostic("Воспроизведение отправлено плееру ${controller.packageName}.")
            }
        }
    }

    private fun dispatchNextTrack() {
        runMediaAction("Следующий трек") { controller ->
            controller.transportControls.skipToNext()
            mediaStatusValue.text = "Команда «Следующий трек» отправлена плееру ${controller.packageName}."
            addDiagnostic("Следующий трек отправлен плееру ${controller.packageName}.")
        }
    }

    private fun dispatchPreviousTrack() {
        runMediaAction("Предыдущий трек") { controller ->
            val controls = controller.transportControls
            if (previousTrackMode == PREVIOUS_MODE_RESTART_FIRST) {
                val state = controller.playbackState
                val trackIdentity = currentTrackIdentity(controller)
                if (restartedTrackIdentity == trackIdentity) {
                    controls.skipToPrevious()
                    restartedTrackIdentity = null
                    mediaStatusValue.text = "Переключено на предыдущий трек в ${controller.packageName}."
                    addDiagnostic("Повторное нажатие: предыдущий трек (${controller.packageName}).")
                    return@runMediaAction
                }
                val canSeek = state != null &&
                    (state.actions and PlaybackState.ACTION_SEEK_TO) != 0L
                val position = estimatedPlaybackPosition(state)
                if (canSeek && position > PREVIOUS_RESTART_THRESHOLD_MS) {
                    controls.seekTo(0L)
                    restartedTrackIdentity = trackIdentity
                    mediaStatusValue.text = "Текущий трек перезапущен. Нажми «Предыдущий трек» ещё раз, чтобы перейти к предыдущему."
                    addDiagnostic("Текущий трек перезапущен через медиасессию ${controller.packageName}.")
                    return@runMediaAction
                }
                if (!canSeek) {
                    mediaStatusValue.text = "Плеер не поддерживает перемотку к началу через медиасессию. Выполняем обычный переход к предыдущему треку."
                }
            }
            controls.skipToPrevious()
            restartedTrackIdentity = null
            if (previousTrackMode == PREVIOUS_MODE_IMMEDIATE) {
                mediaStatusValue.text = "Предыдущий трек отправлен плееру ${controller.packageName}."
            } else if (mediaStatusValue.text.toString().startsWith("Плеер не поддерживает")) {
                // Keep the capability explanation visible.
            } else {
                mediaStatusValue.text = "Предыдущий трек отправлен плееру ${controller.packageName}."
            }
            addDiagnostic("Предыдущий трек отправлен плееру ${controller.packageName}.")
        }
    }

    private fun currentTrackIdentity(controller: MediaController): String {
        val metadata = controller.metadata
        val mediaId = metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID).orEmpty()
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        return "${controller.packageName}|$mediaId|$title|$artist"
    }

    private fun estimatedPlaybackPosition(state: PlaybackState?): Long {
        if (state == null || state.position < 0L) return -1L
        if (state.state != PlaybackState.STATE_PLAYING) return state.position
        val elapsed = (SystemClock.elapsedRealtime() - state.lastPositionUpdateTime).coerceAtLeast(0L)
        return (state.position + (elapsed * state.playbackSpeed).toLong()).coerceAtLeast(0L)
    }

    private fun setMusicVolumeFromPercent(percent: Int) {
        try {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt().coerceIn(0, max)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            updateVolumeLabel()
        } catch (error: Exception) {
            mediaStatusValue.text = "Не удалось изменить системную громкость: ${error.localizedMessage ?: error.javaClass.simpleName}."
        }
    }

    private fun adjustMusicVolume(direction: Int) {
        try {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            refreshVolumeUi()
            addDiagnostic(if (direction == AudioManager.ADJUST_RAISE) "Громкость мультимедиа увеличена." else "Громкость мультимедиа уменьшена.")
        } catch (error: Exception) {
            mediaStatusValue.text = "Не удалось изменить громкость: ${error.localizedMessage ?: error.javaClass.simpleName}."
        }
    }

    private fun refreshVolumeUi() {
        if (!::volumeSeekBar.isInitialized) return
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val percent = ((current * 100f) / max).toInt()
        updatingVolumeUi = true
        volumeSeekBar.progress = percent
        updatingVolumeUi = false
        updateVolumeLabel()
    }

    private fun updateVolumeLabel() {
        if (!::volumeValue.isInitialized) return
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val percent = ((current * 100f) / max).toInt()
        volumeValue.text = "Громкость мультимедиа · $percent%"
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
            profile.connectedDevices.any { it.address == device.address }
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

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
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

    private fun modeInfoRow(modeName: String, detail: String, status: String, isAvailable: Boolean): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            alpha = if (isAvailable) 1.0f else 0.42f
            contentDescription = if (isAvailable) "$modeName — доступен" else "$modeName — недоступен: поддержка не подтверждена"
        }
        val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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
            setBackground(rounded(if (isAvailable) accent else Color.rgb(42, 48, 47), 0xFFFFFFFF.toInt(), dp(12).toFloat()))
        }
        row.addView(copy, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(state, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        return row
    }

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
                device.address == targetDeviceAddress || safeDeviceName(device).orEmpty().contains("A060", ignoreCase = true)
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
            var result: String
            try {
                socket = target.createRfcommSocketToServiceRecord(SPP_UUID)
                activeSppSocket = socket
                socket.connect()
                connected = socket.isConnected
                result = if (connected) "SPP RFCOMM-канал открылся. Никакие команды не отправлялись; протокол управления ещё нужно определить." else "Сокет создан, но соединение не подтвердилось."
            } catch (error: SecurityException) {
                result = "Нет разрешения Android на Bluetooth-подключение: ${error.message ?: "доступ запрещён"}."
            } catch (error: IOException) {
                result = "SPP RFCOMM не открылся: ${error.message ?: error.javaClass.simpleName}."
            } catch (error: Exception) {
                result = "Ошибка проверки SPP: ${error.message ?: error.javaClass.simpleName}."
            } finally {
                try { socket?.close() } catch (_: IOException) { }
                activeSppSocket = null
                sppProbeInProgress = false
            }
            val finalResult = result
            val wasConnected = connected
            runOnUiThread {
                if (!isFinishing && !isDestroyed && ::sppStatusValue.isInitialized) {
                    sppStatusValue.text = finalResult
                    if (::sppProbeButton.isInitialized) sppProbeButton.isEnabled = true
                    addDiagnostic(if (wasConnected) "SPP RFCOMM доступен. Тест завершён без отправки данных." else "Проверка SPP завершилась без соединения: $finalResult")
                }
            }
        }, "AKEN-SPP-Probe")
        sppProbeThread = worker
        worker.start()
    }

    private fun transportButton(text: String, description: String, action: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            contentDescription = description
            isAllCaps = false
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(textMain)
            setBackground(rounded(panelAlt, 0xFFFFFFFF.toInt(), dp(14).toFloat()))
            setPadding(dp(4), dp(5), dp(4), dp(5))
            setOnClickListener { action() }
            minWidth = 0
            minimumWidth = 0
            minimumHeight = dp(46)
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

    private fun weightedParams() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun rounded(color: Int, stroke: Int, radius: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        setCornerRadius(radius)
        if (stroke != 0xFFFFFFFF.toInt()) setStroke(dp(1), stroke)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_BLUETOOTH_CONNECT = 410
        private const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        private const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
        private const val PREFS_NAME = "aken_control_preferences"
        private const val PREF_PREVIOUS_TRACK_MODE = "previous_track_mode"
        private const val PREVIOUS_MODE_IMMEDIATE = "immediate"
        private const val PREVIOUS_MODE_RESTART_FIRST = "restart_first"
        private const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
        private const val REPOSITORY_URL = "https://github.com/gitsirop/aken-control"
        private const val GITHUB_PROFILE_URL = "https://github.com/gitsirop"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
