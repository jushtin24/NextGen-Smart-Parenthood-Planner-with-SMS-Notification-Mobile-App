package com.example.nextgen

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.*
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.firestore.FirebaseFirestoreException

class ChatActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val uid: String get() = auth.currentUser!!.uid

    private lateinit var threadId: String
    private var professionalId: String? = null

    private var proReg: ListenerRegistration? = null

    private lateinit var rv: RecyclerView
    private lateinit var et: EditText
    private lateinit var btn: Button

    private var reg: ListenerRegistration? = null
    private val adapter = MsgAdapter()

    private var hasOptimistic = false

    // Header elements
    private lateinit var headerName: TextView
    private lateinit var headerAvatar: ImageView
    private lateinit var facilityTv: TextView
    private lateinit var statusTv: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_chat)

        threadId = intent.getStringExtra("THREAD_ID") ?: error("THREAD_ID missing")
        professionalId = intent.getStringExtra("PROFESSIONAL_ID")

        rv = findViewById(R.id.rvMessages)
        et = findViewById(R.id.etMessage)
        btn = findViewById(R.id.btnSend)

        headerName = findViewById(R.id.nameOfHealthProfessional)
        headerAvatar = findViewById(R.id.profile)
        facilityTv = findViewById(R.id.facilityOfHealthProfessional)
        statusTv = findViewById(R.id.statusOfHealthProfessional)

        rv.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rv.adapter = adapter

        btn.isEnabled = professionalId != null
        resolveProfessionalAndBind { btn.isEnabled = true }

        findViewById<ImageView>(R.id.back_btn).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        btn.setOnClickListener { sendText() }
        et.setOnEditorActionListener { _, _, _ -> sendText(); true }

        reg = db.collection("Messages").document(threadId).collection("Messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) {
                    val code = (err as FirebaseFirestoreException).code
                    android.util.Log.e("CHAT", "thread listen error: $code ${err.message}", err)
                    Toast.makeText(this, "Chat error: ${err.message}", Toast.LENGTH_LONG).show()
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener

                val items = snap.documents
                    .sortedBy { d ->
                        d.getTimestamp("timestamp")?.toDate()?.time
                            ?: d.getLong("clientTimeMs")
                            ?: Long.MAX_VALUE
                    }
                    .map { d ->
                        val type = d.getString("type") ?: "text"
                        if (type == "appointment") {
                            // Display rule: appointments are always “Anytime 8:00 AM – 5:00 PM”
                            val dt = d.getTimestamp("dateTime")?.toDate()
                            val fallbackTime = d.getString("time") // e.g. "08:30 AM" or "13:00" etc.
                            val pretty = dt?.let { fmtAsiaManila(it, "h:mm a") } ?: (fallbackTime ?: "")
                            Msg.Appointment(
                                title = d.getString("title")
                                    ?: d.getString("text")
                                    ?: d.getString("details")
                                    ?: "Appointment",
                                date = d.getString("date"),
                                time = pretty,
                                dateTime = dt
                            )
                        } else {
                            Msg.Text(
                                text = d.getString("text") ?: "",
                                isMine = d.getString("fromUid") == uid,
                                // Show something immediately even before serverTimestamp lands
                                time = d.getTimestamp("timestamp")?.toDate()
                                    ?: d.getLong("clientTimeMs")?.let { Date(it) }
                            )
                        }
                    }
                hasOptimistic = false
                adapter.submit(items)
                if (items.isNotEmpty()) rv.post { rv.scrollToPosition(items.size - 1) }
            }

        val root = findViewById<View>(R.id.chatRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(sys.left, sys.top, sys.right, if (imeBottom > 0) imeBottom else sys.bottom)
            insets
        }

        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (!rv.canScrollVertically(-1)) {
                }
            }
        })
    }

    private fun resolveProfessionalAndBind(onResolved: (() -> Unit)? = null) {
        val proId = professionalId
        if (!proId.isNullOrEmpty()) {
            loadProfessionalAndFacility(proId)
            onResolved?.invoke()
            return
        }
        db.collection("Messages").document(threadId).collection("Messages")
            .orderBy("timestamp", Query.Direction.DESCENDING).limit(1)
            .get()
            .addOnSuccessListener { s ->
                val last = s.documents.firstOrNull()
                val otherId = when {
                    last == null -> null
                    last.getString("fromUid") != uid -> last.getString("fromUid")
                    else -> last.getString("toUid")
                }
                if (!otherId.isNullOrEmpty()) {
                    professionalId = otherId
                    loadProfessionalAndFacility(otherId)
                    onResolved?.invoke()
                } else {
                    btn.isEnabled = true
                    Toast.makeText(this, "Recipient unresolved — try sending again", Toast.LENGTH_SHORT).show()
                }
            }
    }

    private fun loadProfessionalAndFacility(id: String) {
        // keep a live listener so availability updates instantly
        proReg?.remove()
        proReg = db.collection("HealthProfessionals").document(id)
            .addSnapshotListener { p, _ ->
                if (p == null || !p.exists()) return@addSnapshotListener

                val name = p.getString("fullName") ?: p.getString("name") ?: "Health Professional"
                headerName.text = name
                p.getString("imageUrl")?.let { url ->
                    if (url.isNotEmpty()) Glide.with(this).load(url).into(headerAvatar)
                }

                // === Availability badge from boolean field ===
                val isAvailable = p.getBoolean("available") == true
                if (isAvailable) {
                    statusTv.text = "Available"
                    statusTv.setBackgroundResource(R.drawable.available_bg)
                } else {
                    statusTv.text = "Not Available"
                    statusTv.setBackgroundResource(R.drawable.not_available_bg)
                }

                // Preferred facility: use referral facility first, else pro’s own facility
                val ownFacilityId = p.getString("facilityId")
                tryApplyReferralFacilityFirst(id, ownFacilityId) { finalFacilityId ->
                    if (finalFacilityId == null) {
                        facilityTv.text = "Facility unavailable"
                    } else {
                        db.collection("HealthFacilities").document(finalFacilityId).get()
                            .addOnSuccessListener { f ->
                                facilityTv.text = f.getString("name") ?: "Facility"
                            }
                            .addOnFailureListener { facilityTv.text = "Facility" }
                    }
                }
            }
    }
    
    private fun tryApplyReferralFacilityFirst(
        proId: String,
        fallbackFacilityId: String?,
        set: (String?) -> Unit
    ) {
        db.collection("Referrals")
            .whereEqualTo("userId", uid)
            .whereEqualTo("originalProfessionalId", proId)
            .whereEqualTo("active", true)
            .limit(1)
            .get()
            .addOnSuccessListener { s ->
                val doc = s.documents.firstOrNull()
                val referredFacilityId = doc?.getString("referredFacilityId")
                set(referredFacilityId ?: fallbackFacilityId)
            }
            .addOnFailureListener {
                set(fallbackFacilityId)
            }
    }

    private fun sendText() {
        val body = et.text.toString().trim()
        val proId = professionalId
        if (body.isEmpty()) return
        if (proId.isNullOrEmpty()) {
            Toast.makeText(this, "Resolving recipient… try again in a moment", Toast.LENGTH_SHORT).show()
            return
        }
        btn.isEnabled = false

        if (!hasOptimistic) {
            hasOptimistic = true
            adapter.appendOptimistic(Msg.Text(text = body, isMine = true, time = Date()))
            rv.post { rv.scrollToPosition(adapter.itemCount - 1) }
        }
        et.setText("")

        val nowMs = System.currentTimeMillis()
        val msg = hashMapOf(
            "from" to "patient",
            "fromUid" to uid,
            "toUid" to proId,
            "type" to "text",
            "text" to body,
            "timestamp" to FieldValue.serverTimestamp(),
            "clientTimeMs" to nowMs
        )

        db.collection("Messages").document(threadId).collection("Messages")
            .add(msg)
            .addOnSuccessListener {
                db.collection("Consultations")
                    .whereEqualTo("userId", uid)
                    .whereEqualTo("professionalId", proId)
                    .limit(1)
                    .get()
                    .addOnSuccessListener { s ->
                        s.documents.firstOrNull()?.reference?.update(
                            mapOf(
                                "lastMessage" to body,
                                "timestamp" to FieldValue.serverTimestamp()
                            )
                        )
                    }
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Send failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
            .addOnCompleteListener {
                btn.isEnabled = true
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        reg?.remove()
        proReg?.remove()
    }

    override fun onResume() {
        super.onResume()
        com.example.nextgen.push.ForegroundState.currentChatThreadId = threadId
    }
    override fun onPause() {
        super.onPause()
        com.example.nextgen.push.ForegroundState.currentChatThreadId = null
    }
}

sealed class Msg {
    data class Text(val text: String, val isMine: Boolean, val time: Date?) : Msg()
    data class Appointment(
        val title: String,
        val date: String?,
        val time: String?,
        val dateTime: Date?
    ) : Msg()
}

private class MsgAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private val data = mutableListOf<Msg>()

    fun submit(items: List<Msg>) {
        data.clear()
        data.addAll(items)
        notifyDataSetChanged()
    }

    fun appendOptimistic(m: Msg.Text) {
        data.add(m)
        notifyItemInserted(data.lastIndex)
    }

    override fun getItemViewType(position: Int): Int = when (val m = data[position]) {
        is Msg.Text -> if (m.isMine) 1 else 0
        is Msg.Appointment -> 2
    }

    override fun onCreateViewHolder(p: ViewGroup, vt: Int): RecyclerView.ViewHolder =
        when (vt) {
            0 -> object : RecyclerView.ViewHolder(
                LayoutInflater.from(p.context).inflate(R.layout.item_message_text_left, p, false)
            ) {}
            1 -> object : RecyclerView.ViewHolder(
                LayoutInflater.from(p.context).inflate(R.layout.item_message_text_right, p, false)
            ) {}
            else -> object : RecyclerView.ViewHolder(
                LayoutInflater.from(p.context).inflate(R.layout.item_message_appointment, p, false)
            ) {}
        }

    override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
        when (val m = data[pos]) {
            is Msg.Text -> {
                h.itemView.findViewById<TextView>(R.id.tv).text = m.text
                h.itemView.findViewById<TextView>(R.id.tvTime).text =
                    m.time?.let { fmtAsiaManila(it, "h:mm a") } ?: ""
            }
            is Msg.Appointment -> {
                val title = h.itemView.findViewById<TextView>(R.id.title)
                val sub1 = h.itemView.findViewById<TextView>(R.id.sub1)
                val sub2 = h.itemView.findViewById<TextView>(R.id.sub2)
                title.text = m.title

                if (m.dateTime != null) {
                    sub1.text = fmtAsiaManila(m.dateTime, "MMM dd, yyyy")
                } else {
                    sub1.text = m.date ?: ""
                }
                sub2.text = if (!m.time.isNullOrBlank()) m.time else "Set time unavailable"
            }
        }
    }

    override fun getItemCount(): Int = data.size
}

private fun fmtAsiaManila(date: Date, pattern: String = "MMM dd, yyyy h:mm a"): String {
    val sdf = SimpleDateFormat(pattern, Locale.getDefault())
    sdf.timeZone = TimeZone.getTimeZone("Asia/Manila")
    return sdf.format(date)
}
