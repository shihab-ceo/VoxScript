package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.SegmentStatus
import com.example.models.TextSegment
import com.example.models.VoiceProfile
import com.example.services.audio.AudioEngineConstants
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Isolated studio segment card for a single [TextSegment].
 * Features tap-to-select preset targeting, inline text editing, voice assignment,
 * single-segment audio download, and custom rotary studio dials for Pitch, Speed, and Pause.
 */
@Composable
fun SegmentCard(
  segment: TextSegment,
  assignedVoice: VoiceProfile,
  isCurrentSegment: Boolean,
  isSelectedSegment: Boolean,
  isExporting: Boolean,
  canMergeNext: Boolean,
  onSelectSegment: () -> Unit,
  onPlayClick: () -> Unit,
  onDownloadClick: () -> Unit,
  onTextCommit: (String) -> Unit,
  onOpenVoicePicker: () -> Unit,
  onPitchChange: (Float) -> Unit,
  onRateChange: (Float) -> Unit,
  onPauseChange: (Int) -> Unit,
  onSplitClick: () -> Unit,
  onMergeNextClick: () -> Unit,
  onDeleteClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var isEditingText by rememberSaveable(segment.id) { mutableStateOf(false) }
  var draftText by remember(segment.id, segment.text) { mutableStateOf(segment.text) }
  var menuExpanded by remember { mutableStateOf(false) }

  val effectivePitch = segment.pitchOverride ?: assignedVoice.pitch
  val effectiveRate = segment.rateOverride ?: assignedVoice.rate

  val border =
    when {
      isCurrentSegment -> BorderStroke(1.8.dp, MaterialTheme.colorScheme.primary)
      isSelectedSegment -> BorderStroke(1.4.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.8f))
      else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onSelectSegment)
      .testTag("segment_card_${segment.index}"),
    shape = RoundedCornerShape(18.dp),
    border = border,
    colors =
      CardDefaults.cardColors(
        containerColor =
          when {
            isCurrentSegment -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
            isSelectedSegment -> MaterialTheme.colorScheme.surface
            else -> MaterialTheme.colorScheme.surface
          }
      ),
    elevation =
      CardDefaults.cardElevation(
        defaultElevation =
          when {
            isCurrentSegment -> 4.dp
            isSelectedSegment -> 2.dp
            else -> 1.dp
          }
      ),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Top row: Speaker chip + Status badge + Play / Download / Overflow actions
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color =
              if (isSelectedSegment) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                MaterialTheme.colorScheme.surfaceVariant
              },
          ) {
            Text(
              text =
                segment.speakerLabel.ifBlank {
                  stringResource(R.string.segment_default_speaker, segment.index + 1)
                },
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color =
                if (isSelectedSegment) {
                  MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          SegmentStatusBadge(status = segment.status)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = {
              onSelectSegment()
              onPlayClick()
            },
            modifier = Modifier.testTag("play_segment_${segment.index}"),
          ) {
            Icon(
              imageVector =
                if (segment.status == SegmentStatus.PLAYING) {
                  Icons.Rounded.GraphicEq
                } else {
                  Icons.Rounded.PlayArrow
                },
              contentDescription = stringResource(R.string.action_play_segment),
              tint = MaterialTheme.colorScheme.primary,
            )
          }
          IconButton(
            onClick = {
              onSelectSegment()
              onDownloadClick()
            },
            enabled = !isExporting,
            modifier = Modifier.testTag("download_segment_${segment.index}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Download,
              contentDescription = stringResource(R.string.action_download_segment),
              tint =
                if (!isExporting) {
                  MaterialTheme.colorScheme.secondary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
            )
          }
          Box {
            IconButton(
              onClick = { menuExpanded = true },
              modifier = Modifier.testTag("segment_menu_${segment.index}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Segment actions",
              )
            }
            DropdownMenu(
              expanded = menuExpanded,
              onDismissRequest = { menuExpanded = false },
            ) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_split_segment)) },
                leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onSplitClick()
                },
              )
              if (canMergeNext) {
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.action_merge_next)) },
                  leadingIcon = { Icon(Icons.Rounded.MergeType, contentDescription = null) },
                  onClick = {
                    menuExpanded = false
                    onMergeNextClick()
                  },
                )
              }
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete_segment)) },
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onDeleteClick()
                },
              )
            }
          }
        }
      }

      // Segment text (tap-to-edit isolation)
      if (isEditingText) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          OutlinedTextField(
            value = draftText,
            onValueChange = { draftText = it },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("segment_text_editor_${segment.index}"),
            textStyle = MaterialTheme.typography.bodyMedium,
            shape = RoundedCornerShape(12.dp),
            maxLines = 6,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
          ) {
            TextButton(
              onClick = {
                draftText = segment.text
                isEditingText = false
              },
            ) {
              Text(stringResource(R.string.action_cancel))
            }
            TextButton(
              onClick = {
                onTextCommit(draftText)
                isEditingText = false
              },
              modifier = Modifier.testTag("save_segment_text_${segment.index}"),
            ) {
              Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Apply")
            }
          }
        }
      } else {
        Surface(
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              onSelectSegment()
              draftText = segment.text
              isEditingText = true
            }
            .testTag("segment_text_display_${segment.index}"),
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = segment.text,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
              imageVector = Icons.Rounded.Edit,
              contentDescription = "Edit text",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }

      // Voice Selector button
      OutlinedButton(
        onClick = {
          onSelectSegment()
          onOpenVoicePicker()
        },
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .testTag("voice_selector_${segment.index}"),
        shape = RoundedCornerShape(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.RecordVoiceOver,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "${assignedVoice.name} (${assignedVoice.languageCode})",
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.labelLarge,
          modifier = Modifier.weight(1f),
        )
      }

      // Studio Rotary Knobs Strip: Pitch, Speed (Rate), Pause
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RotaryStudioKnob(
              label = stringResource(R.string.label_pitch),
              value = effectivePitch,
              minValue = VoiceProfile.MIN_PITCH,
              maxValue = VoiceProfile.MAX_PITCH,
              defaultValue = assignedVoice.pitch,
              stepSize = 0.05f,
              valueFormatter = { v -> String.format(Locale.US, "%.2fx", v) },
              onValueCommitted = { newPitch ->
                onSelectSegment()
                onPitchChange(newPitch)
              },
              accentColor = MaterialTheme.colorScheme.primary,
              testTagName = "knob_pitch_${segment.index}",
            )
            RotaryStudioKnob(
              label = stringResource(R.string.label_rate),
              value = effectiveRate,
              minValue = VoiceProfile.MIN_RATE,
              maxValue = VoiceProfile.MAX_RATE,
              defaultValue = assignedVoice.rate,
              stepSize = 0.05f,
              valueFormatter = { v -> String.format(Locale.US, "%.2fx", v) },
              onValueCommitted = { newRate ->
                onSelectSegment()
                onRateChange(newRate)
              },
              accentColor = MaterialTheme.colorScheme.tertiary,
              testTagName = "knob_rate_${segment.index}",
            )
            RotaryStudioKnob(
              label = stringResource(R.string.label_pause),
              value = segment.pauseAfterMs.toFloat(),
              minValue = AudioEngineConstants.MIN_SILENCE_PAUSE_MS.toFloat(),
              maxValue = AudioEngineConstants.MAX_SILENCE_PAUSE_MS.toFloat(),
              defaultValue = AudioEngineConstants.DEFAULT_SILENCE_PAUSE_MS.toFloat(),
              stepSize = 50f,
              valueFormatter = { v -> "${v.roundToInt()}ms" },
              onValueCommitted = { newPause ->
                onSelectSegment()
                onPauseChange(newPause.roundToInt())
              },
              accentColor = MaterialTheme.colorScheme.secondary,
              testTagName = "knob_pause_${segment.index}",
            )
          }
          Text(
            text = stringResource(R.string.knob_reset_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
          )
        }
      }

      if (!segment.errorMessage.isNullOrBlank()) {
        Text(
          text = segment.errorMessage,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }
    }
  }
}

@Composable
private fun SegmentStatusBadge(status: SegmentStatus) {
  val (containerColor, contentColor, label) =
    when (status) {
      SegmentStatus.PENDING ->
        Triple(
          MaterialTheme.colorScheme.surfaceVariant,
          MaterialTheme.colorScheme.onSurfaceVariant,
          "Pending",
        )
      SegmentStatus.GENERATING ->
        Triple(
          MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
          MaterialTheme.colorScheme.secondary,
          "Rendering",
        )
      SegmentStatus.READY ->
        Triple(
          MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
          MaterialTheme.colorScheme.primary,
          "Cached",
        )
      SegmentStatus.PLAYING ->
        Triple(
          MaterialTheme.colorScheme.primary,
          MaterialTheme.colorScheme.onPrimary,
          "Playing",
        )
      SegmentStatus.COMPLETED ->
        Triple(
          MaterialTheme.colorScheme.primaryContainer,
          MaterialTheme.colorScheme.onPrimaryContainer,
          "Done",
        )
      SegmentStatus.ERROR ->
        Triple(
          MaterialTheme.colorScheme.error.copy(alpha = 0.15f),
          MaterialTheme.colorScheme.error,
          "Error",
        )
    }

  Surface(
    shape = RoundedCornerShape(999.dp),
    color = containerColor,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.SemiBold,
      color = contentColor,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
    )
  }
}

/** Modal picker dialog allowing users to assign any built-in or custom API voice to a segment. */
@Composable
fun VoicePickerDialog(
  voices: List<VoiceProfile>,
  selectedVoiceId: String,
  onSelectVoice: (VoiceProfile) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.voice_picker_title)) },
    text = {
      LazyColumn(
        modifier = Modifier.heightIn(max = 360.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        items(voices, key = { it.id }) { voice ->
          val isSelected = voice.id == selectedVoiceId
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onSelectVoice(voice) }
              .minimumInteractiveComponentSize(),
            shape = RoundedCornerShape(10.dp),
            color =
              if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
              },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = voice.name,
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text =
                    "${voice.languageCode} • " +
                      if (voice.isBuiltIn) "Built-in Free" else "Custom API (${voice.providerId})",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (isSelected) {
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = "Selected",
                  tint = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Close")
      }
    },
  )
}
