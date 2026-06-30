package com.example.powerbuttonassistant.avatar

import android.content.Context
import com.example.powerbuttonassistant.BuildConfig

data class AssistantRuntimeConfig(
    val hermesBaseUrl: String,
    val hermesApiKey: String,
    val hermesProfile: String,
    val telegramBotToken: String,
    val telegramChatId: String,
    val telegramLogsEnabled: Boolean,
)

object AssistantRuntimeSettings {
    private const val PREFS = "assistant_runtime_settings"
    private const val KEY_HERMES_BASE_URL = "hermes_base_url"
    private const val KEY_HERMES_API_KEY = "hermes_api_key"
    private const val KEY_HERMES_PROFILE = "hermes_profile"
    private const val KEY_TELEGRAM_BOT_TOKEN = "telegram_bot_token"
    private const val KEY_TELEGRAM_CHAT_ID = "telegram_chat_id"
    private const val KEY_TELEGRAM_LOGS_ENABLED = "telegram_logs_enabled"

    fun read(context: Context): AssistantRuntimeConfig {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AssistantRuntimeConfig(
            hermesBaseUrl = prefs.getString(KEY_HERMES_BASE_URL, null)
                ?.takeIf { it.isNotBlank() }
                ?: BuildConfig.HERMES_BASE_URL,
            hermesApiKey = prefs.getString(KEY_HERMES_API_KEY, null)
                ?.takeIf { it.isNotBlank() }
                ?: BuildConfig.HERMES_API_KEY,
            hermesProfile = prefs.getString(KEY_HERMES_PROFILE, null)
                ?.takeIf { it.isNotBlank() }
                ?: BuildConfig.HERMES_PROFILE.ifBlank { "velizard" },
            telegramBotToken = prefs.getString(KEY_TELEGRAM_BOT_TOKEN, null)
                ?.takeIf { it.isNotBlank() }
                ?: BuildConfig.TELEGRAM_BOT_TOKEN,
            telegramChatId = prefs.getString(KEY_TELEGRAM_CHAT_ID, null)
                ?.takeIf { it.isNotBlank() }
                ?: BuildConfig.TELEGRAM_CHAT_ID,
            telegramLogsEnabled = prefs.getBoolean(
                KEY_TELEGRAM_LOGS_ENABLED,
                BuildConfig.TELEGRAM_BOT_TOKEN.isNotBlank() && BuildConfig.TELEGRAM_CHAT_ID.isNotBlank()
            ),
        )
    }

    fun write(context: Context, config: AssistantRuntimeConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HERMES_BASE_URL, config.hermesBaseUrl.trim())
            .putString(KEY_HERMES_API_KEY, config.hermesApiKey.trim())
            .putString(KEY_HERMES_PROFILE, config.hermesProfile.trim().ifBlank { "velizard" })
            .putString(KEY_TELEGRAM_BOT_TOKEN, config.telegramBotToken.trim())
            .putString(KEY_TELEGRAM_CHAT_ID, config.telegramChatId.trim())
            .putBoolean(KEY_TELEGRAM_LOGS_ENABLED, config.telegramLogsEnabled)
            .apply()
    }
}
