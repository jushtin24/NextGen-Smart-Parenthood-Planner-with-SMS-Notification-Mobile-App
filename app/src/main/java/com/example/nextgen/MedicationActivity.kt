package com.example.nextgen

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.*

class MedicationActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val dateFormat = SimpleDateFormat("yyyy-MMM-dd", Locale.getDefault())
    private val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())
    private val dateTimeFormat = SimpleDateFormat("yyyy-MMM-dd hh:mm a", Locale.getDefault())

    //For Profile Image
    override fun onResume() {
        super.onResume()
        val userProfile = findViewById<ImageView>(R.id.profile)
        AvatarLoader.bind(this, userProfile) // placeholder handled automatically
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_medication)

        val root = findViewById<View>(R.id.main)
        val scroll = findViewById<android.widget.ScrollView>(R.id.sectionOne)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.setPadding(bars.left, bars.top, bars.right, 0)

            val pb = scroll.paddingBottom
            val desiredBottom = bars.bottom
            if (pb != desiredBottom) {
                scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight, desiredBottom)
            }
            insets
        }

        val fertilityTracking = findViewById<LinearLayout>(R.id.fertilityTracking)
        fertilityTracking.setOnClickListener {
            startActivity(Intent(this, FertilityTrackingActivity::class.java))
        }

        val userId = auth.currentUser?.uid ?: return

        // Hide fertility tracking for male users
        db.collection("NextGen").document(userId).get()
            .addOnSuccessListener { snap ->
                val sex = snap.getString("sex")?.lowercase(Locale.ROOT)
                fertilityTracking.visibility = if (sex == "male") View.GONE else View.VISIBLE
            }
            .addOnFailureListener {
                fertilityTracking.visibility = View.VISIBLE
            }

        val logContainer = findViewById<LinearLayout>(R.id.logContainer)

        // These exist in XML but “As Needed” feature is removed — just hide them.
        findViewById<LinearLayout>(R.id.asNeededContainer)?.visibility = View.GONE
        findViewById<TextView>(R.id.noMedsTextasNeeded)?.visibility = View.GONE

        val noMedsText = findViewById<TextView>(R.id.noMedsText)

        val frequencySelector = findViewById<MaterialAutoCompleteTextView>(R.id.frequencySelector)
        val timeInput = findViewById<EditText>(R.id.startTime)
        val startDateInput = findViewById<EditText>(R.id.startDate)
        val endDateInput = findViewById<EditText>(R.id.endDate)
        val nameInput = findViewById<EditText>(R.id.nameOfMedicationTxt)
        val calendar = Calendar.getInstance()

        // Removed "As Needed"
        val dropdownItems = listOf("Once a Day", "Twice a Day", "Thrice a Day")
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, dropdownItems)
        frequencySelector.setAdapter(adapter)

        // No As Needed toggle logic anymore — all fields always enabled
        timeInput.setOnClickListener {
            TimePickerDialog(this, { _, hour, minute ->
                calendar.set(Calendar.HOUR_OF_DAY, hour)
                calendar.set(Calendar.MINUTE, minute)
                timeInput.setText(timeFormat.format(calendar.time))
            }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), false).show()
        }

        startDateInput.setOnClickListener {
            DatePickerDialog(this, { _, year, month, day ->
                calendar.set(year, month, day)
                startDateInput.setText(dateFormat.format(calendar.time))
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
        }

        endDateInput.setOnClickListener {
            DatePickerDialog(this, { _, year, month, day ->
                calendar.set(year, month, day)
                endDateInput.setText(dateFormat.format(calendar.time))
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
        }

        // Load meds
        db.collection("Medications").document(userId).collection("Medications")
            .get().addOnSuccessListener { documents ->
                var hasMeds = false

                for (doc in documents) {
                    val data = doc.data

                    // Skip any legacy "as needed" docs if they exist
                    if (data["isAsNeeded"] == true) continue

                    val docId = doc.id
                    val name = data["name"] as? String ?: continue
                    val frequency = data["frequency"] as? String ?: "Once a Day"
                    val startTime = data["startTime"] as? String ?: "--:--"
                    val startDate = data["startDate"] as? String ?: "--"
                    val endDate = data["endDate"] as? String ?: ""
                    val lastLogged = data["lastLogged"] as? String ?: ""
                    val addedBy = (data["addedBy"] as? String)?.lowercase(Locale.ROOT) ?: "user" // default to user for legacy

                    hasMeds = true
                    val view = LayoutInflater.from(this).inflate(R.layout.item_medication_log, logContainer, false)
                    view.findViewById<TextView>(R.id.pillReminderName).text = name
                    val reminderTime = view.findViewById<TextView>(R.id.reminderTimeOfIntake)
                    val reminderDate = view.findViewById<TextView>(R.id.reminderDateOfIntake)

                    // Show current scheduled intake (initially from startDate/startTime)
                    reminderTime.text = "Time: $startTime"
                    reminderDate.text = "Date: $startDate"

                    view.findViewById<ImageView>(R.id.check_bt).setOnClickListener {
                        // Compute the next intake time from the last logged
                        val nextDateTime = getNextIntakeTime(
                            frequency = frequency,
                            startDate = startDate,
                            startTime = startTime,
                            endDate = endDate,
                            lastLogged = lastLogged
                        )

                        if (nextDateTime == null) {
                            // Medication completed then delete medication (system-managed deletion is allowed)
                            db.collection("Medications").document(userId)
                                .collection("Medications").document(docId)
                                .delete()
                                .addOnSuccessListener {
                                    showSuccessDialog("You've completed '$name'. It has been removed.")
                                    logContainer.removeView(view)
                                    if (logContainer.childCount == 0) noMedsText.visibility = View.VISIBLE
                                }
                                .addOnFailureListener {
                                    Toast.makeText(this, "Failed to remove '$name'", Toast.LENGTH_SHORT).show()
                                }
                        } else {
                            val newTimeStr = dateTimeFormat.format(nextDateTime)
                            db.collection("Medications").document(userId)
                                .collection("Medications").document(docId)
                                .update("lastLogged", newTimeStr)
                                .addOnSuccessListener {
                                    val today = Calendar.getInstance()
                                    val tomorrow = Calendar.getInstance().apply { add(Calendar.DATE, 1) }

                                    val dateLabel = when {
                                        isSameDay(today, nextDateTime) -> "Today"
                                        isSameDay(tomorrow, nextDateTime) -> "Tomorrow"
                                        else -> dateFormat.format(nextDateTime)
                                    }

                                    reminderTime.text = "Time: ${timeFormat.format(nextDateTime)}"
                                    reminderDate.text = "Date: $dateLabel"
                                    showSuccessDialog("Next intake for '$name' is $dateLabel at ${timeFormat.format(nextDateTime)}")
                                }
                        }
                    }

                    // Delete button rules:
                    // - If addedBy == "user" -> visible (can delete)
                    // - If addedBy == "professional" -> hidden (cannot delete)
                    val deleteBtn = view.findViewById<ImageView>(R.id.deleteBt)
                    if (addedBy == "professional") {
                        deleteBtn.visibility = View.GONE
                    } else {
                        deleteBtn.visibility = View.VISIBLE
                        deleteBtn.setOnClickListener {
                            showDeleteConfirmation(userId, docId)
                        }
                    }

                    logContainer.addView(view)
                }

                noMedsText.visibility = if (hasMeds) View.GONE else View.VISIBLE
            }

        // Add Medication
        findViewById<ImageView>(R.id.addBt).setOnClickListener {
            val name = nameInput.text.toString().trim()
            val frequency = frequencySelector.text.toString()
            val time = timeInput.text.toString()
            val start = startDateInput.text.toString()
            val end = endDateInput.text.toString()

            if (name.isEmpty() || frequency.isEmpty() || start.isEmpty() || end.isEmpty() || time.isEmpty()) {
                Toast.makeText(this, "Please complete all required fields.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val med = hashMapOf(
                "name" to name,
                "frequency" to frequency,
                "startTime" to time,
                "startDate" to start,
                "endDate" to end,
                "lastLogged" to "",
                // NEW: tag who created it. Web app will use "professional".
                "addedBy" to "user"
            )

            db.collection("Medications").document(userId).collection("Medications")
                .add(med)
                .addOnSuccessListener {
                    Toast.makeText(this, "Medication added.", Toast.LENGTH_SHORT).show()

                    // Clear fields
                    nameInput.text.clear()
                    frequencySelector.text.clear()
                    timeInput.text.clear()
                    startDateInput.text.clear()
                    endDateInput.text.clear()

                    recreate()
                }
                .addOnFailureListener {
                    Toast.makeText(this, "Error saving medication.", Toast.LENGTH_SHORT).show()
                }
        }

        // Bottom nav
        val bottomNavigationView = findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNavigationView.selectedItemId = R.id.nav_medication
        bottomNavigationView.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_dashboard -> startActivity(Intent(this, DashboardActivity::class.java))
                R.id.nav_healthFacilities -> startActivity(Intent(this, HealthFacilitiesActivity::class.java))
                R.id.nav_forum -> startActivity(Intent(this, ForumActivity::class.java))
            }
            true
        }
    }

    private fun showDeleteConfirmation(userId: String, docId: String) {
        AlertDialog.Builder(this)
            .setTitle("Delete Medication")
            .setMessage("Are you sure you want to delete this medication?")
            .setPositiveButton("Yes") { _, _ ->
                db.collection("Medications").document(userId).collection("Medications").document(docId)
                    .delete()
                    .addOnSuccessListener {
                        Toast.makeText(this, "Deleted successfully", Toast.LENGTH_SHORT).show()
                        recreate()
                    }
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun getNextIntakeTime(
        frequency: String,
        startDate: String,
        startTime: String,
        endDate: String,
        lastLogged: String
    ): Date? {
        val base: Date = try {
            if (lastLogged.isNotBlank()) dateTimeFormat.parse(lastLogged)!!
            else dateTimeFormat.parse("$startDate $startTime")!!
        } catch (_: Exception) {
            return null
        }

        val cal = Calendar.getInstance().apply { time = base }
        when (frequency) {
            "Once a Day" -> cal.add(Calendar.DAY_OF_YEAR, 1)
            "Twice a Day" -> cal.add(Calendar.HOUR_OF_DAY, 12)
            "Thrice a Day" -> cal.add(Calendar.HOUR_OF_DAY, 8)
            else -> cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        val next = cal.time

        if (endDate.isBlank()) return next

        val endOfCourse = try {
            Calendar.getInstance().apply {
                time = dateFormat.parse(endDate)!!
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            }.time
        } catch (_: Exception) {
            return next
        }

        return if (next.after(endOfCourse)) null else next
    }

    private fun isSameDay(cal: Calendar, date: Date?): Boolean {
        if (date == null) return false
        val cmp = Calendar.getInstance().apply { time = date }
        return cal.get(Calendar.YEAR) == cmp.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == cmp.get(Calendar.DAY_OF_YEAR)
    }

    private fun showSuccessDialog(message: String) {
        AlertDialog.Builder(this)
            .setTitle("Success")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }
}
