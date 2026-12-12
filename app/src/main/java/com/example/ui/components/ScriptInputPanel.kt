package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.utils.ParseMode

/**
 * Compact obsidian & teal-slate glass Script or Text card with Sample loader,
 * parse-mode selector pills, and glowing mint Parse Text action.
 */
@Composable
fun ScriptInputPanel(
  rawText: String,
  parseMode: ParseMode,
  isParsing: Boolean,
  onTextChange: (String) -> Unit,
  onParseModeChange: (ParseMode) -> Unit,
  onParseClick: () -> Unit,
  onLoadSampleClick: () -> Unit,
  onClearClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var expanded by rememberSaveable { mutableStateOf(true) }
  val shape = RoundedCornerShape(18.dp)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .studioGlassCard(shape = shape),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.script_input_label),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          OutlinedButton(
            onClick = onLoadSampleClick,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.48f)),
            colors =
              ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.tertiary,
              ),
            modifier = Modifier
              .height(34.dp)
              .minimumInteractiveComponentSize()
              .testTag("load_sample_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(R.string.action_load_sample),
              style = MaterialTheme.typography.labelMedium,
            )
          }
          if (rawText.isNotEmpty()) {
            IconButton(
              onClick = onClearClick,
              modifier = Modifier.testTag("clear_script_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Clear,
                contentDescription = stringResource(R.string.action_clear_script),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
          }
          IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.testTag("toggle_input_panel_button"),
          ) {
            Icon(
              imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = if (expanded) "Collapse script editor" else "Expand script editor",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = rawText,
            onValueChange = onTextChange,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 84.dp, max = 148.dp)
              .testTag("script_input_field"),
            placeholder = {
              Text(
                text = stringResource(R.string.script_input_placeholder),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
              )
            },
            textStyle = MaterialTheme.typography.bodyMedium,
            shape = RoundedCornerShape(12.dp),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.7f),
                unfocusedContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.52f),
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
              ),
            maxLines = 6,
          )

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            ParseModeChip(
              label = stringResource(R.string.parse_mode_tags),
              selected = parseMode == ParseMode.SPEAKER_TAGS,
              onClick = { onParseModeChange(ParseMode.SPEAKER_TAGS) },
              testTag = "parse_mode_tags_chip",
            )
            ParseModeChip(
              label = stringResource(R.string.parse_mode_paragraphs),
              selected = parseMode == ParseMode.PARAGRAPHS,
              onClick = { onParseModeChange(ParseMode.PARAGRAPHS) },
              testTag = "parse_mode_paragraphs_chip",
            )
            ParseModeChip(
              label = stringResource(R.string.parse_mode_lines),
              selected = parseMode == ParseMode.LINES,
              onClick = { onParseModeChange(ParseMode.LINES) },
              testTag = "parse_mode_lines_chip",
            )
          }

          Button(
            onClick = onParseClick,
            enabled = !isParsing && rawText.isNotBlank(),
            modifier = Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .testTag("parse_text_button"),
            shape = RoundedCornerShape(12.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
          ) {
            Icon(
              imageVector = Icons.Rounded.ContentCut,
              contentDescription = null,
              modifier = Modifier.size(17.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.action_parse_text),
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ParseModeChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  FilterChip(
    selected = selected,
    onClick = onClick,
    label = {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
      )
    },
    colors =
      FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
        selectedLabelColor = MaterialTheme.colorScheme.tertiary,
        containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.45f),
        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
      ),
    border =
      FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = selected,
        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
        selectedBorderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.72f),
      ),
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .testTag(testTag),
  )
}
