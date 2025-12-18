package com.example.nextgen

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference

data class UsersTb(
    val firstName: String = "",
    val middleName: String = "",
    val lastName: String = "",
    val sex: String = "",
    val birthDate: String = "",
    val phoneNumber: String = "",
    val email: String = "",
    val username: String = "",
    val pwd: String = "",
    val confirmPwd: String = "",

    // App/business fields
    val categoryId: String = "",
    val profilePicUrl: String = "",
    val validIdUrl: String = "",
    val address: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,

    // Verification & role
    val verificationStatus: String = "", // pending, verified, rejected
    val role: String = "user",
    val rejectionReason: String = ""
)

data class Category (
    val categoryId: String = "",
    val categoryName: String = ""
)

data class MedicalInfoTb (
    val pastIllnesses: String = "",
    val surgeriesHospitalizations: String = "",
    val familyMedicalHistory: String = "",
    val allergies: String = "",
    val lifestyle: String = "",
    val occupation: String = ""
)

data class TipsAndGuides(
    val title: String = "",
    val description: String = "",
    val content: String = "",
    val mediaType: String = "",
    val mediaUrl: String = "",
    val expiryDate: Timestamp? = null,
    val timestamp: Timestamp? = null,
    val category: DocumentReference? = null
)

data class ForumPost(
    val postId: String = "",
    val userId: String = "",
    val username: String = "",
    val content: String = "", // question/title
    val description: String = "",
    val timestamp: com.google.firebase.Timestamp? = null,
)

data class ForumReply(
    val replyId: String = "",
    val postId: String = "",
    val adminName: String = "",
    val content: String = "",
    val timestamp: com.google.firebase.Timestamp? = null
)

data class FertilityTracking(
    val periodStart: Long = 0L,
    val cycleLength: Int = 28,
    val periodLength: Int = 5,
    val symptoms: List<SymptomLog> = emptyList()
)

data class SymptomLog(
    val date: com.google.firebase.Timestamp = com.google.firebase.Timestamp.now(),
    val symptoms: List<String> = emptyList()
)
