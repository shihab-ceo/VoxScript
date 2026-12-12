package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Tactile, hardware-inspired circular rotary studio dial (270-degree sweep) featuring:
 * precision perimeter tick marks, glowing mint/cyan active arc, recessed obsidian machined
 * dial cap with subtle top specular rim, luminous pointer indicator, and double-tap reset.
 * Updates locally at 60fps during drag and commits [onValueCommitted] on release.
 */
@Composable
fun RotaryStudioKnob(
  label: String,
  value: Float,
  minValue: Float,
  maxValue: Float,
  defaultValue: Float,
  valueFormatter: (Float) -> String,
  onValueCommitted: (Float) -> Unit,
  modifier: Modifier = Modifier,
  stepSize: Float = 0f,
  knobSize: Dp = 66.dp,
  accentColor: Color = MaterialTheme.colorScheme.primary,
  testTagName: String? = null,
) {
  val span = (maxValue - minValue).coerceAtLeast(0.0001f)
  val externalFraction = ((value - minValue) / span).coerceIn(0f, 1f)

  var isDragging by remember { mutableStateOf(false) }
  var localFraction by remember { mutableFloatStateOf(externalFraction) }

  LaunchedEffect(externalFraction, isDragging) {
    if (!isDragging) {
      localFraction = externalFraction
    }
  }

  val latestOnCommit by rememberUpdatedState(onValueCommitted)
  val latestMin by rememberUpdatedState(minValue)
  val latestMax by rememberUpdatedState(maxValue)
  val latestDefault by rememberUpdatedState(defaultValue)
  val latestStep by rememberUpdatedState(stepSize)

  val haptics = LocalHapticFeedback.current
  val dragTravelPx = with(LocalDensity.current) { 140.dp.toPx() }

  val rawDisplayValue = minValue + localFraction * span
  val snappedDisplayValue =
    if (stepSize > 0f) {
      val steps = ((rawDisplayValue - minValue) / stepSize).roundToInt()
      (minValue + steps * stepSize).coerceIn(minValue, maxValue)
    } else {
      rawDisplayValue.coerceIn(minValue, maxValue)
    }

  val formattedValue = valueFormatter(snappedDisplayValue)

  val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.34f)
  val tickInactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
  val capTopColor = MaterialTheme.colorScheme.surfaceVariant
  val capBottomColor = MaterialTheme.colorScheme.background
  val capInnerRim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
  val dialShadow = MaterialTheme.colorScheme.background.copy(alpha = 0.85f)

  Column(
    modifier = modifier.padding(vertical = 2.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Box(
      modifier =
        Modifier
          .size(knobSize)
          .minimumInteractiveComponentSize()
          .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
          .semantics {
            contentDescription = "$label $formattedValue, double tap to reset"
          }
          .pointerInput(minValue, maxValue, defaultValue, stepSize) {
            detectTapGestures(
              onDoubleTap = {
                val resetVal = latestDefault.coerceIn(latestMin, latestMax)
                val resetFrac = ((resetVal - latestMin) / (latestMax - latestMin)).coerceIn(0f, 1f)
                localFraction = resetFrac
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                latestOnCommit(resetVal)
              }
            )
          }
          .pointerInput(minValue, maxValue, stepSize) {
            detectDragGestures(
              onDragStart = {
                isDragging = true
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              },
              onDragEnd = {
                isDragging = false
                val s = (latestMax - latestMin).coerceAtLeast(0.0001f)
                val raw = latestMin + localFraction * s
                val finalVal =
                  if (latestStep > 0f) {
                    val steps = ((raw - latestMin) / latestStep).roundToInt()
                    (latestMin + steps * latestStep).coerceIn(latestMin, latestMax)
                  } else {
                    raw.coerceIn(latestMin, latestMax)
                  }
                localFraction = ((finalVal - latestMin) / s).coerceIn(0f, 1f)
                latestOnCommit(finalVal)
              },
              onDragCancel = {
                isDragging = false
                localFraction = externalFraction
              },
              onDrag = { change, dragAmount ->
                change.consume()
                val deltaPx = (-dragAmount.y + dragAmount.x * 0.65f)
                val deltaFraction = deltaPx / dragTravelPx
                localFraction = (localFraction + deltaFraction).coerceIn(0f, 1f)
              },
            )
          },
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val minDim = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)
        val arcStrokePx = minDim * 0.082f
        val arcRadius = (minDim / 2f) - arcStrokePx * 1.48f
        val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
        val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

        val startAngle = 135f
        val fullSweep = 270f
        val activeSweep = fullSweep * localFraction

        // 13 precision perimeter ticks across 270 degrees
        val tickCount = 13
        val tickOuterR = (minDim / 2f) - 1f
        val tickInnerR = tickOuterR - minDim * 0.052f
        for (i in 0 until tickCount) {
          val tickFrac = i / (tickCount - 1).toFloat()
          val deg = startAngle + tickFrac * fullSweep
          val rad = (deg * PI / 180.0).toFloat()
          val pStart = Offset(center.x + cos(rad) * tickInnerR, center.y + sin(rad) * tickInnerR)
          val pEnd = Offset(center.x + cos(rad) * tickOuterR, center.y + sin(rad) * tickOuterR)
          val isMajor = i == 0 || i == tickCount - 1 || i == tickCount / 2
          drawLine(
            color = if (tickFrac <= localFraction + 0.02f) accentColor else tickInactiveColor,
            start = pStart,
            end = pEnd,
            strokeWidth = if (isMajor) 2.2f else 1.25f,
            cap = StrokeCap.Round,
          )
        }

        // Recessed track arc
        drawArc(
          color = trackColor,
          startAngle = startAngle,
          sweepAngle = fullSweep,
          useCenter = false,
          topLeft = arcTopLeft,
          size = arcSize,
          style = Stroke(width = arcStrokePx, cap = StrokeCap.Round),
        )

        // Glowing active arc (soft neon bloom + crisp luminous core)
        if (activeSweep > 1f) {
          drawArc(
            color = accentColor.copy(alpha = if (isDragging) 0.45f else 0.24f),
            startAngle = startAngle,
            sweepAngle = activeSweep,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = Stroke(width = arcStrokePx * 2.25f, cap = StrokeCap.Round),
          )
          drawArc(
            color = accentColor,
            startAngle = startAngle,
            sweepAngle = activeSweep,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = Stroke(width = arcStrokePx, cap = StrokeCap.Round),
          )
        }

        // Machined obsidian dial cap with subtle top-lit radial depth
        val capRadius = arcRadius - arcStrokePx * 1.12f
        drawCircle(
          color = dialShadow,
          radius = capRadius + 1.5f,
          center = center.copy(y = center.y + 1.2f),
        )
        drawCircle(
          brush =
            Brush.verticalGradient(
              colors = listOf(capTopColor, capBottomColor),
              startY = center.y - capRadius,
              endY = center.y + capRadius,
            ),
          radius = capRadius,
          center = center,
        )
        drawCircle(
          color = if (isDragging) accentColor.copy(alpha = 0.85f) else capInnerRim,
          radius = capRadius,
          center = center,
          style = Stroke(width = 1.4f),
        )

        // Glowing indicator dot near rim
        val pointerDeg = startAngle + activeSweep
        val pointerRad = (pointerDeg * PI / 180.0).toFloat()
        val dotDistance = capRadius - minDim * 0.085f
        val dotCenter =
          Offset(
            x = center.x + cos(pointerRad) * dotDistance,
            y = center.y + sin(pointerRad) * dotDistance,
          )
        drawCircle(
          color = accentColor.copy(alpha = 0.4f),
          radius = minDim * 0.065f,
          center = dotCenter,
        )
        drawCircle(
          color = accentColor,
          radius = minDim * 0.038f,
          center = dotCenter,
        )
      }

      // Crisp tabular value readout inside dial
      Text(
        text = formattedValue,
        style =
          MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
          ),
        color =
          if (isDragging) {
            accentColor
          } else {
            MaterialTheme.colorScheme.onSurface
          },
        maxLines = 1,
      )
    }

    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
