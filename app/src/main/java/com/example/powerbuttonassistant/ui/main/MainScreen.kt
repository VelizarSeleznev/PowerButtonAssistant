package com.example.powerbuttonassistant.ui.main

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.RoundedCorner
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.navigation3.runtime.NavKey
import com.example.powerbuttonassistant.avatar.AssistantRuntimeConfig
import com.example.powerbuttonassistant.avatar.AssistantRuntimeSettings
import com.example.powerbuttonassistant.avatar.AvatarDiagnostics
import com.example.powerbuttonassistant.avatar.AvatarModelStore
import com.example.powerbuttonassistant.avatar.AvatarOverlayConfig
import com.example.powerbuttonassistant.avatar.AvatarOverlayService
import com.example.powerbuttonassistant.avatar.AvatarOverlaySettings
import com.example.powerbuttonassistant.blackOuterFrame
import com.example.powerbuttonassistant.theme.PowerButtonAssistantTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun MainScreen(
  isVolumeHolding: Boolean,
  onItemClick: (NavKey) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val vibrator = remember {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
      vibratorManager?.defaultVibrator ?: (context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    } else {
      context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }
  }

  var isButtonHolding by remember { mutableStateOf(false) }
  var isTriggered by remember { mutableStateOf(false) }

  // Combine screen touch holding and physical volume holding
  val isHolding = isVolumeHolding || isButtonHolding

  // Prevent race condition where the animation tries to play on the first frame by initializing to isHolding
  var isDelayActive by remember(isHolding) { mutableStateOf(isHolding) }

  // Check if we are set as default assistant
  var isDefaultAssistantApp by remember { mutableStateOf(false) }
  var hasOverlayPermission by remember { mutableStateOf(canDrawOverlays(context)) }
  var hasAudioPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    )
  }
  var isAvatarOverlayRunning by remember { mutableStateOf(false) }
  var showAvatarTuning by remember { mutableStateOf(false) }
  var showAssistantSettings by remember { mutableStateOf(false) }
  var avatarConfig by remember { mutableStateOf(AvatarOverlaySettings.read(context)) }
  var assistantConfig by remember { mutableStateOf(AssistantRuntimeSettings.read(context)) }
  var importStatus by remember { mutableStateOf<String?>(null) }
  fun updateAvatarConfig(config: AvatarOverlayConfig) {
    avatarConfig = config
    AvatarOverlaySettings.write(context, config)
    context.sendBroadcast(
      Intent(AvatarOverlaySettings.ACTION_CONFIG_CHANGED).setPackage(context.packageName)
    )
  }
  val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    coroutineScope.launch {
      importStatus = "Importing model..."
      try {
        val imported = withContext(Dispatchers.IO) {
          AvatarModelStore.importModel(context, uri)
        }
        updateAvatarConfig(
          avatarConfig.copy(
            modelPath = imported.webPath,
            modelName = imported.displayName,
          )
        )
        if (hasOverlayPermission) {
          context.startService(Intent(context, AvatarOverlayService::class.java))
          isAvatarOverlayRunning = true
        }
        AvatarDiagnostics.log(context, "model_imported", imported.displayName)
        importStatus = "Model: ${imported.displayName}"
      } catch (error: Exception) {
        val message = error.message ?: "Model import failed"
        importStatus = message
        AvatarDiagnostics.log(context, "model_import_failed", message, "error")
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
      }
    }
  }
  LaunchedEffect(Unit) {
    while (true) {
      isDefaultAssistantApp = isDefaultAssistant(context)
      hasOverlayPermission = canDrawOverlays(context)
      hasAudioPermission =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
      delay(1000)
    }
  }

  // Handle holding timer and haptics logic with 300ms initial delay
  LaunchedEffect(isHolding) {
    if (isHolding) {
      isTriggered = false
      isDelayActive = true
      try {
        delay(300) // Wait 300ms before initiating visual/haptic feedback
        isDelayActive = false
        triggerRampingVibration(vibrator)
        delay(400) // 400ms active hold/growing animation
        vibrator.cancel() // Stop continuous ramping vibration before click
        triggerClickVibration(vibrator) // Click 1: when max border is reached

        delay(250) // 250ms stay-at-max delay before triggering
        isTriggered = true

        delay(150) // Wait 150ms for snap-back animation to finish
        triggerClickVibration(vibrator) // Click 2: when back to normal size
      } finally {
        isDelayActive = false
        if (!isTriggered) {
          vibrator.cancel()
        }
      }
    } else {
      isDelayActive = false
      vibrator.cancel()
      isTriggered = false
    }
  }

  // Easing curve from Material 3 (Emphasized/Standard)
  val isAnimating = isHolding && !isDelayActive && !isTriggered
  val animatedProgress by animateFloatAsState(
    targetValue = if (isAnimating) 1f else 0f,
    animationSpec = if (isAnimating) {
      tween(durationMillis = 400, easing = EaseOutCubic)
    } else if (isTriggered) {
      // Snaps/jumps back very quickly when triggered successfully
      tween(durationMillis = 150, easing = EaseOutExpo)
    } else {
      // Smoothly fades back when released early
      tween(durationMillis = 250, easing = EaseOutCubic)
    },
    label = "holdProgress"
  )

  val scale = 1.0f - (animatedProgress * 0.1f) // Scales down from 1.0 to 0.9
  val cornerRadius = rememberSystemCornerRadius()

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black) // Solid black root background
      .blackOuterFrame(animatedProgress, innerCornerRadius = cornerRadius)
  ) {
    // Scaled Content Wrapper
    Box(
      modifier = Modifier
        .fillMaxSize()
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
    ) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .clip(RoundedCornerShape(cornerRadius))
          .background(Color(0xFF121212)) // Dark premium background for the screen content
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.SpaceBetween
      ) {
      // Header Section
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(top = 16.dp)
      ) {
        Text(
          text = "Gemini Haptics Testbed",
          color = Color.White,
          fontSize = 24.sp,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = "Replicating assistant hold gesture haptics & vignette",
          color = Color.Gray,
          fontSize = 14.sp,
          textAlign = TextAlign.Center
        )
      }

      // Center Controls Section
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
      ) {
        // Trigger status indicator
        Box(
          modifier = Modifier
            .height(64.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
              if (isTriggered) Color(0xFF34A853).copy(alpha = 0.2f)
              else if (isHolding) Color(0xFF4285F4).copy(alpha = 0.1f)
              else Color(0xFF1E1E1E)
            )
            .padding(16.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = if (isTriggered) "TRIGGERED (CLICK HAPTIC)"
                   else if (isHolding) "HOLDING... (RAMPING VIBRATION)"
                   else "READY",
            color = if (isTriggered) Color(0xFF34A853)
                    else if (isHolding) Color(0xFF4285F4)
                    else Color.LightGray,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp
          )
        }

        Spacer(modifier = Modifier.height(32.dp))

        // On-screen Press and Hold Button
        Box(
          modifier = Modifier
            .size(160.dp)
            .clip(RoundedCornerShape(80.dp))
            .background(
              if (isHolding) Color(0xFF4285F4) else Color(0xFF1E1E1E)
            )
            .pointerInput(Unit) {
              detectTapGestures(
                onPress = {
                  try {
                    isButtonHolding = true
                    awaitRelease()
                  } finally {
                    isButtonHolding = false
                  }
                }
              )
            },
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = "HOLD\nME",
            color = if (isHolding) Color.White else Color.Gray,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            textAlign = TextAlign.Center
          )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
          text = "OR press & hold physical Volume keys on your phone",
          color = Color.Gray,
          fontSize = 12.sp,
          textAlign = TextAlign.Center
        )
      }

      // Footer / Settings Section
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .padding(bottom = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E))
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "VRM Avatar Overlay",
                color = Color.White,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
              )
              Text(
                text = "Overlay ${if (hasOverlayPermission) "granted" else "needed"} · Mic ${if (hasAudioPermission) "granted" else "needed"} · ${avatarConfig.modelName}",
                color = if (hasOverlayPermission && hasAudioPermission) Color(0xFF34A853) else Color(0xFFFABB05),
                fontSize = 12.sp
              )
            }

            Button(
              onClick = {
                when {
                  !hasOverlayPermission -> {
                    val intent = Intent(
                      Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                      Uri.parse("package:${context.packageName}")
                    )
                    context.startActivity(intent)
                  }
                  !hasAudioPermission -> {
                    (context as? Activity)?.let { activity ->
                      ActivityCompat.requestPermissions(
                        activity,
                        arrayOf(Manifest.permission.RECORD_AUDIO),
                        42
                      )
                    }
                  }
                  isAvatarOverlayRunning -> {
                    context.stopService(Intent(context, AvatarOverlayService::class.java))
                    isAvatarOverlayRunning = false
                  }
                  else -> {
                    context.startService(Intent(context, AvatarOverlayService::class.java))
                    isAvatarOverlayRunning = true
                  }
                }
              },
              colors = ButtonDefaults.buttonColors(
                containerColor = if (hasOverlayPermission && hasAudioPermission) Color(0xFF34A853) else Color(0xFF4285F4)
              )
            ) {
              Text(
                text = when {
                  !hasOverlayPermission -> "Allow"
                  !hasAudioPermission -> "Mic"
                  isAvatarOverlayRunning -> "Stop"
                  else -> "Start"
                },
                fontSize = 12.sp
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(
              onClick = { showAssistantSettings = true },
            ) {
              Text(text = "Settings", fontSize = 12.sp)
            }
            TextButton(
              onClick = { modelPicker.launch(arrayOf("*/*")) },
            ) {
              Text(text = "Import model", fontSize = 12.sp)
            }
            TextButton(
              onClick = {
                if (hasOverlayPermission) {
                  context.startService(Intent(context, AvatarOverlayService::class.java))
                  isAvatarOverlayRunning = true
                }
                showAvatarTuning = true
              },
            ) {
              Text(text = "Tune", fontSize = 12.sp)
            }
          }
          importStatus?.let { status ->
            Text(
              text = status,
              color = Color.Gray,
              fontSize = 11.sp,
              modifier = Modifier.fillMaxWidth(),
              textAlign = TextAlign.End,
            )
          }

          Spacer(modifier = Modifier.height(12.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column {
              Text(
                text = "Default Assistant",
                color = Color.White,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
              )
              Text(
                text = if (isDefaultAssistantApp) "Active" else "Not set",
                color = if (isDefaultAssistantApp) Color(0xFF34A853) else Color(0xFFEA4335),
                fontSize = 12.sp
              )
            }

            Button(
              onClick = {
                val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
                context.startActivity(intent)
              },
              colors = ButtonDefaults.buttonColors(
                containerColor = if (isDefaultAssistantApp) Color.DarkGray else Color(0xFF4285F4)
              )
            ) {
              Text(
                text = if (isDefaultAssistantApp) "Configure" else "Set Default",
                fontSize = 12.sp
              )
            }
          }
        }
      }
      }
    }

  }
  }

  if (showAvatarTuning) {
    AvatarTuningDialog(
      config = avatarConfig,
      onConfigChange = ::updateAvatarConfig,
      onReset = { updateAvatarConfig(AvatarOverlaySettings.defaults()) },
      onDismiss = { showAvatarTuning = false },
    )
  }
  if (showAssistantSettings) {
    AssistantSettingsDialog(
      config = assistantConfig,
      onConfigChange = { assistantConfig = it },
      onSave = {
        AssistantRuntimeSettings.write(context, assistantConfig)
        showAssistantSettings = false
        coroutineScope.launch {
          AvatarDiagnostics.log(
            context,
            "settings_saved",
            "Hermes profile=${assistantConfig.hermesProfile}, telegramLogs=${assistantConfig.telegramLogsEnabled}",
          )
        }
      },
      onDismiss = { showAssistantSettings = false },
    )
  }
}

// Helpers for haptics
private fun triggerRampingVibration(vibrator: Vibrator) {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    // Continuous vibration ramping from amplitude 10 to 255 over 400ms without any pauses
    val stepMs = 40
    val steps = 10
    val timings = LongArray(steps + 1)
    val amplitudes = IntArray(steps + 1)
    timings[0] = 0
    amplitudes[0] = 0
    for (i in 1..steps) {
      timings[i] = stepMs.toLong()
      amplitudes[i] = 10 + (245 * (i - 1) / (steps - 1))
    }
    vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
  } else {
    @Suppress("DEPRECATION")
    vibrator.vibrate(400)
  }
}

private fun triggerClickVibration(vibrator: Vibrator) {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    // Use HEAVY_CLICK for a stronger final tactile event
    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
  } else {
    vibrator.vibrate(VibrationEffect.createOneShot(60, 255))
  }
}

private fun isDefaultAssistant(context: Context): Boolean {
  val setting = Settings.Secure.getString(context.contentResolver, "assistant") ?: return false
  val cn = ComponentName.unflattenFromString(setting) ?: return false
  return cn.packageName == context.packageName
}

private fun canDrawOverlays(context: Context): Boolean =
  Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

@Composable
private fun AssistantSettingsDialog(
  config: AssistantRuntimeConfig,
  onConfigChange: (AssistantRuntimeConfig) -> Unit,
  onSave: () -> Unit,
  onDismiss: () -> Unit,
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .padding(18.dp),
      shape = RoundedCornerShape(24.dp),
      color = Color(0xF0242529),
      tonalElevation = 6.dp,
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Assistant settings",
          color = Color.White,
          fontSize = 22.sp,
          fontWeight = FontWeight.SemiBold,
        )
        OutlinedTextField(
          value = config.hermesBaseUrl,
          onValueChange = { onConfigChange(config.copy(hermesBaseUrl = it)) },
          label = { Text("Hermes URL") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = config.hermesProfile,
          onValueChange = { onConfigChange(config.copy(hermesProfile = it.ifBlank { "velizard" })) },
          label = { Text("Hermes profile") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = config.hermesApiKey,
          onValueChange = { onConfigChange(config.copy(hermesApiKey = it)) },
          label = { Text("Hermes API key") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = config.telegramBotToken,
          onValueChange = { onConfigChange(config.copy(telegramBotToken = it)) },
          label = { Text("Telegram bot token") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = config.telegramChatId,
          onValueChange = { onConfigChange(config.copy(telegramChatId = it)) },
          label = { Text("Telegram chat id") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Send logs to Telegram", color = Color.White)
          Switch(
            checked = config.telegramLogsEnabled,
            onCheckedChange = { onConfigChange(config.copy(telegramLogsEnabled = it)) },
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(onClick = onDismiss) {
            Text("Cancel")
          }
          Spacer(modifier = Modifier.width(8.dp))
          Button(onClick = onSave) {
            Text("Save")
          }
        }
      }
    }
  }
}

@Composable
fun rememberSystemCornerRadius(): Dp {
  val view = LocalView.current
  val density = LocalDensity.current
  var radiusDp by remember { mutableStateOf(38.dp) } // Fallback for Pixel 10 Pro XL

  LaunchedEffect(view) {
    while (view.rootWindowInsets == null) {
      delay(16)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val insets = view.rootWindowInsets
      val topLeft = insets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
      val radiusPx = topLeft?.radius
      if (radiusPx != null) {
        radiusDp = with(density) { radiusPx.toDp() }
      }
    }
  }
  return radiusDp
}

@Composable
private fun AvatarTuningDialog(
  config: AvatarOverlayConfig,
  onConfigChange: (AvatarOverlayConfig) -> Unit,
  onReset: () -> Unit,
  onDismiss: () -> Unit,
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .safeDrawingPadding()
        .padding(16.dp),
      contentAlignment = Alignment.BottomCenter,
    ) {
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 560.dp),
        shape = RoundedCornerShape(24.dp),
        color = Color(0xF0241C1D),
        tonalElevation = 6.dp,
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = "Avatar tuning",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
          )

          AvatarSlider(
            label = "Scale",
            value = config.scale,
            valueRange = 0.6f..2.5f,
            onValueChange = { onConfigChange(config.copy(scale = it)) },
          )
          AvatarSlider(
            label = "X",
            value = config.offsetX,
            valueRange = -1.4f..1.4f,
            onValueChange = { onConfigChange(config.copy(offsetX = it)) },
          )
          AvatarSlider(
            label = "Y",
            value = config.offsetY,
            valueRange = -1.8f..0.4f,
            onValueChange = { onConfigChange(config.copy(offsetY = it)) },
          )
          AvatarSlider(
            label = "Rotate",
            value = config.rotationY,
            valueRange = -3.14f..3.14f,
            onValueChange = { onConfigChange(config.copy(rotationY = it)) },
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(onClick = onReset) {
              Text("Reset")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = onDismiss) {
              Text("Done")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AvatarSlider(
  label: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
) {
  Column {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(label)
      Text(String.format(Locale.US, "%.2f", value), color = Color.Gray, fontSize = 12.sp)
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = valueRange,
    )
  }
}
