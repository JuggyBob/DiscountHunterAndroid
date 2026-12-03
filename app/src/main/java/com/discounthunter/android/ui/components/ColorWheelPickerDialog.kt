package com.discounthunter.android.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.discounthunter.android.ui.theme.bestContrastOnColor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

@Composable
fun ColorWheelPickerDialog(
  initialColor: Color,
  onDismiss: () -> Unit,
  onConfirm: (Long) -> Unit,
) {
  val initialHsv =
    remember(initialColor) {
      FloatArray(3).also { AndroidColor.colorToHSV(initialColor.toArgb(), it) }
    }
  var hue by remember { mutableFloatStateOf(initialHsv[0]) }
  var saturation by remember { mutableFloatStateOf(initialHsv[1].coerceAtLeast(0.25f)) }
  var value by remember { mutableFloatStateOf(initialHsv[2].coerceAtLeast(0.4f)) }

  val selectedColor = Color.hsv(hue = hue, saturation = saturation, value = value)
  val hexLabel = String.format("#%06X", (0xFFFFFF and selectedColor.toArgb()))

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Custom Accent Color") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Interactive HSV Color Wheel
        Box(
          modifier = Modifier.size(216.dp),
          contentAlignment = Alignment.Center,
        ) {
          val sweepColors =
            remember {
              listOf(
                Color.Red,
                Color.Yellow,
                Color.Green,
                Color.Cyan,
                Color.Blue,
                Color.Magenta,
                Color.Red,
              )
            }
          Canvas(
            modifier =
              Modifier.size(204.dp)
                .testTag("custom_color_wheel")
                .pointerInput(Unit) {
                  detectTapGestures { offset ->
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val maxR = min(cx, cy)
                    val dx = offset.x - cx
                    val dy = offset.y - cy
                    val dist = hypot(dx, dy).coerceAtMost(maxR)
                    val angle = ((atan2(dy, dx) * 180f / PI.toFloat()) + 360f) % 360f
                    hue = angle
                    saturation = (dist / maxR).coerceIn(0f, 1f)
                  }
                }
                .pointerInput(Unit) {
                  detectDragGestures { change, _ ->
                    change.consume()
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val maxR = min(cx, cy)
                    val dx = change.position.x - cx
                    val dy = change.position.y - cy
                    val dist = hypot(dx, dy).coerceAtMost(maxR)
                    val angle = ((atan2(dy, dx) * 180f / PI.toFloat()) + 360f) % 360f
                    hue = angle
                    saturation = (dist / maxR).coerceIn(0f, 1f)
                  }
                }
          ) {
            val radius = size.minDimension / 2f
            drawCircle(
              brush = Brush.sweepGradient(sweepColors),
              radius = radius,
            )
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors = listOf(Color.White, Color.Transparent),
                  radius = radius,
                ),
              radius = radius,
            )
            if (value < 1f) {
              drawCircle(
                color = Color.Black.copy(alpha = 1f - value),
                radius = radius,
              )
            }

            // Selector knob
            val rad = Math.toRadians(hue.toDouble())
            val knobDist = saturation * radius
            val kx = center.x + (cos(rad) * knobDist).toFloat()
            val ky = center.y + (sin(rad) * knobDist).toFloat()
            drawCircle(
              color = Color.White,
              radius = 12.dp.toPx(),
              center = Offset(kx, ky),
              style = Stroke(width = 3.dp.toPx()),
            )
            drawCircle(
              color = selectedColor,
              radius = 9.dp.toPx(),
              center = Offset(kx, ky),
            )
          }
        }

        // Brightness / Value slider
        Column(modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "Brightness",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Slider(
            value = value,
            onValueChange = { value = it },
            valueRange = 0.25f..1f,
            colors =
              SliderDefaults.colors(
                thumbColor = selectedColor,
                activeTrackColor = selectedColor,
              ),
          )
        }

        // Preview chip with hex and accessible contrast check
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier =
                Modifier.size(34.dp)
                  .clip(CircleShape)
                  .background(selectedColor)
                  .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = hexLabel,
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }

            Surface(
              shape = MaterialTheme.shapes.small,
              color = selectedColor,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Text(
                text = "Sample Pill",
                style = MaterialTheme.typography.labelMedium,
                color = bestContrastOnColor(selectedColor),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              )
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val argb = (selectedColor.toArgb().toLong() and 0xFFFFFFFFL)
            onConfirm(argb)
          },
          modifier = Modifier.testTag("confirm_custom_color_button"),
        ) {
          Text("Confirm", maxLines = 1, softWrap = false)
        }
      },
      dismissButton = {
        TextButton(onClick = onDismiss) {
          Text("Cancel", maxLines = 1, softWrap = false)
        }
      },
    )
  }
