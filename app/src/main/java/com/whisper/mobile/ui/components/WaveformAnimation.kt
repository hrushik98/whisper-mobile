package com.whisper.mobile.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp

@Composable
fun WaveformAnimation(
    isRecording: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant

    val infiniteTransition = rememberInfiniteTransition(label = "waveform")

    val barCount = 7
    val durations = listOf(600, 400, 700, 500, 650, 450, 550)
    val minHeightFraction = 0.15f
    val maxHeightFraction = 0.85f

    val heights = durations.mapIndexed { index, duration ->
        val animatedHeight by infiniteTransition.animateFloat(
            initialValue = minHeightFraction,
            targetValue = maxHeightFraction,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = duration,
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar_$index"
        )
        if (isRecording) animatedHeight else minHeightFraction
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
    ) {
        val canvasWidth = size.width
        val canvasHeight = size.height
        val barWidth = canvasWidth / (barCount * 2f)
        val spacing = barWidth
        val totalBarWidth = barCount * barWidth + (barCount - 1) * spacing
        val startX = (canvasWidth - totalBarWidth) / 2f
        val color = if (isRecording) primaryColor else surfaceVariant

        for (i in 0 until barCount) {
            val barHeight = canvasHeight * heights[i]
            val x = startX + i * (barWidth + spacing)
            val y = (canvasHeight - barHeight) / 2f

            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
