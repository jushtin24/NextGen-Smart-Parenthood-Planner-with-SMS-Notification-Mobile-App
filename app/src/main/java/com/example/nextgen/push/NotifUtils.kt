package com.example.nextgen.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object NotifChannels {
    const val CHAT = "chat"
    const val MEDS = "meds"
    const val FERTILITY = "fertility"
    const val APPTS = "appointments"


    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channels = listOf(
                NotificationChannel(CHAT, "Chat", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(MEDS, "Medications", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(FERTILITY, "Fertility", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(APPTS, "Appointments", NotificationManager.IMPORTANCE_DEFAULT)
            )
            channels.forEach { c ->
                c.enableVibration(true)
                nm.createNotificationChannel(c)
            }
        }
    }
}

object ForegroundState {
    @Volatile var currentChatThreadId: String? = null
}