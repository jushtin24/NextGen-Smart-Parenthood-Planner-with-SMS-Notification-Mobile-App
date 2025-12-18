package com.example.nextgen

import android.Manifest
import android.app.DatePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.res.ResourcesCompat
import com.bumptech.glide.Glide
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.LocationServices
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import java.util.*

class UserProfileActivity : AppCompatActivity() {

    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val storage = FirebaseStorage.getInstance()
    private var currentUserId: String? = null

    // Google linking
    private lateinit var googleClient: GoogleSignInClient
    private lateinit var connectToGoogleTv: TextView
    private lateinit var logoutBt: Button

    // For image picking
    private var pickedImageUri: Uri? = null
    private var uploadImageType: String = "" // for profilePic or validId
    private var uploadImageDialog: AlertDialog? = null

    private val fusedLocationClient by lazy { LocationServices.getFusedLocationProviderClient(this) }

    private val imagePickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            pickedImageUri = uri
            uploadImageDialog?.findViewById<ImageView>(R.id.imgPreview)?.setImageURI(uri)
        }
    }

    // Linking of Google Account to NextGen Account
    private val googleLinkLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        val task = GoogleSignIn.getSignedInAccountFromIntent(data)
        try {
            val account = task.getResult(ApiException::class.java)
            linkGoogleAccount(account)
        } catch (e: Exception) {
            Toast.makeText(this, "Google sign-in failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            updateGoogleConnectUI() // reset state
        }
    }

    // Changing Categories
    private val catNameMap = mapOf(
        "cat1" to "Preventing Pregnancy",
        "cat2" to "Planning for Pregnancy",
        "cat3" to "Exploring Options"
    )
    private val catImgMap = mapOf(
        "cat1" to R.drawable.preventing,
        "cat2" to R.drawable.planning,
        "cat3" to R.drawable.exploring_options
    )
    private val catBgMap = mapOf(
        "cat1" to R.drawable.blue_bg,
        "cat2" to R.drawable.green_bg,
        "cat3" to R.drawable.dark_grey_bg
    )

    // Category Section
    private lateinit var userCategoryPicture: ImageView
    private lateinit var userCategoryTitle: TextView
    private lateinit var editCategory: TextView
    private lateinit var userCategoryLayout: LinearLayout
    private var currentCategoryId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_user_profile)

        currentUserId = auth.currentUser?.uid ?: return

        userCategoryPicture = findViewById(R.id.userCategoryPicture)
        userCategoryTitle = findViewById(R.id.userCategoryTitle)
        editCategory = findViewById(R.id.editCategory)
        userCategoryLayout = findViewById(R.id.userCategory)

        connectToGoogleTv = findViewById(R.id.connectToGoogle)
        logoutBt = findViewById(R.id.logoutBt)

        // Google Sign-In client
        configureGoogleSignIn()

        // Main buttons
        findViewById<TextView>(R.id.editProfile).setOnClickListener { showEditPersonalInfoDialog() }
        findViewById<TextView>(R.id.editAddress).setOnClickListener { showEditAddressDialog() }
        findViewById<TextView>(R.id.editMedicalInfo).setOnClickListener { showEditMedicalInfoDialog() }
        findViewById<TextView>(R.id.uploadValidID).setOnClickListener { showUploadImageDialog("validId") }
        findViewById<TextView>(R.id.changeProfilePicture).setOnClickListener { showUploadImageDialog("profilePic") }
        findViewById<TextView>(R.id.deleteAccount).setOnClickListener { showDeleteAccountDialog() }
        editCategory.setOnClickListener { showEditCategoryDialog() }

        // Connect to Google / Logout
        setupGoogleConnectViews()
        setupLogout()

        // Bottom nav
        val bottomNavigationView = findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNavigationView.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_dashboard -> { startActivity(Intent(this, DashboardActivity::class.java)); overridePendingTransition(0, 0); true }
                R.id.nav_medication -> { startActivity(Intent(this, MedicationActivity::class.java)); overridePendingTransition(0, 0); true }
                R.id.nav_healthFacilities -> { startActivity(Intent(this, HealthFacilitiesActivity::class.java)); overridePendingTransition(0, 0); true }
                R.id.nav_forum -> { startActivity(Intent(this, ForumActivity::class.java)); overridePendingTransition(0, 0); true }
                else -> false
            }
        }

        // Load all initial UI data
        loadUserInfo()
        loadMedicalInfo()
        loadImagesAndVerification()
        loadCategorySection()
    }

    override fun onResume() {
        super.onResume()
        updateGoogleConnectUI()
        val profileImg = findViewById<ImageView>(R.id.profile)
    }

    // Google Linking and logout

    private fun configureGoogleSignIn() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        googleClient = GoogleSignIn.getClient(this, gso)
    }

    private fun setupGoogleConnectViews() {
        // Initial UI state
        updateGoogleConnectUI()

        // If not connected, clicking will start Google Sign-In and link to current user
        connectToGoogleTv.setOnClickListener {
            // Only launch if not already linked
            if (!isGoogleLinked()) {
                googleLinkLauncher.launch(googleClient.signInIntent)
            }
        }
    }

    private fun updateGoogleConnectUI() {
        if (isGoogleLinked()) {
            connectToGoogleTv.text = "Already Connected to your Google Account"
            connectToGoogleTv.isEnabled = false
            connectToGoogleTv.alpha = 0.6f
        } else {
            // Keep your existing string for the default prompt
            connectToGoogleTv.text = getString(R.string.connectGoogle)
            connectToGoogleTv.isEnabled = true
            connectToGoogleTv.alpha = 1f
        }
    }

    private fun isGoogleLinked(): Boolean {
        val user = auth.currentUser ?: return false
        val providerLinked = user.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        val lastGoogle = GoogleSignIn.getLastSignedInAccount(this)
        return providerLinked || lastGoogle != null
    }

    private fun linkGoogleAccount(account: GoogleSignInAccount) {
        val cred = GoogleAuthProvider.getCredential(account.idToken, null)
        val user = auth.currentUser ?: return
        user.linkWithCredential(cred)
            .addOnSuccessListener {
                Toast.makeText(this, "Google account linked!", Toast.LENGTH_SHORT).show()
                currentUserId?.let { uid ->
                    firestore.collection("NextGen").document(uid)
                        .update("googleLinked", true)
                }
                updateGoogleConnectUI()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Link failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                updateGoogleConnectUI()
            }
    }

    private fun setupLogout() {
        logoutBt.setOnClickListener {
            auth.signOut()
            try { googleClient.signOut() } catch (_: Exception) {}
            startActivity(Intent(this, SignInActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
        }
    }

    // Category Handling

    private fun loadCategorySection() {
        currentUserId?.let { uid ->
            firestore.collection("NextGen").document(uid).get().addOnSuccessListener { doc ->
                currentCategoryId = doc.getString("categoryId") ?: "cat3"
                updateCategorySection()
            }
        }
    }

    private fun updateCategorySection() {
        val catId = currentCategoryId ?: "cat3"
        userCategoryTitle.text = catNameMap[catId] ?: "Exploring Options"
        val interExtraBold = ResourcesCompat.getFont(this, R.font.inter_extrabold)
        userCategoryTitle.typeface = interExtraBold
        userCategoryPicture.setImageResource(catImgMap[catId] ?: R.drawable.exploring_options)
    }

    private fun showEditCategoryDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_category_popup, null)
        val currentCatTv = view.findViewById<TextView>(R.id.currentCategoryTv)
        val pickCat1 = view.findViewById<LinearLayout>(R.id.pickCat1)
        val pickCat2 = view.findViewById<LinearLayout>(R.id.pickCat2)
        val pickCat3 = view.findViewById<LinearLayout>(R.id.pickCat3)
        val pickCatImg1 = view.findViewById<ImageView>(R.id.pickCatImg1)
        val pickCatImg2 = view.findViewById<ImageView>(R.id.pickCatImg2)
        val pickCatImg3 = view.findViewById<ImageView>(R.id.pickCatImg3)
        val pickCatTitle1 = view.findViewById<TextView>(R.id.pickCatTitle1)
        val pickCatTitle2 = view.findViewById<TextView>(R.id.pickCatTitle2)
        val pickCatTitle3 = view.findViewById<TextView>(R.id.pickCatTitle3)
        val saveBtn = view.findViewById<Button>(R.id.saveCategoryBtn)

        pickCatImg1.setImageResource(catImgMap["cat1"]!!)
        pickCatImg2.setImageResource(catImgMap["cat2"]!!)
        pickCatImg3.setImageResource(catImgMap["cat3"]!!)
        pickCatTitle1.text = catNameMap["cat1"]
        pickCatTitle2.text = catNameMap["cat2"]
        pickCatTitle3.text = catNameMap["cat3"]

        val curCatId = currentCategoryId ?: "cat3"
        currentCatTv.text = "Your current category is:\n${catNameMap[curCatId]}"

        var selectedCat = curCatId
        fun updateSelected(catId: String) {
            selectedCat = catId
            pickCat1.alpha = if (catId == "cat1") 1.0f else 0.5f
            pickCat2.alpha = if (catId == "cat2") 1.0f else 0.5f
            pickCat3.alpha = if (catId == "cat3") 1.0f else 0.5f
        }
        updateSelected(selectedCat)

        pickCat1.setOnClickListener { updateSelected("cat1") }
        pickCat2.setOnClickListener { updateSelected("cat2") }
        pickCat3.setOnClickListener { updateSelected("cat3") }

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .setCancelable(true)
            .create()

        saveBtn.setOnClickListener {
            if (selectedCat == curCatId) {
                dialog.dismiss()
                return@setOnClickListener
            }
            currentUserId?.let { uid ->
                firestore.collection("NextGen").document(uid)
                    .update("categoryId", selectedCat)
                    .addOnSuccessListener {
                        Toast.makeText(this, "Category updated!", Toast.LENGTH_SHORT).show()
                        currentCategoryId = selectedCat
                        updateCategorySection()
                        dialog.dismiss()
                    }
                    .addOnFailureListener {
                        Toast.makeText(this, "Failed to update category.", Toast.LENGTH_SHORT).show()
                    }
            }
        }
        dialog.show()
    }

    // User Information

    private fun loadUserInfo() {
        currentUserId?.let { uid ->
            firestore.collection("NextGen").document(uid).get()
                .addOnSuccessListener { doc ->
                    findViewById<TextView>(R.id.userFirstName).text = doc.getString("firstName") ?: ""
                    findViewById<TextView>(R.id.userLastName).text = doc.getString("lastName") ?: ""
                    findViewById<TextView>(R.id.userBday).text = doc.getString("birthDate") ?: ""
                    findViewById<TextView>(R.id.userPhoneNumber).text = doc.getString("phoneNumber") ?: ""
                    findViewById<TextView>(R.id.userSex).text = doc.getString("sex") ?: ""
                    findViewById<TextView>(R.id.userAddress).text = doc.getString("address") ?: "Tap to add address"

                    currentCategoryId = doc.getString("categoryId") ?: "cat3"
                    updateCategorySection()
                }
        }
    }

    private fun loadMedicalInfo() {
        currentUserId?.let { uid ->
            firestore.collection("MedicalInfo").document(uid).get()
                .addOnSuccessListener { doc ->
                    findViewById<TextView>(R.id.userPastIllnesses).text = doc.getString("pastIllnesses") ?: "Not set"
                    findViewById<TextView>(R.id.userSurgeriesandHospitalizations).text = doc.getString("surgeriesHospitalizations") ?: "Not set"
                    findViewById<TextView>(R.id.userFamilyMedicalHistory).text = doc.getString("familyMedicalHistory") ?: "Not set"
                    findViewById<TextView>(R.id.userAllergy).text = doc.getString("allergies") ?: "Not set"
                    findViewById<TextView>(R.id.userLifestyle).text = doc.getString("lifestyle") ?: "Not set"
                    findViewById<TextView>(R.id.userOccupation).text = doc.getString("occupation") ?: "Not set"
                }
        }
    }

    private fun loadImagesAndVerification() {
        val profileImg = findViewById<ImageView>(R.id.profile)
        val idPreview = findViewById<ImageView>(R.id.validIdPreview)

        currentUserId?.let { uid ->
            firestore.collection("NextGen").document(uid).get().addOnSuccessListener { doc ->
                val profilePicUrl = doc.getString("profilePicUrl")
                val validIdUrl = doc.getString("validIdUrl")
                val verificationStatus = (doc.getString("verificationStatus") ?: "").lowercase(Locale.US)
                val rejectionReason = doc.getString("rejectionReason") ?: ""

                if (profilePicUrl.isNullOrEmpty()) {
                    profileImg.setImageResource(R.drawable.placeholder_image)
                } else {
                    Glide.with(this)
                        .load(profilePicUrl)
                        .placeholder(R.drawable.placeholder_image)
                        .error(R.drawable.placeholder_image)
                        .into(profileImg)
                }

                if (validIdUrl.isNullOrEmpty()) {
                    idPreview.setImageResource(R.drawable.id_placeholder)
                } else {
                    Glide.with(this)
                        .load(validIdUrl)
                        .placeholder(R.drawable.id_placeholder)
                        .error(R.drawable.id_placeholder)
                        .into(idPreview)
                }

                updateVerificationUI(validIdUrl, verificationStatus, rejectionReason)
            }
        }
    }

    private fun updateVerificationUI(validIdUrl: String?, verificationStatusRaw: String?, rejectionReason: String?) {
        val uploadValidIdTv = findViewById<TextView>(R.id.uploadValidID)
        val uploadIdInfoTv = findViewById<TextView>(R.id.uploadID)
        val philHealthId = findViewById<TextView>(R.id.philHealth)
        val status = (verificationStatusRaw ?: "").lowercase(Locale.US)

        if (validIdUrl.isNullOrEmpty()) {
            uploadValidIdTv.visibility = View.VISIBLE
            uploadIdInfoTv.text = "Upload your Valid ID Here to Get Verified"
            return
        }

        when (status) {
            "verified" -> {
                uploadValidIdTv.visibility = View.GONE
                philHealthId.visibility = View.GONE
                uploadIdInfoTv.text = "You are now a verified user!"
            }
            "rejected" -> {
                uploadValidIdTv.visibility = View.VISIBLE
                val reason = (rejectionReason ?: "").trim()
                uploadIdInfoTv.text =
                    if (reason.isNotEmpty())
                        "Verification failed – Reason: $reason\nPlease re-upload your valid ID."
                    else
                        "Verification failed. Please re-upload a clearer/valid ID."
            }
            else -> {
                uploadValidIdTv.visibility = View.GONE
                uploadIdInfoTv.text = "Waiting for Verification"
            }
        }
    }

    // Convert 09 format to Ph +63 format
    private fun normalizePhoneToE164PH(input: String): String? {
        val trimmed = input.trim().replace(" ", "").replace("-", "")
        if (trimmed.isEmpty()) return null

        val digitsOnly = trimmed.filter { it.isDigit() }

        if (trimmed.startsWith("+")) {
            return if (digitsOnly.startsWith("63") && digitsOnly.length == 12) "+$digitsOnly" else null
        }

        if (digitsOnly.length == 11 && digitsOnly.startsWith("09")) {
            return "+63" + digitsOnly.substring(1)
        }

        if (digitsOnly.length == 10 && digitsOnly.startsWith("9")) {
            return "+63$digitsOnly"
        }

        if (digitsOnly.length == 12 && digitsOnly.startsWith("63")) {
            return "+$digitsOnly"
        }

        return null
    }

    // Pop-ups

    private fun showEditPersonalInfoDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_personal_info, null)
        val alertDialog = AlertDialog.Builder(this).setView(view).create()
        val firstName = view.findViewById<EditText>(R.id.editFirstName)
        val middleName = view.findViewById<EditText>(R.id.editMiddleName)
        val lastName = view.findViewById<EditText>(R.id.editLastName)
        val phone = view.findViewById<EditText>(R.id.editPhoneNumber)
        val email = view.findViewById<EditText>(R.id.editEmail)
        val birthDate = view.findViewById<EditText>(R.id.editBirthDate)
        val male = view.findViewById<RadioButton>(R.id.editSexMale)
        val female = view.findViewById<RadioButton>(R.id.editSexFemale)

        currentUserId?.let { uid ->
            firestore.collection("NextGen").document(uid).get().addOnSuccessListener { doc ->
                firstName.setText(doc.getString("firstName") ?: "")
                middleName.setText(doc.getString("middleName") ?: "")
                lastName.setText(doc.getString("lastName") ?: "")
                phone.setText(doc.getString("phoneNumber") ?: "")
                email.setText(doc.getString("email") ?: "")
                birthDate.setText(doc.getString("birthDate") ?: "")
                when (doc.getString("sex") ?: "") {
                    "Male" -> male.isChecked = true
                    "Female" -> female.isChecked = true
                }
            }
        }

        birthDate.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(this, { _, y, m, d -> birthDate.setText("${m+1}/$d/$y") },
                cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        view.findViewById<Button>(R.id.btnSavePersonal).setOnClickListener {
            val localPhone = phone.text.toString().trim()
            val e164 = normalizePhoneToE164PH(localPhone)

            val data = mutableMapOf<String, Any>(
                "firstName" to firstName.text.toString().trim(),
                "middleName" to middleName.text.toString().trim(),
                "lastName" to lastName.text.toString().trim(),
                "phoneNumber" to localPhone,
                "email" to email.text.toString().trim(),
                "birthDate" to birthDate.text.toString().trim(),
                "sex" to if (male.isChecked) "Male" else if (female.isChecked) "Female" else ""
            )

            // Always set phoneE164 if we can normalize. Otherwise keep whatever is currently in Firestore.
            if (!localPhone.isNullOrEmpty() && e164 != null) {
                data["phoneE164"] = e164
            }

            currentUserId?.let { uid ->
                firestore.collection("NextGen").document(uid).update(data as Map<String, Any>)
                    .addOnSuccessListener {
                        Toast.makeText(this, "Updated!", Toast.LENGTH_SHORT).show()
                        alertDialog.dismiss()
                        loadUserInfo()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "Failed to update: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
            }
        }
        alertDialog.show()
    }

    private fun showEditAddressDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_address, null)
        val manualAddress = view.findViewById<EditText>(R.id.editManualAddress)
        val btnCurrentLoc = view.findViewById<Button>(R.id.btnUseCurrentLocation)
        val btnSave = view.findViewById<Button>(R.id.btnSaveAddress)
        val dialog = AlertDialog.Builder(this).setView(view).create()

        var userLatitude: Double? = null
        var userLongitude: Double? = null

        currentUserId?.let { uid ->
            firestore.collection("NextGen").document(uid).get().addOnSuccessListener { doc ->
                manualAddress.setText(doc.getString("address") ?: "")
            }
        }

        btnCurrentLoc.setOnClickListener {
            if (ActivityCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                    100
                )
                return@setOnClickListener
            }

            fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    userLatitude = loc.latitude
                    userLongitude = loc.longitude

                    try {
                        val geocoder = Geocoder(this, Locale.getDefault())
                        val addressList = geocoder.getFromLocation(loc.latitude, loc.longitude, 1)
                        if (addressList != null && addressList.isNotEmpty()) {
                            val address = addressList[0].getAddressLine(0)
                            manualAddress.setText(address)
                            Toast.makeText(this, "Location found!", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(this, "Could not get address from location.", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(
                        this,
                        "Could not retrieve location. Please enable GPS and try again.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        btnSave.setOnClickListener {
            val addressString = manualAddress.text.toString().trim()
            if (addressString.isEmpty()) {
                Toast.makeText(this, "Address cannot be empty", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (userLatitude == null || userLongitude == null) {
                try {
                    val geocoder = Geocoder(this, Locale.getDefault())
                    val addressList = geocoder.getFromLocationName(addressString, 1)
                    if (addressList != null && addressList.isNotEmpty()) {
                        val location = addressList[0]
                        userLatitude = location.latitude
                        userLongitude = location.longitude
                    } else {
                        Toast.makeText(this, "Could not find location for the address. Please be more specific.", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                } catch (e: Exception) {
                    Toast.makeText(this, "Geocoding failed. Please check your connection.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
            }

            if (userLatitude != null && userLongitude != null) {
                val data = mapOf(
                    "address" to addressString,
                    "latitude" to userLatitude!!,
                    "longitude" to userLongitude!!
                )

                currentUserId?.let { uid ->
                    firestore.collection("NextGen").document(uid).update(data)
                        .addOnSuccessListener {
                            Toast.makeText(this, "Address updated successfully", Toast.LENGTH_SHORT).show()
                            dialog.dismiss()
                            loadUserInfo()
                        }
                        .addOnFailureListener {
                            Toast.makeText(this, "Failed to update address", Toast.LENGTH_SHORT).show()
                        }
                }
            } else {
                Toast.makeText(this, "Could not determine location coordinates.", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun showEditMedicalInfoDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_medical_info, null)
        val pastIllness = view.findViewById<EditText>(R.id.editPastIllness)
        val surgeries = view.findViewById<EditText>(R.id.editSurgeries)
        val familyHistory = view.findViewById<EditText>(R.id.editFamilyHistory)
        val allergy = view.findViewById<EditText>(R.id.editAllergy)
        val lifestyle = view.findViewById<EditText>(R.id.editLifestyle)
        val occupation = view.findViewById<EditText>(R.id.editOccupation)
        val btnSave = view.findViewById<Button>(R.id.btnSaveMedical)
        val dialog = AlertDialog.Builder(this).setView(view).create()

        currentUserId?.let { uid ->
            firestore.collection("MedicalInfo").document(uid).get().addOnSuccessListener { doc ->
                pastIllness.setText(doc.getString("pastIllnesses") ?: "")
                surgeries.setText(doc.getString("surgeriesHospitalizations") ?: "")
                familyHistory.setText(doc.getString("familyMedicalHistory") ?: "")
                allergy.setText(doc.getString("allergies") ?: "")
                lifestyle.setText(doc.getString("lifestyle") ?: "")
                occupation.setText(doc.getString("occupation") ?: "")
            }
        }
        btnSave.setOnClickListener {
            val data = mapOf(
                "pastIllnesses" to pastIllness.text.toString().trim(),
                "surgeriesHospitalizations" to surgeries.text.toString().trim(),
                "familyMedicalHistory" to familyHistory.text.toString().trim(),
                "allergies" to allergy.text.toString().trim(),
                "lifestyle" to lifestyle.text.toString().trim(),
                "occupation" to occupation.text.toString().trim()
            )
            currentUserId?.let { uid ->
                firestore.collection("MedicalInfo").document(uid).set(data).addOnSuccessListener {
                    Toast.makeText(this, "Medical info updated!", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    loadMedicalInfo()
                }
            }
        }
        dialog.show()
    }

    private fun showUploadImageDialog(type: String) {
        uploadImageType = type
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_upload_image, null)
        val imgPreview = view.findViewById<ImageView>(R.id.imgPreview)
        val btnChoose = view.findViewById<Button>(R.id.btnChooseImage)
        val btnUpload = view.findViewById<Button>(R.id.btnUploadImage)
        val dialog = AlertDialog.Builder(this).setView(view).create()
        uploadImageDialog = dialog

        // Seed current/placeholder preview
        currentUserId?.let { uid ->
            firestore.collection("NextGen").document(uid).get().addOnSuccessListener { doc ->
                val url = if (type == "profilePic") doc.getString("profilePicUrl") else doc.getString("validIdUrl")
                if (url.isNullOrEmpty()) {
                    imgPreview.setImageResource(if (type == "profilePic") R.drawable.placeholder_image else R.drawable.id_placeholder)
                } else {
                    Glide.with(this)
                        .load(url)
                        .placeholder(if (type == "profilePic") R.drawable.placeholder_image else R.drawable.id_placeholder)
                        .error(if (type == "profilePic") R.drawable.placeholder_image else R.drawable.id_placeholder)
                        .into(imgPreview)
                }
            }
        }

        btnChoose.setOnClickListener { imagePickerLauncher.launch("image/*") }
        btnUpload.setOnClickListener {
            if (pickedImageUri != null) {
                uploadImageToStorage(pickedImageUri!!, type) { url ->
                    val updateField = if (type == "profilePic") "profilePicUrl" else "validIdUrl"
                    currentUserId?.let { uid ->
                        val updateMap = if (type == "validId") {
                            mapOf(
                                updateField to url,
                                "verificationStatus" to "pending"
                            )
                        } else {
                            mapOf(updateField to url)
                        }

                        firestore.collection("NextGen").document(uid).update(updateMap)
                            .addOnSuccessListener {
                                Toast.makeText(this, "Image uploaded!", Toast.LENGTH_SHORT).show()
                                dialog.dismiss()
                                pickedImageUri = null
                                loadImagesAndVerification()
                            }
                            .addOnFailureListener {
                                Toast.makeText(this, "Failed to save image URL", Toast.LENGTH_SHORT).show()
                            }
                    }
                }
            } else {
                Toast.makeText(this, "No image selected", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun uploadImageToStorage(uri: Uri, type: String, onSuccess: (String) -> Unit) {
        val uid = currentUserId ?: return
        val path = if (type == "profilePic") "profile_pics/$uid.jpg" else "valid_ids/$uid.jpg"
        storage.reference.child(path).putFile(uri)
            .addOnSuccessListener {
                storage.reference.child(path).downloadUrl.addOnSuccessListener { url ->
                    onSuccess(url.toString())
                }
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to upload image", Toast.LENGTH_SHORT).show()
            }
    }

    private fun showDeleteAccountDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_delete_account, null)
        val btnDelete = view.findViewById<Button>(R.id.btnDeleteAccount)
        val btnCancel = view.findViewById<Button>(R.id.btnCancelDelete)
        val dialog = AlertDialog.Builder(this).setView(view).create()
        btnDelete.setOnClickListener {
            val user = auth.currentUser
            currentUserId?.let { uid ->
                firestore.collection("NextGen").document(uid).delete()
                firestore.collection("MedicalInfo").document(uid).delete()
                user?.delete()?.addOnSuccessListener {
                    Toast.makeText(this, "Account deleted", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, SignInActivity::class.java))
                }
            }
        }
        btnCancel.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }
}
