package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.ApiProviderConfig
import com.example.models.RequestTemplateType
import java.util.UUID

/**
 * Add/Edit dialog for user-configured custom HTTP/TTS API endpoints.
 * Includes quick template presets with zero hardcoded keys.
 */
@Composable
fun ApiProviderEditorDialog(
  initialConfig: ApiProviderConfig?,
  onSave: (ApiProviderConfig) -> Unit,
  onDismiss: () -> Unit,
) {
  val isEditing = initialConfig != null
  var name by remember { mutableStateOf(initialConfig?.name.orEmpty()) }
  var baseUrl by remember { mutableStateOf(initialConfig?.baseUrl.orEmpty()) }
  var endpointPath by remember {
    mutableStateOf(initialConfig?.endpointPath ?: "/v1/audio/speech")
  }
  var defaultModel by remember { mutableStateOf(initialConfig?.defaultModel.orEmpty()) }
  var authHeaderName by remember {
    mutableStateOf(initialConfig?.authHeaderName ?: "Authorization")
  }
  var authPrefix by remember { mutableStateOf(initialConfig?.authPrefix ?: "Bearer") }
  var apiKey by remember { mutableStateOf(initialConfig?.apiKey.orEmpty()) }
  var timeoutText by remember {
    mutableStateOf((initialConfig?.timeoutMs ?: ApiProviderConfig.DEFAULT_TIMEOUT_MS).toString())
  }
  var templateType by remember {
    mutableStateOf(initialConfig?.requestTemplateType ?: RequestTemplateType.OPENAI_COMPATIBLE)
  }
  var showApiKey by remember { mutableStateOf(false) }
  var validationError by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text =
          if (isEditing) {
            stringResource(R.string.dialog_edit_api_title)
          } else {
            stringResource(R.string.dialog_add_api_title)
          },
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Payload Format",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          TemplatePresetChip(
            label = "OpenAI TTS",
            selected = templateType == RequestTemplateType.OPENAI_COMPATIBLE,
            onClick = {
              templateType = RequestTemplateType.OPENAI_COMPATIBLE
              if (!isEditing) {
                endpointPath = "/v1/audio/speech"
                authHeaderName = "Authorization"
                authPrefix = "Bearer"
                if (defaultModel.isBlank()) defaultModel = "tts-1"
              }
            },
          )
          TemplatePresetChip(
            label = "ElevenLabs",
            selected = templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE,
            onClick = {
              templateType = RequestTemplateType.ELEVENLABS_COMPATIBLE
              if (!isEditing) {
                endpointPath = "/v1/text-to-speech/{voice_id}"
                authHeaderName = "xi-api-key"
                authPrefix = ""
              }
            },
          )
          TemplatePresetChip(
            label = "Generic JSON",
            selected = templateType == RequestTemplateType.GENERIC_JSON,
            onClick = {
              templateType = RequestTemplateType.GENERIC_JSON
              if (!isEditing) {
                endpointPath = "/api/tts"
              }
            },
          )
          TemplatePresetChip(
            label = "Query GET",
            selected = templateType == RequestTemplateType.QUERY_STRING_GET,
            onClick = {
              templateType = RequestTemplateType.QUERY_STRING_GET
              if (!isEditing) {
                endpointPath = "/tts"
              }
            },
          )
        }

        OutlinedTextField(
          value = name,
          onValueChange = {
            name = it
            validationError = null
          },
          label = { Text("Provider Name") },
          placeholder = { Text("e.g. Local Piper Server") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("api_name_input"),
        )

        OutlinedTextField(
          value = baseUrl,
          onValueChange = {
            baseUrl = it
            validationError = null
          },
          label = { Text("Base URL") },
          placeholder = { Text("https://api.example.com") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("api_base_url_input"),
        )

        OutlinedTextField(
          value = endpointPath,
          onValueChange = { endpointPath = it },
          label = { Text("Endpoint Path") },
          placeholder = { Text("/v1/audio/speech") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("api_endpoint_input"),
        )

        OutlinedTextField(
          value = defaultModel,
          onValueChange = { defaultModel = it },
          label = { Text("Default Model / Voice ID (Optional)") },
          placeholder = { Text("e.g. tts-1 or alloy") },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("api_model_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = authHeaderName,
            onValueChange = { authHeaderName = it },
            label = { Text("Auth Header") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1.2f),
          )
          OutlinedTextField(
            value = authPrefix,
            onValueChange = { authPrefix = it },
            label = { Text("Prefix") },
            placeholder = { Text("Bearer") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(0.8f),
          )
        }

        OutlinedTextField(
          value = apiKey,
          onValueChange = { apiKey = it },
          label = { Text("API Key / Token (Optional)") },
          singleLine = true,
          visualTransformation =
            if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(onClick = { showApiKey = !showApiKey }) {
              Icon(
                imageVector =
                  if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = if (showApiKey) "Hide API key" else "Show API key",
              )
            }
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("api_key_input"),
        )

        OutlinedTextField(
          value = timeoutText,
          onValueChange = { timeoutText = it.filter { ch -> ch.isDigit() } },
          label = { Text("Timeout (ms)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("api_timeout_input"),
        )

        if (validationError != null) {
          Text(
            text = validationError!!,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 2.dp),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cleanName = name.trim()
          val cleanBase = baseUrl.trim()
          if (cleanName.isEmpty()) {
            validationError = "Please enter a provider name."
            return@Button
          }
          if (!cleanBase.startsWith("http://") && !cleanBase.startsWith("https://")) {
            validationError = "Base URL must start with http:// or https://"
            return@Button
          }
          val parsedTimeout =
            timeoutText.toLongOrNull() ?: ApiProviderConfig.DEFAULT_TIMEOUT_MS
          onSave(
            ApiProviderConfig(
              id = initialConfig?.id ?: "api_${UUID.randomUUID().toString().take(8)}",
              name = cleanName,
              baseUrl = cleanBase,
              apiKey = apiKey.trim(),
              authHeaderName = authHeaderName.trim(),
              authPrefix = authPrefix.trim(),
              defaultModel = defaultModel.trim(),
              endpointPath = endpointPath.trim().ifEmpty { "/v1/audio/speech" },
              requestTemplateType = templateType,
              enabled = initialConfig?.enabled ?: true,
              priority = initialConfig?.priority ?: 1,
              timeoutMs = parsedTimeout,
            )
          )
        },
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("save_api_button"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
private fun TemplatePresetChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label, maxLines = 1) },
    modifier = Modifier.minimumInteractiveComponentSize(),
  )
}
