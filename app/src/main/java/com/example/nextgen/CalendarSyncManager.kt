package com.example.nextgen

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.util.Log
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.util.*

object CalendarSyncManager {

    const val REQ_CAL_PERMS = 1009

    private var reg: ListenerRegistration? = null

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("calendar_sync", Context.MODE_PRIVATE)

    fun start(activity: Activity, userId: String) {
        // Ask for calendar permissions if not yet allowed
        if (!hasCalendarPerms(activity)) {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
                REQ_CAL_PERMS
            )
        }
        stop()

        val db = FirebaseFirestore.getInstance()

        reg = db.collection("Appointments")
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.e("CalendarSync", "Appointments listener error", err)
                    Toast.makeText(activity, "Calendar sync failed: ${err.message}", Toast.LENGTH_LONG).show()
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                val now = Date()
                for (d in snap.documents) {
                    val apptId = d.id
                    val parsed = AppointmentParser.parse(d) ?: continue

                    if (parsed.before(now)) continue

                    val start = Date(parsed.time)
                    val end = Date(start.time + 60L * 60L * 1000L) // +1 hour

                    val title = d.getString("details") ?: "Appointment"
                    val location = d.getString("location") ?: ""
                    upsertEvent(activity, apptId, title, start, end, location)
                }
            }
    }

    fun stop() {
        reg?.remove()
        reg = null
    }

    fun onRequestPermissionsResult(activity: Activity, userId: String, requestCode: Int, grantResults: IntArray) {
        if (requestCode == REQ_CAL_PERMS) {
            val granted = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            if (granted) {
                start(activity, userId)
            } else {
                Toast.makeText(activity, "Calendar permissions are required to sync appointments.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun hasCalendarPerms(ctx: Context): Boolean {
        val r = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        val w = ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
        return r && w
    }

    private fun upsertEvent(
        ctx: Context,
        apptId: String,
        title: String,
        start: Date,
        end: Date,
        location: String
    ) {
        if (!hasCalendarPerms(ctx)) return

        val calId = findBestCalendarId(ctx) ?: run {
            Toast.makeText(ctx, "No calendar found on device (add a Google account or enable a calendar).", Toast.LENGTH_SHORT).show()
            return
        }

        val description = "Synced from NextGen"
        val timezone = TimeZone.getDefault().id

        val savedEventId = prefs(ctx).getLong("evt_$apptId", -1L)
        if (savedEventId > 0) {
            val uri = ContentUris.withAppendedId(Events.CONTENT_URI, savedEventId)
            val values = ContentValues().apply {
                put(Events.TITLE, title)
                put(Events.DTSTART, start.time)
                put(Events.DTEND, end.time)
                put(Events.EVENT_TIMEZONE, timezone)
                put(Events.EVENT_LOCATION, location)
                put(Events.DESCRIPTION, description)
            }
            try {
                ctx.contentResolver.update(uri, values, null, null)
            } catch (se: SecurityException) {
                Log.e("CalendarSync", "Update event SecurityException", se)
            }
        } else {
            val values = ContentValues().apply {
                put(Events.CALENDAR_ID, calId)
                put(Events.TITLE, title)
                put(Events.DTSTART, start.time)
                put(Events.DTEND, end.time)
                put(Events.EVENT_TIMEZONE, timezone)
                put(Events.EVENT_LOCATION, location)
                put(Events.DESCRIPTION, description)
            }
            val uri: Uri? = try {
                ctx.contentResolver.insert(Events.CONTENT_URI, values)
            } catch (se: SecurityException) {
                Log.e("CalendarSync", "Insert event SecurityException", se)
                null
            }

            val eventId = uri?.let { ContentUris.parseId(it) } ?: -1L
            if (eventId > 0) {
                prefs(ctx).edit().putLong("evt_$apptId", eventId).apply()
            }
        }
    }

    private fun findBestCalendarId(ctx: Context): Long? {
        if (!hasCalendarPerms(ctx)) return null
        val projection = arrayOf(
            Calendars._ID,
            Calendars.ACCOUNT_NAME,
            Calendars.ACCOUNT_TYPE,
            Calendars.OWNER_ACCOUNT,
            Calendars.IS_PRIMARY
        )
        val sel = "${Calendars.VISIBLE}=1 AND ${Calendars.SYNC_EVENTS}=1"
        var primaryGoogle: Long? = null
        var anyGoogle: Long? = null
        var anyVisible: Long? = null

        ctx.contentResolver.query(
            Calendars.CONTENT_URI, projection, sel, null, null
        )?.use { cur ->
            while (cur.moveToNext()) {
                val id = cur.getLong(0)
                val accountType = cur.getString(2) ?: ""
                val isPrimary = if (!cur.isNull(4)) cur.getInt(4) == 1 else false

                if (accountType == "com.google" && isPrimary) primaryGoogle = id
                if (accountType == "com.google" && anyGoogle == null) anyGoogle = id
                if (anyVisible == null) anyVisible = id
            }
        }

        return primaryGoogle ?: anyGoogle ?: anyVisible
    }
}
