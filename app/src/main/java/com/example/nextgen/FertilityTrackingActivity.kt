package com.example.nextgen

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.Timestamp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.ktx.Firebase
import java.util.*

class FertilityTrackingActivity : AppCompatActivity() {

    // Period Symptoms
    val PERIOD_SYMPTOMS = listOf(
        "Abdominal Cramps", "Bloating", "Fatigue", "Mood Swings",
        "Headaches or Migraines", "Lower Back Pain", "Food Cravings", "Digestive Changes"
    )
    // Ovulation Symptoms
    val OVULATION_SYMPTOMS = listOf(
        "Abdominal Cramps", "Light Spotting", "Increased Cervical Mucus",
        "Breast Tenderness", "Mood Swings", "Increased Sex Drive", "Heightened Senses",
        "Bloating", "Mild Cramping", "Increased Energy"
    )
    val SYMPTOM_ICONS = mapOf(
        "Abdominal Cramps" to R.drawable.abdominal_cramps,
        "Bloating" to R.drawable.bloating,
        "Fatigue" to R.drawable.fatigue,
        "Mood Swings" to R.drawable.mood_swings,
        "Headaches or Migraines" to R.drawable.headaches_or_migraines,
        "Lower Back Pain" to R.drawable.lower_back_pain,
        "Food Cravings" to R.drawable.food_cravings,
        "Digestive Changes" to R.drawable.digestive_changes,
        "Light Spotting" to R.drawable.light_spotting,
        "Increased Cervical Mucus" to R.drawable.increased_cervical_mucus,
        "Breast Tenderness" to R.drawable.breast_tenderness,
        "Increased Sex Drive" to R.drawable.increased_sex_drive,
        "Heightened Senses" to R.drawable.heightened_senses,
        "Mild Cramping" to R.drawable.milde_cramping,
        "Increased Energy" to R.drawable.increased_energy
    )

    lateinit var interFont: Typeface
    lateinit var interExtraBold: Typeface

    override fun onResume() {
        super.onResume()
        val userProfile = findViewById<ImageView>(R.id.profile)
        AvatarLoader.bind(this, userProfile)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_fertility_tracking)
        val mainLayout = findViewById<LinearLayout>(R.id.mainLayout)
        interFont = ResourcesCompat.getFont(this, R.font.inter) ?: Typeface.DEFAULT
        interExtraBold = ResourcesCompat.getFont(this, R.font.inter_extrabold) ?: interFont

        // Back button
        val backBt = findViewById<ImageView>(R.id.back_btn)
        backBt.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        val userId = Firebase.auth.currentUser?.uid ?: return
        val prefs = getSharedPreferences("fertility_tracking_prefs", Context.MODE_PRIVATE)

        FirebaseFirestore.getInstance().collection("NextGen").document(userId).get().addOnSuccessListener { doc ->
            val userSex = doc.getString("sex") ?: ""
            if (userSex.equals("male", ignoreCase = true)) {
                loadTrackingData(userId) { tracking ->
                    val alreadyConfirmed = prefs.getBoolean("fertility_partner_confirmed_$userId", false)
                    if (tracking != null || alreadyConfirmed) {
                        loadTrackingView(userId, mainLayout)
                    } else {
                        AlertDialog.Builder(this)
                            .setTitle("Fertility Tracking")
                            .setMessage("Are you tracking fertility for your partner?")
                            .setPositiveButton("Yes") { _, _ ->
                                prefs.edit().putBoolean("fertility_partner_confirmed_$userId", true).apply()
                                loadTrackingView(userId, mainLayout)
                            }
                            .setNegativeButton("No") { _, _ -> finish() }
                            .setCancelable(false)
                            .show()
                    }
                }
            } else {
                loadTrackingView(userId, mainLayout)
            }
        }

        val bottomNavigationView = findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNavigationView.selectedItemId = R.id.nav_medication
        bottomNavigationView.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_dashboard -> startActivity(Intent(this, DashboardActivity::class.java))
                R.id.nav_medication -> startActivity(Intent(this, MedicationActivity::class.java))
                R.id.nav_healthFacilities -> startActivity(Intent(this, HealthFacilitiesActivity::class.java))
                R.id.nav_forum -> startActivity(Intent(this, ForumActivity::class.java))
            }
            true
        }
    }

    private fun loadTrackingView(userId: String, mainLayout: LinearLayout) {
        loadTrackingData(userId) { tracking ->
            val today = Calendar.getInstance()
            val startMillis = tracking?.periodStart
            val cycleLength = tracking?.cycleLength ?: 28
            val periodLength = tracking?.periodLength ?: 5

            if (startMillis == null) {
                showCalendarDialog(this, today, cycleLength, periodLength, userId) {
                    loadTrackingView(userId, mainLayout)
                }
                return@loadTrackingData
            }

            mainLayout.removeAllViews()
            val periodStart = Calendar.getInstance().apply { timeInMillis = startMillis }
            val periodEnd = Calendar.getInstance().apply {
                timeInMillis = periodStart.timeInMillis
                add(Calendar.DAY_OF_YEAR, periodLength - 1)
            }
            val ovulationDay = Calendar.getInstance().apply {
                timeInMillis = periodStart.timeInMillis
                add(Calendar.DAY_OF_YEAR, cycleLength / 2)
            }
            val ovulationStart = Calendar.getInstance().apply {
                timeInMillis = ovulationDay.timeInMillis
                add(Calendar.DAY_OF_YEAR, -2)
            }
            val ovulationEnd = Calendar.getInstance().apply {
                timeInMillis = ovulationDay.timeInMillis
                add(Calendar.DAY_OF_YEAR, 2)
            }
            val nextPeriodStart = Calendar.getInstance().apply {
                timeInMillis = periodStart.timeInMillis
                add(Calendar.DAY_OF_YEAR, cycleLength)
            }

            val inPeriodNow = inPeriod(today, periodStart, periodLength)
            val inOvulationNow = inOvulation(today, ovulationStart, ovulationEnd)
            val ovulDays = daysBetween(today, ovulationStart)
            val periodDays = daysBetween(today, nextPeriodStart)

            val header = TextView(this)
            header.gravity = Gravity.CENTER
            header.textSize = 26f
            header.typeface = interExtraBold
            header.setPadding(0, 30, 0, 0)
            when {
                inPeriodNow -> header.text = "Day ${daysBetween(periodStart, today) + 1}\nPeriod"
                inOvulationNow -> header.text = "Day ${daysBetween(ovulationStart, today) + 1}\nOvulation"
                today.before(ovulationStart) -> header.text = "Predicted Ovulation in\n$ovulDays Day${if (ovulDays == 1) "" else "s"}"
                today.before(nextPeriodStart) -> header.text = "Predicted Period in\n$periodDays Day${if (periodDays == 1) "" else "s"}"
                else -> header.text = "Fertility Tracking"
            }
            mainLayout.addView(header)

            val weekDays = listOf("S", "M", "T", "W", "T", "F", "S")
            val daysRow = LinearLayout(this)
            daysRow.orientation = LinearLayout.HORIZONTAL
            daysRow.gravity = Gravity.CENTER
            daysRow.setPadding(0, 20, 0, 0)
            val firstDay = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -today.get(Calendar.DAY_OF_WEEK) + 1) }
            for (i in 0..6) {
                val thisDay = Calendar.getInstance()
                thisDay.timeInMillis = firstDay.timeInMillis
                thisDay.add(Calendar.DAY_OF_MONTH, i)
                val date = thisDay.get(Calendar.DAY_OF_MONTH)

                val dayCol = LinearLayout(this)
                dayCol.orientation = LinearLayout.VERTICAL
                dayCol.gravity = Gravity.CENTER
                dayCol.setPadding(10, 0, 10, 0)

                val dow = TextView(this)
                dow.text = weekDays[i]
                dow.setTextColor(Color.BLACK)
                dow.textSize = 14f
                dow.typeface = interFont
                dayCol.addView(dow)

                val dayNum = TextView(this)
                dayNum.text = date.toString()
                dayNum.textSize = 18f
                dayNum.setPadding(8, 4, 8, 4)
                dayNum.typeface = interFont

                when {
                    isSameDay(thisDay, today) && inPeriod(thisDay, periodStart, periodLength) -> {
                        dayNum.background = getCircleDrawable("#FF8098", solid = true)
                        dayNum.setTextColor(Color.WHITE)
                    }
                    inPeriod(thisDay, periodStart, periodLength) -> {
                        dayNum.background = getCircleDrawable("#FF8098", solid = false)
                        dayNum.setTextColor(Color.parseColor("#FF8098"))
                    }
                    isSameDay(thisDay, today) && inOvulation(thisDay, ovulationStart, ovulationEnd) -> {
                        dayNum.background = getCircleDrawable("#0F96FC", solid = true)
                        dayNum.setTextColor(Color.WHITE)
                    }
                    inOvulation(thisDay, ovulationStart, ovulationEnd) -> {
                        dayNum.background = getCircleDrawable("#0F96FC", solid = false)
                        dayNum.setTextColor(Color.parseColor("#0F96FC"))
                    }
                    isSameDay(thisDay, nextPeriodStart) -> {
                        dayNum.background = getCircleDrawable("#FF8098", solid = false)
                        dayNum.setTextColor(Color.parseColor("#FF8098"))
                    }
                    else -> {
                        dayNum.setTextColor(Color.BLACK)
                    }
                }
                dayCol.addView(dayNum)
                daysRow.addView(dayCol)
            }
            mainLayout.addView(daysRow)

            val editBtn = TextView(this)
            editBtn.text = "EDIT PERIOD DATES"
            editBtn.typeface = interFont
            editBtn.textSize = 14f
            editBtn.setTextColor(Color.parseColor("#FF8098"))
            editBtn.gravity = Gravity.CENTER

            val editBtnParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            editBtnParams.gravity = Gravity.CENTER_HORIZONTAL
            editBtnParams.setMargins(0, 24, 0, 24) // 24px top and bottom margin
            editBtn.layoutParams = editBtnParams
            editBtn.setOnClickListener {
                showCalendarDialog(this, periodStart, cycleLength, periodLength, userId) {
                    loadTrackingView(userId, mainLayout)
                }
            }
            mainLayout.addView(editBtn)

            // Symptoms section
            val symptomsTitle = TextView(this)
            symptomsTitle.text = "Log Symptoms"
            symptomsTitle.setTextColor(Color.BLACK)
            symptomsTitle.setPadding(0, 20, 0, 10)
            symptomsTitle.textSize = 19f
            symptomsTitle.typeface = interFont
            mainLayout.addView(symptomsTitle)

            val symptomsList = when {
                inPeriodNow -> PERIOD_SYMPTOMS
                inOvulationNow -> OVULATION_SYMPTOMS
                else -> emptyList()
            }
            val todayLog = tracking?.symptoms?.find { isSameDay(it.date, Timestamp.now()) }?.symptoms?.toMutableList() ?: mutableListOf()

            symptomsList.forEach { symptom ->
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.setPadding(0, 12, 0, 12)
                row.gravity = Gravity.CENTER_VERTICAL

                val icon = ImageView(this)
                icon.setImageResource(SYMPTOM_ICONS[symptom] ?: R.drawable.placeholder_image)
                icon.layoutParams = LinearLayout.LayoutParams(70, 70)
                row.addView(icon)

                val label = TextView(this)
                label.text = symptom
                label.textSize = 17f
                label.setPadding(24, 0, 0, 0)
                label.typeface = interFont

                val isSelected = todayLog.contains(symptom)
                if (isSelected) {
                    label.setTextColor(
                        when {
                            inPeriodNow -> Color.parseColor("#FF8098")
                            inOvulationNow -> Color.parseColor("#0F96FC")
                            else -> Color.parseColor("#6366F1")
                        }
                    )
                } else {
                    label.setTextColor(Color.BLACK)
                }
                row.addView(label)

                row.setOnClickListener {
                    val newSymptoms = todayLog.toMutableList()
                    if (isSelected) {
                        newSymptoms.remove(symptom)
                    } else {
                        newSymptoms.add(symptom)
                    }
                    updateSymptoms(userId, newSymptoms) { loadTrackingView(userId, mainLayout) }
                }
                mainLayout.addView(row)
            }
        }
    }

    // Database
    fun loadTrackingData(userId: String, callback: (FertilityTracking?) -> Unit) {
        FirebaseFirestore.getInstance().collection("FertilityTracking").document(userId)
            .get().addOnSuccessListener { doc ->
                callback(doc.toObject(FertilityTracking::class.java))
            }
    }

    fun updateSymptoms(userId: String, todaySymptoms: List<String>, onDone: () -> Unit) {
        val db = FirebaseFirestore.getInstance()
        val docRef = db.collection("FertilityTracking").document(userId)
        val todayDate = Timestamp.now()
        docRef.get().addOnSuccessListener { snap ->
            val tracking = snap.toObject(FertilityTracking::class.java)
            val logs = tracking?.symptoms?.toMutableList() ?: mutableListOf()
            logs.removeAll { isSameDay(it.date, todayDate) }
            if (todaySymptoms.isNotEmpty()) {
                logs.add(SymptomLog(todayDate, todaySymptoms))
            }
            docRef.update("symptoms", logs).addOnCompleteListener { onDone() }
        }
    }

    // UI Dates
    fun getCircleDrawable(colorHex: String, solid: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setStroke(4, Color.parseColor(colorHex))
            if (solid) setColor(Color.parseColor(colorHex))
            else setColor(Color.TRANSPARENT)
        }
    }
    fun isSameDay(ts: Timestamp?, now: Timestamp): Boolean {
        if (ts == null) return false
        val c1 = Calendar.getInstance().apply { time = ts.toDate() }
        val c2 = Calendar.getInstance().apply { time = now.toDate() }
        return isSameDay(c1, c2)
    }
    fun isSameDay(c1: Calendar, c2: Calendar): Boolean {
        return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR)
                && c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
    }
    fun inPeriod(date: Calendar, periodStart: Calendar, periodLength: Int): Boolean {
        val start = periodStart.clone() as Calendar
        for (i in 0 until periodLength) {
            if (isSameDay(date, start)) return true
            start.add(Calendar.DAY_OF_YEAR, 1)
        }
        return false
    }
    fun inOvulation(date: Calendar, ovulationStart: Calendar, ovulationEnd: Calendar): Boolean {
        return !date.before(ovulationStart) && !date.after(ovulationEnd)
    }
    fun daysBetween(c1: Calendar, c2: Calendar): Int {
        val d1 = Calendar.getInstance().apply { timeInMillis = c1.timeInMillis; setMidnight() }
        val d2 = Calendar.getInstance().apply { timeInMillis = c2.timeInMillis; setMidnight() }
        return ((d2.timeInMillis - d1.timeInMillis) / (24 * 60 * 60 * 1000)).toInt()
    }
    fun Calendar.setMidnight() { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }

    fun showCalendarDialog(
        context: Context, defaultStart: Calendar, cycleLength: Int, periodLength: Int,
        userId: String, onComplete: () -> Unit
    ) {
        val picker = DatePicker(context)
        picker.init(defaultStart.get(Calendar.YEAR), defaultStart.get(Calendar.MONTH), defaultStart.get(Calendar.DAY_OF_MONTH), null)
        val dialog = AlertDialog.Builder(context)
            .setTitle("Set Start of Period Date")
            .setView(picker)
            .setPositiveButton("Set") { _, _ ->
                val picked = Calendar.getInstance().apply {
                    set(picker.year, picker.month, picker.dayOfMonth, 0, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val db = FirebaseFirestore.getInstance()
                db.collection("FertilityTracking").document(userId)
                    .set(FertilityTracking(
                        periodStart = picked.timeInMillis,
                        cycleLength = cycleLength,
                        periodLength = periodLength
                    )).addOnCompleteListener { onComplete() }
            }
            .setNegativeButton("Cancel") { _, _ -> onComplete() }
            .setCancelable(false)
            .create()
        dialog.show()
    }
}
