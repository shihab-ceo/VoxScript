package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.FilterChip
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
 * Isolated script input and parse-mode selector panel.
 * Recomposition is scoped to raw script text & parse mode changes only.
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

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 2.dp,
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
        Text(
          text = stringResource(R.string.script_input_label),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          TextButton(
            onClick = onLoadSampleClick,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("load_sample_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.action_load_sample))
          }
          if (rawText.isNotEmpty()) {
            IconButton(
              onClick = onClearClick,
              modifier = Modifier.testTag("clear_script_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Clear,
                contentDescription = stringResource(R.string.action_clear_script),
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
            )
          }
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = rawText,
            onValueChange = onTextChange,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 110.dp, max = 210.dp)
              .testTag("script_input_field"),
            placeholder = {
              Text(
                text = stringResource(R.string.script_input_placeholder),
                style = MaterialTheme.typography.bodyMedium,
              )
            },
            textStyle = MaterialTheme.typography.bodyMedium,
            shape = RoundedCornerShape(14.dp),
            maxLines = 8,
          )

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
          ) {
            Icon(
              imageVector = Icons.Rounded.ContentCut,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.action_parse_text),
              fontWeight = FontWeight.SemiBold,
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
    label = { Text(label, maxLines = 1) },
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .testTag(testTag),
  )
}
