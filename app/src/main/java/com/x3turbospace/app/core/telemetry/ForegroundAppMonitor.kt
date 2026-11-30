package com.x3turbospace.app.core.telemetry

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ForegroundAppMonitor(private val context: Context) {

    private val usageStatsManager =
        context.applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    @Volatile
    private var lastPackage: String? = null

    @Volatile
    private var lastQueryEnd = 0L

    /**
     * Usa eventos (ACTIVITY_RESUMED) en lugar de queryUsageStats: es la forma fiable de saber
     * qué app está delante. Conserva el último valor si no hubo eventos nuevos.
     */
    suspend fun getForegroundPackage(): String? = withContext(Dispatchers.IO) {
        val usm = usageStatsManager ?: return@withContext lastPackage
        val now = System.currentTimeMillis()
        val begin = if (lastQueryEnd == 0L) now - 60_000L else lastQueryEnd - 1_000L

        val events = runCatching { usm.queryEvents(begin, now) }.getOrNull()
            ?: return@withContext lastPackage
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                lastPackage = event.packageName
            }
        }
        lastQueryEnd = now
        lastPackage
    }
}
