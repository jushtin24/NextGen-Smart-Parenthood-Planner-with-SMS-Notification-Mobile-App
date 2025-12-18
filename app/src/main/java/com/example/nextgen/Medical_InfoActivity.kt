package com.example.nextgen

import android.content.Intent
import android.os.Bundle
import android.widget.ImageButton
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import android.widget.TextView

class Medical_InfoActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_medical_info)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        fun showInfoDialog(title: String, message: String) {
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show()
        }

        val pastIllnessBtn = findViewById<ImageButton>(R.id.pastIllnessInfo)
        val surgeriesBtn = findViewById<ImageButton>(R.id.surgeriesHospitalInfo)
        val famHistoryBtn = findViewById<ImageButton>(R.id.fameMedHistoryInfo)
        val allergyBtn = findViewById<ImageButton>(R.id.allergyInfo)
        val lifestyleBtn = findViewById<ImageButton>(R.id.lifeStyleInfo)
        val occupationBtn = findViewById<ImageButton>(R.id.occupationInfo)

        pastIllnessBtn.setOnClickListener {
            showInfoDialog("Past Illnesses", getString(R.string.past_illness_info))
        }

        surgeriesBtn.setOnClickListener {
            showInfoDialog("Surgeries & Hospitalizations", getString(R.string.surgeries_info))
        }

        famHistoryBtn.setOnClickListener {
            showInfoDialog("Family Medical History", getString(R.string.family_history_info))
        }

        allergyBtn.setOnClickListener {
            showInfoDialog("Allergy", getString(R.string.allergy_info))
        }

        lifestyleBtn.setOnClickListener {
            showInfoDialog("Lifestyle", getString(R.string.lifestyle_info))
        }

        occupationBtn.setOnClickListener {
            showInfoDialog("Occupation", getString(R.string.occupation_info))
        }

        val finishButton = findViewById<Button>(R.id.finishBt)

        finishButton.setOnClickListener {
            val pastIllnesses = findViewById<EditText>(R.id.pastIllnessTxt).text.toString().trim()
            val surgeries = findViewById<EditText>(R.id.surgeriesHospitalTxt).text.toString().trim()
            val familyHistory = findViewById<EditText>(R.id.famMedHistoryTxt).text.toString().trim()
            val allergy = findViewById<EditText>(R.id.bacteriaTxt).text.toString().trim()
            val lifestyle = findViewById<EditText>(R.id.lifeStyleTxt).text.toString().trim()
            val occupation = findViewById<EditText>(R.id.occupationTxt).text.toString().trim()

            val user = FirebaseAuth.getInstance().currentUser
            if (user != null) {
                val uid = user.uid
                val medicalInfo = MedicalInfoTb(
                    pastIllnesses,
                    surgeries,
                    familyHistory,
                    allergy,
                    lifestyle,
                    occupation
                )

                FirebaseFirestore.getInstance()
                    .collection("MedicalInfo")
                    .document(uid)
                    .set(medicalInfo)
                    .addOnSuccessListener {
                        Toast.makeText(this, "Medical info saved!", Toast.LENGTH_SHORT).show()
                        val intent = Intent(this, DashboardActivity::class.java)
                        startActivity(intent)
                    }
                    .addOnFailureListener {
                        Toast.makeText(this, "Failed to save. Try again.", Toast.LENGTH_SHORT).show()
                    }
            } else {
                Toast.makeText(this, "User not authenticated", Toast.LENGTH_SHORT).show()
            }
        }

        val skipButton = findViewById<TextView>(R.id.textSkip)
        skipButton.setOnClickListener {
            val intent = Intent(this, DashboardActivity::class.java)
            startActivity(intent)
        }
    }
}