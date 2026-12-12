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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.VoicePreset
import java.util.Locale

/**
 * Sleek dark studio Character Presets bar with obsidian glass chips, glowing mint active border,
 * active target segment pill, and Save Preset action.
 */
@Composable
fun VoicePresetBar(
  presets: List<VoicePreset>,
  selectedPresetId: String?,
  targetSegmentLabel: String?,
  canSavePreset: Boolean,
  onSelectPreset: (VoicePreset) -> Unit,
  onConfigurePreset: (VoicePreset) -> Unit = {},
  onOpenSavePresetDialog: () -> Unit,
  onDeleteCustomPreset: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(18.dp)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .studioGlassCard(shape = shape),
  ) {
    Column(
      modifier = Modifier.padding(vertical = 11.dp),
      verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
          )
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = stringResource(R.string.voice_presets_title),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (targetSegmentLabel != null) {
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
                modifier = Modifier.testTag("preset_target_badge"),
              ) {
                Text(
                  text = targetSegmentLabel,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.tertiary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            } else {
              Text(
                text = stringResource(R.string.voice_presets_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        val activePreset =
          presets.firstOrNull { it.id == selectedPresetId } ?: presets.firstOrNull()
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (activePreset != null) {
            IconButton(
              onClick = { onConfigurePreset(activePreset) },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("configure_active_preset_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = stringResource(R.string.action_configure_preset),
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp),
              )
            }
          }
          OutlinedButton(
            onClick = onOpenSavePresetDialog,
            enabled = canSavePreset,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            border =
              BorderStroke(
                1.dp,
                if (canSavePreset) {
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                } else {
                  MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                },
              ),
            colors =
              ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.primary,
              ),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("save_custom_preset_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.BookmarkAdd,
              contentDescription = null,
              modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(R.string.action_save_preset),
              style = MaterialTheme.typography.labelMedium,
            )
          }
        }
      }

      LazyRow(
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag("voice_preset_lazy_row"),
      ) {
        items(presets, key = { it.id }) { preset ->
          val isSelected = preset.id == selectedPresetId
          VoicePresetChip(
            preset = preset,
            isSelected = isSelected,
            onClick = { onSelectPreset(preset) },
            onConfigure = { onConfigurePreset(preset) },
            onDelete = if (!preset.isBuiltIn) ({ onDeleteCustomPreset(preset.id) }) else null,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VoicePresetChip(
  preset: VoicePreset,
  isSelected: Boolean,
  onClick: () -> Unit,
  onConfigure: () -> Unit,
  onDelete: (() -> Unit)?,
) {
  val hasDedicatedApi =
    preset.dedicatedApiConfig != null && preset.dedicatedApiConfig.baseUrl.isNotBlank()
  val hasLockedVoice =
    preset.lockVoiceAndApi &&
      (hasDedicatedApi || !preset.preferredVoiceProfileId.isNullOrBlank() || !preset.preferredProviderId.isNullOrBlank())

  val containerColor =
    if (isSelected) {
      MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
      MaterialTheme.colorScheme.background.copy(alpha = 0.62f)
    }
  val border =
    if (isSelected) {
      BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
      BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.42f))
    }

  Surface(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .combinedClickable(
        onClick = onClick,
        onLongClick = onConfigure,
      )
      .testTag("voice_preset_chip_${preset.id}"),
    shape = RoundedCornerShape(12.dp),
    color = containerColor,
    border = border,
  ) {
    Row(
      modifier = Modifier.padding(
        start = 12.dp,
        end = 4.dp,
        top = 7.dp,
        bottom = 7.dp,
      ),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      if (hasDedicatedApi) {
        Icon(
          imageVector = Icons.Rounded.CloudQueue,
          contentDescription = stringResource(R.string.badge_locked_api),
          tint = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.size(13.dp),
        )
      } else if (hasLockedVoice) {
        Icon(
          imageVector = Icons.Rounded.Lock,
          contentDescription = stringResource(R.string.badge_locked_voice),
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(12.dp),
        )
      } else if (!preset.isBuiltIn) {
        Icon(
          imageVector = Icons.Rounded.Star,
          contentDescription = "Custom preset",
          tint = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.size(13.dp),
        )
      }
      Column(modifier = Modifier.widthIn(max = 148.dp)) {
        Text(
          text = preset.name,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color =
            if (isSelected) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurface
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val detail =
          when {
            hasDedicatedApi ->
              "${preset.dedicatedApiConfig!!.name} • ${preset.preferredModelName ?: preset.preferredLanguageCode ?: "bn-BD"}"
            preset.subtitle.isNotBlank() -> preset.subtitle
            else -> String.format(Locale.US, "P %.2fx • S %.2fx", preset.pitch, preset.rate)
          }
        Text(
          text = detail,
          style = MaterialTheme.typography.labelSmall,
          color =
            if (isSelected) {
              MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onConfigure,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("configure_preset_${preset.id}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = stringResource(R.string.action_configure_preset),
          modifier = Modifier.size(15.dp),
          tint = if (hasDedicatedApi) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (onDelete != null) {
        IconButton(
          onClick = onDelete,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("delete_custom_preset_${preset.id}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Delete preset ${preset.name}",
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
fun SaveCustomPresetDialog(
  previewPitch: Float,
  previewRate: Float,
  previewPauseMs: Int,
  previewVoiceName: String,
  onConfirmSave: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var presetName by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    title = { Text(stringResource(R.string.dialog_save_preset_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text =
            String.format(
              Locale.US,
              "Voice: %s\nPitch: %.2fx  •  Speed: %.2fx  •  Pause: %dms",
              previewVoiceName,
              previewPitch,
              previewRate,
              previewPauseMs,
            ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = presetName,
          onValueChange = { presetName = it },
          label = { Text(stringResource(R.string.label_preset_name)) },
          placeholder = { Text("e.g., My Voice 1") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("custom_preset_name_input"),
        )
        Spacer(modifier = Modifier.height(2.dp))
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val trimmed = presetName.trim()
          if (trimmed.isNotEmpty()) {
            onConfirmSave(trimmed)
          }
        },
        enabled = presetName.trim().isNotEmpty(),
        modifier = Modifier.testTag("confirm_save_preset_button"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
