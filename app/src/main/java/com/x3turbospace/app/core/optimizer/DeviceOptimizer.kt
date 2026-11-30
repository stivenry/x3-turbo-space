package com.x3turbospace.app.core.optimizer

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.x3turbospace.app.core.shizuku.ShizukuShellExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DeviceOptimizer(
    private val context: Context,
    val shellExecutor: ShizukuShellExecutor
) {
    private val appContext = context.applicationContext
    private val snapshotStore = SystemSnapshotStore(appContext)
    private val configPrefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_CONFIG, Context.MODE_PRIVATE)

    fun getWhitelist(): Set<String> {
        val saved = configPrefs.getStringSet(KEY_WHITELIST, null)
        return saved?.toSet() ?: WhitelistDefaults.defaultWhitelistedPackages
    }

    fun setWhitelist(packages: Set<String>) {
        val safe = packages.toMutableSet().apply {
            add("com.x3turbospace.app")
            add("moe.shizuku.privileged.api")
        }
        configPrefs.edit().putStringSet(KEY_WHITELIST, safe).apply()
    }

    fun getSavedCrosshairConfig(): CrosshairConfig {
        return CrosshairConfig(
            enabled = configPrefs.getBoolean(KEY_CH_ENABLED, false),
            shape = CrosshairShape.fromId(configPrefs.getString(KEY_CH_SHAPE, null)),
            colorInt = configPrefs.getInt(KEY_CH_COLOR, android.graphics.Color.parseColor("#00E5FF")),
            sizeDp = configPrefs.getFloat(KEY_CH_SIZE, 22f),
            strokeWidthDp = configPrefs.getFloat(KEY_CH_STROKE, 2.2f),
            alpha = configPrefs.getFloat(KEY_CH_ALPHA, 0.92f),
            offsetX = configPrefs.getInt(KEY_CH_OFFSET_X, 0),
            offsetY = configPrefs.getInt(KEY_CH_OFFSET_Y, 0)
        )
    }

    fun saveCrosshairConfig(config: CrosshairConfig) {
        configPrefs.edit()
            .putBoolean(KEY_CH_ENABLED, config.enabled)
            .putString(KEY_CH_SHAPE, config.shape.id)
            .putInt(KEY_CH_COLOR, config.colorInt)
            .putFloat(KEY_CH_SIZE, config.sizeDp)
            .putFloat(KEY_CH_STROKE, config.strokeWidthDp)
            .putFloat(KEY_CH_ALPHA, config.alpha)
            .putInt(KEY_CH_OFFSET_X, config.offsetX)
            .putInt(KEY_CH_OFFSET_Y, config.offsetY)
            .apply()
    }

    fun getCrosshairEnabled(): Boolean = configPrefs.getBoolean(KEY_CH_ENABLED, false)

    fun hasActiveSession(): Boolean = snapshotStore.hasActiveSnapshot()

    fun getActiveGamePackage(): String? = snapshotStore.getActiveGamePackage()

    suspend fun applyGameOptimization(
        gamePackage: String,
        profile: PerformanceProfile,
        refreshRate: RefreshRateOption,
        enableDnd: Boolean = true,
        lockAutoBrightness: Boolean = true,
        compileArtNow: Boolean = false
    ): List<OptimizationActionReport> = withContext(Dispatchers.IO) {
        val reports = mutableListOf<OptimizationActionReport>()
        val shizukuAvailable = shellExecutor.isShizukuReady()

        captureSystemSnapshotIfNeeded(gamePackage, shizukuAvailable)
        grantUsageAccess(shizukuAvailable)

        reports += applyGameMode(gamePackage, profile, refreshRate, shizukuAvailable)
        reports += applyAnimationScales(profile.animationScale, shizukuAvailable)

        if (refreshRate != RefreshRateOption.SYSTEM_DEFAULT) {
            reports += applyRefreshRate(refreshRate.hz, shizukuAvailable)
        }

        reports += applyTouchTuning(profile, shizukuAvailable)

        if (profile.restrictBackgroundNet) {
            reports += applyNetworkStabilizer(gamePackage, shizukuAvailable)
        }

        if (profile.killBackgroundApps) {
            reports += cleanBackgroundProcesses(gamePackage, aggressive = (profile == PerformanceProfile.DIABLO))
        }

        if (compileArtNow && profile.artMode != null) {
            reports += compilePackageArt(gamePackage, profile.artMode, shizukuAvailable)
        }

        if (enableDnd) {
            reports += setDoNotDisturb(enabled = true, shizukuAvailable = shizukuAvailable)
        }

        if (lockAutoBrightness) {
            reports += setAutoBrightnessLocked(locked = true, shizukuAvailable = shizukuAvailable)
        }

        reports
    }

    /** Con Shizuku se concede solo el acceso de uso, necesario para detectar el juego en primer plano. */
    private suspend fun grantUsageAccess(shizukuAvailable: Boolean) {
        if (!shizukuAvailable) return
        shellExecutor.execute("cmd appops set ${appContext.packageName} GET_USAGE_STATS allow")
    }

    private suspend fun captureSystemSnapshotIfNeeded(gamePackage: String, shizukuAvailable: Boolean) {
        if (snapshotStore.hasActiveSnapshot()) return

        val resolver = appContext.contentResolver
        val winAnim = runCatching {
            Settings.Global.getString(resolver, Settings.Global.WINDOW_ANIMATION_SCALE)
        }.getOrNull()
        val transAnim = runCatching {
            Settings.Global.getString(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE)
        }.getOrNull()
        val animScale = runCatching {
            Settings.Global.getString(resolver, Settings.Global.ANIMATOR_DURATION_SCALE)
        }.getOrNull()

        val peakHz = readSystemSetting("peak_refresh_rate", shizukuAvailable)
        val minHz = readSystemSetting("min_refresh_rate", shizukuAvailable)
        val userHz = readSystemSetting("user_refresh_rate", shizukuAvailable)
        val pointerSpeed = readSystemSetting("pointer_speed", shizukuAvailable)
        val longPress = runCatching {
            // LONG_PRESS_TIMEOUT es @hide en el SDK publico; se usa la clave literal
            Settings.Secure.getString(resolver, "long_press_timeout")
        }.getOrNull()

        val brightnessMode = runCatching {
            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
        }.getOrDefault(Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)

        val restrictBgNet = if (shizukuAvailable) {
            val res = shellExecutor.execute("cmd netpolicy get restrict-background")
            when {
                res.stdout.contains("enabled", ignoreCase = true) -> true
                res.stdout.contains("disabled", ignoreCase = true) -> false
                else -> null
            }
        } else null

        val nm = appContext.getSystemService(NotificationManager::class.java)
        val dndFilter = if (nm != null && nm.isNotificationPolicyAccessGranted) {
            nm.currentInterruptionFilter
        } else -1

        snapshotStore.saveIfAbsent(
            gamePackage = gamePackage,
            windowAnim = winAnim,
            transitionAnim = transAnim,
            animatorScale = animScale,
            peakHz = peakHz,
            minHz = minHz,
            userHz = userHz,
            pointerSpeed = pointerSpeed,
            longPressTimeout = longPress,
            brightnessMode = brightnessMode,
            restrictBackgroundNet = restrictBgNet,
            dndFilter = dndFilter
        )
    }

    private suspend fun readSystemSetting(key: String, shizukuAvailable: Boolean): String? {
        val direct = runCatching {
            Settings.System.getString(appContext.contentResolver, key)
        }.getOrNull()
        if (direct != null || !shizukuAvailable) return direct
        val res = shellExecutor.execute("settings get system $key")
        return res.stdout.trim().takeIf { res.isSuccess && it.isNotEmpty() && it != "null" }
    }

    private suspend fun applyGameMode(
        gamePackage: String,
        profile: PerformanceProfile,
        refreshRate: RefreshRateOption,
        shizukuAvailable: Boolean
    ): OptimizationActionReport {
        if (!shizukuAvailable) {
            return OptimizationActionReport(
                actionName = "GameManager (${profile.shortLabel})",
                applied = false,
                usedShizuku = false,
                detail = "Requiere Shizuku para ejecutar 'cmd game mode' por paquete."
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return OptimizationActionReport(
                actionName = "GameManager (${profile.shortLabel})",
                applied = false,
                usedShizuku = true,
                detail = "Android ${Build.VERSION.RELEASE} (<12) no incluye 'cmd game'; se aplican animaciones/ART/Hz."
            )
        }

        val cmd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && refreshRate.hz > 0) {
            "cmd game set --mode ${profile.gameModeIdAndroid13} --fps ${refreshRate.hz} $gamePackage || cmd game mode ${profile.gameModeName} $gamePackage"
        } else {
            "cmd game mode ${profile.gameModeName} $gamePackage"
        }

        val res = shellExecutor.execute(cmd)
        return OptimizationActionReport(
            actionName = "GameManager (${profile.displayName})",
            applied = res.isSuccess,
            usedShizuku = true,
            detail = if (res.isSuccess) {
                "Aplicado modo '${profile.gameModeName}' para $gamePackage"
            } else {
                res.stderr.ifBlank { res.stdout.ifBlank { "No soportado por el paquete/ROM" } }
            }
        )
    }

    private suspend fun applyAnimationScales(
        scale: Float,
        shizukuAvailable: Boolean
    ): OptimizationActionReport {
        if (!shizukuAvailable) {
            return OptimizationActionReport(
                actionName = "Escalado de Animaciones ($scale)",
                applied = false,
                usedShizuku = false,
                detail = "Modificar Settings.Global requiere Shizuku (UID 2000)."
            )
        }
        val cmd = "settings put global window_animation_scale $scale && " +
            "settings put global transition_animation_scale $scale && " +
            "settings put global animator_duration_scale $scale"
        val res = shellExecutor.execute(cmd)
        return OptimizationActionReport(
            actionName = "Animaciones (${scale}x)",
            applied = res.isSuccess,
            usedShizuku = true,
            detail = if (res.isSuccess) "Window/Transition/Animator fijadas a ${scale}x" else res.stderr
        )
    }

    suspend fun applyRefreshRate(
        hz: Int,
        shizukuAvailable: Boolean = shellExecutor.isShizukuReady()
    ): OptimizationActionReport {
        if (!shizukuAvailable) {
            return OptimizationActionReport(
                actionName = "Tasa de Refresco (${hz}Hz)",
                applied = false,
                usedShizuku = false,
                detail = "Forzar peak/min/user_refresh_rate del sistema requiere Shizuku."
            )
        }
        val cmd = if (hz <= 0) {
            "settings delete system min_refresh_rate; settings put system peak_refresh_rate 120.0; settings put system user_refresh_rate 120"
        } else {
            "settings put system peak_refresh_rate ${hz}.0 && " +
                "settings put system min_refresh_rate ${hz}.0 && " +
                "settings put system user_refresh_rate $hz"
        }
        val res = shellExecutor.execute(cmd)
        return OptimizationActionReport(
            actionName = "Pantalla POCO X3 NFC (${if (hz <= 0) "Auto" else "${hz}Hz"})",
            applied = res.isSuccess,
            usedShizuku = true,
            detail = if (res.isSuccess) {
                "peak_refresh_rate, min_refresh_rate y user_refresh_rate -> ${if (hz <= 0) "Auto" else "${hz}Hz"}"
            } else res.stderr
        )
    }

    private suspend fun applyTouchTuning(
        profile: PerformanceProfile,
        shizukuAvailable: Boolean
    ): OptimizationActionReport {
        val pointerSpeed = when (profile) {
            PerformanceProfile.ECO -> 0
            PerformanceProfile.BALANCED -> 4
            PerformanceProfile.DIABLO -> 7
        }
        val longPressMs = when (profile) {
            PerformanceProfile.ECO -> 400
            PerformanceProfile.BALANCED -> 300
            PerformanceProfile.DIABLO -> 220
        }

        if (shizukuAvailable) {
            val cmd = buildString {
                append("settings put system pointer_speed $pointerSpeed && ")
                append("settings put secure long_press_timeout $longPressMs")
            }
            val res = shellExecutor.execute(cmd)
            return OptimizationActionReport(
                actionName = "Gestos (pulsación larga / puntero)",
                applied = res.isSuccess,
                usedShizuku = true,
                detail = "pointer_speed=$pointerSpeed, long_press=${longPressMs}ms"
            )
        }

        if (Settings.System.canWrite(appContext)) {
            runCatching {
                Settings.System.putInt(appContext.contentResolver, "pointer_speed", pointerSpeed)
            }
            return OptimizationActionReport(
                actionName = "Respuesta Táctil Básica",
                applied = true,
                usedShizuku = false,
                detail = "pointer_speed=$pointerSpeed vía WRITE_SETTINGS (avanzado requiere Shizuku)"
            )
        }

        return OptimizationActionReport(
            actionName = "Respuesta Táctil",
            applied = false,
            usedShizuku = false,
            detail = "Requiere Shizuku o permiso WRITE_SETTINGS"
        )
    }

    suspend fun compilePackageArt(
        gamePackage: String,
        artMode: String = "speed-profile",
        shizukuAvailable: Boolean = shellExecutor.isShizukuReady()
    ): OptimizationActionReport {
        if (!shizukuAvailable) {
            return OptimizationActionReport(
                actionName = "Compilación ART ($artMode)",
                applied = false,
                usedShizuku = false,
                detail = "cmd package compile requiere Shizuku (UID 2000)."
            )
        }
        val res = shellExecutor.execute("cmd package compile -m $artMode -f $gamePackage")
        return OptimizationActionReport(
            actionName = "Compilación ART ($artMode)",
            applied = res.isSuccess,
            usedShizuku = true,
            detail = if (res.isSuccess) {
                "Compilado $gamePackage con '-m $artMode' para reducir stutter en Kryo 470"
            } else {
                res.stderr.ifBlank { res.stdout }
            }
        )
    }

    /** Apps que nunca se deben matar: launcher, teclado, SMS, teléfono y reloj/alarma activos. */
    private fun protectedPackages(): Set<String> {
        val pm = appContext.packageManager
        val result = mutableSetOf<String>()
        runCatching {
            pm.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY
            )?.activityInfo?.packageName?.let { result.add(it) }
        }
        runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.takeIf { it.isNotBlank() }?.let { result.add(it) }
        }
        runCatching {
            android.provider.Telephony.Sms.getDefaultSmsPackage(appContext)?.let { result.add(it) }
        }
        runCatching {
            appContext.getSystemService(android.telecom.TelecomManager::class.java)
                ?.defaultDialerPackage?.let { result.add(it) }
        }
        runCatching {
            pm.queryIntentActivities(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), 0)
                .forEach { result.add(it.activityInfo.packageName) }
        }
        return result
    }

    suspend fun cleanBackgroundProcesses(
        activeGamePackage: String?,
        aggressive: Boolean
    ): OptimizationActionReport = withContext(Dispatchers.IO) {
        val am = appContext.getSystemService(ActivityManager::class.java)
        val pm = appContext.packageManager
        val whitelist = getWhitelist()

        val protectedApps = protectedPackages()
        // Solo apps instaladas por el usuario: las apps de sistema (aunque estén actualizadas,
        // como Reloj, Teléfono o Seguridad de MIUI) nunca se tocan.
        val candidatePackages = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .asSequence()
            .filter { app ->
                val isUserApp = (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0
                isUserApp &&
                    app.packageName != activeGamePackage &&
                    app.packageName !in whitelist &&
                    app.packageName !in protectedApps &&
                    !app.packageName.startsWith("com.android.") &&
                    !app.packageName.startsWith("com.qualcomm.") &&
                    !app.packageName.startsWith("com.miui.") &&
                    !app.packageName.startsWith("com.xiaomi.")
            }
            .map { it.packageName }
            .toList()

        val shizukuReady = shellExecutor.isShizukuReady()
        if (shizukuReady) {
            // Solo se detienen las apps que realmente tienen un proceso en ejecución.
            val psRes = shellExecutor.execute("ps -A -o NAME")
            val running = psRes.stdout.lineSequence()
                .map { it.trim().substringBefore(':') }
                .filter { it.isNotEmpty() }
                .toSet()
            val runningCandidates = if (psRes.isSuccess && running.isNotEmpty()) {
                candidatePackages.filter { it in running }
            } else {
                candidatePackages
            }
            val targets = runningCandidates.take(if (aggressive) 35 else 18)
            val batchCmd = buildString {
                append("am kill-all; ")
                targets.forEach { pkg ->
                    append("am force-stop ").append(pkg).append("; ")
                }
            }
            val res = shellExecutor.execute(batchCmd)
            return@withContext OptimizationActionReport(
                actionName = "Limpieza de RAM y Procesos",
                applied = res.isSuccess,
                usedShizuku = true,
                detail = "am kill-all + am force-stop en ${targets.size} apps fuera de lista blanca"
            )
        }

        var killedCount = 0
        if (am != null) {
            candidatePackages.forEach { pkg ->
                runCatching {
                    am.killBackgroundProcesses(pkg)
                    killedCount++
                }
            }
        }
        OptimizationActionReport(
            actionName = "Limpieza RAM (API Estándar)",
            applied = am != null,
            usedShizuku = false,
            detail = "killBackgroundProcesses en $killedCount apps (para force-stop real inicia Shizuku)"
        )
    }

    private suspend fun applyNetworkStabilizer(
        activeGamePackage: String,
        shizukuAvailable: Boolean
    ): OptimizationActionReport {
        if (!shizukuAvailable) {
            return OptimizationActionReport(
                actionName = "Estabilizador de Red",
                applied = false,
                usedShizuku = false,
                detail = "cmd netpolicy requiere Shizuku; el monitor de Ping sigue activo."
            )
        }

        val pm = appContext.packageManager
        val whitelist = getWhitelist()

        // Ahorro de datos global + exención de la lista blanca (WhatsApp, Discord, llamadas...)
        val existing = shellExecutor.execute("cmd netpolicy list restrict-background-whitelist").stdout
        val alreadyExempt = Regex("\\d{5,}").findAll(existing).mapNotNull { it.value.toIntOrNull() }.toSet()
        val exemptUids = pm.getInstalledApplications(0)
            .filter { it.packageName in whitelist && it.uid >= 10000 && it.uid !in alreadyExempt }
            .map { it.uid }
            .distinct()

        val cmdBuilder = StringBuilder("cmd netpolicy set restrict-background true; ")
        exemptUids.forEach { uid ->
            snapshotStore.recordWhitelistedUid(uid)
            cmdBuilder.append("cmd netpolicy add restrict-background-whitelist $uid; ")
        }

        val res = shellExecutor.execute(cmdBuilder.toString())
        return OptimizationActionReport(
            actionName = "Estabilizador de Red (NetPolicy)",
            applied = res.isSuccess,
            usedShizuku = true,
            detail = if (res.isSuccess) {
                "Ahorro de datos en 2.º plano activo (${exemptUids.size} apps de la lista blanca exentas)"
            } else {
                res.stderr.ifBlank { "Error al aplicar netpolicy" }
            }
        )
    }

    suspend fun setDoNotDisturb(
        enabled: Boolean,
        shizukuAvailable: Boolean = shellExecutor.isShizukuReady()
    ): OptimizationActionReport {
        val nm = appContext.getSystemService(NotificationManager::class.java)
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            val targetFilter = if (enabled) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            nm.setInterruptionFilter(targetFilter)
            return OptimizationActionReport(
                actionName = "No Molestar (DND)",
                applied = true,
                usedShizuku = false,
                detail = if (enabled) "Activado (Prioridad)" else "Desactivado"
            )
        }

        if (shizukuAvailable) {
            val mode = if (enabled) "priority" else "off"
            val res = shellExecutor.execute("cmd notification set_dnd $mode")
            return OptimizationActionReport(
                actionName = "No Molestar (DND Shell)",
                applied = res.isSuccess,
                usedShizuku = true,
                detail = if (enabled) "DND activado vía cmd notification" else "DND restaurado"
            )
        }

        return OptimizationActionReport(
            actionName = "No Molestar (DND)",
            applied = false,
            usedShizuku = false,
            detail = "Concede Acceso a No Molestar o inicia Shizuku"
        )
    }

    suspend fun setAutoBrightnessLocked(
        locked: Boolean,
        shizukuAvailable: Boolean = shellExecutor.isShizukuReady()
    ): OptimizationActionReport {
        val targetMode = if (locked) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        } else {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        }

        if (Settings.System.canWrite(appContext)) {
            val ok = runCatching {
                Settings.System.putInt(
                    appContext.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    targetMode
                )
            }.getOrDefault(false)
            if (ok) {
                return OptimizationActionReport(
                    actionName = "Bloqueo de Brillo Automático",
                    applied = true,
                    usedShizuku = false,
                    detail = if (locked) "Brillo fijado en modo Manual" else "Brillo Automático restaurado"
                )
            }
        }

        if (shizukuAvailable) {
            val res = shellExecutor.execute("settings put system screen_brightness_mode $targetMode")
            return OptimizationActionReport(
                actionName = "Bloqueo de Brillo Automático",
                applied = res.isSuccess,
                usedShizuku = true,
                detail = if (locked) "Brillo Manual fijado vía Shizuku" else "Brillo Automático restaurado"
            )
        }

        return OptimizationActionReport(
            actionName = "Bloqueo de Brillo Automático",
            applied = false,
            usedShizuku = false,
            detail = "Requiere permiso WRITE_SETTINGS o Shizuku"
        )
    }

    suspend fun takeScreenshot(): OptimizationActionReport {
        if (!shellExecutor.isShizukuReady()) {
            return OptimizationActionReport(
                actionName = "Captura Rápida",
                applied = false,
                usedShizuku = false,
                detail = "screencap silencioso sin diálogo requiere Shizuku"
            )
        }
        val dir = "/sdcard/Pictures/X3TurboSpace"
        val file = "$dir/X3Turbo_${System.currentTimeMillis()}.png"
        val cmd = "mkdir -p $dir && screencap -p $file && am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$file"
        val res = shellExecutor.execute(cmd)
        return OptimizationActionReport(
            actionName = "Captura de Pantalla",
            applied = res.isSuccess,
            usedShizuku = true,
            detail = if (res.isSuccess) "Guardada en $file" else res.stderr
        )
    }

    suspend fun toggleQuickScreenRecord(start: Boolean): OptimizationActionReport {
        if (!shellExecutor.isShizukuReady()) {
            return OptimizationActionReport(
                actionName = "Grabación Rápida",
                applied = false,
                usedShizuku = false,
                detail = "screenrecord sin diálogo requiere Shizuku"
            )
        }
        return if (start) {
            val dir = "/sdcard/Movies/X3TurboSpace"
            val file = "$dir/X3Clip_${System.currentTimeMillis()}.mp4"
            val cmd = "mkdir -p $dir && nohup screenrecord --bit-rate 12000000 --time-limit 180 $file >/dev/null 2>&1 &"
            val res = shellExecutor.execute(cmd)
            OptimizationActionReport(
                actionName = "Grabación Rápida (12 Mbps)",
                applied = res.isSuccess,
                usedShizuku = true,
                detail = if (res.isSuccess) "Grabando en $file (máx 3 min)" else res.stderr
            )
        } else {
            val res = shellExecutor.execute("pkill -INT screenrecord || true")
            OptimizationActionReport(
                actionName = "Grabación Detenida",
                applied = res.isSuccess,
                usedShizuku = true,
                detail = "Clip guardado en /sdcard/Movies/X3TurboSpace"
            )
        }
    }

    suspend fun restoreSystemState(): List<OptimizationActionReport> = withContext(Dispatchers.IO) {
        val reports = mutableListOf<OptimizationActionReport>()
        val snapshot = snapshotStore.load()
        val shizukuAvailable = shellExecutor.isShizukuReady()

        if (!snapshot.hasActiveSnapshot) {
            return@withContext listOf(
                OptimizationActionReport(
                    actionName = "Restauración",
                    applied = true,
                    usedShizuku = shizukuAvailable,
                    detail = "No había cambios pendientes por restaurar."
                )
            )
        }

        val gamePkg = snapshot.activeGamePackage
        if (shizukuAvailable && !gamePkg.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val resetCmd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                "cmd game reset $gamePkg || cmd game mode standard $gamePkg"
            } else {
                "cmd game mode standard $gamePkg"
            }
            val res = shellExecutor.execute(resetCmd)
            reports += OptimizationActionReport(
                actionName = "GameManager Restaurado",
                applied = res.isSuccess,
                usedShizuku = true,
                detail = "Perfil de $gamePkg devuelto a estándar"
            )
        }

        if (shizukuAvailable) {
            val restoreCmd = buildString {
                appendRestoreSetting("global", "window_animation_scale", snapshot.windowAnimScale ?: "1.0")
                appendRestoreSetting("global", "transition_animation_scale", snapshot.transitionAnimScale ?: "1.0")
                appendRestoreSetting("global", "animator_duration_scale", snapshot.animatorDurationScale ?: "1.0")
                appendRestoreSetting("system", "peak_refresh_rate", snapshot.peakRefreshRate)
                appendRestoreSetting("system", "min_refresh_rate", snapshot.minRefreshRate)
                appendRestoreSetting("system", "user_refresh_rate", snapshot.userRefreshRate)
                appendRestoreSetting("system", "pointer_speed", snapshot.pointerSpeed ?: "0")
                appendRestoreSetting("secure", "long_press_timeout", snapshot.longPressTimeout ?: "400")
                // Limpieza de claves inventadas que dejaba la versión anterior
                append("settings delete system touch.pressure.scale; settings delete system touch.size.calibration; ")
            }
            val res = shellExecutor.execute(restoreCmd)
            reports += OptimizationActionReport(
                actionName = "Pantalla, Tacto y Animaciones",
                applied = res.isSuccess,
                usedShizuku = true,
                detail = "Valores originales del sistema restaurados"
            )

            val netRestore = buildString {
                snapshot.whitelistedUids.forEach { uid ->
                    append("cmd netpolicy remove restrict-background-whitelist $uid; ")
                }
                // Limpieza de restricciones que dejaba la versión anterior
                snapshot.restrictedUids.forEach { uid ->
                    append("cmd netpolicy remove restrict-background-blacklist $uid; ")
                }
                snapshot.restrictedBgPackages.forEach { pkg ->
                    append("cmd appops set $pkg RUN_IN_BACKGROUND default; ")
                }
                if (snapshot.restrictBackgroundNet != null) {
                    append("cmd netpolicy set restrict-background ${snapshot.restrictBackgroundNet}; ")
                } else {
                    append("cmd netpolicy set restrict-background false; ")
                }
            }
            if (netRestore.isNotBlank()) {
                val netRes = shellExecutor.execute(netRestore)
                reports += OptimizationActionReport(
                    actionName = "Red y Datos 2.º Plano",
                    applied = netRes.isSuccess,
                    usedShizuku = true,
                    detail = "Restricciones temporales de red revertidas"
                )
            }
        }

        if (Settings.System.canWrite(appContext)) {
            runCatching {
                Settings.System.putInt(
                    appContext.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    snapshot.brightnessMode
                )
            }
        } else if (shizukuAvailable) {
            shellExecutor.execute("settings put system screen_brightness_mode ${snapshot.brightnessMode}")
        }

        val nm = appContext.getSystemService(NotificationManager::class.java)
        if (snapshot.dndInterruptionFilter != -1 && nm != null && nm.isNotificationPolicyAccessGranted) {
            nm.setInterruptionFilter(snapshot.dndInterruptionFilter)
        } else if (shizukuAvailable) {
            shellExecutor.execute("cmd notification set_dnd off")
        }

        snapshotStore.clear()
        reports
    }

    private fun StringBuilder.appendRestoreSetting(namespace: String, key: String, originalValue: String?) {
        if (originalValue.isNullOrBlank() || originalValue == "null") {
            append("settings delete $namespace $key; ")
        } else {
            append("settings put $namespace $key $originalValue; ")
        }
    }

    companion object {
        private const val PREFS_CONFIG = "x3_turbo_config"
        private const val KEY_WHITELIST = "whitelist_packages"
        private const val KEY_CH_ENABLED = "crosshair_enabled"
        private const val KEY_CH_SHAPE = "crosshair_shape"
        private const val KEY_CH_COLOR = "crosshair_color"
        private const val KEY_CH_SIZE = "crosshair_size"
        private const val KEY_CH_STROKE = "crosshair_stroke"
        private const val KEY_CH_ALPHA = "crosshair_alpha"
        private const val KEY_CH_OFFSET_X = "crosshair_offset_x"
        private const val KEY_CH_OFFSET_Y = "crosshair_offset_y"
    }
}
