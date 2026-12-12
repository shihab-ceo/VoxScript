package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.ApiProviderConfig
import com.example.models.RequestTemplateType
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.services.audio.AudioEngineConstants
import com.example.services.tts.ProviderTestResult
import com.example.services.tts.TtsEngineConstants
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Per-character configuration sheet/dialog for binding a dedicated HTTP TTS API or saved provider/voice,
 * separate Voice ID + TTS Model ID (`eleven_v4`, custom model ID), Bangla (`bn`) language default,
 * ElevenLabs voice tuning, live voice preview, and "Lock Saved Voice & API".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CharacterPresetConfigDialog(
  preset: VoicePreset,
  availableVoices: List<VoiceProfile>,
  configuredProviders: List<ApiProviderConfig> = emptyList(),
  onTestDedicatedApi: (ApiProviderConfig, (ProviderTestResult) -> Unit) -> Unit,
  onPreviewPreset: (VoicePreset, (ProviderTestResult) -> Unit) -> Unit = { _, cb ->
    cb(ProviderTestResult(false, "", 0L, "Preview unavailable"))
  },
  onSavePreset: (VoicePreset) -> Unit,
  onResetBuiltIn: (() -> Unit)?,
  onDismiss: () -> Unit,
) {
  val existingDedicated = preset.dedicatedApiConfig
  var name by remember(preset.id) { mutableStateOf(preset.name) }
  var subtitle by remember(preset.id) { mutableStateOf(preset.subtitle) }
  var lockVoiceAndApi by remember(preset.id) { mutableStateOf(preset.lockVoiceAndApi) }
  var fallbackToDeviceOnError by remember(preset.id) { mutableStateOf(preset.fallbackToDeviceOnError) }
  var preferredLanguage by remember(preset.id) {
    mutableStateOf(preset.preferredLanguageCode ?: TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT)
  }
  var pitch by remember(preset.id) { mutableFloatStateOf(preset.pitch) }
  var rate by remember(preset.id) { mutableFloatStateOf(preset.rate) }
  var pauseMs by remember(preset.id) {
    mutableIntStateOf(preset.pauseMs ?: AudioEngineConstants.DEFAULT_SILENCE_PAUSE_MS)
  }

  var stability by remember(preset.id) { mutableFloatStateOf(preset.stability) }
  var similarityBoost by remember(preset.id) { mutableFloatStateOf(preset.similarityBoost) }
  var style by remember(preset.id) { mutableFloatStateOf(preset.style) }
  var useSpeakerBoost by remember(preset.id) { mutableStateOf(preset.useSpeakerBoost) }

  var useDedicatedApi by remember(preset.id) {
    mutableStateOf(existingDedicated != null && existingDedicated.baseUrl.isNotBlank())
  }

  val selectableVoices =
    remember(availableVoices, preset.id) {
      availableVoices
        .filterNot { it.id.startsWith("preset_api_") }
        .sortedWith(
          compareBy<VoiceProfile>(
            { !it.languageCode.startsWith("bn", ignoreCase = true) },
            { it.isBuiltIn },
            { it.name },
          )
        )
    }
  var selectedProviderId by remember(preset.id) {
    mutableStateOf(preset.preferredProviderId.orEmpty())
  }
  var selectedVoiceId by remember(preset.id) {
    mutableStateOf(
      preset.preferredVoiceProfileId?.takeIf { id -> selectableVoices.any { it.id == id } }
        ?: selectableVoices.firstOrNull { it.providerId == preset.preferredProviderId }?.id
        ?: "",
    )
  }
  var remoteVoiceIdText by remember(preset.id) {
    mutableStateOf(preset.preferredRemoteVoiceId.orEmpty())
  }
  val hasGlobalElevenLabsProvider =
    configuredProviders.any {
      it.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE ||
        TtsEngineConstants.isElevenLabsUrl(it.baseUrl)
    }
  val defaultCharElevenVoice =
    remember(preset.id) { TtsEngineConstants.defaultElevenLabsVoiceForPreset(preset.id) }
  var ttsModelIdText by remember(preset.id) {
    mutableStateOf(
      preset.preferredModelName?.takeUnless {
        (existingDedicated?.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE ||
          hasGlobalElevenLabsProvider) &&
          TtsEngineConstants.isOpenAiPlaceholderModel(it)
      }
        ?: existingDedicated?.defaultModel
        ?: if (hasGlobalElevenLabsProvider || existingDedicated?.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
          TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
        } else {
          ""
        },
    )
  }

  // Dedicated HTTP API fields
  var apiName by remember(preset.id) {
    mutableStateOf(existingDedicated?.name ?: "${preset.name} API")
  }
  var baseUrl by remember(preset.id) { mutableStateOf(existingDedicated?.baseUrl.orEmpty()) }
  var endpointPath by remember(preset.id) {
    mutableStateOf(existingDedicated?.endpointPath ?: "/v1/audio/speech")
  }
  var authHeaderName by remember(preset.id) {
    mutableStateOf(existingDedicated?.authHeaderName ?: "Authorization")
  }
  var authPrefix by remember(preset.id) {
    mutableStateOf(existingDedicated?.authPrefix ?: "Bearer")
  }
  var apiKey by remember(preset.id) { mutableStateOf(existingDedicated?.apiKey.orEmpty()) }
  var timeoutText by remember(preset.id) {
    mutableStateOf((existingDedicated?.timeoutMs ?: ApiProviderConfig.DEFAULT_TIMEOUT_MS).toString())
  }
  var templateType by remember(preset.id) {
    mutableStateOf(existingDedicated?.requestTemplateType ?: RequestTemplateType.OPENAI_COMPATIBLE)
  }
  var showApiKey by remember { mutableStateOf(false) }
  var isTestingApi by remember { mutableStateOf(false) }
  var isPreviewingPreset by remember { mutableStateOf(false) }
  var testResult by remember { mutableStateOf<ProviderTestResult?>(null) }
  var previewResult by remember { mutableStateOf<ProviderTestResult?>(null) }
  var validationError by remember { mutableStateOf<String?>(null) }

  val selectedSavedProvider =
    configuredProviders.firstOrNull { it.id == selectedProviderId }
  val isElevenLabsContext =
    (useDedicatedApi && templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) ||
      (!useDedicatedApi && selectedSavedProvider?.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) ||
      ttsModelIdText.startsWith("eleven_", ignoreCase = true)

  fun buildDedicatedConfigOrNull(): ApiProviderConfig? {
    val cleanBase = baseUrl.trim()
    if (cleanBase.isEmpty()) return null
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
    val resolvedName = apiName.trim().ifEmpty { "${name.trim().ifEmpty { preset.name }} API" }
    val rawHeader = authHeaderName.trim()
    val effectiveHeader =
      if (isEleven && (rawHeader.isEmpty() || rawHeader.equals("Authorization", ignoreCase = true))) {
        "xi-api-key"
      } else {
        rawHeader
      }
    val effectivePrefix =
      if (isEleven && (rawHeader.isEmpty() || rawHeader.equals("Authorization", ignoreCase = true))) {
        ""
      } else {
        authPrefix.trim()
      }
    val rawModel = ttsModelIdText.trim()
    val effectiveModel =
      if (isEleven && (rawModel.isEmpty() || TtsEngineConstants.isOpenAiPlaceholderModel(rawModel))) {
        TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
      } else {
        rawModel
      }
    return ApiProviderConfig(
      id = existingDedicated?.id ?: "preset_cfg_${preset.id}",
      name = resolvedName,
      baseUrl = normalizedBase,
      apiKey = apiKey.trim(),
      authHeaderName = effectiveHeader,
      authPrefix = effectivePrefix,
      defaultModel = effectiveModel,
      endpointPath = normalizedEndpoint,
      requestTemplateType = if (isEleven) RequestTemplateType.ELEVENLABS_COMPATIBLE else templateType,
      enabled = true,
      priority = 1,
      timeoutMs = timeoutText.toLongOrNull() ?: ApiProviderConfig.DEFAULT_TIMEOUT_MS,
      defaultLanguageCode = preferredLanguage.trim(),
      stability = stability,
      similarityBoost = similarityBoost,
      style = style,
      useSpeakerBoost = useSpeakerBoost,
    )
  }

  fun buildDraftPreset(dedicatedCfg: ApiProviderConfig?): VoicePreset {
    val chosenVoice =
      if (dedicatedCfg == null) {
        selectableVoices.firstOrNull { it.id == selectedVoiceId }
      } else {
        null
      }
    val resolvedProviderId =
      when {
        dedicatedCfg != null -> dedicatedCfg.id
        selectedProviderId.isNotBlank() -> selectedProviderId
        chosenVoice != null -> chosenVoice.providerId
        else -> null
      }
    val cleanRemoteVoice =
      remoteVoiceIdText.trim().takeIf { it.isNotEmpty() } ?: chosenVoice?.remoteVoiceId
    val cleanModel =
      ttsModelIdText.trim().takeIf { it.isNotEmpty() }
        ?: dedicatedCfg?.defaultModel?.takeIf { it.isNotBlank() }
        ?: chosenVoice?.modelId
    val computedSubtitle =
      subtitle.trim().ifEmpty {
        when {
          dedicatedCfg != null -> "${dedicatedCfg.name} • Locked"
          selectedSavedProvider != null -> "${selectedSavedProvider.name} • ${cleanModel ?: preferredLanguage}"
          chosenVoice != null -> chosenVoice.name.substringBefore(" •")
          else -> String.format(Locale.US, "P %.2fx • S %.2fx", pitch, rate)
        }
      }
    val matchingVoiceProfileId =
      if (dedicatedCfg == null && chosenVoice != null) {
        val enteredRemote = remoteVoiceIdText.trim()
        if (enteredRemote.isEmpty() || enteredRemote.equals(chosenVoice.remoteVoiceId.orEmpty(), ignoreCase = true)) {
          chosenVoice.id
        } else {
          null
        }
      } else {
        null
      }
    return preset.copy(
      name = name.trim().ifEmpty { preset.name },
      subtitle = computedSubtitle,
      pitch = pitch,
      rate = rate,
      pauseMs = pauseMs,
      preferredVoiceProfileId = matchingVoiceProfileId,
      preferredProviderId = resolvedProviderId,
      preferredRemoteVoiceId = cleanRemoteVoice,
      preferredModelName = cleanModel,
      preferredLanguageCode = preferredLanguage.trim().takeIf { it.isNotEmpty() },
      dedicatedApiConfig = dedicatedCfg,
      lockVoiceAndApi = lockVoiceAndApi,
      stability = stability,
      similarityBoost = similarityBoost,
      style = style,
      useSpeakerBoost = useSpeakerBoost,
      fallbackToDeviceOnError = fallbackToDeviceOnError,
    )
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = if (lockVoiceAndApi) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = stringResource(R.string.char_config_title, preset.name),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = {
            name = it
            validationError = null
          },
          label = { Text(stringResource(R.string.char_config_name_label)) },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("char_config_name_input"),
        )

        OutlinedTextField(
          value = subtitle,
          onValueChange = { subtitle = it },
          label = { Text(stringResource(R.string.char_config_subtitle_label)) },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("char_config_subtitle_input"),
        )

        // Lock Saved Voice & API toggle
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primary.copy(alpha = if (lockVoiceAndApi) 0.12f else 0.04f),
          border =
            BorderStroke(
              1.dp,
              if (lockVoiceAndApi) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
              },
            ),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = stringResource(R.string.char_config_lock_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = stringResource(R.string.char_config_lock_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = lockVoiceAndApi,
              onCheckedChange = { lockVoiceAndApi = it },
              modifier = Modifier.testTag("char_config_lock_switch"),
            )
          }
        }

        // Default Language Priority (`bn` Bangla default for ElevenLabs + bn-BD for device OS)
        Text(
          text = stringResource(R.string.char_config_lang_label),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = preferredLanguage.equals(TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT, ignoreCase = true),
            onClick = { preferredLanguage = TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT },
            label = { Text(stringResource(R.string.lang_bn_short)) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("char_config_lang_bn"),
          )
          FilterChip(
            selected = preferredLanguage.equals(TtsEngineConstants.DEFAULT_LANGUAGE_BN_BD, ignoreCase = true),
            onClick = { preferredLanguage = TtsEngineConstants.DEFAULT_LANGUAGE_BN_BD },
            label = { Text(stringResource(R.string.lang_bn_bd)) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("char_config_lang_bn_bd"),
          )
          FilterChip(
            selected = preferredLanguage.startsWith("en", ignoreCase = true),
            onClick = { preferredLanguage = TtsEngineConstants.DEFAULT_LANGUAGE_EN },
            label = { Text(stringResource(R.string.char_config_lang_en)) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("char_config_lang_en"),
          )
          FilterChip(
            selected = preferredLanguage.isBlank(),
            onClick = { preferredLanguage = "" },
            label = { Text(stringResource(R.string.char_config_lang_auto)) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("char_config_lang_auto"),
          )
        }

        // Delivery tuning sliders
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
              text = String.format(Locale.US, "Pitch: %.2fx  •  Speed: %.2fx  •  Pause: %dms", pitch, rate, pauseMs),
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.primary,
            )
            Slider(
              value = pitch,
              onValueChange = { pitch = ((it * 20f).roundToInt() / 20f).coerceIn(VoiceProfile.MIN_PITCH, VoiceProfile.MAX_PITCH) },
              valueRange = VoiceProfile.MIN_PITCH..VoiceProfile.MAX_PITCH,
            )
            Slider(
              value = rate,
              onValueChange = { rate = ((it * 20f).roundToInt() / 20f).coerceIn(VoiceProfile.MIN_RATE, VoiceProfile.MAX_RATE) },
              valueRange = VoiceProfile.MIN_RATE..VoiceProfile.MAX_RATE,
            )
            Slider(
              value = pauseMs.toFloat(),
              onValueChange = {
                pauseMs = ((it / 50f).roundToInt() * 50)
                  .coerceIn(AudioEngineConstants.MIN_SILENCE_PAUSE_MS, AudioEngineConstants.MAX_SILENCE_PAUSE_MS)
              },
              valueRange = AudioEngineConstants.MIN_SILENCE_PAUSE_MS.toFloat()..AudioEngineConstants.MAX_SILENCE_PAUSE_MS.toFloat(),
            )
          }
        }

        HorizontalDivider()

        // Voice & API Source Mode
        Text(
          text = stringResource(R.string.char_config_routing_label),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = !useDedicatedApi,
            onClick = {
              useDedicatedApi = false
              validationError = null
            },
            leadingIcon = {
              Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            label = { Text(stringResource(R.string.char_config_mode_voice), maxLines = 1) },
            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("char_config_mode_voice"),
          )
          FilterChip(
            selected = useDedicatedApi,
            onClick = {
              useDedicatedApi = true
              validationError = null
            },
            leadingIcon = {
              Icon(Icons.Rounded.CloudQueue, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            label = { Text(stringResource(R.string.char_config_mode_dedicated_api), maxLines = 1) },
            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("char_config_mode_dedicated_api"),
          )
        }

        if (!useDedicatedApi) {
          if (configuredProviders.isNotEmpty()) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              configuredProviders.forEach { cfg ->
                val isSelectedProv = selectedProviderId == cfg.id
                FilterChip(
                  selected = isSelectedProv,
                  onClick = {
                    selectedProviderId = cfg.id
                    if (selectableVoices.none { it.id == selectedVoiceId && it.providerId == cfg.id }) {
                      selectedVoiceId = selectableVoices.firstOrNull { it.providerId == cfg.id }?.id.orEmpty()
                    }
                    if (ttsModelIdText.isBlank() && cfg.defaultModel.isNotBlank()) {
                      ttsModelIdText = cfg.defaultModel
                    }
                    if (cfg.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
                      if (ttsModelIdText.isBlank()) ttsModelIdText = TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
                      if (preferredLanguage.isBlank()) preferredLanguage = TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT
                      fallbackToDeviceOnError = false
                    }
                  },
                  label = { Text(cfg.name, maxLines = 1) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("char_provider_chip_${cfg.id}"),
                )
              }
            }
          }

          OutlinedTextField(
            value = remoteVoiceIdText,
            onValueChange = { remoteVoiceIdText = it },
            label = { Text(stringResource(R.string.char_config_voice_id_label)) },
            placeholder = { Text("e.g. ${defaultCharElevenVoice.voiceId} (${defaultCharElevenVoice.displayName})") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("char_config_voice_id_input"),
          )

          ModelSelectorBlock(
            modelId = ttsModelIdText,
            onModelIdChange = { ttsModelIdText = it },
            showElevenLabsChips = isElevenLabsContext || configuredProviders.any { it.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE },
            textFieldTestTag = "char_config_model_id_input",
          )

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 170.dp)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            selectableVoices.forEach { voice ->
              val selected = voice.id == selectedVoiceId
              Surface(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable {
                    selectedVoiceId = voice.id
                    selectedProviderId = voice.providerId
                    if (!voice.remoteVoiceId.isNullOrBlank()) {
                      remoteVoiceIdText = voice.remoteVoiceId
                    }
                    if (!voice.modelId.isNullOrBlank()) {
                      ttsModelIdText = voice.modelId
                    }
                    if (voice.languageCode.isNotBlank()) {
                      preferredLanguage = voice.languageCode
                    }
                    if (!voice.isBuiltIn) {
                      fallbackToDeviceOnError = false
                    }
                  }
                  .minimumInteractiveComponentSize(),
                shape = RoundedCornerShape(10.dp),
                color =
                  if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                  } else {
                    MaterialTheme.colorScheme.background.copy(alpha = 0.55f)
                  },
                border =
                  BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                  ),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = voice.name,
                      style = MaterialTheme.typography.labelMedium,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "${voice.languageCode} • ${if (voice.isBuiltIn) "Device" else "API: ${voice.providerId}"}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  if (selected) {
                    Icon(
                      imageVector = Icons.Rounded.Check,
                      contentDescription = "Selected",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        } else {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FilterChip(
              selected = templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE,
              onClick = {
                templateType = RequestTemplateType.ELEVENLABS_COMPATIBLE
                baseUrl =
                  if (baseUrl.isBlank()) {
                    TtsEngineConstants.ELEVENLABS_BASE_URL
                  } else {
                    TtsEngineConstants.normalizeBaseUrlForTemplate(baseUrl, isElevenLabs = true)
                  }
                endpointPath = TtsEngineConstants.normalizeElevenLabsEndpointPath(endpointPath)
                authHeaderName = "xi-api-key"
                authPrefix = ""
                if (ttsModelIdText.isBlank()) ttsModelIdText = TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
                if (preferredLanguage.isBlank()) preferredLanguage = TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT
                fallbackToDeviceOnError = false
              },
              label = { Text("ElevenLabs") },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("char_dedicated_elevenlabs_chip"),
            )
            FilterChip(
              selected = templateType == RequestTemplateType.OPENAI_COMPATIBLE,
              onClick = {
                templateType = RequestTemplateType.OPENAI_COMPATIBLE
                if (endpointPath.isBlank()) endpointPath = "/v1/audio/speech"
              },
              label = { Text("OpenAI TTS") },
              modifier = Modifier.minimumInteractiveComponentSize(),
            )
            FilterChip(
              selected = templateType == RequestTemplateType.GENERIC_JSON,
              onClick = {
                templateType = RequestTemplateType.GENERIC_JSON
                if (endpointPath.isBlank()) endpointPath = "/api/tts"
              },
              label = { Text("Generic JSON") },
              modifier = Modifier.minimumInteractiveComponentSize(),
            )
            FilterChip(
              selected = templateType == RequestTemplateType.QUERY_STRING_GET,
              onClick = {
                templateType = RequestTemplateType.QUERY_STRING_GET
                if (endpointPath.isBlank()) endpointPath = "/tts"
              },
              label = { Text("Query GET") },
              modifier = Modifier.minimumInteractiveComponentSize(),
            )
          }

          OutlinedTextField(
            value = apiName,
            onValueChange = { apiName = it },
            label = { Text("API Profile Label") },
            placeholder = { Text("e.g. ElevenLabs Bangla Male") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("char_config_api_name_input"),
          )

          OutlinedTextField(
            value = baseUrl,
            onValueChange = { nextUrl ->
              baseUrl = nextUrl
              validationError = null
              testResult = null
              if (TtsEngineConstants.isElevenLabsUrl(nextUrl) &&
                templateType != RequestTemplateType.ELEVENLABS_COMPATIBLE
              ) {
                templateType = RequestTemplateType.ELEVENLABS_COMPATIBLE
                endpointPath = TtsEngineConstants.normalizeElevenLabsEndpointPath(endpointPath)
                if (authHeaderName.isBlank() || authHeaderName.equals("Authorization", ignoreCase = true)) {
                  authHeaderName = "xi-api-key"
                  authPrefix = ""
                }
                if (ttsModelIdText.isBlank() || TtsEngineConstants.isOpenAiPlaceholderModel(ttsModelIdText)) {
                  ttsModelIdText = TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
                }
              }
            },
            label = { Text("Base URL") },
            placeholder = { Text(TtsEngineConstants.ELEVENLABS_BASE_URL) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("char_config_api_base_url_input"),
          )

          OutlinedTextField(
            value = endpointPath,
            onValueChange = { endpointPath = it },
            label = { Text("Endpoint Path") },
            placeholder = { Text(TtsEngineConstants.ELEVENLABS_DEFAULT_ENDPOINT) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("char_config_api_endpoint_input"),
          )

          OutlinedTextField(
            value = remoteVoiceIdText,
            onValueChange = { remoteVoiceIdText = it },
            label = { Text(stringResource(R.string.char_config_voice_id_label)) },
            placeholder = { Text("e.g. ${defaultCharElevenVoice.voiceId}") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("char_config_api_voice_id_input"),
          )

          ModelSelectorBlock(
            modelId = ttsModelIdText,
            onModelIdChange = { ttsModelIdText = it },
            showElevenLabsChips = templateType == RequestTemplateType.ELEVENLABS_COMPATIBLE,
            textFieldTestTag = "char_config_api_model_input",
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
                  imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                  contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                )
              }
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("char_config_api_key_input"),
          )

          OutlinedTextField(
            value = timeoutText,
            onValueChange = { timeoutText = it.filter { ch -> ch.isDigit() } },
            label = { Text("Timeout (ms)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          )

          OutlinedButton(
            onClick = {
              val cleanBase = baseUrl.trim()
              if (!cleanBase.startsWith("http://") && !cleanBase.startsWith("https://")) {
                validationError = "Base URL must start with http:// or https://"
                return@OutlinedButton
              }
              val candidate = buildDedicatedConfigOrNull() ?: return@OutlinedButton
              validationError = null
              isTestingApi = true
              onTestDedicatedApi(candidate) { res ->
                testResult = res
                isTestingApi = false
              }
            },
            enabled = !isTestingApi,
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("char_config_test_api_button"),
          ) {
            if (isTestingApi) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
              Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(17.dp))
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.char_config_test_api))
          }

          testResult?.let { res ->
            PresetTestResultCard(result = res)
          }
        }

        if (isElevenLabsContext) {
          ElevenLabsTuningCard(
            stability = stability,
            onStabilityChange = { stability = it },
            similarityBoost = similarityBoost,
            onSimilarityBoostChange = { similarityBoost = it },
            style = style,
            onStyleChange = { style = it },
            useSpeakerBoost = useSpeakerBoost,
            onUseSpeakerBoostChange = { useSpeakerBoost = it },
          )
        }

        // Strict API Error Reporting vs Device Fallback toggle
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = stringResource(R.string.char_config_fallback_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = stringResource(R.string.char_config_fallback_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = fallbackToDeviceOnError,
              onCheckedChange = { fallbackToDeviceOnError = it },
              modifier = Modifier.testTag("char_config_fallback_switch"),
            )
          }
        }

        // Direct Test / Preview Voice button
        OutlinedButton(
          onClick = {
            if (useDedicatedApi) {
              val cleanBase = baseUrl.trim()
              if (!cleanBase.startsWith("http://") && !cleanBase.startsWith("https://")) {
                validationError = "Base URL must start with http:// or https://"
                return@OutlinedButton
              }
            }
            validationError = null
            previewResult = null
            isPreviewingPreset = true
            val draft = buildDraftPreset(if (useDedicatedApi) buildDedicatedConfigOrNull() else null)
            onPreviewPreset(draft) { res ->
              previewResult = res
              isPreviewingPreset = false
            }
          },
          enabled = !isPreviewingPreset,
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("char_config_preview_button"),
        ) {
          if (isPreviewingPreset) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.char_config_previewing_voice))
          } else {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.char_config_preview_voice))
          }
        }

        previewResult?.let { res ->
          PresetTestResultCard(
            result = res,
            modifier = Modifier.testTag("char_config_preview_result"),
          )
        }

        if (validationError != null) {
          Text(
            text = validationError!!,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (preset.isBuiltIn && onResetBuiltIn != null) {
          TextButton(
            onClick = onResetBuiltIn,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("char_config_reset_button"),
          ) {
            Text(stringResource(R.string.char_config_reset_default))
          }
        }
        Button(
          onClick = {
            val cleanName = name.trim()
            if (cleanName.isEmpty()) {
              validationError = "Please enter a character name."
              return@Button
            }
            val dedicatedCfg =
              if (useDedicatedApi) {
                val cleanBase = baseUrl.trim()
                if (!cleanBase.startsWith("http://") && !cleanBase.startsWith("https://")) {
                  validationError = "Base URL must start with http:// or https://"
                  return@Button
                }
                buildDedicatedConfigOrNull()
              } else {
                null
              }
            onSavePreset(buildDraftPreset(dedicatedCfg))
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("char_config_save_button"),
        ) {
          Text(stringResource(R.string.action_save))
        }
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
