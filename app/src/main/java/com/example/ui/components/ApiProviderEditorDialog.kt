package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.example.models.VoiceProfile
import com.example.services.tts.TtsEngineConstants
import com.example.utils.ModelDefaults
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Add/Edit dialog for user-configured custom HTTP/TTS API endpoints.
 * Includes ElevenLabs quick template, model selector (`eleven_v4`, custom model ID),
 * explicit Bangla (`bn`) language default, and optional ElevenLabs voice tuning controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApiProviderEditorDialog(
  initialConfig: ApiProviderConfig?,
  onSave: (ApiProviderConfig) -> Unit,
  onDismiss: () -> Unit,
) {
  val isEditing = initialConfig != null
  val normalizedInitial = remember(initialConfig) { initialConfig?.let(ModelDefaults::sanitize) }
  var name by remember { mutableStateOf(normalizedInitial?.name.orEmpty()) }
  var baseUrl by remember { mutableStateOf(normalizedInitial?.baseUrl.orEmpty()) }
  var endpointPath by remember {
    mutableStateOf(normalizedInitial?.endpointPath ?: "/v1/audio/speech")
  }
  var defaultModel by remember { mutableStateOf(normalizedInitial?.defaultModel.orEmpty()) }
  var defaultLanguageCode by remember {
    mutableStateOf(
      normalizedInitial?.defaultLanguageCode ?: TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT,
    )
  }
  var authHeaderName by remember {
    mutableStateOf(normalizedInitial?.authHeaderName ?: "Authorization")
  }
  var authPrefix by remember { mutableStateOf(normalizedInitial?.authPrefix ?: "Bearer") }
  var apiKey by remember { mutableStateOf(normalizedInitial?.apiKey.orEmpty()) }
  var timeoutText by remember {
    mutableStateOf((normalizedInitial?.timeoutMs ?: ApiProviderConfig.DEFAULT_TIMEOUT_MS).toString())
  }
  var templateType by remember {
    mutableStateOf(normalizedInitial?.requestTemplateType ?: RequestTemplateType.OPENAI_COMPATIBLE)
  }
  var stability by remember {
    mutableFloatStateOf(normalizedInitial?.stability ?: VoiceProfile.DEFAULT_STABILITY)
  }
  var similarityBoost by remember {
    mutableFloatStateOf(normalizedInitial?.similarityBoost ?: VoiceProfile.DEFAULT_SIMILARITY_BOOST)
  }
  var style by remember {
    mutableFloatStateOf(normalizedInitial?.style ?: VoiceProfile.DEFAULT_STYLE)
  }
  var useSpeakerBoost by remember {
    mutableStateOf(normalizedInitial?.useSpeakerBoost ?: VoiceProfile.DEFAULT_SPEAKER_BOOST)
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
            label = "ElevenLabs",
            selected = templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE,
            testTag = "api_template_elevenlabs",
            onClick = {
              templateType = RequestTemplateType.ELEVENLABS_COMPATIBLE
              if (name.isBlank()) name = "ElevenLabs"
              baseUrl =
                if (baseUrl.isBlank()) {
                  TtsEngineConstants.ELEVENLABS_BASE_URL
                } else {
                  TtsEngineConstants.normalizeBaseUrlForTemplate(baseUrl, isElevenLabs = true)
                }
              endpointPath = TtsEngineConstants.normalizeElevenLabsEndpointPath(endpointPath)
              if (authHeaderName.isBlank() || authHeaderName.equals("Authorization", ignoreCase = true)) {
                authHeaderName = "xi-api-key"
                authPrefix = ""
              }
              if (defaultModel.isBlank() || defaultModel == "tts-1") {
                defaultModel = TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
              }
              if (defaultLanguageCode.isBlank()) {
                defaultLanguageCode = TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT
              }
            },
          )
          TemplatePresetChip(
            label = "OpenAI TTS",
            selected = templateType == RequestTemplateType.OPENAI_COMPATIBLE,
            testTag = "api_template_openai",
            onClick = {
              templateType = RequestTemplateType.OPENAI_COMPATIBLE
              if (!isEditing) {
                endpointPath = "/v1/audio/speech"
                authHeaderName = "Authorization"
                authPrefix = "Bearer"
                if (defaultModel.isBlank() || defaultModel.startsWith("eleven_")) {
                  defaultModel = "tts-1"
                }
              }
            },
          )
          TemplatePresetChip(
            label = "Generic JSON",
            selected = templateType == RequestTemplateType.GENERIC_JSON,
            testTag = "api_template_generic",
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
            testTag = "api_template_query",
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
          placeholder = {
            Text(
              if (templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
                "e.g. ElevenLabs"
              } else {
                "e.g. Local Piper Server"
              }
            )
          },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("api_name_input"),
        )

        OutlinedTextField(
          value = baseUrl,
          onValueChange = { nextUrl ->
            baseUrl = nextUrl
            validationError = null
            if (TtsEngineConstants.isElevenLabsUrl(nextUrl) &&
              templateType != RequestTemplateType.ELEVENLABS_COMPATIBLE
            ) {
              templateType = RequestTemplateType.ELEVENLABS_COMPATIBLE
              if (name.isBlank()) name = "ElevenLabs"
              endpointPath = TtsEngineConstants.normalizeElevenLabsEndpointPath(endpointPath)
              if (authHeaderName.isBlank() || authHeaderName.equals("Authorization", ignoreCase = true)) {
                authHeaderName = "xi-api-key"
                authPrefix = ""
              }
              if (defaultModel.isBlank() || TtsEngineConstants.isOpenAiPlaceholderModel(defaultModel)) {
                defaultModel = TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
              }
            }
          },
          label = { Text("Base URL") },
          placeholder = {
            Text(
              if (templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
                TtsEngineConstants.ELEVENLABS_BASE_URL
              } else {
                "https://api.example.com"
              }
            )
          },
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

        // TTS Model Selector (quick preset chips + custom model ID input)
        Text(
          text = stringResource(R.string.api_model_selector_label),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            TtsEngineConstants.ELEVENLABS_MODEL_OPTIONS.forEach { modelId ->
              FilterChip(
                selected = defaultModel.equals(modelId, ignoreCase = true),
                onClick = { defaultModel = modelId },
                label = { Text(modelId, maxLines = 1) },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("api_model_chip_$modelId"),
              )
            }
          }
        } else if (templateType == RequestTemplateType.OPENAI_COMPATIBLE) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            listOf("tts-1", "tts-1-hd", "gpt-4o-mini-tts").forEach { modelId ->
              FilterChip(
                selected = defaultModel.equals(modelId, ignoreCase = true),
                onClick = { defaultModel = modelId },
                label = { Text(modelId, maxLines = 1) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              )
            }
          }
        }

        OutlinedTextField(
          value = defaultModel,
          onValueChange = { defaultModel = it },
          label = {
            Text(
              if (templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
                "Default ElevenLabs Model ID"
              } else {
                "Default Model / Voice ID (Optional)"
              }
            )
          },
          placeholder = {
            Text(
              if (templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
                "e.g. eleven_v4 or eleven_multilingual_v2"
              } else {
                "e.g. tts-1 or alloy"
              }
            )
          },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("api_model_input"),
        )

        // Language selector (Bangla bn default)
        Text(
          text = stringResource(R.string.api_default_lang_label),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected =
              defaultLanguageCode.equals("bn", ignoreCase = true) ||
                defaultLanguageCode.equals("bn-BD", ignoreCase = true),
            onClick = { defaultLanguageCode = TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT },
            label = { Text(stringResource(R.string.lang_bn_short)) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("api_lang_bn"),
          )
          FilterChip(
            selected =
              defaultLanguageCode.equals("en", ignoreCase = true) ||
                defaultLanguageCode.equals("en-US", ignoreCase = true),
            onClick = { defaultLanguageCode = "en" },
            label = { Text("English (en)") },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("api_lang_en"),
          )
          FilterChip(
            selected = defaultLanguageCode.isBlank(),
            onClick = { defaultLanguageCode = "" },
            label = { Text(stringResource(R.string.char_config_lang_auto)) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("api_lang_auto"),
          )
        }

        if (templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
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
                onValueChange = { stability = ((it * 20f).roundToInt() / 20f).coerceIn(0f, 1f) },
                valueRange = 0f..1f,
              )
              Slider(
                value = similarityBoost,
                onValueChange = { similarityBoost = ((it * 20f).roundToInt() / 20f).coerceIn(0f, 1f) },
                valueRange = 0f..1f,
              )
              Slider(
                value = style,
                onValueChange = { style = ((it * 20f).roundToInt() / 20f).coerceIn(0f, 1f) },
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
                  onCheckedChange = { useSpeakerBoost = it },
                )
              }
            }
          }
        }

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
          val isEleven =
            templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE ||
              TtsEngineConstants.isElevenLabsUrl(cleanBase)
          val normalizedBase =
            TtsEngineConstants.normalizeBaseUrlForTemplate(cleanBase, isElevenLabs = isEleven)
          val normalizedEndpoint =
            if (isEleven) {
              TtsEngineConstants.normalizeElevenLabsEndpointPath(endpointPath)
            } else {
              endpointPath.trim().ifEmpty { "/v1/audio/speech" }
            }
          onSave(
            ModelDefaults.sanitize(
              ApiProviderConfig(
                id = normalizedInitial?.id ?: "api_${UUID.randomUUID().toString().take(8)}",
                name = cleanName,
                baseUrl = normalizedBase,
                apiKey = apiKey.trim(),
                authHeaderName = authHeaderName.trim(),
                authPrefix = authPrefix.trim(),
                defaultModel = defaultModel.trim(),
                endpointPath = normalizedEndpoint,
                requestTemplateType =
                  if (isEleven) RequestTemplateType.ELEVENLABS_COMPATIBLE else templateType,
                enabled = normalizedInitial?.enabled ?: true,
                priority = normalizedInitial?.priority ?: 1,
                timeoutMs = parsedTimeout,
                defaultLanguageCode = defaultLanguageCode.trim(),
                stability = stability,
                similarityBoost = similarityBoost,
                style = style,
                useSpeakerBoost = useSpeakerBoost,
              )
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
  testTag: String,
  onClick: () -> Unit,
) {
  FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label, maxLines = 1) },
    modifier = Modifier.minimumInteractiveComponentSize().testTag(testTag),
  )
}
