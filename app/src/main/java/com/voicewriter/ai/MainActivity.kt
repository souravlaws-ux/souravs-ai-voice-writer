package com.voicewriter.ai

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: PrefsManager
    private lateinit var speechHelper: SpeechHelper
    private val uiScope = CoroutineScope(Dispatchers.Main + Job())

    private lateinit var btnModeNormal: Button
    private lateinit var btnModeRefine: Button
    private lateinit var spinnerSource: Spinner
    private lateinit var spinnerTarget: Spinner
    private lateinit var btnMainMic: ImageButton
    private lateinit var tvStatus: TextView
    private lateinit var etResult: EditText
    private lateinit var tvKeyboardStatus: TextView
    private lateinit var tvFloatingStatus: TextView

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceCapture()
        } else {
            Toast.makeText(this, "ভয়েস টাইপিংয়ের জন্য মাইক্রোফোন অনুমতি দিন", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = PrefsManager(this)

        btnModeNormal = findViewById(R.id.btnModeNormal)
        btnModeRefine = findViewById(R.id.btnModeRefine)
        spinnerSource = findViewById(R.id.spinnerSourceLang)
        spinnerTarget = findViewById(R.id.spinnerTargetLang)
        btnMainMic = findViewById(R.id.btnMainMic)
        tvStatus = findViewById(R.id.tvStatus)
        etResult = findViewById(R.id.etResult)
        tvKeyboardStatus = findViewById(R.id.tvKeyboardStatus)
        tvFloatingStatus = findViewById(R.id.tvFloatingStatus)

        setupSpinners()
        setupModeButtons()
        setupSpeechHelper()

        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        findViewById<ImageButton>(R.id.btnSwapLang).setOnClickListener {
            val s = spinnerSource.selectedItemPosition
            val t = spinnerTarget.selectedItemPosition
            spinnerSource.setSelection(t)
            spinnerTarget.setSelection(s)
        }

        btnMainMic.setOnClickListener {
            if (speechHelper.isListening) {
                speechHelper.stopListening()
            } else {
                checkMicAndStart()
            }
        }

        findViewById<TextView>(R.id.btnCopy).setOnClickListener {
            val text = etResult.text.toString()
            if (text.isNotBlank()) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("VoiceWriter", text))
                Toast.makeText(this, "কপি হয়েছে", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<TextView>(R.id.btnShare).setOnClickListener {
            val text = etResult.text.toString()
            if (text.isNotBlank()) {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                startActivity(Intent.createChooser(share, "শেয়ার করুন"))
            }
        }

        findViewById<TextView>(R.id.btnClear).setOnClickListener {
            etResult.setText("")
        }

        findViewById<LinearLayout>(R.id.cardKeyboardToggle).setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
            if (!enabled) {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            } else {
                imm.showInputMethodPicker()
            }
        }

        findViewById<LinearLayout>(R.id.cardFloatingToggle).setOnClickListener {
            toggleFloatingMic()
        }
    }

    override fun onResume() {
        super.onResume()
        updateTogglesUI()
    }

    private fun setupSpinners() {
        val labels = AppLanguages.list.map { it.label }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerSource.adapter = adapter
        spinnerTarget.adapter = adapter

        spinnerSource.setSelection(prefs.sourceLangIndex)
        spinnerTarget.setSelection(prefs.targetLangIndex)

        spinnerSource.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                prefs.sourceLangIndex = pos
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        spinnerTarget.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                prefs.targetLangIndex = pos
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun setupModeButtons() {
        updateModeButtonsUI()
        btnModeNormal.setOnClickListener {
            prefs.isRefineMode = false
            updateModeButtonsUI()
        }
        btnModeRefine.setOnClickListener {
            prefs.isRefineMode = true
            updateModeButtonsUI()
        }
    }

    private fun updateModeButtonsUI() {
        if (prefs.isRefineMode) {
            btnModeRefine.setBackgroundColor(ContextCompat.getColor(this, R.color.primary_red_light))
            btnModeNormal.setBackgroundColor(ContextCompat.getColor(this, R.color.card_white))
        } else {
            btnModeNormal.setBackgroundColor(ContextCompat.getColor(this, R.color.primary_red_light))
            btnModeRefine.setBackgroundColor(ContextCompat.getColor(this, R.color.card_white))
        }
    }

    private fun setupSpeechHelper() {
        speechHelper = SpeechHelper(
            context = this,
            onPartial = { partial ->
                etResult.setText(partial)
            },
            onResult = { rawText ->
                etResult.setText(rawText)
                val source = prefs.getSourceLang()
                val target = prefs.getTargetLang()
                if (prefs.isRefineMode || source.aiName != target.aiName) {
                    tvStatus.text = "AI গুছিয়ে দিচ্ছে..."
                    uiScope.launch {
                        val res = GeminiRefiner.processText(
                            rawText = rawText,
                            apiKey = prefs.apiKey,
                            isRefineMode = prefs.isRefineMode,
                            sourceLang = source,
                            targetLang = target
                        )
                        res.onSuccess { refined ->
                            etResult.setText(refined)
                            tvStatus.text = "সম্পন্ন! আবার বলতে ট্যাপ করুন"
                        }.onFailure { err ->
                            tvStatus.text = err.message ?: "AI ত্রুটি"
                        }
                    }
                } else {
                    tvStatus.text = "সম্পন্ন! আবার বলতে ট্যাপ করুন"
                }
            },
            onError = { err ->
                tvStatus.text = err
            },
            onListeningStateChanged = { listening ->
                btnMainMic.setBackgroundResource(
                    if (listening) R.drawable.bg_mic_circle_listening else R.drawable.bg_mic_circle
                )
                if (listening) {
                    tvStatus.text = "শুনছি... কথা বলুন"
                }
            }
        )
    }

    private fun checkMicAndStart() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startVoiceCapture()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startVoiceCapture() {
        val langCode = prefs.getSourceLang().speechCode
        speechHelper.startListening(langCode)
    }

    private fun toggleFloatingMic() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "অন্য অ্যাপের উপর ভাসমান মাইক দেখানোর অনুমতি দিন", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        val serviceIntent = Intent(this, FloatingMicService::class.java)
        if (prefs.isFloatingRunning) {
            stopService(serviceIntent)
            prefs.isFloatingRunning = false
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            prefs.isFloatingRunning = true
        }
        updateTogglesUI()
    }

    private fun updateTogglesUI() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val kbEnabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        tvKeyboardStatus.text = if (kbEnabled) "• চালু (ট্যাপ করে বদলান)" else "বন্ধ (ট্যাপ করে চালু)"
        tvKeyboardStatus.setTextColor(
            ContextCompat.getColor(this, if (kbEnabled) R.color.green_active else R.color.primary_red)
        )

        tvFloatingStatus.text = if (prefs.isFloatingRunning) "• চালু" else "বন্ধ (ট্যাপ করে চালু)"
        tvFloatingStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (prefs.isFloatingRunning) R.color.green_active else R.color.text_muted
            )
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        speechHelper.stopListening()
    }
}
