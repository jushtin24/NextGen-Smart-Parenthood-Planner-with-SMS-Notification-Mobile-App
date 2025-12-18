package com.example.nextgen

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.ktx.Firebase
import java.util.Calendar

class SignUpActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private val NextGenDb = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_sign_up)

        auth = Firebase.auth

        val firstnameTxt       = findViewById<EditText>(R.id.firstnameTxt)
        val middlenameTxt      = findViewById<EditText>(R.id.middlenameTxt)
        val lastnameTxt        = findViewById<EditText>(R.id.lastnameTxt)
        val sexGroup           = findViewById<RadioGroup>(R.id.sexGroup)
        val male               = findViewById<RadioButton>(R.id.male)
        val female             = findViewById<RadioButton>(R.id.female)
        val birthdateEdit      = findViewById<EditText>(R.id.birthdate)
        val phoneNumberTxt     = findViewById<EditText>(R.id.phoneNumberTxt)
        val emailTxt           = findViewById<EditText>(R.id.emailTxt)
        val usernameTxt        = findViewById<EditText>(R.id.usernameTxt)
        val passwordTxt        = findViewById<EditText>(R.id.passwordTxt)
        val confirmPasswordTxt = findViewById<EditText>(R.id.confirmpasswordTxt)
        val signUpBt           = findViewById<Button>(R.id.signUpBt)
        val textSignIn         = findViewById<TextView>(R.id.textSignIn)

        val continue1Bt        = findViewById<Button>(R.id.continue1Bt)
        val continue2Bt        = findViewById<Button>(R.id.continue2Bt)
        val sectionOne         = findViewById<LinearLayout>(R.id.sectionOne)
        val sectionTwo         = findViewById<LinearLayout>(R.id.sectionTwo)
        val sectionThree       = findViewById<LinearLayout>(R.id.sectionThree)
        val backBtn1           = findViewById<ImageView>(R.id.back_btn1)
        val backBtn2           = findViewById<ImageView>(R.id.back_btn2)

        // Date-picker for birthdate
        birthdateEdit.setOnClickListener {
            val cal   = Calendar.getInstance()
            val year  = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH)
            val day   = cal.get(Calendar.DAY_OF_MONTH)

            DatePickerDialog(this, { _, y, m, d ->
                // MM/DD/YYYY
                birthdateEdit.setText("${m + 1}/$d/$y")
            }, year, month, day).show()
        }

        // Continue buttons (Section navigation)
        continue1Bt.setOnClickListener {
            sectionTwo.visibility = View.VISIBLE
            sectionOne.visibility = View.GONE
        }

        continue2Bt.setOnClickListener {
            sectionThree.visibility = View.VISIBLE
            sectionTwo.visibility = View.GONE
        }

        // Back buttons behavior
        backBtn1.setOnClickListener {
            sectionOne.visibility = View.VISIBLE
            sectionTwo.visibility = View.GONE
        }

        backBtn2.setOnClickListener {
            sectionTwo.visibility = View.VISIBLE
            sectionThree.visibility = View.GONE
        }

        // Already have an account
        textSignIn.setOnClickListener {
            startActivity(Intent(this, SignInActivity::class.java))
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        // Validating inputs
        signUpBt.setOnClickListener {
            // Read & trim inputs
            val firstName  = firstnameTxt.text.toString().trim()
            val middleName = middlenameTxt.text.toString().trim() // optional
            val lastName   = lastnameTxt.text.toString().trim()
            val birthDate  = birthdateEdit.text.toString().trim()
            val phone      = phoneNumberTxt.text.toString().trim()
            val email      = emailTxt.text.toString().trim()
            val username   = usernameTxt.text.toString().trim()
            val pwd        = passwordTxt.text.toString()
            val confirmPwd = confirmPasswordTxt.text.toString()

            var hasError = false

            if (firstName.isEmpty()) {
                firstnameTxt.error = "Required"
                hasError = true
            }
            if (lastName.isEmpty()) {
                lastnameTxt.error = "Required"
                hasError = true
            }
            if (sexGroup.checkedRadioButtonId == -1) {
                Toast.makeText(this, "Please select Sex.", Toast.LENGTH_SHORT).show()
                hasError = true
            }
            if (birthDate.isEmpty()) {
                birthdateEdit.error = "Required"
                hasError = true
            }
            if (phone.isEmpty()) {
                phoneNumberTxt.error = "Required"
                hasError = true
            }
            if (email.isEmpty()) {
                emailTxt.error = "Required"
                hasError = true
            }
            if (username.isEmpty()) {
                usernameTxt.error = "Required"
                hasError = true
            }
            if (pwd.isEmpty()) {
                passwordTxt.error = "Required"
                hasError = true
            }
            if (confirmPwd.isEmpty()) {
                confirmPasswordTxt.error = "Required"
                hasError = true
            }

            if (hasError) {
                Toast.makeText(this, "Please complete all required fields.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Validate birthdate format and age should at least be 16
            val birthCal = parseBirthdate(birthDate)
            if (birthCal == null) {
                birthdateEdit.error = "Invalid date. Use MM/DD/YYYY."
                return@setOnClickListener
            }
            val age = calculateAge(birthCal, Calendar.getInstance())
            if (age < 16) {
                Toast.makeText(this, "You must be at least 16 years old to sign up.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            // Validate passwords
            if (pwd != confirmPwd) {
                passwordTxt.error = "Passwords must match"
                confirmPasswordTxt.error = "Passwords must match"
                return@setOnClickListener
            }
            if (pwd.length < 6) {
                // Firebase requires min 6 chars
                passwordTxt.error = "Password must be at least 6 characters"
                return@setOnClickListener
            }

            // Determine sex text
            val sexText = when (sexGroup.checkedRadioButtonId) {
                R.id.male   -> male.text.toString()
                R.id.female -> female.text.toString()
                else        -> ""
            }

            // Create user in Auth
            auth.createUserWithEmailAndPassword(email, pwd)
                .addOnSuccessListener {
                    val uid = auth.currentUser!!.uid   // unique ID for this user

                    val user = UsersTb(
                        firstName   = firstName,
                        middleName  = middleName,
                        lastName    = lastName,
                        sex         = sexText,
                        birthDate   = birthDate,
                        phoneNumber = phone,
                        email       = email,
                        username    = username,
                        pwd         = pwd,
                        confirmPwd  = confirmPwd
                    )

                    // Path: NextGen / {uid}
                    NextGenDb.collection("NextGen")
                        .document(uid)
                        .set(user)
                        .addOnSuccessListener {
                            startActivity(Intent(this, CompleteProfile::class.java))
                            finish()
                        }
                        .addOnFailureListener { e ->
                            Toast.makeText(this, "Error saving profile: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "Sign-up failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun parseBirthdate(birthdate: String): Calendar? {
        val parts = birthdate.split("/")
        if (parts.size != 3) return null
        val (mmStr, ddStr, yyyyStr) = parts
        val mm = mmStr.toIntOrNull() ?: return null
        val dd = ddStr.toIntOrNull() ?: return null
        val yyyy = yyyyStr.toIntOrNull() ?: return null

        return try {
            val cal = Calendar.getInstance()
            cal.isLenient = false
            cal.set(yyyy, mm - 1, dd)
            // Trigger validation by accessing time
            cal.time
            cal
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateAge(birth: Calendar, today: Calendar): Int {
        var age = today.get(Calendar.YEAR) - birth.get(Calendar.YEAR)
        val thisYearBirthdayPassed =
            (today.get(Calendar.MONTH) > birth.get(Calendar.MONTH)) ||
                    (today.get(Calendar.MONTH) == birth.get(Calendar.MONTH) &&
                            today.get(Calendar.DAY_OF_MONTH) >= birth.get(Calendar.DAY_OF_MONTH))
        if (!thisYearBirthdayPassed) age--
        return age
    }
}
