package com.example.nextgen

import android.app.Activity
import android.content.Intent
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

object AvatarLoader {
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    fun bind(
        activity: Activity,
        imageView: ImageView,
        placeholderRes: Int = R.drawable.placeholder_image,
        openProfileOnClick: Boolean = true
    ) {
        // Place holder image if there is no profile pic
        imageView.setImageResource(placeholderRes)

        val uid = auth.currentUser?.uid
        if (uid == null) {
            if (openProfileOnClick) {
                imageView.setOnClickListener {
                    activity.startActivity(Intent(activity, UserProfileActivity::class.java))
                }
            }
            return
        }

        db.collection("NextGen").document(uid).get()
            .addOnSuccessListener { doc ->
                val url = doc.getString("profilePicUrl")
                if (!url.isNullOrEmpty()) {
                    Glide.with(activity)
                        .load(url)
                        .placeholder(placeholderRes)
                        .error(placeholderRes)
                        .into(imageView)
                } else {
                    imageView.setImageResource(placeholderRes)
                }
            }
            .addOnFailureListener {
                imageView.setImageResource(placeholderRes)
            }

        if (openProfileOnClick) {
            imageView.setOnClickListener {
                activity.startActivity(Intent(activity, UserProfileActivity::class.java))
            }
        }
    }
}
