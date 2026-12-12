package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.services.audio.StudioPreviewState
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Step 3 — Prominent Render action, explicit error banner, embedded Play/Pause/Scrubbing
 * Preview Player, Modify button for rapid re-render iteration, and direct Download button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Step3RenderPreviewCard(
  previewState: StudioPreviewState,
  canRender: Boolean,
  isModifiedSinceRender: Boolean,
  isExporting: Boolean,
  onRenderClick: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Int) -> Unit,
  onModifyClick: () -> Unit,
  onDownloadClick: () -> Unit,
  onOpenApiManager: () -> Unit,
  onOpenCharacterConfig: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(20.dp)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .studioGlassCard(
        shape = shape,
        highlighted = previewState.hasAudio,
        isPlaying = previewState.isPlaying,
      ),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header Row
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          StepBadgePill(
            stepNumber = stringResource(R.string.step_3_badge),
            isMintAccent = true,
          )
          Text(
            text = stringResource(R.string.step_3_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        if (isModifiedSinceRender) {
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
            modifier = Modifier.testTag("modified_since_render_badge"),
          ) {
            Text(
              text = stringResource(R.string.status_outdated_badge),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.tertiary,
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            )
          }
        }
      }

      // Prominent Render / Re-render Primary CTA
      Button(
        onClick = onRenderClick,
        enabled = canRender && !previewState.isRendering && !isExporting,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(vertical = 15.dp, horizontal = 18.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .testTag("render_audio_button"),
      ) {
        if (previewState.isRendering) {
          CircularProgressIndicator(
            modifier = Modifier.size(19.dp),
            strokeWidth = 2.2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text = previewState.progressMessage.ifBlank { "Rendering audio..." },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
        } else {
          Icon(
            imageVector =
              if (previewState.hasAudio && isModifiedSinceRender) {
                Icons.Rounded.Refresh
              } else {
                Icons.Rounded.GraphicEq
              },
            contentDescription = null,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text =
              if (previewState.hasAudio) {
                stringResource(R.string.action_rerender_audio)
              } else {
                stringResource(R.string.action_render_audio)
              },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      if (previewState.isRendering) {
        LinearProgressIndicator(
          modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(999.dp)),
          color = MaterialTheme.colorScheme.primary,
          trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        )
      }

      if (isModifiedSinceRender && !previewState.isRendering) {
        Text(
          text = stringResource(R.string.status_modified_rerender),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.tertiary,
        )
      }

      // Explicit Error Surface
      AnimatedVisibility(visible = !previewState.errorMessage.isNullOrBlank()) {
        Surface(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("render_error_card"),
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.48f)),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              verticalAlignment = Alignment.Top,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = previewState.errorMessage.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
              )
            }
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              TextButton(
                onClick = onOpenApiManager,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("render_error_api_manager_button"),
              ) {
                Text(stringResource(R.string.action_fix_settings))
              }
              OutlinedButton(
                onClick = onOpenCharacterConfig,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("render_error_configure_button"),
              ) {
                Text(stringResource(R.string.action_voice_api_configure))
              }
              Button(
                onClick = onRenderClick,
                enabled = canRender && !previewState.isRendering && !isExporting,
                shape = RoundedCornerShape(10.dp),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                  ),
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("render_error_retry_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Refresh,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_retry))
              }
            }
          }
        }
      }

      // Clean Embedded Preview Player (once audio is rendered)
      AnimatedVisibility(visible = previewState.hasAudio) {
        PreviewPlayerConsole(
          previewState = previewState,
          isModifiedSinceRender = isModifiedSinceRender,
          isExporting = isExporting,
          onTogglePlayPause = onTogglePlayPause,
          onSeekTo = onSeekTo,
          onModifyClick = onModifyClick,
          onDownloadClick = onDownloadClick,
        )
      }
    }
  }
}

@Composable
private fun PreviewPlayerConsole(
  previewState: StudioPreviewState,
  isModifiedSinceRender: Boolean,
  isExporting: Boolean,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Int) -> Unit,
  onModifyClick: () -> Unit,
  onDownloadClick: () -> Unit,
) {
  val durationMs = previewState.durationMs.coerceAtLeast(1)
  var isDragging by remember { mutableStateOf(false) }
  var dragFraction by remember { mutableFloatStateOf(0f) }

  val liveFraction =
    if (isDragging) {
      dragFraction
    } else {
      (previewState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }
  val displayedPosMs =
    if (isDragging) {
      (dragFraction * durationMs).roundToInt()
    } else {
      previewState.positionMs.coerceIn(0, durationMs)
    }

  val formatTag =
    if (previewState.mimeType.contains("mpeg", ignoreCase = true)) "MP3" else "WAV"

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("studio_preview_player"),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
    border =
      BorderStroke(
        1.dp,
        if (previewState.isPlaying) {
          MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
        } else {
          MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)
        },
      ),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.preview_player_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          if (previewState.renderedLabel.isNotBlank()) {
            Text(
              text = previewState.renderedLabel,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
          ) {
            Text(
              text = formatTag,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
          }
          Surface(
            shape = RoundedCornerShape(999.dp),
            color =
              if (isModifiedSinceRender) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
              } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
              },
          ) {
            Text(
              text =
                if (isModifiedSinceRender) {
                  stringResource(R.string.status_outdated_badge)
                } else {
                  stringResource(R.string.status_ready_badge)
                },
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color =
                if (isModifiedSinceRender) {
                  MaterialTheme.colorScheme.tertiary
                } else {
                  MaterialTheme.colorScheme.primary
                },
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }

      // Play/Pause + Scrub Slider
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FilledIconButton(
          onClick = onTogglePlayPause,
          enabled = !previewState.isRendering,
          shape = CircleShape,
          colors =
            IconButtonDefaults.filledIconButtonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
          modifier = Modifier
            .size(50.dp)
            .testTag("preview_play_pause_button"),
        ) {
          Icon(
            imageVector =
              if (previewState.isPlaying) {
                Icons.Rounded.Pause
              } else {
                Icons.Rounded.PlayArrow
              },
            contentDescription =
              if (previewState.isPlaying) {
                stringResource(R.string.player_pause)
              } else {
                stringResource(R.string.player_play)
              },
            modifier = Modifier.size(26.dp),
          )
        }

        Column(modifier = Modifier.weight(1f)) {
          Slider(
            value = liveFraction,
            onValueChange = { fraction ->
              isDragging = true
              dragFraction = fraction.coerceIn(0f, 1f)
            },
            onValueChangeFinished = {
              val targetMs = (dragFraction * durationMs).roundToInt()
              isDragging = false
              onSeekTo(targetMs)
            },
            colors =
              SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
              ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("preview_scrub_slider"),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = formatDurationMs(displayedPosMs),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = formatDurationMs(previewState.durationMs),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // Modify & Download Actions
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onModifyClick,
          enabled = !previewState.isRendering && !isExporting,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.52f)),
          modifier = Modifier
            .weight(0.44f)
            .minimumInteractiveComponentSize()
            .testTag("preview_modify_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Edit,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.action_modify),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
          )
        }

        Button(
          onClick = onDownloadClick,
          enabled = !previewState.isRendering && !isExporting,
          shape = RoundedCornerShape(12.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.tertiary,
              contentColor = MaterialTheme.colorScheme.onTertiary,
            ),
          modifier = Modifier
            .weight(0.56f)
            .minimumInteractiveComponentSize()
            .testTag("preview_download_button"),
        ) {
          if (isExporting) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onTertiary,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.action_downloading),
              fontWeight = FontWeight.Bold,
              maxLines = 1,
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.Download,
              contentDescription = null,
              modifier = Modifier.size(17.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.action_download_audio),
              fontWeight = FontWeight.Bold,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}

private fun formatDurationMs(ms: Int): String {
  val totalSeconds = (ms.coerceAtLeast(0) / 1000)
  val minutes = totalSeconds / 60
  val seconds = totalSeconds % 60
  return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}
