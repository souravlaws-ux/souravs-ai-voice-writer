package com.voicewriter.ai

import android.content.Context

data class LangOption(val label: String, val speechCode: String, val aiName: String)

object AppLanguages {
    val list = listOf(
        LangOption("বাংলা", "bn-BD", "Bengali"),
        LangOption("English", "en-US", "English"),
        LangOption("العربية", "ar-SA", "Arabic"),
        LangOption("हिन्दी", "hi-IN", "Hindi"),
        LangOption("اردو", "ur-PK", "Urdu"),
        LangOption("中文", "zh-CN", "Chinese"),
        LangOption("Español", "es-ES", "Spanish"),
        LangOption("Français", "fr-FR", "French"),
        LangOption("Deutsch", "de-DE", "German"),
        LangOption("日本語", "ja-JP", "Japanese"),
        LangOption("한국어", "ko-KR", "Korean"),
        LangOption("Türkçe", "tr-TR", "Turkish"),
        LangOption("فارسی", "fa-IR", "Persian")
    )
}

class PrefsManager(context: Context) {
    private val prefs = context.getSharedPreferences("voice_writer_prefs", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_api_key", value.trim()).apply()

    var isRefineMode: Boolean
        get() = prefs.getBoolean("is_refine_mode", true)
        set(value) = prefs.edit().putBoolean("is_refine_mode", value).apply()

    var sourceLangIndex: Int
        get() = prefs.getInt("source_lang_idx", 0)
        set(value) = prefs.edit().putInt("source_lang_idx", value).apply()

    var targetLangIndex: Int
        get() = prefs.getInt("target_lang_idx", 0)
        set(value) = prefs.edit().putInt("target_lang_idx", value).apply()

    var isFloatingRunning: Boolean
        get() = prefs.getBoolean("floating_running", false)
        set(value) = prefs.edit().putBoolean("floating_running", value).apply()

    fun getSourceLang(): LangOption = AppLanguages.list.getOrElse(sourceLangIndex) { AppLanguages.list[0] }
    fun getTargetLang(): LangOption = AppLanguages.list.getOrElse(targetLangIndex) { AppLanguages.list[0] }
}
