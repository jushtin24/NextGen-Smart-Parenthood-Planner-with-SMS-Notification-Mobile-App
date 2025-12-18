package com.example.nextgen

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.addTextChangedListener
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlin.math.abs
import java.util.Locale

class ForumActivity : AppCompatActivity() {
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: ForumPostAdapter
    private lateinit var searchBar: EditText

    override fun onResume() {
        super.onResume()
        val userProfile = findViewById<ImageView>(R.id.profile)
        AvatarLoader.bind(this, userProfile)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_forum)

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

        recyclerView = findViewById(R.id.forumRecyclerView)
        searchBar = findViewById(R.id.forumSearchBar)
        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = ForumPostAdapter { postId ->
            val i = Intent(this, ForumPostActivity::class.java)
            i.putExtra("POST_ID", postId)
            startActivity(i)
        }
        recyclerView.adapter = adapter

        findViewById<android.view.View>(R.id.btnAskQuestion).setOnClickListener {
            PostQuestionDialog {
                loadPosts(searchBar.text.toString())
            }.show(supportFragmentManager, "AskQuestion")
        }

        loadPosts("")

        searchBar.addTextChangedListener {
            loadPosts(it?.toString() ?: "")
        }
    }

    private fun loadPosts(queryText: String) {
        val db = FirebaseFirestore.getInstance()
        db.collection("ForumPosts")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener { docs ->
                val posts = docs.map { doc ->
                    val postId = doc.id
                    val content = doc.getString("content") ?: ""
                    val description = doc.getString("description") ?: ""
                    val timestamp = doc.getTimestamp("timestamp") as? Timestamp

                    val rawUserId: String? = doc.getString("userId")
                    val userId = rawUserId ?: ""

                    var username = doc.getString("username") ?: ""

                    if (username.isBlank()) {
                        username = makeAlias(rawUserId)

                        db.collection("ForumPosts").document(postId)
                            .update("username", username)
                            .addOnFailureListener { /* ignore; UI already has a value */ }
                    }

                    ForumPost(
                        postId = postId,
                        content = content,
                        description = description,
                        timestamp = timestamp,
                        userId = userId,
                        username = username
                    )
                }

                adapter.submitList(
                    posts.filter {
                        it.content.contains(queryText, true) ||
                                it.description.contains(queryText, true)
                    }
                )
            }
    }

    private fun makeAlias(userId: String?): String {
        val n = kotlin.math.abs(userId?.hashCode() ?: 0) % 10_000
        return "user" + n.toString().padStart(4, '0')
    }
}
