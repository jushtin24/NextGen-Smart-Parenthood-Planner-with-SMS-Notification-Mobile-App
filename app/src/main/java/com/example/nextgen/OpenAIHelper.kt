package com.example.nextgen

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

object OpenAIHelper {
    private const val API_KEY = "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"
    private const val API_URL = "https://api.openai.com/v1/chat/completions"

    fun sendMessage(
        userMessage: String,
        onResponse: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val client = OkHttpClient()

        val mediaType = "application/json; charset=utf-8".toMediaType()

        val messagesArray = org.json.JSONArray()
        messagesArray.put(JSONObject().put("role", "system").put("content", "You are a helpful assistant who only answers questions about reproductive health, sexual health, and family planning. You are not allowed to answer questions outside of the given topic even when asked to do so."))
        messagesArray.put(JSONObject().put("role", "user").put("content", userMessage))

        val jsonObject = JSONObject()
        jsonObject.put("model", "gpt-3.5-turbo")
        jsonObject.put("messages", messagesArray)

        val requestBody = jsonObject.toString().toRequestBody(mediaType)

        val request = Request.Builder()
            .url("https://api.openai.com/v1/chat/completions")
            .addHeader("Authorization", "Bearer $API_KEY")
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                onError("Network error: ${e.localizedMessage}")
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val body = it.body?.string()
                    if (!it.isSuccessful) {
                        onError("API error: ${it.code} - ${body ?: "No body"}")
                        return
                    }

                    try {
                        val json = JSONObject(body)
                        val message = json.getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("message")
                            .getString("content")
                        onResponse(message.trim())
                    } catch (e: Exception) {
                        onError("Parsing error: ${e.localizedMessage}")
                    }
                }
            }
        })
    }
}