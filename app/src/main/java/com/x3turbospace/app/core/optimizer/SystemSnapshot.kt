package com.x3turbospace.app.core.optimizer

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

data class SnapshotData(
    val hasActiveSnapshot: Boolean,
    val activeGamePackage: String?,
    val windowAnimScale: String?,
    val transitionAnimScale: String?,
    val animatorDurationScale: String?,
    val peakRefreshRate: String?,
    val minRefreshRate: String?,
    val userRefreshRate: String?,
    val pointerSpeed: String?,
    val longPressTimeout: String?,
    val brightnessMode: Int,
    val restrictBackgroundNet: Boolean?,
    val dndInterruptionFilter: Int,
    val restrictedUids: Set<Int>,
    val restrictedBgPackages: Set<String>,
    val whitelistedUids: Set<Int> = emptySet()
)

class SystemSnapshotStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasActiveSnapshot(): Boolean = prefs.getBoolean(KEY_ACTIVE, false)

    fun getActiveGamePackage(): String? = prefs.getString(KEY_ACTIVE_GAME, null)

    fun saveIfAbsent(
        gamePackage: String,
        windowAnim: String?,
        transitionAnim: String?,
        animatorScale: String?,
        peakHz: String?,
        minHz: String?,
        userHz: String?,
        pointerSpeed: String?,
        longPressTimeout: String?,
        brightnessMode: Int,
        restrictBackgroundNet: Boolean?,
        dndFilter: Int
    ) {
        if (hasActiveSnapshot()) {
            prefs.edit().putString(KEY_ACTIVE_GAME, gamePackage).apply()
            return
        }
        prefs.edit()
            .putBoolean(KEY_ACTIVE, true)
            .putString(KEY_ACTIVE_GAME, gamePackage)
            .putString(KEY_WINDOW_ANIM, windowAnim)
            .putString(KEY_TRANSITION_ANIM, transitionAnim)
            .putString(KEY_ANIMATOR_SCALE, animatorScale)
            .putString(KEY_PEAK_HZ, peakHz)
            .putString(KEY_MIN_HZ, minHz)
            .putString(KEY_USER_HZ, userHz)
            .putString(KEY_POINTER_SPEED, pointerSpeed)
            .putString(KEY_LONG_PRESS, longPressTimeout)
            .putInt(KEY_BRIGHTNESS_MODE, brightnessMode)
            .putString(KEY_RESTRICT_BG_NET, restrictBackgroundNet?.toString())
            .putInt(KEY_DND_FILTER, dndFilter)
            .apply()
    }

    fun recordRestrictedUid(uid: Int) {
        val current = prefs.getStringSet(KEY_RESTRICTED_UIDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(uid.toString())
        prefs.edit().putStringSet(KEY_RESTRICTED_UIDS, current).apply()
    }

    fun recordRestrictedBgPackage(pkg: String) {
        val current = prefs.getStringSet(KEY_RESTRICTED_PKGS, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(pkg)
        prefs.edit().putStringSet(KEY_RESTRICTED_PKGS, current).apply()
    }

    fun recordWhitelistedUid(uid: Int) {
        val current = prefs.getStringSet(KEY_WHITELISTED_UIDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(uid.toString())
        prefs.edit().putStringSet(KEY_WHITELISTED_UIDS, current).apply()
    }

    fun load(): SnapshotData {
        val uidStrings = prefs.getStringSet(KEY_RESTRICTED_UIDS, emptySet()).orEmpty()
        val restrictedUids = uidStrings.mapNotNull { it.toIntOrNull() }.toSet()
        val restrictedPkgs = prefs.getStringSet(KEY_RESTRICTED_PKGS, emptySet()).orEmpty().toSet()
        val restrictBgRaw = prefs.getString(KEY_RESTRICT_BG_NET, null)

        return SnapshotData(
            hasActiveSnapshot = hasActiveSnapshot(),
            activeGamePackage = prefs.getString(KEY_ACTIVE_GAME, null),
            windowAnimScale = prefs.getString(KEY_WINDOW_ANIM, null),
            transitionAnimScale = prefs.getString(KEY_TRANSITION_ANIM, null),
            animatorDurationScale = prefs.getString(KEY_ANIMATOR_SCALE, null),
            peakRefreshRate = prefs.getString(KEY_PEAK_HZ, null),
            minRefreshRate = prefs.getString(KEY_MIN_HZ, null),
            userRefreshRate = prefs.getString(KEY_USER_HZ, null),
            pointerSpeed = prefs.getString(KEY_POINTER_SPEED, null),
            longPressTimeout = prefs.getString(KEY_LONG_PRESS, null),
            brightnessMode = prefs.getInt(KEY_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC),
            restrictBackgroundNet = restrictBgRaw?.toBooleanStrictOrNull(),
            dndInterruptionFilter = prefs.getInt(KEY_DND_FILTER, -1),
            restrictedUids = restrictedUids,
            restrictedBgPackages = restrictedPkgs,
            whitelistedUids = prefs.getStringSet(KEY_WHITELISTED_UIDS, emptySet()).orEmpty()
                .mapNotNull { it.toIntOrNull() }.toSet()
        )
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "x3_turbo_system_snapshot"
        private const val KEY_ACTIVE = "active"
        private const val KEY_ACTIVE_GAME = "active_game"
        private const val KEY_WINDOW_ANIM = "window_anim"
        private const val KEY_TRANSITION_ANIM = "transition_anim"
        private const val KEY_ANIMATOR_SCALE = "animator_scale"
        private const val KEY_PEAK_HZ = "peak_hz"
        private const val KEY_MIN_HZ = "min_hz"
        private const val KEY_USER_HZ = "user_hz"
        private const val KEY_POINTER_SPEED = "pointer_speed"
        private const val KEY_LONG_PRESS = "long_press"
        private const val KEY_BRIGHTNESS_MODE = "brightness_mode"
        private const val KEY_RESTRICT_BG_NET = "restrict_bg_net"
        private const val KEY_DND_FILTER = "dnd_filter"
        private const val KEY_RESTRICTED_UIDS = "restricted_uids"
        private const val KEY_RESTRICTED_PKGS = "restricted_pkgs"
        private const val KEY_WHITELISTED_UIDS = "whitelisted_uids"
    }
}
