package com.x3turbospace.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.x3turbospace.app.R
import com.x3turbospace.app.X3TurboApp
import com.x3turbospace.app.core.game.GameDetector
import com.x3turbospace.app.core.optimizer.CrosshairConfig
import com.x3turbospace.app.core.optimizer.DeviceOptimizer
import com.x3turbospace.app.core.optimizer.PerformanceProfile
import com.x3turbospace.app.core.optimizer.RefreshRateOption
import com.x3turbospace.app.core.shizuku.ShizukuShellExecutor
import com.x3turbospace.app.core.telemetry.ForegroundAppMonitor
import com.x3turbospace.app.core.telemetry.TelemetryRepository
import com.x3turbospace.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GameOverlayService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private lateinit var windowManager: WindowManager
    private lateinit var shellExecutor: ShizukuShellExecutor
    private lateinit var optimizer: DeviceOptimizer
    private lateinit var telemetryRepository: TelemetryRepository
    private lateinit var foregroundMonitor: ForegroundAppMonitor
    private lateinit var gameDetector: GameDetector

    private var tabView: View? = null
    private var panelView: View? = null
    private var crosshairView: View? = null
    private var crosshairCanvas: CrosshairCustomView? = null

    private var isPanelExpanded = false
    private var isRecording = false
    private var activeGamePackage: String? = null
    private var currentProfile = PerformanceProfile.DIABLO
    private var currentHz = RefreshRateOption.HZ_120

    private var telemetryJob: Job? = null
    private var appMonitorJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        shellExecutor = ShizukuShellExecutor(this)
        optimizer = DeviceOptimizer(this, shellExecutor)
        telemetryRepository = TelemetryRepository(this, shellExecutor)
        foregroundMonitor = ForegroundAppMonitor(this)
        gameDetector = GameDetector(this)

        startForegroundNotification()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        createTriggerTab()
        createCrosshairView()
        startTelemetryLoop()
        startForegroundMonitorLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_APPLY_OPTIMIZATION -> {
                val pkg = intent.getStringExtra(EXTRA_GAME_PKG)
                if (!pkg.isNullOrBlank()) {
                    activeGamePackage = pkg
                    crosshairCanvas?.updateConfig(optimizer.getSavedCrosshairConfig())
                }
            }
            ACTION_RESTORE -> {
                serviceScope.launch {
                    optimizer.restoreSystemState()
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, X3TurboApp.CHANNEL_OVERLAY)
            .setContentTitle("X3 Turbo Space In-Game HUD")
            .setContentText("HUD flotante y optimización Shizuku activos")
            .setSmallIcon(R.drawable.ic_turbo_bolt)
            .setContentIntent(pi)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    private fun createTriggerTab() {
        if (tabView != null) return
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.overlay_trigger_tab, null)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 320
        }

        var initialY = 0
        var initialTouchY = 0f

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialY = params.y
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val diff = kotlin.math.abs(event.rawY - initialTouchY)
                    if (diff < 10) {
                        toggleControlPanel()
                    }
                    true
                }
                else -> false
            }
        }

        tabView = view
        windowManager.addView(view, params)
    }

    private fun createCrosshairView() {
        if (crosshairView != null) return
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.overlay_crosshair_view, null)
        crosshairCanvas = view.findViewById(R.id.crosshair_canvas_view)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        crosshairView = view
        val savedConfig = optimizer.getSavedCrosshairConfig()
        crosshairCanvas?.updateConfig(savedConfig)
        windowManager.addView(view, params)
    }

    private fun toggleControlPanel() {
        if (isPanelExpanded) {
            closeControlPanel()
        } else {
            showControlPanel()
        }
    }

    private fun showControlPanel() {
        if (panelView != null) return
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.overlay_control_panel, null)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 45
            y = 120
        }

        bindPanelButtons(view)
        panelView = view
        isPanelExpanded = true
        windowManager.addView(view, params)
    }

    private fun closeControlPanel() {
        panelView?.let {
            runCatching { windowManager.removeView(it) }
        }
        panelView = null
        isPanelExpanded = false
    }

    private fun bindPanelButtons(v: View) {
        v.findViewById<Button>(R.id.btn_close_panel)?.setOnClickListener { closeControlPanel() }

        v.findViewById<Button>(R.id.btn_profile_eco)?.setOnClickListener {
            changeProfile(PerformanceProfile.ECO)
        }
        v.findViewById<Button>(R.id.btn_profile_balanced)?.setOnClickListener {
            changeProfile(PerformanceProfile.BALANCED)
        }
        v.findViewById<Button>(R.id.btn_profile_diablo)?.setOnClickListener {
            changeProfile(PerformanceProfile.DIABLO)
        }

        v.findViewById<Button>(R.id.btn_hz_60)?.setOnClickListener { changeHz(RefreshRateOption.HZ_60) }
        v.findViewById<Button>(R.id.btn_hz_90)?.setOnClickListener { changeHz(RefreshRateOption.HZ_90) }
        v.findViewById<Button>(R.id.btn_hz_120)?.setOnClickListener { changeHz(RefreshRateOption.HZ_120) }

        v.findViewById<Button>(R.id.btn_toggle_crosshair)?.setOnClickListener {
            val current = optimizer.getSavedCrosshairConfig()
            val updated = current.copy(enabled = !current.enabled)
            optimizer.saveCrosshairConfig(updated)
            crosshairCanvas?.updateConfig(updated)
            showToast("Crosshair: ${if (updated.enabled) "Activado" else "Desactivado"}")
        }

        v.findViewById<Button>(R.id.btn_clean_ram)?.setOnClickListener {
            serviceScope.launch {
                val report = optimizer.cleanBackgroundProcesses(activeGamePackage, aggressive = true)
                showToast(report.detail)
            }
        }

        v.findViewById<Button>(R.id.btn_screenshot)?.setOnClickListener {
            serviceScope.launch {
                val report = optimizer.takeScreenshot()
                showToast(report.detail)
            }
        }

        v.findViewById<Button>(R.id.btn_compile_art)?.setOnClickListener {
            val pkg = activeGamePackage
            if (pkg.isNullOrBlank()) {
                showToast("Abre un juego primero")
                return@setOnClickListener
            }
            serviceScope.launch {
                val report = optimizer.compilePackageArt(pkg, "speed")
                showToast(report.detail)
            }
        }

        v.findViewById<Button>(R.id.btn_record)?.setOnClickListener {
            serviceScope.launch {
                isRecording = !isRecording
                val report = optimizer.toggleQuickScreenRecord(isRecording)
                showToast(report.detail)
            }
        }
    }

    private fun changeProfile(profile: PerformanceProfile) {
        val pkg = activeGamePackage
        if (pkg.isNullOrBlank()) {
            showToast("Abre un juego primero")
            return
        }
        currentProfile = profile
        serviceScope.launch {
            val reports = optimizer.applyGameOptimization(pkg, profile, currentHz)
            showToast("Perfil ${profile.shortLabel} aplicado (${reports.size} acciones)")
        }
    }

    private fun changeHz(hz: RefreshRateOption) {
        currentHz = hz
        serviceScope.launch {
            val report = optimizer.applyRefreshRate(hz.hz)
            showToast(report.detail)
        }
    }

    private fun startTelemetryLoop() {
        telemetryJob?.cancel()
        telemetryJob = serviceScope.launch {
            val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
            while (isActive) {
                // Solo se mide con el panel abierto: medir cada segundo en segundo plano
                // gasta CPU y batería justo cuando se está jugando.
                if (panelView == null) {
                    delay(1500L)
                    continue
                }
                val data = telemetryRepository.sampleTelemetry(activeGamePackage)
                panelView?.let { v ->
                    v.findViewById<TextView>(R.id.val_fps)?.text = "${data.fps.toInt()}"
                    v.findViewById<TextView>(R.id.lbl_fps)?.text = if (data.isRealFps) "FPS Real" else "Hz pantalla"
                    v.findViewById<TextView>(R.id.val_temp)?.text =
                        "${if (data.cpuTempEstimated) "~" else ""}${data.cpuTempC.toInt()}C"
                    v.findViewById<TextView>(R.id.val_ping)?.text = if (data.pingMs > 0) "${data.pingMs}ms" else "--"
                    v.findViewById<TextView>(R.id.val_ram)?.text = "RAM: ${data.usedRamMb}/${data.totalRamMb} MB (${data.ramUsagePercent}%)"
                    v.findViewById<TextView>(R.id.val_battery)?.text = "Bat: ${data.batteryTempC}C"
                    v.findViewById<TextView>(R.id.panel_time)?.text = sdf.format(Date())
                }
                delay(1000L)
            }
        }
    }

    private fun startForegroundMonitorLoop() {
        appMonitorJob?.cancel()
        appMonitorJob = serviceScope.launch {
            var gamePackages = emptySet<String>()
            var lastRefresh = 0L
            while (isActive) {
                val now = System.currentTimeMillis()
                if (now - lastRefresh > 60_000L) {
                    gamePackages = gameDetector.getInstalledGamesList().map { it.packageName }.toSet()
                    lastRefresh = now
                }
                val fg = foregroundMonitor.getForegroundPackage()
                if (!fg.isNullOrBlank() && fg != packageName && fg != activeGamePackage && fg in gamePackages) {
                    activeGamePackage = fg
                }
                delay(4000L)
            }
        }
    }

    private fun showToast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        removeViews()
        shellExecutor.release()
    }

    private fun removeViews() {
        tabView?.let { runCatching { windowManager.removeView(it) } }
        panelView?.let { runCatching { windowManager.removeView(it) } }
        crosshairView?.let { runCatching { windowManager.removeView(it) } }
        tabView = null
        panelView = null
        crosshairView = null
    }

    companion object {
        private const val NOTIFICATION_ID = 7321
        const val ACTION_APPLY_OPTIMIZATION = "com.x3turbospace.action.APPLY"
        const val ACTION_RESTORE = "com.x3turbospace.action.RESTORE"
        const val EXTRA_GAME_PKG = "extra_game_pkg"
    }
}
