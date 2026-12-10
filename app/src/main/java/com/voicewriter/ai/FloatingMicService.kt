package com.voicewriter.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class FloatingMicService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingView: View
    private lateinit var prefs: PrefsManager
    private lateinit var speechHelper: SpeechHelper
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())

    private lateinit var floatBtnMic: ImageButton
    private lateinit var floatTvBadge: TextView

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        startForegroundNotification()

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        floatingView = LayoutInflater.from(this).inflate(R.layout.floating_mic_bubble, null)

        floatBtnMic = floatingView.findViewById(R.id.floatBtnMic)
        floatTvBadge = floatingView.findViewById(R.id.floatTvBadge)
        floatTvBadge.text = if (prefs.isRefineMode) "✦ রিফাইন" else "সাধারণ"

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 320
        }

        windowManager.addView(floatingView, params)

        speechHelper = SpeechHelper(
            context = this,
            onPartial = {},
            onResult = { rawText ->
                val source = prefs.getSourceLang()
                val target = prefs.getTargetLang()
                if (prefs.isRefineMode || source.aiName != target.aiName) {
                    floatTvBadge.text = "AI..."
                    serviceScope.launch {
                        val res = GeminiRefiner.processText(
                            rawText = rawText,
                            apiKey = prefs.apiKey,
                            isRefineMode = prefs.isRefineMode,
                            sourceLang = source,
                            targetLang = target
                        )
                        res.onSuccess { refined ->
                            deliverText(refined)
                        }.onFailure {
                            deliverText(rawText)
                        }
                        floatTvBadge.text = if (prefs.isRefineMode) "✦ রিফাইন" else "সাধারণ"
                    }
                } else {
                    deliverText(rawText)
                }
            },
            onError = { err ->
                Toast.makeText(this, err, Toast.LENGTH_SHORT).show()
                floatTvBadge.text = if (prefs.isRefineMode) "✦ রিফাইন" else "সাধারণ"
            },
            onListeningStateChanged = { listening ->
                floatBtnMic.setBackgroundResource(
                    if (listening) R.drawable.bg_mic_circle_listening else R.drawable.bg_mic_circle
                )
                floatBtnMic.alpha = if (listening) 1.0f else 0.8f
                if (listening) {
                    floatTvBadge.text = "শুনছি..."
                }
            }
        )

        setupDragAndClick(params)
    }

    private fun deliverText(text: String) {
        val inserted = VoiceAccessibilityService.instance?.insertTextIntoActiveField(text) == true
        if (!inserted) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("VoiceWriter", text))
            Toast.makeText(this, "ক্লিপবোর্ডে কপি হয়েছে (পেস্ট করুন)", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupDragAndClick(params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isClick = true

        floatBtnMic.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isClick = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (initialTouchX - event.rawX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) {
                        isClick = false
                        params.x = initialX + dx
                        params.y = initialY + dy
                        windowManager.updateViewLayout(floatingView, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (isClick) {
                        if (speechHelper.isListening) {
                            speechHelper.stopListening()
                        } else {
                            speechHelper.startListening(prefs.getSourceLang().speechCode)
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun startForegroundNotification() {
        val channelId = "voice_writer_floating"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "ভাসমান মাইক",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle("Sourav's AI Voice Writer চালু আছে")
            .setContentText("যেকোনো অ্যাপে ভাসমান মাইক ব্যবহার করুন")
            .setSmallIcon(R.drawable.ic_mic)
            .build()
        startForeground(101, notification)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::speechHelper.isInitialized) {
            speechHelper.stopListening()
        }
        if (::floatingView.isInitialized) {
            windowManager.removeView(floatingView)
        }
        prefs.isFloatingRunning = false
    }
}
