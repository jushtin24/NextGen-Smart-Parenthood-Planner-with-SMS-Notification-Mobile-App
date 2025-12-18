package com.example.nextgen

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import android.graphics.drawable.Drawable

class TipsAndGuidesActivity : AppCompatActivity() {

    private lateinit var textTitle: TextView
    private lateinit var textDescription: TextView
    private lateinit var textContent: TextView
    private lateinit var imageView: ImageView
    private lateinit var videoView: VideoView
    private lateinit var backBt: ImageView
    private lateinit var loadingSpinner: View

    private var savedVideoPosition: Int = 0
    private var isVideoContent: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tips_and_guides)

        // Bind views
        backBt = findViewById(R.id.backBt)
        textTitle = findViewById(R.id.textTitle)
        textDescription = findViewById(R.id.textDescription)
        textContent = findViewById(R.id.textContent)
        imageView = findViewById(R.id.relevantTipsAndGuidesImageOrVideo)
        videoView = findViewById(R.id.relevantTipsAndGuidesVideo)
        loadingSpinner = findViewById(R.id.mediaLoading)

        backBt.setOnClickListener {
            startActivity(Intent(this, DashboardActivity::class.java))
        }

        // Get tip ID
        val tipId = intent.getStringExtra("TIP_ID") ?: run {
            Toast.makeText(this, "Missing tip id", Toast.LENGTH_SHORT).show()
            finish(); return
        }

        val db = Firebase.firestore
        db.collection("TipsAndGuides").document(tipId).get()
            .addOnSuccessListener { doc ->
                val title = doc.getString("title").orEmpty()
                val description = doc.getString("description").orEmpty()
                val content = doc.getString("content").orEmpty()
                val mediaUrl = doc.getString("mediaUrl").orEmpty()
                val mediaType = (doc.getString("mediaType") ?: doc.getString("type")).orEmpty()

                textTitle.text = title
                textDescription.text = description
                textContent.text = content

                if (mediaUrl.isBlank()) {
                    imageView.visibility = View.GONE
                    videoView.visibility = View.GONE
                    loadingSpinner.visibility = View.GONE
                    return@addOnSuccessListener
                }

                isVideoContent = mediaType.equals("video", ignoreCase = true)
                if (isVideoContent) showVideo(mediaUrl) else showImage(mediaUrl)
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to load tip", Toast.LENGTH_SHORT).show()
            }
    }

    private fun showImage(url: String) {
        videoView.visibility = View.GONE
        imageView.visibility = View.VISIBLE
        loadingSpinner.visibility = View.VISIBLE

        Glide.with(this)
            .load(url)
            .into(object : CustomTarget<Drawable>() {
                override fun onResourceReady(
                    resource: Drawable,
                    transition: Transition<in Drawable>?
                ) {
                    loadingSpinner.visibility = View.GONE
                    imageView.setImageDrawable(resource)
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    super.onLoadFailed(errorDrawable)
                    loadingSpinner.visibility = View.GONE
                    Toast.makeText(this@TipsAndGuidesActivity, "Unable to load image.", Toast.LENGTH_SHORT).show()
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    // no-op
                }
            })
    }

    private fun showVideo(url: String) {
        imageView.visibility = View.GONE
        videoView.visibility = View.VISIBLE
        loadingSpinner.visibility = View.VISIBLE

        val controller = MediaController(this)
        controller.setAnchorView(videoView)
        videoView.setMediaController(controller)
        videoView.setVideoURI(Uri.parse(url))
        videoView.setOnPreparedListener { mp ->
            loadingSpinner.visibility = View.GONE
            mp.isLooping = false
        }
        videoView.setOnErrorListener { _, _, _ ->
            loadingSpinner.visibility = View.GONE
            Toast.makeText(this, "Unable to play video.", Toast.LENGTH_SHORT).show()
            true
        }
        videoView.requestFocus()
    }

    override fun onPause() {
        super.onPause()
        if (isVideoContent && videoView.visibility == View.VISIBLE) {
            savedVideoPosition = videoView.currentPosition
            videoView.pause()
        }
    }

    override fun onResume() {
        super.onResume()
        if (isVideoContent && videoView.visibility == View.VISIBLE) {
            videoView.seekTo(savedVideoPosition)
        }
    }
}
