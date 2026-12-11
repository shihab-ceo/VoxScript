package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
 * Horizontal studio Voice Preset Bar featuring built-in character presets (Male, Female,
 * Child, Narrator, Elder) and user-saved custom presets persisted locally.
 */
@Composable
fun VoicePresetBar(
  presets: List<VoicePreset>,
  selectedPresetId: String?,
  targetSegmentLabel: String?,
  canSavePreset: Boolean,
  onSelectPreset: (VoicePreset) -> Unit,
  onOpenSavePresetDialog: () -> Unit,
  onDeleteCustomPreset: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 2.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
  ) {
    Column(
      modifier = Modifier.padding(vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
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
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
          )
          Column {
            Text(
              text = stringResource(R.string.voice_presets_title),
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text =
                targetSegmentLabel
                  ?: stringResource(R.string.voice_presets_hint),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        TextButton(
          onClick = onOpenSavePresetDialog,
          enabled = canSavePreset,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("save_custom_preset_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.BookmarkAdd,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(stringResource(R.string.action_save_preset))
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
            onDelete = if (!preset.isBuiltIn) ({ onDeleteCustomPreset(preset.id) }) else null,
          )
        }
      }
    }
  }
}

@Composable
private fun VoicePresetChip(
  preset: VoicePreset,
  isSelected: Boolean,
  onClick: () -> Unit,
  onDelete: (() -> Unit)?,
) {
  val containerColor =
    if (isSelected) {
      MaterialTheme.colorScheme.primaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }
  val border =
    if (isSelected) {
      BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
      BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    }

  Surface(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clickable(onClick = onClick)
      .testTag("voice_preset_chip_${preset.id}"),
    shape = RoundedCornerShape(12.dp),
    color = containerColor,
    border = border,
  ) {
    Row(
      modifier = Modifier.padding(
        start = 12.dp,
        end = if (onDelete != null) 4.dp else 12.dp,
        top = 7.dp,
        bottom = 7.dp,
      ),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (!preset.isBuiltIn) {
        Icon(
          imageVector = Icons.Rounded.Star,
          contentDescription = "Custom preset",
          tint = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.size(14.dp),
        )
      }
      Column {
        Text(
          text = preset.name,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color =
            if (isSelected) {
              MaterialTheme.colorScheme.onPrimaryContainer
            } else {
              MaterialTheme.colorScheme.onSurface
            },
          maxLines = 1,
        )
        val detail =
          preset.subtitle.ifBlank {
            String.format(Locale.US, "P %.2fx • S %.2fx", preset.pitch, preset.rate)
          }
        Text(
          text = detail,
          style = MaterialTheme.typography.labelSmall,
          color =
            if (isSelected) {
              MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
          maxLines = 1,
        )
      }
      if (onDelete != null) {
        IconButton(
          onClick = onDelete,
          modifier = Modifier
            .size(32.dp)
            .testTag("delete_custom_preset_${preset.id}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Delete preset ${preset.name}",
            modifier = Modifier.size(15.dp),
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
  previewVoiceName: String,
  onConfirmSave: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var presetName by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.dialog_save_preset_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text =
            String.format(
              Locale.US,
              "Voice: %s\nPitch: %.2fx  •  Speed: %.2fx",
              previewVoiceName,
              previewPitch,
              previewRate,
            ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = presetName,
          onValueChange = { presetName = it },
          label = { Text(stringResource(R.string.label_preset_name)) },
          placeholder = { Text("e.g., Documentary Host") },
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
