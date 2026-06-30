package com.example.powerbuttonassistant

import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.service.voice.VoiceInteractionSession
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*

class OverlayService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var pendingShowJob: Job? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            android.util.Log.d("PBA", "OverlayService received broadcast action: ${intent?.action}")
            when (intent?.action) {
                "com.example.powerbuttonassistant.POWER_DOWN" -> {
                    if (isDefaultAssistant()) {
                        HoldingState.isHolding.value = false
                        pendingShowJob?.cancel()
                        android.util.Log.d("PBA", "Ignoring custom POWER_DOWN because app is default assistant")
                        return
                    }
                    HoldingState.isHolding.value = true
                    pendingShowJob?.cancel()
                    // Wait 300ms before initiating the assistant session
                    pendingShowJob = serviceScope.launch {
                        delay(300)
                        if (HoldingState.isHolding.value) {
                            val activeService = MyInteractionService.activeInstance
                            android.util.Log.d("PBA", "OverlayService triggering showSession. ActiveService: $activeService")
                            if (activeService != null) {
                                activeService.showSession(
                                    Bundle(),
                                    VoiceInteractionSession.SHOW_WITH_SCREENSHOT or VoiceInteractionSession.SHOW_WITH_ASSIST
                                )
                            } else {
                                // Fallback to ACTION_ASSIST if service is not yet bound
                                val assistIntent = Intent(Intent.ACTION_ASSIST).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context?.startActivity(assistIntent)
                            }
                        }
                    }
                }
                "com.example.powerbuttonassistant.POWER_UP",
                Intent.ACTION_SCREEN_OFF -> {
                    HoldingState.isHolding.value = false
                    pendingShowJob?.cancel()
                    pendingShowJob = null
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        android.util.Log.d("PBA", "OverlayService onCreate called")

        val filter = IntentFilter().apply {
            addAction("com.example.powerbuttonassistant.POWER_DOWN")
            addAction("com.example.powerbuttonassistant.POWER_UP")
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(receiver)
        pendingShowJob?.cancel()
        serviceScope.cancel()
    }

    private fun isDefaultAssistant(): Boolean {
        val setting = Settings.Secure.getString(contentResolver, "assistant") ?: return false
        val componentName = ComponentName.unflattenFromString(setting) ?: return false
        return componentName.packageName == packageName
    }
}
