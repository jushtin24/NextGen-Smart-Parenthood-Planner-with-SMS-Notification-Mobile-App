package com.example.nextgen.push

import com.example.nextgen.R
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.nextgen.ChatActivity
import com.example.nextgen.DashboardActivity
import com.example.nextgen.FertilityTrackingActivity
import com.example.nextgen.HealthFacilitiesActivity
import com.example.nextgen.MedicationActivity
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class NextGenFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        android.util.Log.d("FCM", "onNewToken: $token")
        saveToken(token)
    }

    override fun onMessageReceived(msg: RemoteMessage) {
        android.util.Log.d("FCM", "onMessageReceived data=${msg.data} notif=${msg.notification}")
        NotifChannels.ensure(this)

        NotifChannels.ensure(this)
        val data = msg.data
        val type = data["type"] ?: return

        // No notifs if inside the chat
        if (type == "chat") {
            val open = ForegroundState.currentChatThreadId
            val arrivingThread = data["threadId"]
            if (open != null && open == arrivingThread) return
        }

        val (title, body, channel, intent) = buildIntentForType(this, type, data)
        val piFlags =
            if (Build.VERSION.SDK_INT >= 23)
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            else PendingIntent.FLAG_UPDATE_CURRENT
        val pi = PendingIntent.getActivity(
            this,
            (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
            intent,
            piFlags
        )

        val n: Notification = NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_notif_icon)
            .setContentTitle(msg.notification?.title ?: title)
            .setContentText(msg.notification?.body ?: body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg.notification?.body ?: body))
            .setPriority(
                if (channel == NotifChannels.CHAT)
                    NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_DEFAULT
            )
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), n)
    }

    private fun saveToken(token: String) {
        val u = Firebase.auth.currentUser ?: return
        val db = Firebase.firestore
        val doc = db.collection("NextGen")
            .document(u.uid)
            .collection("FcmTokens")
            .document(token)

        val appVersion = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
        } catch (_: Exception) {
            "unknown"
        }

        val data = mapOf(
            "token" to token,
            "platform" to "android",
            "createdAt" to FieldValue.serverTimestamp(),
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "appVersion" to appVersion
        )
        doc.set(data)
    }
}

private fun buildIntentForType(
    ctx: Context,
    type: String,
    data: Map<String, String>
): Quad {
    return when (type) {
        "med" -> Quad(
            title = "Medication Reminder",
            body = data["body"] ?: "It's time to take your medication.",
            channel = NotifChannels.MEDS,
            intent = Intent(ctx, MedicationActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
        "fertility" -> Quad(
            title = "Fertility Reminder",
            body = data["body"] ?: "Please log your fertility symptoms today.",
            channel = NotifChannels.FERTILITY,
            intent = Intent(ctx, FertilityTrackingActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
        "appointment" -> Quad(
            title = "Appointment Reminder",
            body = data["body"] ?: "You have an appointment soon.",
            channel = NotifChannels.APPTS,
            intent = Intent(ctx, HealthFacilitiesActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
        "chat" -> Quad(
            title = data["title"] ?: "New message",
            body = data["body"] ?: "You received a new message.",
            channel = NotifChannels.CHAT,
            intent = Intent(ctx, ChatActivity::class.java).apply {
                putExtra("THREAD_ID", data["threadId"])
                putExtra("PROFESSIONAL_ID", data["professionalId"])
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
        else -> Quad(
            title = "NextGen",
            body = data["body"] ?: "",
            channel = NotifChannels.MEDS,
            intent = Intent(ctx, DashboardActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
    }
}

private data class Quad(
    val title: String,
    val body: String,
    val channel: String,
    val intent: Intent
)
