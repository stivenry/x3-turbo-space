package com.x3turbospace.app.core.telemetry

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.view.Display
import android.view.WindowManager
import com.x3turbospace.app.core.shizuku.ShizukuShellExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

class TelemetryRepository(
    private val context: Context,
    private val shellExecutor: ShizukuShellExecutor
) {
    private val appContext = context.applicationContext
    private val activityManager = appContext.getSystemService(ActivityManager::class.java)
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private val windowManager = appContext.getSystemService(WindowManager::class.java)

    suspend fun sampleTelemetry(targetGamePackage: String? = null): HardwareTelemetry = withContext(Dispatchers.IO) {
        val ram = sampleRamInfo()
        val batteryTemp = sampleBatteryTemp()
        val ping = measurePing("1.1.1.1", port = 53, timeoutMs = 600)
        val hz = sampleCurrentRefreshRate()
        val thermalStatus = sampleThermalStatus()

        var fps = 0f
        var isReal = false
        var fpsSource = "UI VSync"
        var cpuTemp = 0f
        var gpuTemp = 0f
        var cpuEstimated = false

        val shizukuReady = shellExecutor.isShizukuReady()

        if (shizukuReady && !targetGamePackage.isNullOrBlank()) {
            val sfLatency = shellExecutor.readSurfaceFlingerLatency(targetGamePackage)
            val calculatedFps = parseSurfaceFlingerFps(sfLatency)
            if (calculatedFps != null && calculatedFps > 0f) {
                fps = calculatedFps
                isReal = true
                fpsSource = "SurfaceFlinger"
            }
        }

        if (fps <= 0f) {
            // Sin SurfaceFlinger no hay FPS real del juego: se muestra la tasa de la pantalla
            fps = hz.toFloat()
            isReal = false
            fpsSource = "Hz de pantalla (sin FPS real)"
        }

        if (shizukuReady) {
            val zonesText = shellExecutor.readThermalZones()
            val parsedTemps = parseThermalZones(zonesText)
            cpuTemp = parsedTemps.first
            gpuTemp = parsedTemps.second
        }

        if (cpuTemp <= 0f) {
            cpuTemp = readDirectSysThermal()
        }
        if (cpuTemp <= 0f) {
            cpuTemp = (batteryTemp + 4.5f).coerceAtLeast(30f)
            cpuEstimated = true
        }
        if (gpuTemp <= 0f) {
            gpuTemp = (cpuTemp - 1.5f).coerceAtLeast(28f)
        }

        HardwareTelemetry(
            fps = (kotlin.math.round(fps * 10f) / 10f).coerceIn(0f, 144f),
            isRealFps = isReal,
            fpsSource = fpsSource,
            cpuTempC = (kotlin.math.round(cpuTemp * 10f) / 10f),
            cpuTempEstimated = cpuEstimated,
            batteryTempC = (kotlin.math.round(batteryTemp * 10f) / 10f),
            gpuTempC = (kotlin.math.round(gpuTemp * 10f) / 10f),
            pingMs = ping,
            pingHost = "1.1.1.1",
            usedRamMb = ram.first,
            totalRamMb = ram.second,
            ramUsagePercent = ram.third,
            currentRefreshRate = hz,
            thermalThrottlingSeverity = thermalStatus
        )
    }

    private fun sampleRamInfo(): Triple<Long, Long, Int> {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024 * 1024)
        val availMb = memInfo.availMem / (1024 * 1024)
        val usedMb = (totalMb - availMb).coerceAtLeast(0)
        val percent = if (totalMb > 0) ((usedMb * 100) / totalMb).toInt() else 0
        return Triple(usedMb, totalMb, percent)
    }

    private fun sampleBatteryTemp(): Float {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = appContext.registerReceiver(null, filter)
        val rawTemp = batteryStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        return rawTemp / 10.0f
    }

    private fun sampleCurrentRefreshRate(): Int {
        val display = windowManager?.defaultDisplay
        return display?.refreshRate?.toInt() ?: 120
    }

    private fun sampleThermalStatus(): String {
        return when (powerManager?.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Excelente"
            PowerManager.THERMAL_STATUS_LIGHT -> "Templado"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderado"
            PowerManager.THERMAL_STATUS_SEVERE -> "Crítico (Throttling)"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Peligro"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergencia"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Apagado"
            else -> "Normal"
        }
    }

    private fun measurePing(host: String, port: Int, timeoutMs: Int): Int {
        val start = System.currentTimeMillis()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            }
        } catch (_: Throwable) {
            -1
        }
    }

    private fun parseSurfaceFlingerFps(rawOutput: String): Float? {
        if (rawOutput.isBlank()) return null
        val lines = rawOutput.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        val separatorIdx = lines.indexOfFirst { it == "---" }
        val dataLines = if (separatorIdx >= 0 && separatorIdx + 1 < lines.size) {
            lines.subList(separatorIdx + 1, lines.size)
        } else {
            lines
        }

        if (dataLines.size < 4) return null
        val refreshPeriodNs = dataLines[0].toLongOrNull() ?: return null
        if (refreshPeriodNs <= 0) return null

        val frameTimestamps = mutableListOf<Long>()
        for (i in 1 until dataLines.size) {
            val parts = dataLines[i].split("\\s+".toRegex())
            if (parts.size >= 3) {
                val readyNs = parts[1].toLongOrNull() ?: continue
                if (readyNs > 0 && readyNs != Long.MAX_VALUE) {
                    frameTimestamps.add(readyNs)
                }
            }
        }

        if (frameTimestamps.size < 6) return null
        val first = frameTimestamps.first()
        val last = frameTimestamps.last()
        val totalSpanNs = last - first
        if (totalSpanNs <= 0) return null

        val totalFrames = frameTimestamps.size - 1
        val fps = (totalFrames * 1_000_000_000.0) / totalSpanNs
        return fps.toFloat()
    }

    private fun parseThermalZones(zonesRaw: String): Pair<Float, Float> {
        var cpuMax = 0f
        var gpuTemp = 0f

        zonesRaw.lineSequence().forEach { line ->
            val parts = line.split('|')
            if (parts.size >= 3) {
                val type = parts[1].lowercase()
                val rawVal = parts[2].toFloatOrNull() ?: return@forEach
                val tempC = if (rawVal > 1000f) rawVal / 1000f else rawVal

                if (tempC in 20f..115f) {
                    when {
                        type.contains("cpu") || type.contains("kryo") || type.contains("gold") || type.contains("silver") -> {
                            if (tempC > cpuMax) cpuMax = tempC
                        }
                        type.contains("gpu") || type.contains("kgsl") || type.contains("adreno") -> {
                            gpuTemp = tempC
                        }
                        type.contains("soc") || type.contains("quiet") -> {
                            if (cpuMax == 0f) cpuMax = tempC
                        }
                    }
                }
            }
        }
        return Pair(cpuMax, gpuTemp)
    }

    private fun readDirectSysThermal(): Float {
        val thermalDir = File("/sys/class/thermal")
        val zones = thermalDir.listFiles { file ->
            file.isDirectory && file.name.startsWith("thermal_zone")
        } ?: return 0f

        var maxTemp = 0f
        for (zone in zones) {
            val tempFile = File(zone, "temp")
            if (tempFile.canRead()) {
                val raw = runCatching { tempFile.readText().trim().toFloatOrNull() }.getOrNull() ?: continue
                val c = if (raw > 1000f) raw / 1000f else raw
                if (c in 25f..115f && c > maxTemp) {
                    maxTemp = c
                }
            }
        }
        return maxTemp
    }
}
