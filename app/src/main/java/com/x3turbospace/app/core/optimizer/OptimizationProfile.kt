package com.x3turbospace.app.core.optimizer

import android.graphics.Color

enum class PerformanceProfile(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val description: String,
    val gameModeName: String,
    val gameModeIdAndroid13: Int,
    val animationScale: Float,
    val artMode: String?,
    val restrictBackgroundNet: Boolean,
    val killBackgroundApps: Boolean
) {
    ECO(
        id = "eco",
        displayName = "Eco Térmico",
        shortLabel = "ECO",
        description = "Controla temperatura de Kryo 470 & Adreno 618 (60Hz / modo batería).",
        gameModeName = "battery",
        gameModeIdAndroid13 = 3,
        animationScale = 0.5f,
        artMode = null,
        restrictBackgroundNet = false,
        killBackgroundApps = false
    ),
    BALANCED(
        id = "balanced",
        displayName = "Equilibrado",
        shortLabel = "BAL",
        description = "Estabilidad sostenida en Snapdragon 732G sin thermal throttling agresivo.",
        gameModeName = "standard",
        gameModeIdAndroid13 = 1,
        animationScale = 0.5f,
        artMode = "speed-profile",
        restrictBackgroundNet = true,
        killBackgroundApps = true
    ),
    DIABLO(
        id = "diablo",
        displayName = "Modo Diablo / Rise",
        shortLabel = "DIABLO",
        description = "Máxima prioridad GameManager, ART speed, animaciones 0.0 y limpieza agresiva.",
        gameModeName = "performance",
        gameModeIdAndroid13 = 2,
        animationScale = 0.0f,
        artMode = "speed",
        restrictBackgroundNet = true,
        killBackgroundApps = true
    );

    companion object {
        fun fromId(id: String?): PerformanceProfile =
            entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

enum class RefreshRateOption(
    val hz: Int,
    val label: String
) {
    SYSTEM_DEFAULT(0, "Auto"),
    HZ_60(60, "60 Hz"),
    HZ_90(90, "90 Hz"),
    HZ_120(120, "120 Hz");

    companion object {
        fun fromHz(hz: Int): RefreshRateOption =
            entries.firstOrNull { it.hz == hz } ?: HZ_120
    }
}

enum class CrosshairShape(val id: String, val label: String) {
    CROSS("cross", "Cruz Táctica"),
    DOT("dot", "Punto Preciso"),
    CIRCLE_DOT("circle_dot", "Anillo + Punto"),
    T_RETICLE("t_reticle", "Retícula T");

    companion object {
        fun fromId(id: String?): CrosshairShape =
            entries.firstOrNull { it.id == id } ?: CROSS
    }
}

data class CrosshairConfig(
    val enabled: Boolean = false,
    val shape: CrosshairShape = CrosshairShape.CROSS,
    val colorInt: Int = Color.parseColor("#00E5FF"),
    val sizeDp: Float = 22f,
    val strokeWidthDp: Float = 2.2f,
    val alpha: Float = 0.92f,
    val offsetX: Int = 0,
    val offsetY: Int = 0
)

data class OptimizationActionReport(
    val actionName: String,
    val applied: Boolean,
    val usedShizuku: Boolean,
    val detail: String
)

object WhitelistDefaults {
    val defaultWhitelistedPackages = setOf(
        "com.x3turbospace.app",
        "moe.shizuku.privileged.api",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.discord",
        "org.telegram.messenger",
        "com.google.android.inputmethod.latin",
        "com.touchtype.swiftkey",
        "com.miui.home",
        "com.mi.android.globallauncher",
        "com.android.systemui",
        "com.android.phone",
        "com.android.incallui",
        "com.google.android.gms",
        "com.android.vending"
    )
}
