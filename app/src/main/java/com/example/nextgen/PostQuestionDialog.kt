package com.example.nextgen

import android.app.AlertDialog
import android.app.Dialog
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.fragment.app.DialogFragment
import com.google.firebase.Timestamp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.ktx.Firebase
import java.text.Normalizer
import java.util.Locale

class PostQuestionDialog(val onPosted: () -> Unit) : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val view = layoutInflater.inflate(R.layout.dialog_post_question, null)
        val etTitle = view.findViewById<EditText>(R.id.etTitle)
        val etDescription = view.findViewById<EditText>(R.id.etDescription)
        val btnSubmit = view.findViewById<Button>(R.id.btnSubmit)

        val dialog = AlertDialog.Builder(requireContext()).setView(view).create()

        btnSubmit.setOnClickListener {
            val title = etTitle.text?.toString()?.trim().orEmpty()
            val description = etDescription.text?.toString()?.trim().orEmpty()

            // Requiring inputs
            var hasError = false
            if (title.isBlank()) {
                etTitle.error = "Please enter a title"
                if (!hasError) etTitle.requestFocus()
                hasError = true
            }
            if (description.isBlank()) {
                etDescription.error = "Please enter a description"
                if (!hasError) etDescription.requestFocus()
                hasError = true
            }
            if (hasError) return@setOnClickListener

            // Profanity Check
            containsProfanity(title)?.let { bad ->
                etTitle.error = "Please remove inappropriate language"
                Toast.makeText(requireContext(), "Profanity detected: \"$bad\"", Toast.LENGTH_LONG).show()
                etTitle.requestFocus()
                return@setOnClickListener
            }
            containsProfanity(description)?.let { bad ->
                etDescription.error = "Please remove inappropriate language"
                Toast.makeText(requireContext(), "Profanity detected: \"$bad\"", Toast.LENGTH_LONG).show()
                etDescription.requestFocus()
                return@setOnClickListener
            }

            // Posting
            val db = FirebaseFirestore.getInstance()
            val postId = db.collection("ForumPosts").document().id
            val user = Firebase.auth.currentUser
            val post = ForumPost(
                postId = postId,
                userId = user?.uid ?: "",
                username = user?.displayName ?: "user" + (1000..9999).random(),
                content = title,
                description = description,
                timestamp = Timestamp.now(),
            )

            btnSubmit.isEnabled = false
            db.collection("ForumPosts").document(postId).set(post)
                .addOnSuccessListener {
                    dialog.dismiss()
                    onPosted()
                }
                .addOnFailureListener {
                    btnSubmit.isEnabled = true
                    Toast.makeText(requireContext(), "Failed to post. Please try again.", Toast.LENGTH_LONG).show()
                }
        }

        return dialog
    }

    private val bannedWords = setOf(
        // mild example list; expand as needed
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
}
