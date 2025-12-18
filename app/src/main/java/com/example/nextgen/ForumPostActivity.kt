package com.example.nextgen

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import android.widget.ImageView

import java.text.SimpleDateFormat
import java.util.Locale

fun formatTimestamp(ts: com.google.firebase.Timestamp?): String {
    return ts?.toDate()?.let {
        SimpleDateFormat("hh:mm a MMM dd, yyyy", Locale.getDefault()).format(it)
    } ?: ""
}

class ForumPostActivity : AppCompatActivity() {
    private lateinit var replyAdapter: ForumReplyAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_forum_post)

        val bottomNavigationView = findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNavigationView.selectedItemId = R.id.nav_forum
        bottomNavigationView.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_dashboard -> {
                    startActivity(Intent(this, DashboardActivity::class.java))
                    overridePendingTransition(0, 0)
                    true
                }
                R.id.nav_medication -> {
                    startActivity(Intent(this, MedicationActivity::class.java))
                    overridePendingTransition(0, 0)
                    true
                }
                R.id.nav_healthFacilities -> {
                    startActivity(Intent(this, HealthFacilitiesActivity::class.java))
                    overridePendingTransition(0, 0)
                    true
                }
                R.id.nav_forum -> true
                else -> false
            }
        }

        // Back Button
        val backBt = findViewById<ImageView>(R.id.back_btn)
        backBt.setOnClickListener {
            startActivity(Intent(this, ForumActivity::class.java))
        }

        val postId = intent.getStringExtra("POST_ID") ?: return

        // Load post details
        val db = FirebaseFirestore.getInstance()
        db.collection("ForumPosts").document(postId).get().addOnSuccessListener { doc ->
            val post = doc.toObject(ForumPost::class.java)
            findViewById<TextView>(R.id.tvPostUser).text = post?.username ?: ""
            findViewById<TextView>(R.id.tvPostTime).text = formatTimestamp(post?.timestamp)
            findViewById<TextView>(R.id.tvPostTitle).text = post?.content ?: ""
            findViewById<TextView>(R.id.tvPostDescription).text = post?.description ?: ""
        }

        // Load replies
        val recyclerView = findViewById<RecyclerView>(R.id.repliesRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)
        replyAdapter = ForumReplyAdapter()
        recyclerView.adapter = replyAdapter

        db.collection("ForumReplies")
            .whereEqualTo("postId", postId)
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .get()
            .addOnSuccessListener { docs ->
                println("Replies found: ${docs.size()}")
                val replies = docs.mapNotNull {
                    println("Reply raw: ${it.data}")
                    it.toObject(ForumReply::class.java)
                }
                println("Replies mapped: $replies")
                replyAdapter.submitList(replies)
            }
            .addOnFailureListener { e ->
                e.printStackTrace()
            }
    }
}
