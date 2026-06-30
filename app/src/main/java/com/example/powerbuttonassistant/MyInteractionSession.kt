package com.example.powerbuttonassistant

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Build
import android.service.voice.VoiceInteractionSession
import android.view.View
import android.view.WindowManager
import android.view.RoundedCorner
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.powerbuttonassistant.theme.PowerButtonAssistantTheme
import kotlinx.coroutines.delay

class MyInteractionSession(context: Context) : VoiceInteractionSession(context),
    LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val myViewModelStore = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = myViewModelStore

    private val screenshotState = mutableStateOf<Bitmap?>(null)

    init {
        lifecycleRegistry.currentState = Lifecycle.State.INITIALIZED
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        android.util.Log.d("PBA", "MyInteractionSession onHandleScreenshot: $screenshot")
        screenshotState.value = screenshot
    }

    override fun onCreateContentView(): View {
        return ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@MyInteractionSession)
            setViewTreeSavedStateRegistryOwner(this@MyInteractionSession)
            setViewTreeViewModelStoreOwner(this@MyInteractionSession)

            setContent {
                PowerButtonAssistantTheme {
                    AssistantOverlay(screenshot = screenshotState.value, onDismiss = { hide() })
                }
            }
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        android.util.Log.d("PBA", "MyInteractionSession onShow called")
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED

        // Ensure window covers the entire screen, including cutout
        getWindow()?.window?.let { win ->
            win.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = win.attributes
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                win.attributes = lp
            }
        }
    }

    override fun onHide() {
        super.onHide()
        android.util.Log.d("PBA", "MyInteractionSession onHide called")
        screenshotState.value = null // Clear screenshot on hide
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    override fun onDestroy() {
        super.onDestroy()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        myViewModelStore.clear()
    }
}

@Composable
fun AssistantOverlay(
    screenshot: Bitmap?,
    onDismiss: () -> Unit
) {
    val isHolding by HoldingState.isHolding.collectAsState()

    var isTriggered by remember { mutableStateOf(!isHolding) }

    LaunchedEffect(isHolding) {
        if (isHolding) {
            isTriggered = false
            delay(400) // 400ms active hold/growing animation

            delay(250) // 250ms stay-at-max delay before triggering
            isTriggered = true

            delay(150) // Wait 150ms for snap-back animation to finish
        } else {
            if (!isTriggered) {
                onDismiss()
            }
        }
    }

    // Since the initial delay has already occurred before the session starts,
    // we animate immediately when isHolding is true and not triggered.
    val isAnimating = isHolding && !isTriggered
    val animatedProgress by animateFloatAsState(
        targetValue = if (isAnimating) 1f else 0f,
        animationSpec = if (isAnimating) {
            tween(durationMillis = 400, easing = EaseOutCubic)
        } else if (isTriggered) {
            tween(durationMillis = 150, easing = EaseOutExpo)
        } else {
            tween(durationMillis = 250, easing = EaseOutCubic)
        },
        label = "holdProgress"
    )

    val scale = 1.0f - (animatedProgress * 0.1f) // Scale from 1.0 down to 0.9
    val cornerRadius = rememberSystemCornerRadius()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (screenshot != null) Color.Black else Color.Transparent)
            .blackOuterFrame(animatedProgress, innerCornerRadius = cornerRadius),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Display screenshot bitmap if available
        val imageBitmap = screenshot?.asImageBitmap()
        if (imageBitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
            ) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(cornerRadius))
                )
            }
        }

        // Assistant voice plate sheet (fades/slides in only at trigger)
        AnimatedVisibility(
            visible = isTriggered,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(animationSpec = tween(150)),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(animationSpec = tween(150))
        ) {
            val infiniteTransition = rememberInfiniteTransition(label = "glow")
            val animatedOffset by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 1000f,
                animationSpec = infiniteRepeatable(
                    animation = tween(4000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "offset"
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xFF1E1E1E))
                    .drawBehind {
                        val colors = listOf(
                            Color(0xFF4285F4),
                            Color(0xFF9B51E0),
                            Color(0xFFEA4335),
                            Color(0xFFFBBC05),
                            Color(0xFF34A853),
                            Color(0xFF4285F4)
                        )
                        val brush = Brush.linearGradient(
                            colors = colors,
                            start = Offset(animatedOffset, 0f),
                            end = Offset(animatedOffset + size.width, 0f),
                            tileMode = androidx.compose.ui.graphics.TileMode.Repeated
                        )
                        drawRect(
                            brush = brush,
                            topLeft = Offset(0f, 0f),
                            size = androidx.compose.ui.geometry.Size(size.width, 6.dp.toPx())
                        )
                    }
                    .padding(top = 22.dp, bottom = 24.dp, start = 24.dp, end = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Assistant Active",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Listening via PowerButtonAssistant...",
                    color = Color.Gray,
                    fontSize = 14.sp
                )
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
