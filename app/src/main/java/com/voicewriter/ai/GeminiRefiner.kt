package com.voicewriter.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object GeminiRefiner {

    suspend fun processText(
        rawText: String,
        apiKey: String,
        isRefineMode: Boolean,
        sourceLang: LangOption,
        targetLang: LangOption
    ): Result<String> = withContext(Dispatchers.IO) {
        val needsTranslation = sourceLang.aiName != targetLang.aiName
        if (!isRefineMode && !needsTranslation) {
            return@withContext Result.success(rawText)
        }
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("রিফাইন বা অনুবাদের জন্য সেটিংস থেকে ফ্রি Gemini API Key যোগ করুন।")
            )
        }

        val prompt = if (needsTranslation) {
            """
            You are an expert voice-to-text translator and editor.
            The user spoke in ${sourceLang.aiName}.
            1. Clean up speech disfluencies, filler words (like "আ", "মানে", "uh", "um"), and self-corrections.
            2. Translate the intended meaning naturally and accurately into ${targetLang.aiName} with proper punctuation.
            3. Output ONLY the final translated text without quotes, explanations, or markdown.

            Spoken text:
            $rawText
            """.trimIndent()
        } else {
            """
            You are an expert ${sourceLang.aiName} voice-to-text editor.
            Clean up and polish the following dictated text:
            1. Fix spelling errors and add proper punctuation (such as দাঁড়ি '।', commas ',', question marks '?' for Bengali, or standard punctuation for the language).
            2. Remove filler words (e.g. "আ", "মানে", "হুম", "uh", "um") and resolve any mid-sentence self-corrections cleanly.
            3. Preserve the speaker's exact tone and meaning.
            4. Output ONLY the final polished text without quotes, explanations, or markdown.

            Dictated text:
            $rawText
            """.trimIndent()
        }

        try {
            val endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey"
            val url = URL(endpoint)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                connectTimeout = 15000
                readTimeout = 20000
                doOutput = true
            }

            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", prompt)
                            })
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.2)
                })
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(bodyJson.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }

            if (code !in 200..299) {
                return@withContext Result.failure(RuntimeException("API ত্রুটি ($code): $responseText"))
            }

            val json = JSONObject(responseText)
            val resultText = json
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .trim()

            Result.success(resultText)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
