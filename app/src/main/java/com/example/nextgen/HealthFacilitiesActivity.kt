package com.example.nextgen

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.bumptech.glide.Glide
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import java.text.Normalizer
import java.util.*
import kotlin.math.*

class HealthFacilitiesActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    // User Info
    private var userId: String? = null
    private var userLatitude: Double? = null
    private var userLongitude: Double? = null
    private var isUserVerified: Boolean = false

    private val prefs by lazy { getSharedPreferences("nextgen_prefs", MODE_PRIVATE) }

    // Distances & access gating
    private var nearestFacilityKm: Double? = null
    private var nearestPharmacyKm: Double? = null
    private var facilitiesLoaded = false
    private var pharmaciesLoaded = false
    private var postAvailabilityInitialized = false

    // Referrals
    // professionalUid to facilityId (any referral for this user)
    private val referralFacilityByDoctor = mutableMapOf<String, String>()
    private var referralPreferredFacilityId: String? = null
    private var referralsLoaded = false

    // Live listeners
    private var apptReg: com.google.firebase.firestore.ListenerRegistration? = null
    private var chatsInReg: com.google.firebase.firestore.ListenerRegistration? = null
    private var chatsOutReg: com.google.firebase.firestore.ListenerRegistration? = null
    private val lastMsgRegs = mutableMapOf<String, com.google.firebase.firestore.ListenerRegistration>()

    // Chat list UI
    private lateinit var chatsListContainer: LinearLayout
    private lateinit var noChatsTv: TextView

    // In-memory thread previews
    private data class ThreadPreview(
        var professionalId: String?,
        var lastText: String,
        var lastTs: Date?
    )
    private val threadState = mutableMapOf<String, ThreadPreview>() // threadId -> state

    // Header facility currently shown
    private var currentFacilityDoc: DocumentSnapshot? = null

    // Preview from ChatActivity and update instantly
    private val chatLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val data = result.data ?: return@registerForActivityResult
            val tId = data.getStringExtra("THREAD_ID") ?: return@registerForActivityResult
            val preview = data.getStringExtra("LAST_TEXT") ?: ""
            val tsMillis = data.getLongExtra("LAST_TS", -1L)
            val ts = if (tsMillis > 0) Date(tsMillis) else null

            val st = threadState.getOrPut(tId) { ThreadPreview(null, preview, ts) }
            st.lastText = preview
            st.lastTs = ts
            renderThreadList()
        }
    }

    // Philippine Time formatter
    object TimeFmt {
        private val tz: java.util.TimeZone = java.util.TimeZone.getTimeZone("Asia/Manila")
        fun fmt(date: java.util.Date?, pattern: String = "MMM dd, yyyy h:mm a"): String {
            if (date == null) return ""
            val sdf = java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault())
            sdf.timeZone = tz
            return sdf.format(date)
        }
    }

    override fun onResume() {
        super.onResume()
        val userProfile = findViewById<ImageView>(R.id.profile)
        AvatarLoader.bind(this, userProfile)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_health_facilities)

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

        setupBottomNavigation()

        userId = auth.currentUser?.uid ?: return
        loadUserData()
        loadReferralsForUser() // Load ASAP
    }

    private fun setupBottomNavigation() {
        val bottomNavigationView = findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNavigationView.selectedItemId = R.id.nav_healthFacilities
        bottomNavigationView.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_dashboard -> { startActivity(Intent(this, DashboardActivity::class.java)); overridePendingTransition(0, 0); true }
                R.id.nav_medication -> { startActivity(Intent(this, MedicationActivity::class.java)); overridePendingTransition(0, 0); true }
                R.id.nav_healthFacilities -> true
                R.id.nav_forum -> { startActivity(Intent(this, ForumActivity::class.java)); overridePendingTransition(0, 0); true }
                else -> false
            }
        }
    }

    private fun loadUserData() {
        val uid = userId ?: return
        db.collection("NextGen").document(uid).get()
            .addOnSuccessListener { userDoc ->
                userLatitude = userDoc.getDouble("latitude")
                userLongitude = userDoc.getDouble("longitude")
                val status = userDoc.getString("verificationStatus")?.lowercase(Locale.getDefault()) ?: ""
                isUserVerified = status == "verified"

                // One-time Google connect prompt if not linked
                maybePromptConnectGoogle(uid, userDoc)

                // Start loading facilities & pharmacies (gating runs after both return)
                loadNearestHealthFacility()
                loadPharmacies()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to load user data.", Toast.LENGTH_SHORT).show()
            }
    }

    // Referrals
    private fun loadReferralsForUser() {
        val uid = userId ?: return
        db.collectionGroup("Referrals")
            .whereEqualTo("patientId", uid)
            .get()
            .addOnSuccessListener { snap ->
                referralFacilityByDoctor.clear()
                var latestTs: Date? = null
                var latestFacilityId: String? = null

                for (d in snap.documents) {
                    val doctorId = d.getString("doctorId")
                    val facilityId = d.getString("facilityId")
                    if (!doctorId.isNullOrEmpty() && !facilityId.isNullOrEmpty()) {
                        referralFacilityByDoctor[doctorId] = facilityId
                    }
                    val ts = d.getTimestamp("createdAt")?.toDate()
                    if (facilityId != null && ts != null && (latestTs == null || ts.after(latestTs))) {
                        latestTs = ts
                        latestFacilityId = facilityId
                    }
                }

                referralsLoaded = true
                referralPreferredFacilityId = latestFacilityId

                // If user has a preferred facility from referral, always show it (override nearest)
                referralPreferredFacilityId?.let { fid ->
                    db.collection("HealthFacilities").document(fid).get()
                        .addOnSuccessListener { doc ->
                            populateHealthFacilityUI(doc)
                        }
                        .addOnFailureListener { e ->
                            Log.w("REFERRAL", "Failed to load referred facility", e)
                        }
                }

                maybeRestrictAccessIfFar()  // bypass gating if any referral exists
                renderThreadList()          // refresh badges
            }
            .addOnFailureListener { e ->
                referralsLoaded = true
                Log.w("REFERRAL", "Failed to read referrals", e)
                maybeRestrictAccessIfFar()
            }
    }

    // Connect to google (one time prompt only)
    private fun isGoogleLinked(userDoc: DocumentSnapshot?): Boolean {
        val providerLinked = auth.currentUser?.providerData?.any { it.providerId == "google.com" } == true
        val docLinked = (userDoc?.getBoolean("googleLinked") ?: false)
        return providerLinked || docLinked
    }

    private fun maybePromptConnectGoogle(uid: String, userDoc: DocumentSnapshot?) {
        val key = "google_link_prompt_$uid"
        if (prefs.getBoolean(key, false)) return
        if (isGoogleLinked(userDoc)) return

        AlertDialog.Builder(this)
            .setTitle("Connect your account to Google")
            .setMessage("Linking your Google account makes sign-in easier and keeps your profile in sync. Do you want to connect now?")
            .setPositiveButton("Yes") { _, _ ->
                prefs.edit().putBoolean(key, true).apply()
                startActivity(Intent(this, UserProfileActivity::class.java))
            }
            .setNegativeButton("Later") { _, _ ->
                prefs.edit().putBoolean(key, true).apply()
            }
            .setCancelable(false)
            .show()
    }

    private fun haversineDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val latDistance = Math.toRadians(lat2 - lat1)
        val lonDistance = Math.toRadians(lon2 - lon1)
        val a = sin(latDistance / 2) * sin(latDistance / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(lonDistance / 2) * sin(lonDistance / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    // Health facility or pharmacy should be at least 5km from user address
    private fun maybeRestrictAccessIfFar() {
        val f = nearestFacilityKm
        val p = nearestPharmacyKm
        if (!facilitiesLoaded || !pharmaciesLoaded) return

        // Bypass gating completely if any referral exists for this user
        val hasReferralFacility = !referralPreferredFacilityId.isNullOrEmpty()

        val blocked = if (hasReferralFacility) {
            false
        } else {
            (f == null || p == null) || ((f ?: Double.POSITIVE_INFINITY) > 5.0 && (p ?: Double.POSITIVE_INFINITY) > 5.0)
        }

        if (blocked) {
            AlertDialog.Builder(this)
                .setTitle("Feature unavailable")
                .setMessage("NextGen is not being currently used in your town, city, or province. That is why this feature is not available for you.")
                .setPositiveButton("OK") { _, _ -> finish() }
                .setCancelable(false)
                .show()
        } else {
            if (!postAvailabilityInitialized) {
                postAvailabilityInitialized = true
                loadAppointments()
                loadConsultationChats()
            }
        }
    }

    // Health facility loading
    private fun loadNearestHealthFacility() {
        val lat = userLatitude
        val lon = userLongitude
        val healthFacilityContent = findViewById<LinearLayout>(R.id.healthFacilityContent)
        val healthFacilityName = findViewById<TextView>(R.id.healthFacilitiyName)

        if (lat == null || lon == null || (lat == 0.0 && lon == 0.0)) {
            healthFacilityName.text = "Please set your address in your profile"
            healthFacilityContent.visibility = View.GONE
            facilitiesLoaded = true
            nearestFacilityKm = Double.POSITIVE_INFINITY
            maybeRestrictAccessIfFar()
            return
        }

        db.collection("HealthFacilities").get().addOnSuccessListener { query ->
            val nearest = query.documents
                .mapNotNull { doc ->
                    val facilityLat = doc.getDouble("latitude")
                    val facilityLon = doc.getDouble("longitude")
                    if (facilityLat != null && facilityLon != null) {
                        Pair(doc, haversineDistance(lat, lon, facilityLat, facilityLon))
                    } else null
                }
                .minByOrNull { it.second }

            facilitiesLoaded = true
            nearestFacilityKm = nearest?.second ?: Double.POSITIVE_INFINITY

            // If referrals have a preferred facility, always show that (override nearest)
            referralPreferredFacilityId?.let { fid ->
                db.collection("HealthFacilities").document(fid).get()
                    .addOnSuccessListener { populateHealthFacilityUI(it) }
                    .addOnFailureListener {
                        // Fallback to nearest
                        if (nearest?.first != null) {
                            currentFacilityDoc = nearest.first!!
                            populateHealthFacilityUI(nearest.first!!)
                        } else {
                            healthFacilityName.text = "No health facilities found."
                            healthFacilityContent.visibility = View.GONE
                        }
                    }
            } ?: run {
                if (nearest?.first != null) {
                    currentFacilityDoc = nearest.first!!
                    populateHealthFacilityUI(nearest.first!!)
                } else {
                    healthFacilityName.text = "No health facilities found."
                    healthFacilityContent.visibility = View.GONE
                }
            }

            maybeRestrictAccessIfFar()
        }
    }

    private fun populateHealthFacilityUI(doc: DocumentSnapshot) {
        currentFacilityDoc = doc
        findViewById<LinearLayout>(R.id.healthFacilityContent).visibility = View.VISIBLE

        val facilityId = doc.id
        val name = doc.getString("name") ?: ""
        val servicesStr = doc.getString("services") ?: ""
        val gmapsLink = doc.getString("gmapsLink") ?: ""
        val photoURL = doc.getString("photoURL") ?: ""

        findViewById<TextView>(R.id.healthFacilitiyName).text = name
        findViewById<TextView>(R.id.servicesOffered).text = "Services Offered"
        val services = servicesStr.split(",").map { it.trim() }
        val views = listOf(R.id.servicesOffered1, R.id.servicesOffered2, R.id.servicesOffered3, R.id.servicesOffered4)
        for (i in views.indices) {
            val tv = findViewById<TextView>(views[i])
            val s = services.getOrNull(i)
            tv.text = s
            tv.isVisible = s != null
        }

        val facilityPic = findViewById<ImageView>(R.id.healthFacilityPicture)
        if (photoURL.isNotEmpty()) Glide.with(this).load(photoURL).into(facilityPic)

        findViewById<LinearLayout>(R.id.googleMapsContainer).setOnClickListener {
            if (gmapsLink.isNotEmpty()) startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(gmapsLink)))
            else Toast.makeText(this, "Google Maps link not available", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.submitConcernorIssues).setOnClickListener {
            if (!isUserVerified) { showVerificationRequiredDialog(); return@setOnClickListener }
            showSubmitConcernDialog(facilityId)
        }

        // Allow user to choose a different nearby facility (up to 5km)
        findViewById<TextView>(R.id.chooseDifferentHealthFacility).setOnClickListener {
            showChooseDifferentFacilityDialog()
        }
    }

    // Pharmacies
    private fun loadPharmacies() {
        val container = findViewById<LinearLayout>(R.id.pharmaciesContainer)
        val noPharmaciesText = findViewById<TextView>(R.id.noPharmaciesText)
        container.removeAllViews()

        val lat = userLatitude
        val lon = userLongitude

        fun parseDouble(v: Any?): Double? = when (v) {
            null -> null
            is Number -> v.toDouble()
            is String -> v.trim().toDoubleOrNull()
            is com.google.firebase.firestore.GeoPoint -> v.latitude // (handled below as GeoPoint)
            else -> null
        }

        fun extractLatLng(doc: com.google.firebase.firestore.DocumentSnapshot): Pair<Double, Double>? {
            // Prefer a GeoPoint field named "location" if present
            (doc.get("location") as? com.google.firebase.firestore.GeoPoint)?.let { gp ->
                return Pair(gp.latitude, gp.longitude)
            }

            val la = parseDouble(doc.get("latitude"))
            val lo = parseDouble(doc.get("longitude"))
            if (la == null || lo == null) return null

            // Filter out obviously wrong PH coords (helps when a “2” is missing → 110.x)
            val validLat = la in 4.0..21.5
            val validLng = lo in 116.0..127.5
            if (!validLat || !validLng) return null

            return Pair(la, lo)
        }

        if (lat == null || lon == null || (lat == 0.0 && lon == 0.0)) {
            noPharmaciesText.text = "Set your address to see nearby pharmacies"
            noPharmaciesText.visibility = View.VISIBLE
            pharmaciesLoaded = true
            nearestPharmacyKm = Double.POSITIVE_INFINITY
            maybeRestrictAccessIfFar()
            return
        }

        db.collection("Pharmacies").get()
            .addOnSuccessListener { query ->
                val withDistance = query.documents.mapNotNull { doc ->
                    val coords = extractLatLng(doc) ?: return@mapNotNull null
                    val dKm = haversineDistance(lat, lon, coords.first, coords.second)
                    Triple(doc, dKm, coords)
                }.sortedBy { it.second }
                    .take(3)

                pharmaciesLoaded = true
                nearestPharmacyKm = withDistance.firstOrNull()?.second ?: Double.POSITIVE_INFINITY

                if (withDistance.isEmpty()) {
                    // Nothing valid to show
                    noPharmaciesText.text = "No nearby pharmacies found"
                    noPharmaciesText.visibility = View.VISIBLE
                    container.removeAllViews()
                    maybeRestrictAccessIfFar()
                    return@addOnSuccessListener
                }

                noPharmaciesText.visibility = View.GONE
                container.removeAllViews()

                withDistance.forEach { (doc, distanceKm, coords) ->
                    val item = LayoutInflater.from(this).inflate(R.layout.item_pharmacy, container, false)

                    // Display
                    item.findViewById<TextView>(R.id.pharmacyName).text =
                        doc.getString("name") ?: "Pharmacy"
                    item.findViewById<TextView>(R.id.pharmacyAddress).text =
                        doc.getString("address") ?: "No address"
                    item.findViewById<TextView>(R.id.pharmacyDistance).text =
                        "%.2f km away".format(distanceKm)

                    // Photo
                    val img = item.findViewById<ImageView>(R.id.pharmacyPic)
                    val photoUrl = doc.getString("photoURL").orEmpty()
                    if (photoUrl.isNotEmpty()) {
                        Glide.with(this).load(photoUrl).into(img)
                    } else {
                        img.setImageResource(R.drawable.placeholder_image)
                    }

                    // Maps link (use stored gmapsLink or build from coords)
                    var gmaps = doc.getString("gmapsLink").orEmpty()
                    if (gmaps.isBlank()) {
                        gmaps = "https://www.google.com/maps/search/?api=1&query=${coords.first},${coords.second}"
                    }
                    item.findViewById<LinearLayout>(R.id.googleMapsContainerPharmacy).setOnClickListener {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(gmaps)))
                    }

                    container.addView(item)
                }

                // We still call gating (it may block other features), but list is already rendered.
                maybeRestrictAccessIfFar()
            }
            .addOnFailureListener { e ->
                android.util.Log.e("PHARMACIES", "Error fetching pharmacies", e)
                Toast.makeText(this, "Error loading pharmacies: ${e.message}", Toast.LENGTH_LONG).show()
                pharmaciesLoaded = true
                nearestPharmacyKm = Double.POSITIVE_INFINITY
                noPharmaciesText.text = "Unable to load pharmacies"
                noPharmaciesText.visibility = View.VISIBLE
                maybeRestrictAccessIfFar()
            }
    }

    // Appointments, show real time
    private fun loadAppointments() {
        val list = findViewById<LinearLayout>(R.id.appointmentsListContainer)
        val empty = findViewById<TextView>(R.id.noAppointmentsText)
        list.removeAllViews()
        apptReg?.remove()

        val u = userId ?: return
        apptReg = db.collection("Appointments")
            .whereEqualTo("userId", u)
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.e("APPT", "listen error", err); return@addSnapshotListener }
                val now = Date()
                val items = (snap?.documents ?: emptyList())
                    .mapNotNull { d ->
                        val at = parseApptDate(d) ?: return@mapNotNull null
                        if (at.after(now)) d to at else null
                    }
                    .sortedBy { it.second }

                list.removeAllViews()
                empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE

                for ((d, whenAt) in items) {
                    val v = layoutInflater.inflate(R.layout.item_appointment_reminder, list, false)
                    v.findViewById<TextView>(R.id.appointmentTitle).text =
                        d.getString("details") ?: "Appointment"
                    val dateStr = TimeFmt.fmt(whenAt, "MMM dd, yyyy")
                    val timeStr = TimeFmt.fmt(whenAt, "h:mm a")
                    v.findViewById<TextView>(R.id.appointmentTimeAndDate).text =
                        "$dateStr · $timeStr"

                    // ✅ add the row to the list
                    list.addView(v)
                }
            }
    }

    private fun parseApptDate(d: com.google.firebase.firestore.DocumentSnapshot): Date? {
        d.getTimestamp("dateTime")?.toDate()?.let { return it }
        val dateStr = d.getString("date")?.trim() ?: return null
        val timeStr = (d.getString("time") ?: "00:00").trim()
        val tz = java.util.TimeZone.getTimeZone("Asia/Manila")
        val patterns = listOf(
            "yyyy-MM-dd HH:mm","yyyy-MM-dd H:mm",
            "yyyy/MM/dd HH:mm","yyyy/MM/dd H:mm",
            "yyyy-MMM-dd hh:mm a","yyyy-MMM-dd h:mm a",
            "MM/dd/yyyy HH:mm","MM/dd/yyyy h:mm a"
        )
        for (p in patterns) {
            try {
                val sdf = java.text.SimpleDateFormat(p, java.util.Locale.getDefault())
                sdf.timeZone = tz
                val dt = sdf.parse("$dateStr $timeStr")
                if (dt != null) return dt
            } catch (_: Exception) {}
        }
        return null
    }

    // Chats
    private fun loadConsultationChats() {
        chatsListContainer = findViewById(R.id.chatsListContainer)
        noChatsTv = findViewById(R.id.noConsultationText)

        chatsListContainer.removeAllViews()
        chatsInReg?.remove(); chatsOutReg?.remove()
        lastMsgRegs.values.forEach { it.remove() }; lastMsgRegs.clear()
        threadState.clear()

        noChatsTv.text = "No consultation chats currently"
        noChatsTv.visibility = View.VISIBLE

        val u = userId ?: return

        fun consumeSnapshot(snap: com.google.firebase.firestore.QuerySnapshot?) {
            if (snap == null) return
            for (d in snap.documents) {
                val threadId = d.reference.parent.parent?.id ?: continue
                val fromUid = d.getString("fromUid")
                val toUid = d.getString("toUid")

                // ✅ Determine professional relative to the current user
                val proId = when {
                    fromUid == null && toUid == null -> null
                    fromUid == u -> toUid
                    else -> fromUid
                }

                val lastText = if (d.getString("type") == "appointment") "Appointment scheduled"
                else (d.getString("text") ?: "")
                val ts = d.getTimestamp("timestamp")?.toDate()

                val st = threadState.getOrPut(threadId) { ThreadPreview(proId, lastText, ts) }
                st.professionalId = st.professionalId ?: proId
                if (ts != null && (st.lastTs == null || ts.after(st.lastTs))) {
                    st.lastText = lastText
                    st.lastTs = ts
                }
            }
            renderThreadList()
        }

        chatsInReg = db.collectionGroup("Messages")
            .whereEqualTo("toUid", u)
            .limit(100)
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) {
                    val code = (err as FirebaseFirestoreException).code
                    Log.w("CHATS", "cg IN query error: $code ${err.message}", err)
                    return@addSnapshotListener
                }
                consumeSnapshot(snap)
            }

        chatsOutReg = db.collectionGroup("Messages")
            .whereEqualTo("fromUid", u)
            .limit(100)
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) {
                    val code = (err as FirebaseFirestoreException).code
                    Log.w("CHATS", "cg OUT query error: $code ${err.message}", err)
                    return@addSnapshotListener
                }
                consumeSnapshot(snap)
            }
    }

    private fun renderThreadList() {
        if (!this::chatsListContainer.isInitialized) return
        val listContainer = chatsListContainer
        val rows = threadState.toList().sortedByDescending { it.second.lastTs ?: Date(0) }

        listContainer.removeAllViews()

        if (rows.isEmpty()) {
            noChatsTv.text = "No consultation chats currently"
            noChatsTv.visibility = View.VISIBLE
            return
        } else {
            noChatsTv.visibility = View.GONE
        }

        rows.forEach { (threadId, st) ->
            val row = layoutInflater.inflate(R.layout.item_chat_container, listContainer, false)

            val proId = st.professionalId
            if (!proId.isNullOrEmpty()) {
                db.collection("HealthProfessionals").document(proId).get()
                    .addOnSuccessListener { p ->
                        row.findViewById<TextView>(R.id.nameOfHealthProfessional).text =
                            p.getString("fullName") ?: p.getString("name") ?: "Health Professional"
                        p.getString("imageUrl")?.let { url ->
                            if (url.isNotEmpty()) Glide.with(this).load(url).into(row.findViewById(R.id.profile))
                        }
                    }
            } else {
                row.findViewById<TextView>(R.id.nameOfHealthProfessional).text = "Health Professional"
            }

            // Badge visibility based on referral map
            val fromReferralTv = row.findViewById<TextView>(R.id.fromReferral)
            val isFromReferral = !proId.isNullOrEmpty() && referralFacilityByDoctor.containsKey(proId)
            fromReferralTv.visibility = if (isFromReferral) View.VISIBLE else View.GONE

            row.findViewById<TextView>(R.id.lastMessage).text = st.lastText
            row.findViewById<TextView>(R.id.timeOfLastMessage).text =
                st.lastTs?.let { android.text.format.DateFormat.format("h:mm a", it).toString() } ?: ""

            lastMsgRegs[threadId]?.remove()
            lastMsgRegs[threadId] = db.collection("Messages").document(threadId)
                .collection("Messages")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(1)
                .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { s, e ->
                    if (e != null) return@addSnapshotListener
                    val last = s?.documents?.firstOrNull()
                    val preview = if (last?.getString("type") == "appointment") "Appointment scheduled"
                    else last?.getString("text") ?: ""
                    val ts = last?.getTimestamp("timestamp")?.toDate()
                    st.lastText = preview
                    st.lastTs = ts
                    row.findViewById<TextView>(R.id.lastMessage).text = preview
                    row.findViewById<TextView>(R.id.timeOfLastMessage).text =
                        if (ts != null) android.text.format.DateFormat.format("h:mm a", ts) else ""
                }

            row.setOnClickListener {
                val i = Intent(this, ChatActivity::class.java)
                i.putExtra("THREAD_ID", threadId)
                i.putExtra("PROFESSIONAL_ID", proId)

                // ✅ If this chat is from a referral, switch the header to that pro’s facility
                val refFacility = if (!proId.isNullOrEmpty()) referralFacilityByDoctor[proId] else null
                if (!refFacility.isNullOrEmpty()) {
                    db.collection("HealthFacilities").document(refFacility).get()
                        .addOnSuccessListener { d -> populateHealthFacilityUI(d) }
                }
                chatLauncher.launch(i)
            }

            listContainer.addView(row)
        }
    }

    override fun onStop() {
        super.onStop()
        apptReg?.remove()
        chatsInReg?.remove(); chatsOutReg?.remove()
        lastMsgRegs.values.forEach { it.remove() }; lastMsgRegs.clear()
    }

    // Submit Concern
    private fun showSubmitConcernDialog(facilityId: String) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_submit_concern_or_issue, null)
        val etConcern = dialogView.findViewById<EditText>(R.id.etConcernOrIssue)
        val btnSubmit = dialogView.findViewById<Button>(R.id.btnSubmit)
        val spinner = dialogView.findViewById<Spinner>(R.id.selectHealthProfessional)

        // 1) Load professionals for facility into spinner
        val names = mutableListOf("Select Health Professional")
        val ids = mutableListOf<String?>(null) // index 0 is hint

        db.collection("HealthProfessionals")
            .whereEqualTo("facilityId", facilityId)
            .get()
            .addOnSuccessListener { snap ->
                snap.documents.forEach { d ->
                    val n = d.getString("fullName") ?: d.getString("name") ?: "Health Professional"
                    names.add(n); ids.add(d.id)
                }
                spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
            }
            .addOnFailureListener {
                spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
            }

        val dialog = AlertDialog.Builder(this).setView(dialogView).create()

        // Disable submit until a professional is selected
        btnSubmit.isEnabled = false
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                btnSubmit.isEnabled = position > 0
            }
            override fun onNothingSelected(parent: AdapterView<*>) { btnSubmit.isEnabled = false }
        }

        btnSubmit.setOnClickListener {
            val concernText = etConcern.text.toString().trim()
            if (concernText.isEmpty()) { etConcern.error = "Please enter a concern"; return@setOnClickListener }

            // Profanity check
            val badWord = containsProfanity(concernText)
            if (badWord != null) { etConcern.error = "Please remove inappropriate language"; return@setOnClickListener }

            val idx = spinner.selectedItemPosition
            val selectedProId = ids.getOrNull(idx)
            if (idx <= 0 || selectedProId.isNullOrEmpty()) {
                Toast.makeText(this, "Please select a health professional.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Fetch selected professional to store details
            db.collection("HealthProfessionals").document(selectedProId).get()
                .addOnSuccessListener { pro ->
                    val proName = pro.getString("fullName") ?: pro.getString("name") ?: "Health Professional"
                    val proEmail = pro.getString("email") // may be null

                    // Create consultation directly assigned
                    val concernDoc = hashMapOf(
                        "concernText" to concernText,
                        "facilityId" to facilityId,
                        "userId" to userId,
                        "status" to "assigned", // immediately assigned
                        "timestamp" to FieldValue.serverTimestamp(),
                        "messageStatus" to "unread",
                        "professionalId" to selectedProId,
                        "assignedToDoctorId" to selectedProId,
                        "assignedToDoctorName" to proName,
                        "assignedToDoctorEmail" to proEmail
                    )

                    db.collection("Consultations").add(concernDoc).addOnSuccessListener {
                        dialog.dismiss()
                        showSuccessDialog("Your concern has been submitted and assigned to $proName!")
                    }.addOnFailureListener { e ->
                        Toast.makeText(this, "Failed to submit: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "Failed to fetch professional: ${e.message}", Toast.LENGTH_LONG).show()
                }
        }
        dialog.show()
    }


    // Choose Different Facility (up to 5km from user)
    private fun showChooseDifferentFacilityDialog() {
        val lat = userLatitude
        val lon = userLongitude
        if (lat == null || lon == null) {
            Toast.makeText(this, "Please set your address first.", Toast.LENGTH_LONG).show()
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.dialog_choose_different_facility, null)
        val spinner = view.findViewById<Spinner>(R.id.selectHealthFacility)
        val btnSubmit = view.findViewById<Button>(R.id.btnSubmit)

        val names = mutableListOf("Health Facility")
        val ids = mutableListOf<String?>(null)

        db.collection("HealthFacilities").get().addOnSuccessListener { snap ->
            snap.documents.forEach { d ->
                val fLat = d.getDouble("latitude")
                val fLon = d.getDouble("longitude")
                if (fLat != null && fLon != null) {
                    val km = haversineDistance(lat, lon, fLat, fLon)
                    if (km <= 5.0) {
                        names.add(d.getString("name") ?: "Health Facility")
                        ids.add(d.id)
                    }
                }
            }
            spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        }.addOnFailureListener {
            spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        }

        val dialog = AlertDialog.Builder(this).setView(view).create()

        btnSubmit.setOnClickListener {
            val idx = spinner.selectedItemPosition
            if (idx <= 0 || ids.getOrNull(idx).isNullOrEmpty()) {
                Toast.makeText(this, "Please select a health facility.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val selId = ids[idx]!!
            db.collection("HealthFacilities").document(selId).get()
                .addOnSuccessListener { d ->
                    populateHealthFacilityUI(d)
                    dialog.dismiss()
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "Failed to load facility: ${e.message}", Toast.LENGTH_LONG).show()
                }
        }

        dialog.show()
    }

    private val bannedWords = setOf(
        "shit","fuck","bitch","asshole","bastard","dick","pussy","cunt",
        "slut","whore","faggot","retard","crap","bollocks","wanker","tangina",
        "tanga","putangina","puta"
    )

    private fun containsProfanity(text: String): String? {
        if (text.isBlank()) return null
        val normalized = normalize(text)
        for (bad in bannedWords) {
            val pattern = Regex("\\b${Regex.escape(bad)}\\b", RegexOption.IGNORE_CASE)
            if (pattern.containsMatchIn(normalized)) return bad
        }
        return null
    }

    private fun normalize(s: String): String {
        var t = s.lowercase(Locale.getDefault())
        t = t
            .replace('0', 'o')
            .replace('1', 'i')
            .replace('3', 'e')
            .replace('4', 'a')
            .replace('5', 's')
            .replace('7', 't')
            .replace('@', 'a')
            .replace('$', 's')
        t = Normalizer.normalize(t, Normalizer.Form.NFD)
            .replace("\\p{M}+".toRegex(), "") // strip accents
        return t
    }

    private fun showVerificationRequiredDialog() {
        AlertDialog.Builder(this)
            .setTitle("Verification Required")
            .setMessage("You need to be a verified user before you can submit a concern.")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showSuccessDialog(message: String) {
        AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }
}
