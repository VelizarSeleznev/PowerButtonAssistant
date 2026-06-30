package com.example.powerbuttonassistant.avatar

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AvatarDiagnostics {
    private const val TAG = "AvatarOverlay"

    suspend fun log(
        context: Context,
        event: String,
        detail: String = "",
        level: String = "info",
    ) {
        val logMessage = buildString {
            append("[$level] $event")
            if (detail.isNotBlank()) append(": ").append(detail)
        }
        val consoleMessage = if (logMessage.length > 1000) logMessage.take(1000) + "..." else logMessage
        when (level) {
            "error" -> Log.e(TAG, consoleMessage)
            "warn" -> Log.w(TAG, consoleMessage)
            else -> Log.d(TAG, consoleMessage)
        }

        val config = AssistantRuntimeSettings.read(context)
        if (!config.telegramLogsEnabled || config.telegramBotToken.isBlank() || config.telegramChatId.isBlank()) {
            return
        }

        // Only send conversation (hermes_request, hermes_response) and errors/warnings to Telegram.
        // Ignore verbose system events (overlay_started, voice_listening, renderer_ready, etc.) to keep the chat clean.
        val shouldSend = when (event) {
            "hermes_request", "hermes_response" -> true
            else -> level == "error" || level == "warn"
        }

        if (shouldSend) {
            sendTelegram(config, formatTelegramMessage(config, event, detail, level))
        }
    }

    private suspend fun sendTelegram(config: AssistantRuntimeConfig, message: String) = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL("https://api.telegram.org/bot${config.telegramBotToken}/sendMessage")
            val body = buildString {
                append("chat_id=").append(URLEncoder.encode(config.telegramChatId, "UTF-8"))
                append("&text=").append(URLEncoder.encode(message.take(3900), "UTF-8"))
                append("&disable_web_page_preview=true")
            }
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            try {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                connection.inputStream.close()
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun formatTelegramMessage(
        config: AssistantRuntimeConfig,
        event: String,
        detail: String,
        level: String,
    ): String {
        return when (event) {
            "hermes_request" -> "👤 $detail"
            "hermes_response" -> detail // Send the response directly as Hermes' message
            else -> {
                val emoji = when (level) {
                    "error" -> "❌"
                    "warn" -> "⚠️"
                    else -> "⚙️"
                }
                "$emoji [$event] $detail"
            }
        }
    }
}
