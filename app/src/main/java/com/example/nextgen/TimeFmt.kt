package com.example.nextgen

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TimeFmt {
    private val tz: TimeZone = TimeZone.getTimeZone("Asia/Manila")
    fun fmt(date: Date?, pattern: String = "MMM dd, yyyy h:mm a"): String {
        if (date == null) return ""
        val sdf = SimpleDateFormat(pattern, Locale.getDefault())
        sdf.timeZone = tz
        return sdf.format(date)
    }
}
