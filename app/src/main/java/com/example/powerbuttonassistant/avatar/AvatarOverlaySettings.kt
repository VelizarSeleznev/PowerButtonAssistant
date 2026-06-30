package com.example.powerbuttonassistant.avatar

import android.content.Context
import org.json.JSONObject

data class AvatarOverlayConfig(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val rotationY: Float,
    val modelPath: String,
    val modelName: String,
) {
    fun toJson(): String =
        JSONObject()
            .put("scale", scale.toDouble())
            .put("offsetX", offsetX.toDouble())
            .put("offsetY", offsetY.toDouble())
            .put("rotationY", rotationY.toDouble())
            .put("modelPath", modelPath)
            .put("modelName", modelName)
            .toString()
}

object AvatarOverlaySettings {
    const val ACTION_CONFIG_CHANGED = "com.example.powerbuttonassistant.avatar.CONFIG_CHANGED"

    const val DEFAULT_SCALE = 1.16f
    const val DEFAULT_OFFSET_X = 0f
    const val DEFAULT_OFFSET_Y = -0.86f
    const val DEFAULT_ROTATION_Y = 0f
    const val DEFAULT_MODEL_PATH = "models/vipe_hero_2720.vrm"
    const val DEFAULT_MODEL_NAME = "VIPE Hero"

    private const val PREFS = "avatar_overlay_settings"
    private const val KEY_SCALE = "scale"
    private const val KEY_OFFSET_X = "offset_x"
    private const val KEY_OFFSET_Y = "offset_y"
    private const val KEY_ROTATION_Y = "rotation_y"
    private const val KEY_MODEL_PATH = "model_path"
    private const val KEY_MODEL_NAME = "model_name"

    fun read(context: Context): AvatarOverlayConfig {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AvatarOverlayConfig(
            scale = prefs.getFloat(KEY_SCALE, DEFAULT_SCALE),
            offsetX = prefs.getFloat(KEY_OFFSET_X, DEFAULT_OFFSET_X),
            offsetY = prefs.getFloat(KEY_OFFSET_Y, DEFAULT_OFFSET_Y),
            rotationY = prefs.getFloat(KEY_ROTATION_Y, DEFAULT_ROTATION_Y),
            modelPath = prefs.getString(KEY_MODEL_PATH, DEFAULT_MODEL_PATH) ?: DEFAULT_MODEL_PATH,
            modelName = prefs.getString(KEY_MODEL_NAME, DEFAULT_MODEL_NAME) ?: DEFAULT_MODEL_NAME,
        )
    }

    fun write(context: Context, config: AvatarOverlayConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_SCALE, config.scale)
            .putFloat(KEY_OFFSET_X, config.offsetX)
            .putFloat(KEY_OFFSET_Y, config.offsetY)
            .putFloat(KEY_ROTATION_Y, config.rotationY)
            .putString(KEY_MODEL_PATH, config.modelPath)
            .putString(KEY_MODEL_NAME, config.modelName)
            .apply()
    }

    fun defaults(): AvatarOverlayConfig =
        AvatarOverlayConfig(
            scale = DEFAULT_SCALE,
            offsetX = DEFAULT_OFFSET_X,
            offsetY = DEFAULT_OFFSET_Y,
            rotationY = DEFAULT_ROTATION_Y,
            modelPath = DEFAULT_MODEL_PATH,
            modelName = DEFAULT_MODEL_NAME,
        )
}
