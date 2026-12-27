package com.ngi.heynithin

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class HeyNithinApp : Application() {

    companion object {
        const val CHANNEL_OVERLAY = "hey_nithin_overlay"
        const val CHANNEL_TASKS = "hey_nithin_tasks"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_OVERLAY,
                    "Hey Nithin Floating Mascot",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps the Hey Nithin floating assistant ready on screen"
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_TASKS,
                    "Hey Nithin Scheduled Tasks",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts and spoken briefings from your scheduled AI tasks"
                }
            )
        }
    }
}
