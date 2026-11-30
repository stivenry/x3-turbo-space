package com.x3turbospace.app.core.game

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GameAppItem(
    val packageName: String,
    val appName: String,
    val isAutoDetected: Boolean,
    val isCustomAdded: Boolean
) {
    fun loadIcon(context: Context): Drawable {
        return try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (_: Exception) {
            context.packageManager.defaultActivityIcon
        }
    }
}

class GameDetector(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_GAMES, Context.MODE_PRIVATE)

    fun getManualGames(): Set<String> {
        return prefs.getStringSet(KEY_MANUAL_GAMES, emptySet()).orEmpty()
    }

    fun addManualGame(packageName: String) {
        val current = getManualGames().toMutableSet()
        current.add(packageName)
        val hidden = getHiddenGames().toMutableSet().apply { remove(packageName) }
        prefs.edit()
            .putStringSet(KEY_MANUAL_GAMES, current)
            .putStringSet(KEY_HIDDEN_GAMES, hidden)
            .apply()
    }

    fun removeGame(packageName: String) {
        val current = getManualGames().toMutableSet()
        current.remove(packageName)
        prefs.edit().putStringSet(KEY_MANUAL_GAMES, current).apply()

        val blacklisted = getHiddenGames().toMutableSet()
        blacklisted.add(packageName)
        prefs.edit().putStringSet(KEY_HIDDEN_GAMES, blacklisted).apply()
    }

    private fun getHiddenGames(): Set<String> {
        return prefs.getStringSet(KEY_HIDDEN_GAMES, emptySet()).orEmpty()
    }

    suspend fun getInstalledGamesList(): List<GameAppItem> = withContext(Dispatchers.IO) {
        val pm = appContext.packageManager
        val manual = getManualGames()
        val hidden = getHiddenGames()

        val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val result = mutableListOf<GameAppItem>()

        for (app in installedApps) {
            if (app.packageName == appContext.packageName) continue
            if (app.packageName in hidden) continue

            val isAutoGame = (app.category == ApplicationInfo.CATEGORY_GAME) ||
                ((app.flags and ApplicationInfo.FLAG_IS_GAME) != 0)

            val isManual = app.packageName in manual

            if (isAutoGame || isManual) {
                val label = pm.getApplicationLabel(app).toString()
                result.add(
                    GameAppItem(
                        packageName = app.packageName,
                        appName = label,
                        isAutoDetected = isAutoGame,
                        isCustomAdded = isManual
                    )
                )
            }
        }

        result.sortedBy { it.appName.lowercase() }
    }

    suspend fun getAllInstalledAppsForPicker(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val pm = appContext.packageManager
        val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        installedApps.asSequence()
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != appContext.packageName }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
            .toList()
    }

    companion object {
        private const val PREFS_GAMES = "x3_turbo_games"
        private const val KEY_MANUAL_GAMES = "manual_game_packages"
        private const val KEY_HIDDEN_GAMES = "hidden_game_packages"
    }
}
