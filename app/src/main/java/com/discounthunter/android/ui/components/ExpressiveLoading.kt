package com.discounthunter.android.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.discounthunter.android.ui.theme.LocalMotionPolicy
import kotlin.math.abs

@Composable
fun ExpressiveLoader(
  modifier: Modifier = Modifier,
  size: Dp = 44.dp,
) {
  val motion = LocalMotionPolicy.current
  if (motion.useExpressiveMotion) {
    val transition = rememberInfiniteTransition(label = "expressive_loader")
    val rotation by
      transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
          ),
        label = "loader_rotation",
      )
    val morphProgress by
      transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
          ),
        label = "loader_morph",
      )

    val primaryColor = MaterialTheme.colorScheme.primary
    val containerColor = MaterialTheme.colorScheme.primaryContainer

    Canvas(modifier = modifier.size(size)) {
      val pad = this.size.minDimension * 0.14f
      val boxSize = this.size.minDimension - pad * 2f
      val corner = boxSize * (0.22f + 0.28f * morphProgress)
      val scaleFactor = 0.88f + 0.12f * (1f - abs(morphProgress - 0.5f) * 2f)
      val drawnSize = boxSize * scaleFactor
      val offset = (this.size.minDimension - drawnSize) / 2f

      drawCircle(
        color = containerColor,
        radius = this.size.minDimension * 0.48f,
      )
      rotate(rotation) {
        drawRoundRect(
          color = primaryColor,
          topLeft = Offset(offset, offset),
          size = Size(drawnSize, drawnSize),
          cornerRadius = CornerRadius(corner, corner),
        )
      }
    }
  } else {
    CircularProgressIndicator(
      modifier = modifier.size(size * 0.78f),
      color = MaterialTheme.colorScheme.primary,
      strokeWidth = 3.dp,
    )
  }
}
