package com.example.nextgen

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.*
import android.view.*
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class ChatHeadService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var chatHeadView: View

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dpToPx(dp: Int): Int {
        val density = resources.displayMetrics.density
        return (dp * density).toInt()
    }

    private fun scrollToBottom() {
        val scroll = chatHeadView.findViewById<ScrollView>(R.id.scrollArea)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun simulateUserQuerySubmission(query: String) {
        val chatContainer = chatHeadView.findViewById<LinearLayout>(R.id.chatContainer)

        val userTextView = TextView(this).apply {
            text = query
            setPadding(30, 30, 30, 30)
            setTextColor(resources.getColor(android.R.color.white))
            setBackgroundResource(R.drawable.query_bg)
            textSize = 13f
            typeface = resources.getFont(R.font.inter)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
                topMargin = 40; bottomMargin = 20
            }
        }
        chatContainer.addView(userTextView)

        val aiTextView = TextView(this).apply {
            text = "Typing..."
            setPadding(30, 30, 30, 30)
            setTextColor(resources.getColor(android.R.color.black))
            setBackgroundResource(R.drawable.chatbot_text)
            textSize = 13f
            typeface = resources.getFont(R.font.inter)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.START
                topMargin = 20; bottomMargin = 10
            }
        }
        chatContainer.addView(aiTextView)
        scrollToBottom()

        OpenAIHelper.sendMessage(
            userMessage = query,
            onResponse = { reply ->
                Handler(Looper.getMainLooper()).post {
                    aiTextView.text = reply
                    scrollToBottom()
                }
            },
            onError = { error ->
                Handler(Looper.getMainLooper()).post {
                    aiTextView.text = "Error: $error"
                    scrollToBottom()
                }
            }
        )
    }

    override fun onCreate() {
        super.onCreate()

        chatHeadView = LayoutInflater.from(this).inflate(R.layout.floating_chat_layout, null)
        chatHeadView.findViewById<ImageView>(R.id.exitBt).setOnClickListener { stopSelf() }

        val displayMetrics = resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels

        val targetWidth = minOf(screenWidth, dpToPx(357))

        val MARGIN_TOP_DP = 25
        val marginTopPx = dpToPx(MARGIN_TOP_DP)

        val targetHeight = (screenHeight / 2) - marginTopPx

        val params = WindowManager.LayoutParams(
            targetWidth,
            targetHeight,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING

        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.x = 0
        params.y = marginTopPx

        params.dimAmount = 0.6f
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager.addView(chatHeadView, params)

        val suggestions = listOf(
            "What is family planning?",
            "How can I improve my reproductive health?",
            "What are safe sex practices?"
        )

        val chatContainer = chatHeadView.findViewById<LinearLayout>(R.id.chatContainer)
        val input = chatHeadView.findViewById<EditText>(R.id.etMessage)
        val openingChatIndex = chatContainer.indexOfChild(chatHeadView.findViewById(R.id.openingChat))

        suggestions.take(3).forEach { suggestionText ->
            val suggestionView = TextView(this).apply {
                text = suggestionText
                setPadding(30, 30, 30, 30)
                setBackgroundResource(R.drawable.suggested_questions_bg)
                textSize = 13f
                setTextColor(resources.getColor(android.R.color.black))
                typeface = resources.getFont(R.font.inter)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER
                    setMargins(10, 20, 10, 20)
                }
                setOnClickListener {
                    val childrenToRemove = mutableListOf<View>()
                    for (i in 0 until chatContainer.childCount) {
                        val child = chatContainer.getChildAt(i)
                        if (child is TextView &&
                            child.background.constantState ==
                            resources.getDrawable(R.drawable.suggested_questions_bg).constantState
                        ) childrenToRemove.add(child)
                    }
                    childrenToRemove.forEach { chatContainer.removeView(it) }
                    simulateUserQuerySubmission(suggestionText)
                }
            }
            chatContainer.addView(suggestionView, openingChatIndex + 1)
        }

        chatHeadView.findViewById<ImageView>(R.id.sendBt).setOnClickListener {
            val userInput = input.text.toString().trim()
            if (userInput.isEmpty()) return@setOnClickListener
            input.setText("")

            val chatContainer2 = chatHeadView.findViewById<LinearLayout>(R.id.chatContainer)

            val userTextView = TextView(this).apply {
                text = userInput
                setPadding(30, 30, 30, 30)
                setTextColor(resources.getColor(android.R.color.white))
                setBackgroundResource(R.drawable.query_bg)
                textSize = 13f
                typeface = resources.getFont(R.font.inter)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.END
                    topMargin = 20; bottomMargin = 20
                }
            }
            chatContainer2.addView(userTextView)

            val aiTextView = TextView(this).apply {
                text = "Typing..."
                setPadding(30, 30, 30, 30)
                setTextColor(resources.getColor(android.R.color.black))
                setBackgroundResource(R.drawable.chatbot_text)
                textSize = 13f
                typeface = resources.getFont(R.font.inter)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.START
                    topMargin = 20; bottomMargin = 20
                }
            }
            chatContainer2.addView(aiTextView)
            scrollToBottom()

            OpenAIHelper.sendMessage(
                userMessage = userInput,
                onResponse = { reply ->
                    Handler(Looper.getMainLooper()).post {
                        aiTextView.text = reply
                        scrollToBottom()
                    }
                },
                onError = { error ->
                    Handler(Looper.getMainLooper()).post {
                        aiTextView.text = "Error: $error"
                        scrollToBottom()
                    }
                }
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::chatHeadView.isInitialized) windowManager.removeView(chatHeadView)
    }

    private fun isHealthRelated(query: String): Boolean {
        val allowedTopics = listOf(
            "pregnancy", "contraception", "birth control", "family planning", "safe sex",
            "STDs", "STIs", "reproductive health", "menstruation", "fertility",
            "sexual health", "condoms", "ovulation", "period", "vasectomy", "abstinence",
            "reproductive rights", "pregnancy symptoms", "prenatal", "postpartum"
        )
        val lowerQuery = query.lowercase()
        return allowedTopics.any { lowerQuery.contains(it) }
    }
}
