package com.x3turbospace.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.x3turbospace.app.core.shizuku.ShizukuStateManager

class X3TurboApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        ShizukuStateManager.init()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_OVERLAY,
            getString(R.string.overlay_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.overlay_channel_desc)
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_OVERLAY = "x3_turbo_overlay_channel"
    }
}
