package com.example.nextgen.push

import android.content.Context
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase

object NextGenTokenSaver {
    fun saveToken(ctx: Context, token: String) {
        val u = Firebase.auth.currentUser ?: return
        val db = Firebase.firestore
        val doc = db.collection("NextGen").document(u.uid).collection("FcmTokens").document(token)
        val appVersion = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "unknown"
        } catch (_: Exception) { "unknown" }
        doc.set(
            mapOf(
                "token" to token,
                "platform" to "android",
                "createdAt" to FieldValue.serverTimestamp(),
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "appVersion" to appVersion
            )
        )
    }
}
