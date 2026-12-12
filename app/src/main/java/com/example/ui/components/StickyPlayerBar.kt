package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.PlaybackState
import com.example.services.audio.CacheStats

/**
 * Clean obsidian & deep teal-slate glass bottom audio studio transport bar.
 * Features glowing mint Play/Pause hero control, sleek cyan Export Mix button,
 * minimal transport controls, progress hairline, and system navigation bar insets.
 */
@Composable
fun StickyPlayerBar(
  playbackState: PlaybackState,
  cacheStats: CacheStats,
  hasSegments: Boolean,
  isExporting: Boolean,
  onTogglePlayPause: () -> Unit,
  onStop: () -> Unit,
  onSkipPrevious: () -> Unit,
  onSkipNext: () -> Unit,
  onExportFullScript: () -> Unit,
  onOpenApiManager: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val barShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
  val glassFill =
    Brush.verticalGradient(
      listOf(
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
        MaterialTheme.colorScheme.background.copy(alpha = 0.98f),
      )
    )
  val topBorder =
    Brush.horizontalGradient(
      listOf(
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
      )
    )

  Box(
    modifier = modifier
      .fillMaxWidth()
      .clip(barShape)
      .background(brush = glassFill, shape = barShape)
      .border(BorderStroke(1.dp, topBorder), shape = barShape),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 16.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (playbackState.isGenerating || isExporting) {
        LinearProgressIndicator(
          modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .clip(RoundedCornerShape(999.dp)),
          color = MaterialTheme.colorScheme.primary,
          trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        )
      } else {
        LinearProgressIndicator(
          progress = { playbackState.progressFraction },
          modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .clip(RoundedCornerShape(999.dp)),
          color = MaterialTheme.colorScheme.primary,
          trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          val statusText =
            playbackState.lastError
              ?: playbackState.progressMessage.ifBlank { stringResource(R.string.player_ready) }
          Text(
            text = statusText,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color =
              if (playbackState.lastError != null) {
                MaterialTheme.colorScheme.error
              } else {
                MaterialTheme.colorScheme.onSurface
              },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = stringResource(R.string.cache_pill_format, cacheStats.formattedSize, cacheStats.fileCount),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        TextButton(
          onClick = onOpenApiManager,
          colors =
            ButtonDefaults.textButtonColors(
              contentColor = MaterialTheme.colorScheme.tertiary,
            ),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("open_api_manager_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.SettingsInputComponent,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = stringResource(R.string.api_sources_action),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          IconButton(
            onClick = onSkipPrevious,
            enabled = hasSegments && !isExporting,
            modifier = Modifier.testTag("player_prev_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.SkipPrevious,
              contentDescription = stringResource(R.string.player_prev),
              tint =
                if (hasSegments && !isExporting) {
                  MaterialTheme.colorScheme.onSurface
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
            )
          }

          FilledIconButton(
            onClick = onTogglePlayPause,
            enabled = hasSegments && !isExporting,
            shape = CircleShape,
            colors =
              IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
            modifier = Modifier
              .size(50.dp)
              .testTag("player_play_pause_button"),
          ) {
            Icon(
              imageVector =
                if (playbackState.isPlaying) {
                  Icons.Rounded.Pause
                } else {
                  Icons.Rounded.PlayArrow
                },
              contentDescription =
                if (playbackState.isPlaying) {
                  stringResource(R.string.player_pause)
                } else {
                  stringResource(R.string.player_play)
                },
              modifier = Modifier.size(26.dp),
            )
          }

          IconButton(
            onClick = onStop,
            enabled = playbackState.hasActiveSession,
            modifier = Modifier.testTag("player_stop_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Stop,
              contentDescription = stringResource(R.string.player_stop),
              tint =
                if (playbackState.hasActiveSession) {
                  MaterialTheme.colorScheme.onSurface
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
            )
          }

          IconButton(
            onClick = onSkipNext,
            enabled = hasSegments && !isExporting,
            modifier = Modifier.testTag("player_next_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.SkipNext,
              contentDescription = stringResource(R.string.player_next),
              tint =
                if (hasSegments && !isExporting) {
                  MaterialTheme.colorScheme.onSurface
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
            )
          }
        }

        OutlinedButton(
          onClick = onExportFullScript,
          enabled = hasSegments && !isExporting,
          shape = RoundedCornerShape(12.dp),
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
          border =
            BorderStroke(
              1.dp,
              if (hasSegments && !isExporting) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.68f)
              } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
              },
            ),
          colors =
            ButtonDefaults.outlinedButtonColors(
              containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
              contentColor = MaterialTheme.colorScheme.tertiary,
            ),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("export_full_audio_button"),
        ) {
          if (isExporting) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.action_exporting), maxLines = 1)
          } else {
            Icon(
              imageVector = Icons.Rounded.Download,
              contentDescription = null,
              modifier = Modifier.size(17.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.action_export_full),
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}
