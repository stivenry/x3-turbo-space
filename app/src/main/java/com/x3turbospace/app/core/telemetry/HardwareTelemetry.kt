package com.x3turbospace.app.core.telemetry

data class HardwareTelemetry(
    val fps: Float = 0f,
    val isRealFps: Boolean = false,
    val fpsSource: String = "Inactivo",
    val cpuTempC: Float = 0f,
    val cpuTempEstimated: Boolean = false,
    val batteryTempC: Float = 0f,
    val gpuTempC: Float = 0f,
    val pingMs: Int = -1,
    val pingHost: String = "1.1.1.1",
    val usedRamMb: Long = 0,
    val totalRamMb: Long = 0,
    val ramUsagePercent: Int = 0,
    val currentRefreshRate: Int = 120,
    val thermalThrottlingSeverity: String = "Normal"
)
