package com.example.nextgen

import com.google.firebase.firestore.DocumentSnapshot
import java.text.SimpleDateFormat
import java.util.*

object AppointmentParser {
    fun parse(d: DocumentSnapshot): Date? {
        d.getTimestamp("dateTime")?.toDate()?.let { return it }
        val dateStr = d.getString("date")?.trim() ?: return null
        val timeStr = (d.getString("time") ?: "00:00").trim()
        val tz = TimeZone.getTimeZone("Asia/Manila")
        val patterns = listOf(
            "yyyy-MM-dd HH:mm","yyyy-MM-dd H:mm",
            "yyyy/MM/dd HH:mm","yyyy/MM/dd H:mm",
            "yyyy-MMM-dd hh:mm a","yyyy-MMM-dd h:mm a",
            "MM/dd/yyyy HH:mm","MM/dd/yyyy h:mm a"
        )
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.getDefault())
                sdf.timeZone = tz
                val dt = sdf.parse("$dateStr $timeStr")
                if (dt != null) return dt
            } catch (_: Exception) {}
        }
        return null
    }
}
