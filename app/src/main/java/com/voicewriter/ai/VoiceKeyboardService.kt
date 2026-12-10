package com.voicewriter.ai

import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class VoiceKeyboardService : InputMethodService() {

    private lateinit var prefs: PrefsManager
    private lateinit var speechHelper: SpeechHelper
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())

    private lateinit var kbBtnMode: Button
    private lateinit var kbTvLangPair: TextView
    private lateinit var kbTvStatus: TextView
    private lateinit var kbBtnMic: ImageButton

    override fun onCreateInputView(): View {
        prefs = PrefsManager(this)
        val view = layoutInflater.inflate(R.layout.keyboard_view, null)

        kbBtnMode = view.findViewById(R.id.kbBtnMode)
        kbTvLangPair = view.findViewById(R.id.kbTvLangPair)
        kbTvStatus = view.findViewById(R.id.kbTvStatus)
        kbBtnMic = view.findViewById(R.id.kbBtnMic)

        speechHelper = SpeechHelper(
            context = this,
            onPartial = { partial ->
                kbTvStatus.text = partial
            },
            onResult = { rawText ->
                val source = prefs.getSourceLang()
                val target = prefs.getTargetLang()
                if (prefs.isRefineMode || source.aiName != target.aiName) {
                    kbTvStatus.text = "AI গুছিয়ে দিচ্ছে..."
                    serviceScope.launch {
                        val res = GeminiRefiner.processText(
                            rawText = rawText,
                            apiKey = prefs.apiKey,
                            isRefineMode = prefs.isRefineMode,
                            sourceLang = source,
                            targetLang = target
                        )
                        res.onSuccess { refined ->
                            currentInputConnection?.commitText("$refined ", 1)
                            kbTvStatus.text = "বসে গেছে! আবার বলতে ট্যাপ করুন"
                        }.onFailure { err ->
                            currentInputConnection?.commitText("$rawText ", 1)
                            kbTvStatus.text = err.message ?: "API এরর"
                        }
                    }
                } else {
                    currentInputConnection?.commitText("$rawText ", 1)
                    kbTvStatus.text = "বসে গেছে! আবার বলতে ট্যাপ করুন"
                }
            },
            onError = { err ->
                kbTvStatus.text = err
            },
            onListeningStateChanged = { listening ->
                kbBtnMic.setBackgroundResource(
                    if (listening) R.drawable.bg_mic_circle_listening else R.drawable.bg_mic_circle
                )
                if (listening) {
                    kbTvStatus.text = "● শুনছি... শেষ হলে ট্যাপ করুন"
                }
            }
        )

        refreshLabels()

        kbBtnMode.setOnClickListener {
            prefs.isRefineMode = !prefs.isRefineMode
            refreshLabels()
        }

        view.findViewById<ImageButton>(R.id.kbBtnSettings).setOnClickListener {
            val intent = Intent(this, SettingsActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }

        kbBtnMic.setOnClickListener {
            if (speechHelper.isListening) {
                speechHelper.stopListening()
            } else {
                speechHelper.startListening(prefs.getSourceLang().speechCode)
            }
        }

        view.findViewById<Button>(R.id.kbBtnCancel).setOnClickListener {
            speechHelper.stopListening()
            kbTvStatus.text = "বাতিল হয়েছে"
        }

        view.findViewById<Button>(R.id.kbKeySwitch).setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        view.findViewById<Button>(R.id.kbKeyComma).setOnClickListener {
            currentInputConnection?.commitText(", ", 1)
        }

        view.findViewById<Button>(R.id.kbKeySpace).setOnClickListener {
            currentInputConnection?.commitText(" ", 1)
        }

        view.findViewById<Button>(R.id.kbKeyDari).setOnClickListener {
            currentInputConnection?.commitText("। ", 1)
        }

        view.findViewById<Button>(R.id.kbKeyBackspace).setOnClickListener {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }

        view.findViewById<Button>(R.id.kbKeyEnter).setOnClickListener {
            currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }

        return view
    }

    override fun onStartInputView(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (::prefs.isInitialized) {
            refreshLabels()
        }
    }

    private fun refreshLabels() {
        kbBtnMode.text = if (prefs.isRefineMode) "✦ রিফাইন" else "সাধারণ"
        kbTvLangPair.text = "${prefs.getSourceLang().label} → ${prefs.getTargetLang().label}"
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::speechHelper.isInitialized) {
            speechHelper.stopListening()
        }
    }
}
