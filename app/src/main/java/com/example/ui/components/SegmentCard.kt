package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.models.SegmentStatus
import com.example.models.TextSegment
import com.example.models.VoiceProfile
import com.example.services.audio.AudioEngineConstants
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Flagship dark studio card for a single [TextSegment].
 * Combines obsidian & deep teal-slate glass framing, clean speaker & status hierarchy,
 * inline script editing, voice model selection, and tactile rotary knobs for Pitch, Speed, and Pause.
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
  val cardShape = RoundedCornerShape(18.dp)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .studioGlassCard(
        shape = cardShape,
        highlighted = isSelectedSegment,
        isPlaying = isCurrentSegment,
        borderWidth = if (isCurrentSegment || isSelectedSegment) 1.5.dp else 1.dp,
      )
      .clickable(onClick = onSelectSegment)
      .testTag("segment_card_${segment.index}"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Top header: Speaker label + concise state badges + Play/Download/Overflow controls
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.weight(1f),
        ) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color =
              if (isSelectedSegment || isCurrentSegment) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
              } else {
                MaterialTheme.colorScheme.background.copy(alpha = 0.65f)
              },
            border =
              BorderStroke(
                1.dp,
                if (isSelectedSegment || isCurrentSegment) {
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                } else {
                  MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                },
              ),
          ) {
            Text(
              text =
                segment.speakerLabel.ifBlank {
                  stringResource(R.string.segment_default_speaker, segment.index + 1)
                },
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color =
                if (isSelectedSegment || isCurrentSegment) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurface
                },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            )
          }

          if (isSelectedSegment) {
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.48f)),
              modifier = Modifier.testTag("segment_active_badge_${segment.index}"),
            ) {
              Text(
                text = stringResource(R.string.segment_active_target),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }

          if (segment.status != SegmentStatus.PENDING) {
            SegmentStatusBadge(
              status = segment.status,
              appliedPresetName = segment.appliedPresetName,
              hasCachedFile = !segment.cachedAudioPath.isNullOrBlank(),
            )
          }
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
                  MaterialTheme.colorScheme.tertiary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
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
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                  leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MergeType, contentDescription = null) },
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

      // Segment text display / inline editor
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
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.background.copy(alpha = 0.54f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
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
              tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
              modifier = Modifier.size(15.dp),
            )
          }
        }
      }

      // Voice Selector pill + Applied Preset Badge
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = {
            onSelectSegment()
            onOpenVoicePicker()
          },
          modifier = Modifier
            .weight(1f)
            .minimumInteractiveComponentSize()
            .testTag("voice_selector_${segment.index}"),
          shape = RoundedCornerShape(11.dp),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
          colors =
            ButtonDefaults.outlinedButtonColors(
              containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.48f),
              contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
          Icon(
            imageVector =
              if (assignedVoice.id.startsWith("preset_api_")) {
                Icons.Rounded.Lock
              } else {
                Icons.Rounded.RecordVoiceOver
              },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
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

        if (!segment.appliedPresetName.isNullOrBlank()) {
          val presetBadgeLabel =
            if (segment.appliedPresetIsCustom) {
              stringResource(R.string.preset_custom_badge_format, segment.appliedPresetName)
            } else {
              stringResource(R.string.preset_badge_format, segment.appliedPresetName)
            }
          Surface(
            shape = RoundedCornerShape(11.dp),
            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.48f)),
            modifier = Modifier
              .widthIn(max = 152.dp)
              .testTag("segment_preset_badge_${segment.index}"),
          ) {
            Text(
              text = presetBadgeLabel,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.tertiary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 9.dp),
            )
          }
        }
      }

      // Recessed Obsidian Studio Console for Tactile Rotary Knobs (Pitch, Speed, Pause)
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.68f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.34f)),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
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
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
          )
        }
      }

      if (!segment.fallbackStatusMessage.isNullOrBlank()) {
        Surface(
          modifier = Modifier.fillMaxWidth().testTag("segment_fallback_badge_${segment.index}"),
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.42f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Info,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(15.dp),
            )
            Text(
              text = segment.fallbackStatusMessage,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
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
private fun SegmentStatusBadge(
  status: SegmentStatus,
  appliedPresetName: String? = null,
  hasCachedFile: Boolean = false,
) {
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
          MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f),
          MaterialTheme.colorScheme.tertiary,
          "Rendering",
        )
      SegmentStatus.READY ->
        if (!hasCachedFile && !appliedPresetName.isNullOrBlank()) {
          Triple(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            MaterialTheme.colorScheme.primary,
            "$appliedPresetName ready",
          )
        } else {
          Triple(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            MaterialTheme.colorScheme.primary,
            "Cached",
          )
        }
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
          MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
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
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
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
    containerColor = MaterialTheme.colorScheme.surface,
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
                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
              } else {
                MaterialTheme.colorScheme.background.copy(alpha = 0.55f)
              },
            border =
              BorderStroke(
                1.dp,
                if (isSelected) {
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                } else {
                  MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                },
              ),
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
