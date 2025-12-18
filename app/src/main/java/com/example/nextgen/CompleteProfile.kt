package com.example.nextgen

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import java.util.Locale

class CompleteProfile : AppCompatActivity() {

    // Firebase
    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val storage = FirebaseStorage.getInstance()
    private val currentUserId: String? get() = auth.currentUser?.uid

    // Google linking
    private lateinit var googleClient: GoogleSignInClient
    private lateinit var connectToGoogleTv: TextView

    // Views
    private lateinit var profileImg: ImageView
    private lateinit var validIdPreview: ImageView
    private lateinit var uploadValidIdTv: TextView
    private lateinit var uploadIdInfoTv: TextView
    private lateinit var editProfileTv: TextView
    private lateinit var editAddressTv: TextView
    private lateinit var proceedBt: Button
    private lateinit var skipTv: TextView

    // Popups
    private var pickedImageUri: Uri? = null
    private var uploadImageType: String = "" // "profilePic" | "validId"
    private var uploadImageDialog: AlertDialog? = null

    // Location
    private val fusedLocationClient by lazy { LocationServices.getFusedLocationProviderClient(this) }

    // Completion flags
    private var hasProfilePic = false
    private var hasValidId = false
    private var hasAddress = false
    private var hasGoogleLinked = false

    // Launchers
    private val imagePickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            pickedImageUri = uri
            uploadImageDialog?.findViewById<ImageView>(R.id.imgPreview)?.setImageURI(uri)
        }
    }

    private val googleLinkLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        val task = GoogleSignIn.getSignedInAccountFromIntent(data)
        try {
            val account = task.getResult(ApiException::class.java)
            linkGoogleAccount(account)
        } catch (e: Exception) {
            Toast.makeText(this, "Google sign-in failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            updateGoogleConnectUI()
            updateProceedEnabled()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_complete_profile)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        // Bind views from XML
        profileImg = findViewById(R.id.profile)
        validIdPreview = findViewById(R.id.validIdPreview)
        uploadValidIdTv = findViewById(R.id.uploadValidID)
        uploadIdInfoTv = findViewById(R.id.uploadID)
        editProfileTv = findViewById(R.id.editProfile)
        editAddressTv = findViewById(R.id.editAddress)
        connectToGoogleTv = findViewById(R.id.connectToGoogle)
        proceedBt = findViewById(R.id.proceedBt)
        skipTv = findViewById(R.id.textSkip)

        // Google client
        configureGoogleSignIn()

        // Buttons
        editProfileTv.setOnClickListener { showUploadImageDialog("profilePic") }
        profileImg.setOnClickListener { showUploadImageDialog("profilePic") }

        uploadValidIdTv.setOnClickListener { showUploadImageDialog("validId") }
        validIdPreview.setOnClickListener { showUploadImageDialog("validId") }

        editAddressTv.setOnClickListener { showEditAddressDialog() }

        connectToGoogleTv.setOnClickListener {
            if (!isGoogleLinked()) {
                googleLinkLauncher.launch(googleClient.signInIntent)
            } else {
                Toast.makeText(this, "Already connected to Google.", Toast.LENGTH_SHORT).show()
            }
        }

        proceedBt.setOnClickListener {
            if (allComplete()) {
                startActivity(Intent(this, CategorizationActivity::class.java))
                finish()
            } else {
                val missing = mutableListOf<String>()
                if (!hasProfilePic) missing += "profile picture"
                if (!hasValidId) missing += "valid ID"
                if (!hasAddress) missing += "address"
                if (!hasGoogleLinked) missing += "Google account"
                Toast.makeText(this, "Please complete: ${missing.joinToString(", ")}", Toast.LENGTH_LONG).show()
            }
        }

        skipTv.setOnClickListener {
            startActivity(Intent(this, CategorizationActivity::class.java))
            finish()
        }

        loadStateFromFirestore()
        updateGoogleConnectUI()
        updateProceedEnabled()
    }

    override fun onResume() {
        super.onResume()
        updateGoogleConnectUI()
        updateProceedEnabled()
    }

    // Google account linking

    private fun configureGoogleSignIn() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        googleClient = GoogleSignIn.getClient(this, gso)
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
                updateProceedEnabled()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Link failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                updateGoogleConnectUI()
                updateProceedEnabled()
            }
    }

    private fun updateGoogleConnectUI() {
        hasGoogleLinked = isGoogleLinked() // live check
        if (!hasGoogleLinked && currentUserId != null) {
            // fall back to Firestore flag if present
            firestore.collection("NextGen").document(currentUserId!!)
                .get().addOnSuccessListener { doc ->
                    hasGoogleLinked = hasGoogleLinked || (doc.getBoolean("googleLinked") == true)
                    connectToGoogleTv.text = if (hasGoogleLinked) {
                        "Already Connected to your Google Account"
                    } else {
                        getString(R.string.connectGoogle)
                    }
                    connectToGoogleTv.isEnabled = !hasGoogleLinked
                    connectToGoogleTv.alpha = if (hasGoogleLinked) 0.6f else 1f
                    updateProceedEnabled()
                }
            return
        }

        connectToGoogleTv.text = if (hasGoogleLinked) {
            "Already Connected to your Google Account"
        } else {
            getString(R.string.connectGoogle)
        }
        connectToGoogleTv.isEnabled = !hasGoogleLinked
        connectToGoogleTv.alpha = if (hasGoogleLinked) 0.6f else 1f
    }

    private fun loadStateFromFirestore() {
        currentUserId?.let { uid ->
            firestore.collection("NextGen").document(uid).get()
                .addOnSuccessListener { doc ->
                    val profilePicUrl = doc.getString("profilePicUrl")
                    val validIdUrl = doc.getString("validIdUrl")
                    val address = doc.getString("address")
                    val verificationStatus = (doc.getString("verificationStatus") ?: "").lowercase(Locale.US)

                    hasProfilePic = !profilePicUrl.isNullOrEmpty()
                    hasValidId = !validIdUrl.isNullOrEmpty()
                    hasAddress = !address.isNullOrBlank()

                    // Profile image
                    if (hasProfilePic) {
                        Glide.with(this)
                            .load(profilePicUrl)
                            .placeholder(R.drawable.placeholder_image)
                            .error(R.drawable.placeholder_image)
                            .into(profileImg)
                    } else {
                        profileImg.setImageResource(R.drawable.placeholder_image)
                    }

                    // Valid ID preview + status text
                    if (hasValidId) {
                        Glide.with(this)
                            .load(validIdUrl)
                            .placeholder(R.drawable.id_placeholder)
                            .error(R.drawable.id_placeholder)
                            .into(validIdPreview)
                    } else {
                        validIdPreview.setImageResource(R.drawable.id_placeholder)
                    }
                    updateVerificationUI(validIdUrl, verificationStatus)

                    updateGoogleConnectUI()
                    updateProceedEnabled()
                }
        }
    }

    private fun updateVerificationUI(validIdUrl: String?, verificationStatusRaw: String?) {
        val status = (verificationStatusRaw ?: "").lowercase(Locale.US)

        if (validIdUrl.isNullOrEmpty()) {
            uploadValidIdTv.visibility = View.VISIBLE
            uploadIdInfoTv.text = "Upload your Valid ID Here to Get Verified"
            return
        }

        when (status) {
            "verified" -> {
                uploadValidIdTv.visibility = View.GONE
                uploadIdInfoTv.text = "You are now a verified user!"
            }
            "rejected" -> {
                uploadValidIdTv.visibility = View.VISIBLE
                uploadIdInfoTv.text = "Verification failed – please re-upload a clear ID."
            }
            else -> { // pending or unknown once uploaded
                uploadValidIdTv.visibility = View.GONE
                uploadIdInfoTv.text = "Waiting for Verification"
            }
        }
    }

    // Popups

    private fun showUploadImageDialog(type: String) {
        uploadImageType = type
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_upload_image, null)
        val imgPreview = view.findViewById<ImageView>(R.id.imgPreview)
        val btnChoose = view.findViewById<Button>(R.id.btnChooseImage)
        val btnUpload = view.findViewById<Button>(R.id.btnUploadImage)
        val dialog = AlertDialog.Builder(this).setView(view).create()
        uploadImageDialog = dialog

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

                                // Update local flags + UI
                                if (type == "profilePic") hasProfilePic = true else hasValidId = true
                                loadStateFromFirestore()
                                updateProceedEnabled()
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
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 100)
                return@setOnClickListener
            }

            fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    userLatitude = loc.latitude
                    userLongitude = loc.longitude
                    try {
                        val geocoder = Geocoder(this, Locale.getDefault())
                        val addressList = geocoder.getFromLocation(loc.latitude, loc.longitude, 1)
                        if (!addressList.isNullOrEmpty()) {
                            manualAddress.setText(addressList[0].getAddressLine(0))
                            Toast.makeText(this, "Location found!", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(this, "Could not get address from location.", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(this, "Could not retrieve location. Please enable GPS and try again.", Toast.LENGTH_LONG).show()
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
                    if (!addressList.isNullOrEmpty()) {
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

            val uid = currentUserId ?: return@setOnClickListener
            val data = mapOf(
                "address" to addressString,
                "latitude" to userLatitude!!,
                "longitude" to userLongitude!!
            )

            firestore.collection("NextGen").document(uid).update(data)
                .addOnSuccessListener {
                    Toast.makeText(this, "Address updated successfully", Toast.LENGTH_SHORT).show()
                    hasAddress = true
                    dialog.dismiss()
                    loadStateFromFirestore()
                    updateProceedEnabled()
                }
                .addOnFailureListener {
                    Toast.makeText(this, "Failed to update address", Toast.LENGTH_SHORT).show()
                }
        }

        dialog.show()
    }

    // Proceed gating

    private fun allComplete(): Boolean = hasProfilePic && hasValidId && hasAddress && hasGoogleLinked

    private fun updateProceedEnabled() {
        val enabled = allComplete()
        proceedBt.isEnabled = enabled
        proceedBt.alpha = if (enabled) 1f else 0.5f
    }
}
