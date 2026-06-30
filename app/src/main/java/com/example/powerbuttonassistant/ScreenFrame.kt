package com.example.powerbuttonassistant

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

fun Modifier.blackOuterFrame(
    progress: Float,
    maxInset: Dp = 32.dp,
    innerCornerRadius: Dp
): Modifier = drawWithContent {
    drawContent()

    val insetPx = maxInset.toPx() * progress.coerceIn(0f, 1f)
    if (insetPx <= 0f) return@drawWithContent

    val right = size.width - insetPx
    val bottom = size.height - insetPx
    if (right <= insetPx || bottom <= insetPx) {
        drawRect(Color.Black)
        return@drawWithContent
    }

    val maxRadiusPx = min(right - insetPx, bottom - insetPx) / 2f
    val radiusPx = innerCornerRadius.toPx().coerceAtMost(maxRadiusPx)
    val framePath = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(0f, 0f, size.width, size.height))
        addRoundRect(
            RoundRect(
                left = insetPx,
                top = insetPx,
                right = right,
                bottom = bottom,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        )
    }

    drawPath(framePath, Color.Black)
}
