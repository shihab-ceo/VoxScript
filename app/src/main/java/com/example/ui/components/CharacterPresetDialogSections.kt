package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.services.tts.ProviderTestResult
import com.example.services.tts.TtsEngineConstants
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun ModelSelectorBlock(
  modelId: String,
  onModelIdChange: (String) -> Unit,
  showElevenLabsChips: Boolean,
  textFieldTestTag: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (showElevenLabsChips) {
      Text(
        text = stringResource(R.string.api_model_selector_label),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        TtsEngineConstants.ELEVENLABS_MODEL_OPTIONS.forEach { presetModel ->
          FilterChip(
            selected = modelId.equals(presetModel, ignoreCase = true),
            onClick = { onModelIdChange(presetModel) },
            label = { Text(presetModel, maxLines = 1) },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("char_model_chip_$presetModel"),
          )
        }
      }
    }
    OutlinedTextField(
      value = modelId,
      onValueChange = onModelIdChange,
      label = { Text(stringResource(R.string.char_config_tts_model_label)) },
      placeholder = { Text("e.g. eleven_v4 or eleven_multilingual_v2") },
      singleLine = true,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier.fillMaxWidth().testTag(textFieldTestTag),
    )
  }
}

@Composable
internal fun ElevenLabsTuningCard(
  stability: Float,
  onStabilityChange: (Float) -> Unit,
  similarityBoost: Float,
  onSimilarityBoostChange: (Float) -> Unit,
  style: Float,
  onStyleChange: (Float) -> Unit,
  useSpeakerBoost: Boolean,
  onUseSpeakerBoostChange: (Boolean) -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = stringResource(R.string.elevenlabs_settings_title),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
      )
      Text(
        text = String.format(Locale.US, "Stability: %.2f  •  Similarity: %.2f  •  Style: %.2f", stability, similarityBoost, style),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Slider(
        value = stability,
        onValueChange = { onStabilityChange(((it * 20f).roundToInt() / 20f).coerceIn(0f, 1f)) },
        valueRange = 0f..1f,
      )
      Slider(
        value = similarityBoost,
        onValueChange = { onSimilarityBoostChange(((it * 20f).roundToInt() / 20f).coerceIn(0f, 1f)) },
        valueRange = 0f..1f,
      )
      Slider(
        value = style,
        onValueChange = { onStyleChange(((it * 20f).roundToInt() / 20f).coerceIn(0f, 1f)) },
        valueRange = 0f..1f,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.elevenlabs_speaker_boost),
          style = MaterialTheme.typography.labelMedium,
        )
        Switch(
          checked = useSpeakerBoost,
          onCheckedChange = onUseSpeakerBoostChange,
          modifier = Modifier.testTag("char_config_speaker_boost_switch"),
        )
      }
    }
  }
}

@Composable
internal fun PresetTestResultCard(
  result: ProviderTestResult,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(10.dp),
    color =
      if (result.success) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
      } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
      },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = if (result.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
        contentDescription = null,
        tint = if (result.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        modifier = Modifier.size(17.dp),
      )
      Text(
        text = result.message,
        style = MaterialTheme.typography.bodySmall,
        color = if (result.success) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.error,
      )
    }
  }
}
