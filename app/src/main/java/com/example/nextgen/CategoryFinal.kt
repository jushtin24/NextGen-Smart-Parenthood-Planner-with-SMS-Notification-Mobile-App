package com.example.nextgen

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class CategoryFinal : AppCompatActivity() {

    private lateinit var finalizeBt: Button
    private lateinit var textCategory: TextView
    private lateinit var choosenCategory: LinearLayout
    private lateinit var secondCategory: LinearLayout
    private lateinit var thirdCategory: LinearLayout
    private lateinit var textCategory2: TextView
    private lateinit var textCategory3: TextView
    private lateinit var textAnnouncement: TextView
    private lateinit var firstPic: ImageView
    private lateinit var secondPic: ImageView
    private lateinit var thirdPic: ImageView
    private lateinit var textCategoryInfo: TextView

    private lateinit var auth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore

    // Map categories to background and image resources
    private val bgMap = mapOf(
        "Preventing Pregnancy" to R.drawable.blue_bg,
        "Planning for Pregnancy" to R.drawable.green_bg,
        "Exploring Options" to R.drawable.dark_grey_bg
    )

    private val imgMap = mapOf(
        "Preventing Pregnancy" to R.drawable.preventing,
        "Planning for Pregnancy" to R.drawable.planning,
        "Exploring Options" to R.drawable.exploring_options
    )

    private val infoMap by lazy {
        mapOf(
            "Preventing Pregnancy" to getString(R.string.preventingInfo),
            "Planning for Pregnancy" to getString(R.string.planningInfo),
            "Exploring Options" to getString(R.string.exploringInfo)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_category_final)

        // View bindings
        finalizeBt = findViewById(R.id.finalizeBt)
        textCategory = findViewById(R.id.textCategory)
        secondCategory = findViewById(R.id.secondCategory)
        thirdCategory = findViewById(R.id.thirdCategory)
        textCategory2 = findViewById(R.id.textCategory2)
        textCategory3 = findViewById(R.id.textCategory3)
        textAnnouncement = findViewById(R.id.textAnnouncement)
        textCategoryInfo = findViewById(R.id.textCategoryInfo)
        firstPic = findViewById(R.id.firstPic)
        secondPic = findViewById(R.id.secondPic)
        thirdPic = findViewById(R.id.thirdPic)
        choosenCategory = findViewById(R.id.choosenCategory)


        auth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()

        // Get passed values or use default
        val chosen = intent.getStringExtra("chosen") ?: "Exploring Options"
        val second = intent.getStringExtra("second") ?: "Planning for Pregnancy"
        val third = intent.getStringExtra("third") ?: "Preventing Pregnancy"

        textCategory.text = chosen
        textCategory2.text = second
        textCategory3.text = third

        choosenCategory.setBackgroundResource(bgMap[textCategory.text.toString()] ?: 0)
        updateCategoryDisplay()

        secondCategory.setOnClickListener {
            // Swap textCategory <-> textCategory2
            val temp = textCategory.text
            textCategory.text = textCategory2.text
            textCategory2.text = temp
            updateCategoryDisplay()
        }

        thirdCategory.setOnClickListener {
            val temp = textCategory.text
            textCategory.text = textCategory3.text
            textCategory3.text = temp
            updateCategoryDisplay()
        }

        finalizeBt.setOnClickListener {
            val selectedCategoryName = textCategory.text.toString().trim()
            saveCategoryToFirestore(selectedCategoryName)
        }
    }

    private fun updateCategoryDisplay() {
        val currentMain = textCategory.text.toString()
        val currentSecond = textCategory2.text.toString()
        val currentThird = textCategory3.text.toString()

        // Update main
        textCategoryInfo.text = infoMap[currentMain] ?: ""
        firstPic.setImageResource(imgMap[currentMain] ?: 0)
        choosenCategory.setBackgroundResource(bgMap[currentMain] ?: 0) // ← Add this line

        // Update second
        secondPic.setImageResource(imgMap[currentSecond] ?: 0)
        secondCategory.setBackgroundResource(bgMap[currentSecond] ?: 0)

        // Update third
        thirdPic.setImageResource(imgMap[currentThird] ?: 0)
        thirdCategory.setBackgroundResource(bgMap[currentThird] ?: 0)
    }

    private fun saveCategoryToFirestore(categoryName: String) {
        val categoryName = categoryName.trim()
        val userId = auth.currentUser?.uid ?: return

        Log.d("CategoryFinal", "Querying Firestore for category: '$categoryName'")
        firestore.collection("Categories")
            .get()
            .addOnSuccessListener { snapshot ->
                val match = snapshot.documents.firstOrNull { doc ->
                    doc.getString("categoryName")?.trim()?.equals(categoryName, ignoreCase = true) == true
                }

                if (match != null) {
                    val categoryId = match.id

                    firestore.collection("NextGen")
                        .document(userId)
                        .update("categoryId", categoryId)
                        .addOnSuccessListener {
                            Toast.makeText(this, "Category saved!", Toast.LENGTH_SHORT).show()
                            startActivity(Intent(this, Medical_InfoActivity::class.java))
                        }
                        .addOnFailureListener {
                            Toast.makeText(this, "Failed to save category.", Toast.LENGTH_SHORT).show()
                        }
                } else {
                    Toast.makeText(this, "Category not found in database.", Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener {
                Toast.makeText(this, "Error finding category.", Toast.LENGTH_SHORT).show()
            }
    }
}
