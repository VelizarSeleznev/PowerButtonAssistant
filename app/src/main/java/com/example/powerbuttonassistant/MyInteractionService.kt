package com.example.powerbuttonassistant

import android.service.voice.VoiceInteractionService
import android.util.Log

class MyInteractionService : VoiceInteractionService() {
    companion object {
        var activeInstance: MyInteractionService? = null
        private const val TAG = "PBA"
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "MyInteractionService onCreate called")
        activeInstance = this
    }

    override fun onReady() {
        super.onReady()
        enableInvocationEffectIfAvailable()
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "MyInteractionService onDestroy called")
        if (activeInstance == this) {
            activeInstance = null
        }
    }

    private fun enableInvocationEffectIfAvailable() {
        try {
            VoiceInteractionService::class.java
                .getMethod("setInvocationEffectEnabled", java.lang.Boolean.TYPE)
                .invoke(this, true)
            Log.d(TAG, "System assistant invocation effect enabled")
        } catch (_: NoSuchMethodException) {
            Log.d(TAG, "System assistant invocation effect is unavailable on this Android version")
        } catch (e: ReflectiveOperationException) {
            Log.w(TAG, "Failed to enable system assistant invocation effect", e)
        } catch (e: RuntimeException) {
            Log.w(TAG, "System rejected assistant invocation effect request", e)
        }
    }
}
