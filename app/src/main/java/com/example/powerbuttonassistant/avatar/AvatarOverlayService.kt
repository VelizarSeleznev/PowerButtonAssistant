package com.example.powerbuttonassistant.avatar

import android.Manifest
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.powerbuttonassistant.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class AvatarOverlayService : Service(), TextToSpeech.OnInitListener {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private var avatarView: WebView? = null
    private var avatarParams: WindowManager.LayoutParams? = null
    private var inputPopup: View? = null
    private var textToSpeech: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var ttsReady = false
    private var rendererReady = false
    private var avatarState = "idle"
    private var mouthJob: Job? = null
    private var statusText: TextView? = null
    private var transcriptText: TextView? = null
    private var responseText: TextView? = null
    private var isListening = false

    private val configReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AvatarOverlaySettings.ACTION_CONFIG_CHANGED) {
                applyAvatarConfig()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Overlay permission is required for the avatar", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        textToSpeech = TextToSpeech(this, this)
        ContextCompat.registerReceiver(
            this,
            configReceiver,
            IntentFilter(AvatarOverlaySettings.ACTION_CONFIG_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        createAvatarWindow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onInit(status: Int) {
        val languageResult = if (status == TextToSpeech.SUCCESS) {
            val defaultResult = textToSpeech?.setLanguage(Locale.getDefault()) ?: TextToSpeech.LANG_NOT_SUPPORTED
            if (defaultResult == TextToSpeech.LANG_MISSING_DATA || defaultResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.setLanguage(Locale.US) ?: TextToSpeech.LANG_NOT_SUPPORTED
            } else {
                defaultResult
            }
        } else {
            TextToSpeech.ERROR
        }
        ttsReady = languageResult != TextToSpeech.ERROR &&
            languageResult != TextToSpeech.LANG_MISSING_DATA &&
            languageResult != TextToSpeech.LANG_NOT_SUPPORTED
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                serviceScope.launch {
                    setAvatarState("speaking")
                    updateStatus("Speaking")
                    callAvatar("sayStarted()")
                    startMouthLoop()
                }
            }

            override fun onDone(utteranceId: String?) {
                serviceScope.launch {
                    stopMouthLoop()
                    callAvatar("sayEnded()")
                    setAvatarState("idle")
                    updateStatus("Idle")
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                serviceScope.launch {
                    stopMouthLoop()
                    setAvatarState("error")
                    updateStatus("Speech failed")
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                serviceScope.launch {
                    stopMouthLoop()
                    setAvatarState("error")
                    updateStatus("Speech failed")
                }
            }
        })
    }

    override fun onDestroy() {
        removeInputPopup()
        avatarView?.let { view ->
            runCatching { windowManager.removeView(view) }
            view.destroy()
        }
        speechRecognizer?.destroy()
        textToSpeech?.shutdown()
        runCatching { unregisterReceiver(configReceiver) }
        handler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createAvatarWindow() {
        val webView = WebView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                    val message =
                        "WebView ${consoleMessage.messageLevel()}: ${consoleMessage.message()} @ ${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}"
                    serviceScope.launch {
                        AvatarDiagnostics.log(
                            this@AvatarOverlayService,
                            event = "webview_console",
                            detail = message,
                            level = if (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) "error" else "info",
                        )
                    }
                    return true
                }
            }
            webViewClient = AvatarAssetWebViewClient(this@AvatarOverlayService) {
                rendererReady = true
                setAvatarState(avatarState)
                applyAvatarConfig()
            }
            addJavascriptInterface(AvatarJsBridge(), "AvatarAndroid")
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = false
                allowFileAccess = true
                allowContentAccess = true
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = true
                }
            }
            setOnTouchListener(AvatarTouchListener())
            loadUrl(AVATAR_WEB_URL)
        }

        avatarView = webView
        avatarParams = WindowManager.LayoutParams(
            dp(180),
            dp(260),
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(24)
            y = dp(140)
            applyOverlayWindowBehavior()
        }
        windowManager.addView(webView, avatarParams)
        serviceScope.launch {
            AvatarDiagnostics.log(this@AvatarOverlayService, "overlay_started", "Avatar overlay service created")
        }
    }

    private inner class AvatarTouchListener : View.OnTouchListener {
        private val touchSlop = ViewConfiguration.get(this@AvatarOverlayService).scaledTouchSlop
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false
        private var longPressActive = false
        private val longPressRunnable = Runnable {
            longPressActive = true
            startVoiceInput()
        }

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val params = avatarParams ?: return true
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    removeInputPopup()
                    moved = false
                    longPressActive = false
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    handler.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!longPressActive && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                        moved = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (moved) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        clampAvatarPosition(params)
                        windowManager.updateViewLayout(view, params)
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPressRunnable)
                    if (!longPressActive && !moved && abs(event.rawX - downRawX) <= touchSlop && abs(event.rawY - downRawY) <= touchSlop) {
                        showInputPopup()
                    }
                    longPressActive = false
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    longPressActive = false
                    return true
                }
            }
            return true
        }
    }

    private fun clampAvatarPosition(params: WindowManager.LayoutParams) {
        val metrics = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds
        } else {
            @Suppress("DEPRECATION")
            android.graphics.Rect().also { windowManager.defaultDisplay.getRectSize(it) }
        }
        params.x = min(max(params.x, -params.width / 3), metrics.width() - params.width / 3)
        params.y = min(max(params.y, -params.height / 3), metrics.height() - params.height / 3)
    }

    private fun showInputPopup() {
        removeInputPopup()

        val header = TextView(this).apply {
            text = "Hermes"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val status = TextView(this).apply {
            text = "Type a message"
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 12f
        }
        val transcript = TextView(this).apply {
            setTextColor(0xE6FFFFFF.toInt())
            textSize = 13f
        }
        val response = TextView(this).apply {
            setTextColor(0xFFE0E0E0.toInt())
            textSize = 13f
            visibility = View.GONE
        }
        val input = EditText(this).apply {
            hint = "Ask Hermes"
            setSingleLine(false)
            maxLines = 3
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setTextColor(Color.WHITE)
            setHintTextColor(0x99FFFFFF.toInt())
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF5F6368.toInt())
        }
        val send = Button(this).apply {
            text = "Send"
            setOnClickListener {
                val prompt = input.text.toString().trim()
                if (prompt.isNotEmpty()) {
                    hideKeyboard(input)
                    input.setText("")
                    transcript.text = "You: $prompt"
                    response.visibility = View.GONE
                    sendPrompt(prompt)
                }
            }
        }
        val cancel = TextView(this).apply {
            text = "Cancel"
            setTextColor(0xCCFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { removeInputPopup() }
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            addView(cancel, LinearLayout.LayoutParams(dp(88), LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(send, LinearLayout.LayoutParams(dp(96), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(0xF0222428.toInt())
                setStroke(dp(1), 0x33FFFFFF)
            }
            addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(status, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(transcript, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(response, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(actions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        statusText = status
        transcriptText = transcript
        responseText = response

        val popupParams = createPopupParams(focusable = true)
        inputPopup = container
        windowManager.addView(container, popupParams)
        input.requestFocus()
        handler.postDelayed({
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 150)
    }

    private fun removeInputPopup() {
        inputPopup?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        inputPopup = null
        statusText = null
        transcriptText = null
        responseText = null
    }

    private fun startVoiceInput() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Microphone permission is required for voice input", Toast.LENGTH_LONG).show()
            setAvatarState("error")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech recognition is not available on this device", Toast.LENGTH_LONG).show()
            setAvatarState("error")
            return
        }

        showVoicePopup()
        isListening = true
        setAvatarState("listening")
        updateStatus("Listening")
        serviceScope.launch {
            AvatarDiagnostics.log(this@AvatarOverlayService, "voice_listening", "Speech recognizer started")
        }
        val recognizer = speechRecognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also {
            speechRecognizer = it
            it.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    updateStatus("Listening")
                }
                override fun onBeginningOfSpeech() {
                    updateStatus("Hearing you")
                }
                override fun onRmsChanged(rmsdB: Float) {
                    callAvatar("setMouth(${(rmsdB / 10f).coerceIn(0f, 1f)})")
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    callAvatar("setMouth(0)")
                    updateStatus("Processing speech")
                }
                override fun onError(error: Int) {
                    callAvatar("setMouth(0)")
                    isListening = false
                    setAvatarState("idle")
                    updateStatus("No speech captured")
                    serviceScope.launch {
                        AvatarDiagnostics.log(this@AvatarOverlayService, "voice_error", "Recognizer error $error", "warn")
                    }
                }
                override fun onResults(results: Bundle?) {
                    callAvatar("setMouth(0)")
                    isListening = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val prompt = matches?.firstOrNull()?.trim().orEmpty()
                    if (prompt.isNotEmpty()) {
                        updateTranscript(prompt, final = true)
                        serviceScope.launch {
                            AvatarDiagnostics.log(this@AvatarOverlayService, "voice_final", prompt)
                        }
                        sendPrompt(prompt)
                    } else {
                        setAvatarState("idle")
                        updateStatus("No speech captured")
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) updateTranscript(partial, final = false)
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }

        recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Hermes")
        })
    }

    private fun stopVoiceInput() {
        if (!isListening) return
        isListening = false
        speechRecognizer?.stopListening()
        callAvatar("setMouth(0)")
        updateStatus("Finalizing")
    }

    private fun sendPrompt(prompt: String) {
        setAvatarState("thinking")
        updateStatus("Thinking")
        updateResponse("")
        serviceScope.launch {
            try {
                AvatarDiagnostics.log(this@AvatarOverlayService, "hermes_request", prompt)
                val response = HermesClient.send(this@AvatarOverlayService, prompt)
                AvatarDiagnostics.log(this@AvatarOverlayService, "hermes_response", response)
                updateResponse(response)
                speak(response)
            } catch (error: Exception) {
                setAvatarState("error")
                updateStatus("Hermes failed")
                updateResponse(error.message ?: "Hermes request failed")
                AvatarDiagnostics.log(
                    this@AvatarOverlayService,
                    "hermes_failed",
                    error.message ?: "Hermes request failed",
                    "error",
                )
            }
        }
    }

    private fun speak(text: String) {
        if (text.isBlank()) {
            setAvatarState("idle")
            return
        }
        if (!ttsReady) {
            updateStatus("TTS unavailable")
            setAvatarState("idle")
            serviceScope.launch {
                AvatarDiagnostics.log(this@AvatarOverlayService, "tts_unavailable", "Android TextToSpeech is not ready", "warn")
            }
            return
        }
        val utteranceId = "hermes-${System.nanoTime()}"
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
    }

    private fun setAvatarState(state: String) {
        avatarState = state
        callAvatar("setState('$state')")
    }

    private fun applyAvatarConfig() {
        callAvatar("setConfig(${AvatarOverlaySettings.read(this).toJson()})")
    }

    private fun callAvatar(script: String) {
        val view = avatarView ?: return
        if (!rendererReady) return
        view.evaluateJavascript("window.Avatar && window.Avatar.$script;", null)
    }

    private fun startMouthLoop() {
        mouthJob?.cancel()
        mouthJob = serviceScope.launch {
            var tick = 0
            while (isActive) {
                val level = 0.25f + abs(kotlin.math.sin(tick / 2.2f)) * 0.68f
                callAvatar("setMouth($level)")
                tick += 1
                delay(90)
            }
        }
    }

    private fun stopMouthLoop() {
        mouthJob?.cancel()
        mouthJob = null
        callAvatar("setMouth(0)")
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun createPopupParams(focusable: Boolean): WindowManager.LayoutParams {
        val avatar = avatarParams
        return WindowManager.LayoutParams(
            dp(330),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = min(max(avatar?.x ?: dp(20), dp(8)), screenWidth() - dp(338))
            y = min(max((avatar?.y ?: dp(120)) + dp(210), dp(12)), screenHeight() - dp(260))
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            applyOverlayWindowBehavior()
        }
    }

    private fun WindowManager.LayoutParams.applyOverlayWindowBehavior() {
        flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setFitInsetsTypes(0)
        }
    }

    private fun screenWidth(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.width()
        } else {
            @Suppress("DEPRECATION")
            resources.displayMetrics.widthPixels
        }

    private fun screenHeight(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.height()
        } else {
            @Suppress("DEPRECATION")
            resources.displayMetrics.heightPixels
        }

    private fun showVoicePopup() {
        removeInputPopup()
        val header = TextView(this).apply {
            text = "Voice"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val status = TextView(this).apply {
            text = "Listening"
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 12f
        }
        val transcript = TextView(this).apply {
            text = "..."
            setTextColor(0xE6FFFFFF.toInt())
            textSize = 16f
            setPadding(0, dp(10), 0, dp(10))
        }
        val response = TextView(this).apply {
            setTextColor(0xFFE0E0E0.toInt())
            textSize = 13f
            visibility = View.GONE
        }
        val stop = Button(this).apply {
            text = "Stop"
            setOnClickListener { stopVoiceInput() }
        }
        val cancel = TextView(this).apply {
            text = "Cancel"
            setTextColor(0xCCFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener {
                isListening = false
                speechRecognizer?.cancel()
                callAvatar("setMouth(0)")
                setAvatarState("idle")
                removeInputPopup()
            }
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            addView(cancel, LinearLayout.LayoutParams(dp(96), LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(stop, LinearLayout.LayoutParams(dp(104), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(0xF0222428.toInt())
                setStroke(dp(1), 0x33FFFFFF)
            }
            addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(status, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(transcript, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(response, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(actions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        statusText = status
        transcriptText = transcript
        responseText = response
        inputPopup = container
        windowManager.addView(container, createPopupParams(focusable = false))
    }

    private fun updateStatus(text: String) {
        statusText?.text = text
    }

    private fun updateTranscript(text: String, final: Boolean) {
        transcriptText?.text = if (final) "You: $text" else text
    }

    private fun updateResponse(text: String) {
        responseText?.apply {
            if (text.isBlank()) {
                visibility = View.GONE
            } else {
                visibility = View.VISIBLE
                this.text = text
            }
        }
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    inner class AvatarJsBridge {
        @JavascriptInterface
        fun onRendererReady() {
            serviceScope.launch {
                rendererReady = true
                setAvatarState(avatarState)
                AvatarDiagnostics.log(this@AvatarOverlayService, "renderer_ready")
            }
        }

        @JavascriptInterface
        fun onRendererError(message: String) {
            serviceScope.launch {
                AvatarDiagnostics.log(this@AvatarOverlayService, "renderer_error", message, "error")
            }
        }
    }

    private object HermesClient {
        suspend fun send(context: Context, prompt: String): String = withContext(Dispatchers.IO) {
            val config = AssistantRuntimeSettings.read(context)
            val baseUrl = config.hermesBaseUrl.trim()
            if (baseUrl.isBlank()) throw IOException("Hermes base URL is not configured")
            if (config.hermesApiKey.isBlank()) {
                throw IOException("Hermes API key is not configured. Set it in Assistant settings or local.properties as hermes.apiKey")
            }

            val payload = JSONObject()
                .put("model", "hermes-agent")
                .put("profile", config.hermesProfile)
                .put("user", config.hermesProfile)
                .put("metadata", JSONObject().put("profile", config.hermesProfile))
                .put(
                    "messages",
                    JSONArray().put(JSONObject().put("role", "user").put("content", prompt)),
                )
                .toString()

            val connection = (URL(baseUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 60_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer ${config.hermesApiKey}")
                setRequestProperty("X-Hermes-Profile", config.hermesProfile)
            }

            try {
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val responseCode = connection.responseCode
                val body = readBody(if (responseCode in 200..299) connection.inputStream else connection.errorStream)
                if (responseCode !in 200..299) {
                    throw IOException("Hermes HTTP $responseCode: ${body.take(180)}")
                }
                JSONObject(body)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                    .trim()
            } finally {
                connection.disconnect()
            }
        }

        private fun readBody(stream: java.io.InputStream?): String {
            if (stream == null) return ""
            return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                reader.readText()
            }
        }
    }
}
