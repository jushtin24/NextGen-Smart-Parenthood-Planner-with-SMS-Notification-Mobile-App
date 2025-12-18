package com.example.nextgen

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide
import com.example.nextgen.push.ensureFcmReady
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import java.text.SimpleDateFormat
import java.util.*

class DashboardActivity : AppCompatActivity() {

    private val tzManila: TimeZone by lazy { TimeZone.getTimeZone("Asia/Manila") }
    private val prefs by lazy { getSharedPreferences("nextgen_prefs", MODE_PRIVATE) }

    // Keep current verification state in-memory
    private var isUserVerified: Boolean = false

    private fun fmtDateOnly(d: Date): String =
        SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).apply { timeZone = tzManila }.format(d)

    private fun fmtTimeOnly(d: Date): String =
        SimpleDateFormat("h:mm a", Locale.getDefault()).apply { timeZone = tzManila }.format(d)

    private fun isToday(date: Date): Boolean {
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).apply { timeZone = tzManila }
        val today = Calendar.getInstance(tzManila).time
        return fmt.format(today) == fmt.format(date)
    }

    private fun isTomorrow(date: Date): Boolean {
        val cal = Calendar.getInstance(tzManila)
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).apply { timeZone = tzManila }
        return fmt.format(cal.time) == fmt.format(date)
    }

    private val REMINDER_TAG = "REMINDER_CARD"

    override fun onResume() {
        super.onResume()
        val userProfile = findViewById<ImageView>(R.id.profile)
        AvatarLoader.bind(this, userProfile)

        Firebase.auth.currentUser?.uid?.let { uid ->
            refreshVerificationState(uid, findViewById(R.id.bottom_navigation), showGreetingIfNewlyVerified = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_dashboard)

        val root = findViewById<View>(R.id.main)
        val scroll = findViewById<android.widget.ScrollView>(R.id.sectionOne)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.setPadding(bars.left, bars.top, bars.right, 0)
            val desiredBottom = bars.bottom
            if (scroll.paddingBottom != desiredBottom) {
                scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight, desiredBottom)
            }
            insets
        }

        val noTipsText = findViewById<TextView>(R.id.noTipsText)
        val nextChatContainer = findViewById<LinearLayout>(R.id.nextChatContainer)
        nextChatContainer.setOnClickListener {
            if (Settings.canDrawOverlays(this)) {
                startService(Intent(this, ChatHeadService::class.java))
            } else {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        }

        val bottomNavigationView = findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNavigationView.selectedItemId = R.id.nav_dashboard

        // Block user to other sections when unverified
        bottomNavigationView.setOnItemSelectedListener { item ->
            if (item.itemId != R.id.nav_dashboard && !isUserVerified) {
                showNotVerifiedDialog()
                bottomNavigationView.selectedItemId = R.id.nav_dashboard
                return@setOnItemSelectedListener true
            }

            when (item.itemId) {
                R.id.nav_dashboard -> true
                R.id.nav_medication -> { startActivity(Intent(this, MedicationActivity::class.java)); overridePendingTransition(0, 0); true }
                R.id.nav_healthFacilities -> { startActivity(Intent(this, HealthFacilitiesActivity::class.java)); overridePendingTransition(0, 0); true }
                R.id.nav_forum -> { startActivity(Intent(this, ForumActivity::class.java)); overridePendingTransition(0, 0); true }
                else -> false
            }
        }

        applyVerificationToBottomNav(bottomNavigationView, isVerified = false)

        val db = Firebase.firestore
        val currentUser = Firebase.auth.currentUser ?: return
        val inflater = layoutInflater
        maybePromptCompleteProfile(currentUser.uid)

        refreshVerificationState(currentUser.uid, bottomNavigationView, showGreetingIfNewlyVerified = true)

        val tipsWrapper = findViewById<LinearLayout>(R.id.tipsWrapper)

        db.collection("NextGen").document(currentUser.uid).get()
            .addOnSuccessListener { userSnapshot ->
                tipsWrapper.removeAllViews()
                if (!userSnapshot.exists()) { noTipsText.visibility = View.VISIBLE; return@addOnSuccessListener }

                val user = userSnapshot.toObject(UsersTb::class.java)
                    ?: run { noTipsText.visibility = View.VISIBLE; return@addOnSuccessListener }

                val categoryId = user.categoryId
                val tipsCol = db.collection("TipsAndGuides")
                val now = Date()

                fun bindResults(docs: List<com.google.firebase.firestore.DocumentSnapshot>) {
                    val items = docs
                        .filter { it.getTimestamp("expiryDate")?.toDate()?.after(now) == true }
                        .mapNotNull { d ->
                            val title = d.getString("title") ?: return@mapNotNull null
                            val description = d.getString("description") ?: ""
                            val mediaUrl = d.getString("mediaUrl")
                            val ts = d.getTimestamp("timestamp")?.toDate()?.time ?: 0L
                            data class UiTip(val title: String, val description: String, val mediaUrl: String?, val ts: Long)
                            (UiTip(title, description, mediaUrl, ts) to d.id)
                        }
                        .sortedByDescending { (tip, _) -> tip.ts }
                        .take(3)

                    if (items.isEmpty()) { noTipsText.visibility = View.VISIBLE; return }
                    noTipsText.visibility = View.GONE

                    for ((tip, tipId) in items) {
                        val itemView = layoutInflater.inflate(R.layout.item_tip, tipsWrapper, false)
                        val imageView = itemView.findViewById<ImageView>(R.id.tipImage)
                        val titleView = itemView.findViewById<TextView>(R.id.tipTitle)
                        val descView = itemView.findViewById<TextView>(R.id.tipDescription)

                        titleView.text = tip.title
                        descView.text = tip.description
                        if (!tip.mediaUrl.isNullOrEmpty()) Glide.with(this).load(tip.mediaUrl).into(imageView)
                        else imageView.setImageDrawable(null)

                        itemView.setOnClickListener {
                            startActivity(Intent(this, TipsAndGuidesActivity::class.java).putExtra("TIP_ID", tipId))
                        }
                        tipsWrapper.addView(itemView)
                    }
                }

                tipsCol.whereEqualTo("categoryId", categoryId).get()
                    .addOnSuccessListener { snap1 ->
                        if (!snap1.isEmpty) { bindResults(snap1.documents); return@addOnSuccessListener }
                        val catRef = db.collection("Categories").document(categoryId)
                        tipsCol.whereEqualTo("category", catRef).get()
                            .addOnSuccessListener { snap2 ->
                                if (!snap2.isEmpty) { bindResults(snap2.documents); return@addOnSuccessListener }
                                tipsCol.whereEqualTo("category", "/Categories/$categoryId").get()
                                    .addOnSuccessListener { snap3 -> bindResults(snap3.documents) }
                                    .addOnFailureListener { e -> Log.e("TIPS", "Load tips (string path) failed", e); noTipsText.visibility = View.VISIBLE }
                            }
                            .addOnFailureListener { e -> Log.e("TIPS", "Load tips (doc ref) failed", e); noTipsText.visibility = View.VISIBLE }
                    }
                    .addOnFailureListener { e -> Log.e("TIPS", "Load tips (categoryId) failed", e); noTipsText.visibility = View.VISIBLE }
            }

        val remindersCard = findViewById<LinearLayout>(R.id.reminders)
        val noReminderText = findViewById<TextView>(R.id.noRemindersText)

        fun clearDynamicReminderRows() {
            val toRemove = mutableListOf<View>()
            for (i in 0 until remindersCard.childCount) {
                val child = remindersCard.getChildAt(i)
                if (REMINDER_TAG == child.tag) toRemove.add(child)
            }
            toRemove.forEach { remindersCard.removeView(it) }
        }

        clearDynamicReminderRows()
        var addedCount = 0

        db.collection("Medications")
            .document(currentUser.uid)
            .collection("Medications")
            // Do NOT filter on isAsNeeded; some docs may not have that field anymore.
            .orderBy("nextReminderAt", Query.Direction.ASCENDING)
            .limit(5) // fetch a few, then pick the first eligible in code
            .get()
            .addOnSuccessListener { meds ->
                val candidate = meds.documents
                    .firstOrNull { d ->
                        // treat missing isAsNeeded as false
                        val isAsNeeded = when (val v = d.get("isAsNeeded")) {
                            is Boolean -> v
                            is String -> v.equals("true", ignoreCase = true)
                            else -> false
                        }
                        !isAsNeeded
                    }

                if (candidate != null) {
                    val doc = candidate
                    val name = doc.getString("name") ?: "Medication"

                    val nextAt = doc.getTimestamp("nextReminderAt")?.toDate()
                    val startDate = doc.getString("startDate")
                    val startTime = doc.getString("startTime")

                    val label: String
                    val timeText: String

                    if (nextAt != null) {
                        label = when {
                            isToday(nextAt) -> "Today"
                            isTomorrow(nextAt) -> "Tomorrow"
                            else -> fmtDateOnly(nextAt)
                        }
                        timeText = fmtTimeOnly(nextAt)
                    } else {
                        // fallback to string fields if timestamp missing
                        val parsed = try {
                            SimpleDateFormat("yyyy-MMM-dd hh:mm a", Locale.getDefault()).apply {
                                timeZone = tzManila
                            }.parse("${startDate ?: ""} ${startTime ?: ""}")
                        } catch (_: Exception) { null }

                        label = parsed?.let {
                            when {
                                isToday(it) -> "Today"
                                isTomorrow(it) -> "Tomorrow"
                                else -> startDate ?: "--"
                            }
                        } ?: (startDate ?: "--")

                        timeText = startTime ?: "--"
                    }

                    val v = inflater.inflate(R.layout.item_dashboard_reminder, remindersCard, false)
                    v.tag = REMINDER_TAG
                    v.findViewById<ImageView>(R.id.reminderLabel).setImageResource(R.drawable.pill_reminder)
                    v.findViewById<TextView>(R.id.reminderTitle).text = name
                    v.findViewById<TextView>(R.id.reminderSubText1).text = "Scheduled: $label"
                    v.findViewById<TextView>(R.id.reminderSubText2).text = "Time: $timeText"
                    v.findViewById<ImageView>(R.id.reminderDetailsBt).setOnClickListener {
                        startActivity(Intent(this, MedicationActivity::class.java))
                    }
                    remindersCard.addView(v)
                    addedCount++
                    noReminderText.visibility = View.GONE
                }
            }
            .addOnFailureListener { e ->
                Log.e("DASH", "Load medications failed", e)
                Toast.makeText(this, "Failed to load medications", Toast.LENGTH_SHORT).show()
            }

        Firebase.firestore.collection("Appointments")
            .whereEqualTo("userId", currentUser.uid)
            .get()
            .addOnSuccessListener { qs ->
                val now = Date()
                val next = qs.documents
                    .mapNotNull { d -> AppointmentParser.parse(d)?.let { it to d } }
                    .filter { it.first.after(now) }
                    .minByOrNull { it.first }

                if (next != null) {
                    val (whenAt, d) = next
                    val title = d.getString("details") ?: "Appointment"

                    val v = layoutInflater.inflate(R.layout.item_dashboard_reminder, remindersCard, false)
                    v.tag = REMINDER_TAG
                    v.findViewById<ImageView>(R.id.reminderLabel).setImageResource(R.drawable.calendar_icon)
                    v.findViewById<TextView>(R.id.reminderTitle).text = title
                    v.findViewById<TextView>(R.id.reminderSubText1).text = "Scheduled: ${fmtDateOnly(whenAt)}"
                    v.findViewById<TextView>(R.id.reminderSubText2).text = "Time: ${fmtTimeOnly(whenAt)}"
                    v.findViewById<ImageView>(R.id.reminderDetailsBt).setOnClickListener {
                        startActivity(Intent(this, HealthFacilitiesActivity::class.java))
                    }
                    remindersCard.addView(v)
                    addedCount++
                    noReminderText.visibility = View.GONE
                }

                if (addedCount == 0) {
                    noReminderText.visibility = View.VISIBLE
                }
            }
            .addOnFailureListener {
                if (addedCount == 0) noReminderText.visibility = View.VISIBLE
            }

        FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
            CalendarSyncManager.start(this, uid)
        }

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2001)
            }
        }
        ensureFcmReady()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
            CalendarSyncManager.onRequestPermissionsResult(this, uid, requestCode, grantResults)
        }
    }

    private fun maybePromptCompleteProfile(uid: String) {
        val key = "profile_prompt_shown_$uid"
        if (prefs.getBoolean(key, false)) return

        Firebase.firestore.collection("NextGen").document(uid).get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) return@addOnSuccessListener

                val address = doc.getString("address")
                val profilePicUrl = doc.getString("profilePicUrl")
                val validIdUrl = doc.getString("validIdUrl")

                val incomplete = address.isNullOrBlank() || profilePicUrl.isNullOrBlank() || validIdUrl.isNullOrBlank()
                if (!incomplete) {
                    prefs.edit().putBoolean(key, true).apply()
                    return@addOnSuccessListener
                }

                AlertDialog.Builder(this)
                    .setTitle("Complete your profile")
                    .setMessage(
                        "To get the best experience, please complete your profile:\n\n" +
                                "• Upload a profile picture\n" +
                                "• Upload a valid ID for verification\n" +
                                "• Add your address"
                    )
                    .setPositiveButton("Yes, complete now") { _, _ ->
                        prefs.edit().putBoolean(key, true).apply()
                        startActivity(Intent(this, UserProfileActivity::class.java))
                    }
                    .setNegativeButton("Later") { _, _ ->
                        prefs.edit().putBoolean(key, true).apply()
                    }
                    .setCancelable(false)
                    .show()
            }
    }


    private fun applyVerificationToBottomNav(bottomNav: BottomNavigationView, isVerified: Boolean) {
        bottomNav.menu.findItem(R.id.nav_medication).isEnabled = isVerified
        bottomNav.menu.findItem(R.id.nav_healthFacilities).isEnabled = isVerified
        bottomNav.menu.findItem(R.id.nav_forum).isEnabled = isVerified
    }

    private fun showNotVerifiedDialog() {
        AlertDialog.Builder(this)
            .setTitle("Account not verified")
            .setMessage(
                "You can browse the dashboard, but other sections are locked " +
                        "until your account is verified. Upload a valid ID in your profile to proceed."
            )
            .setPositiveButton("OK", null)
            .setNegativeButton("Go to Profile") { _, _ ->
                startActivity(Intent(this, UserProfileActivity::class.java))
            }
            .show()
    }

    private fun showNewlyVerifiedGreeting(username: String?) {
        val name = if (!username.isNullOrBlank()) "Hi $username," else "Great news!"
        AlertDialog.Builder(this)
            .setTitle("You're verified! 🎉")
            .setMessage("$name your account has been verified. You now have full access to NextGen.")
            .setPositiveButton("Awesome") { d, _ -> d.dismiss() }
            .show()
    }

    private fun showVerificationRequiredDialog() {
        AlertDialog.Builder(this)
            .setTitle("Verification required")
            .setMessage(
                "You must upload a valid ID for verification to continue using NextGen. " +
                        "Tap OK to go to your profile and upload your ID."
            )
            .setCancelable(false)
            .setPositiveButton("OK") { _, _ ->
                startActivity(Intent(this, UserProfileActivity::class.java))
                finish()
            }
            .show()
    }

    private fun verificationStartKey(uid: String) = "ver_timer_start_$uid"

    private fun refreshVerificationState(
        uid: String,
        bottomNav: BottomNavigationView,
        showGreetingIfNewlyVerified: Boolean
    ) {
        val statusKey = "last_ver_status_$uid"
        val startKey = verificationStartKey(uid)
        val DAY_MS = 24L * 60L * 60L * 1000L

        Firebase.firestore.collection("NextGen").document(uid).get()
            .addOnSuccessListener { doc ->
                val status = doc.getString("verificationStatus")?.lowercase(Locale.ROOT) ?: "unverified"
                val username = doc.getString("username")

                val was = prefs.getString(statusKey, "unknown")
                isUserVerified = status == "verified"

                applyVerificationToBottomNav(bottomNav, isUserVerified)

                if (showGreetingIfNewlyVerified && isUserVerified && was != "verified") {
                    showNewlyVerifiedGreeting(username)
                }

                // 24 hours for users to verify
                when (status) {
                    "verified" -> {
                        prefs.edit().remove(startKey).apply()
                    }
                    "pending" -> {
                        prefs.edit().remove(startKey).apply()
                    }
                    else -> {
                        val now = System.currentTimeMillis()
                        val started = prefs.getLong(startKey, 0L)
                        if (started == 0L) {
                            prefs.edit().putLong(startKey, now).apply()
                        }
                        val base = if (started == 0L) now else started
                        val expired = now - base >= DAY_MS
                        if (expired) {
                            showVerificationRequiredDialog()
                            applyVerificationToBottomNav(bottomNav, isVerified = false)
                            return@addOnSuccessListener
                        }
                    }
                }

                prefs.edit().putString(statusKey, if (isUserVerified) "verified" else status).apply()
            }
            .addOnFailureListener { e ->
                Log.w("DASH", "Failed to read verificationStatus", e)
                // Fail safe: keep conservative (locked) state for other tabs.
                isUserVerified = false
                applyVerificationToBottomNav(bottomNav, isUserVerified)
            }
    }
}
