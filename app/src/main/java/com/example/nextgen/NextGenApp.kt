// NextGenApp.kt
package com.example.nextgen

import android.app.Application
import android.content.pm.ApplicationInfo
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
// NOTE: no Debug provider here – we’ll skip App Check entirely in debug

class NextGenApp : Application() {
    override fun onCreate() {
        super.onCreate()

        val isDebug = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

        if (!isDebug) {
            // Only install App Check in release (real devices)
            FirebaseAppCheck.getInstance()
                .installAppCheckProviderFactory(
                    PlayIntegrityAppCheckProviderFactory.getInstance()
                )
        }
        // In debug: no AppCheck init → no attestation attempts → functions won’t complain.
    }
}
