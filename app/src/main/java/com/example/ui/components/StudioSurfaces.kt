package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Atmospheric obsidian & deep teal-slate canvas backdrop with subtle ambient mint/cyan depth.
 * Lightweight drawBehind implementation with zero allocations on scroll.
 */
@Composable
fun Modifier.studioBackdrop(): Modifier {
  val bg = MaterialTheme.colorScheme.background
  val mintGlow = MaterialTheme.colorScheme.primary
  val cyanGlow = MaterialTheme.colorScheme.tertiary

  return this.drawBehind {
    drawRect(color = bg)
    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(mintGlow.copy(alpha = 0.08f), Color.Transparent),
          center = Offset(size.width * 0.14f, size.height * 0.08f),
          radius = size.maxDimension * 0.55f,
        ),
      radius = size.maxDimension * 0.55f,
      center = Offset(size.width * 0.14f, size.height * 0.08f),
    )
    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(cyanGlow.copy(alpha = 0.07f), Color.Transparent),
          center = Offset(size.width * 0.88f, size.height * 0.24f),
          radius = size.maxDimension * 0.5f,
        ),
      radius = size.maxDimension * 0.5f,
      center = Offset(size.width * 0.88f, size.height * 0.24f),
    )
  }
}

/**
 * Sleek deep teal-slate & obsidian glass container surface with subtle top specular hairline.
 */
fun Modifier.studioGlassCard(
  shape: Shape = RoundedCornerShape(18.dp),
  highlighted: Boolean = false,
  isPlaying: Boolean = false,
  borderWidth: Dp = 1.dp,
): Modifier = composed {
  val surfaceTop = MaterialTheme.colorScheme.surfaceVariant
  val surfaceBottom = MaterialTheme.colorScheme.surface
  val primary = MaterialTheme.colorScheme.primary
  val tertiary = MaterialTheme.colorScheme.tertiary
  val outline = MaterialTheme.colorScheme.outline

  val fillBrush =
    when {
      isPlaying ->
        Brush.verticalGradient(
          listOf(
            primary.copy(alpha = 0.14f),
            surfaceBottom.copy(alpha = 0.94f),
          )
        )
      highlighted ->
        Brush.verticalGradient(
          listOf(
            surfaceTop.copy(alpha = 0.90f),
            surfaceBottom.copy(alpha = 0.95f),
          )
        )
      else ->
        Brush.verticalGradient(
          listOf(
            surfaceTop.copy(alpha = 0.68f),
            surfaceBottom.copy(alpha = 0.88f),
          )
        )
    }

  val borderBrush =
    when {
      isPlaying ->
        Brush.verticalGradient(
          listOf(primary.copy(alpha = 0.9f), tertiary.copy(alpha = 0.45f))
        )
      highlighted ->
        Brush.verticalGradient(
          listOf(tertiary.copy(alpha = 0.72f), primary.copy(alpha = 0.35f))
        )
      else ->
        Brush.verticalGradient(
          listOf(outline.copy(alpha = 0.78f), outline.copy(alpha = 0.22f))
        )
    }

  this
    .clip(shape)
    .background(brush = fillBrush, shape = shape)
    .border(BorderStroke(borderWidth, borderBrush), shape = shape)
}
