package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Step 1 — Clean, spacious text & Bangla script input card with minimal utilities.
 */
@Composable
fun Step1ScriptCard(
  rawText: String,
  detectedTagCount: Int,
  focusRequester: FocusRequester,
  onTextChange: (String) -> Unit,
  onLoadSampleClick: () -> Unit,
  onClearClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(20.dp)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .studioGlassCard(shape = shape),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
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
            stepNumber = stringResource(R.string.step_1_badge),
            isMintAccent = true,
          )
          Text(
            text = stringResource(R.string.step_1_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          OutlinedButton(
            onClick = onLoadSampleClick,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
            colors =
              ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.tertiary,
              ),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("load_sample_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = stringResource(R.string.action_load_sample),
              style = MaterialTheme.typography.labelMedium,
            )
          }

          if (rawText.isNotEmpty()) {
            IconButton(
              onClick = onClearClick,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("clear_script_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Clear,
                contentDescription = stringResource(R.string.action_clear_script),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }

      OutlinedTextField(
        value = rawText,
        onValueChange = onTextChange,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 132.dp, max = 230.dp)
          .focusRequester(focusRequester)
          .testTag("script_input_field"),
        placeholder = {
          Text(
            text = stringResource(R.string.step_1_placeholder),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
          )
        },
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = RoundedCornerShape(14.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
            unfocusedContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.58f),
            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f),
          ),
        maxLines = 8,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Surface(
          shape = RoundedCornerShape(999.dp),
          color =
            if (detectedTagCount > 0) {
              MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
            } else {
              MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            },
          border =
            BorderStroke(
              1.dp,
              if (detectedTagCount > 0) {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
              } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
              },
            ),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.GraphicEq,
              contentDescription = null,
              tint =
                if (detectedTagCount > 0) {
                  MaterialTheme.colorScheme.tertiary
                } else {
                  MaterialTheme.colorScheme.primary
                },
              modifier = Modifier.size(13.dp),
            )
            Text(
              text =
                if (detectedTagCount > 0) {
                  stringResource(R.string.step_1_multi_voice_mode, detectedTagCount)
                } else {
                  stringResource(R.string.step_1_single_voice_mode)
                },
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color =
                if (detectedTagCount > 0) {
                  MaterialTheme.colorScheme.tertiary
                } else {
                  MaterialTheme.colorScheme.primary
                },
            )
          }
        }

        Text(
          text = stringResource(R.string.step_1_char_count, rawText.trim().length),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
internal fun StepBadgePill(
  stepNumber: String,
  isMintAccent: Boolean,
  modifier: Modifier = Modifier,
) {
  val accent =
    if (isMintAccent) {
      MaterialTheme.colorScheme.primary
    } else {
      MaterialTheme.colorScheme.tertiary
    }
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(8.dp),
    color = accent.copy(alpha = 0.16f),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.52f)),
  ) {
    Text(
      text = stepNumber,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.Bold,
      color = accent,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}
