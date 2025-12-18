package com.example.nextgen.push

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.messaging.FirebaseMessaging

fun AppCompatActivity.ensureFcmReady() {

    // Android 13+ permission
    if (Build.VERSION.SDK_INT >= 33) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.areNotificationsEnabled()) {
            val req = registerForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                Toast.makeText(this, if (granted) "Notifications enabled" else "Notifications blocked", Toast.LENGTH_SHORT).show()
                fetchAndSaveToken()  // try after permission result too
            }
            req.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            return
        }
    }
    fetchAndSaveToken()
}

private fun AppCompatActivity.fetchAndSaveToken() {
    FirebaseMessaging.getInstance().token.addOnCompleteListener { t ->
        if (t.isSuccessful) {
            val token = t.result
            android.util.Log.d("FCM", "Got token: $token")
            NextGenTokenSaver.saveToken(this, token)
        } else {
            android.util.Log.e("FCM", "Token fetch failed", t.exception)
        }
    }
}
