package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import com.example.models.ApiProviderConfig
import com.example.models.RequestTemplateType
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.services.audio.AudioEngineConstants
import com.example.services.tts.TtsEngineConstants
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Step 2 — Clean Character Preset, Model / Voice (`modelId`, `voiceId`, `languageCode = "bn"`),
 * and expandable fine-tune parameter drawer keeping the studio console uncluttered.
 */
@Composable
fun Step2CharacterModelCard(
  presets: List<VoicePreset>,
  activePreset: VoicePreset,
  availableVoices: List<VoiceProfile>,
  configuredProviders: List<ApiProviderConfig>,
  canSaveCustomPreset: Boolean,
  onSelectCharacter: (VoicePreset) -> Unit,
  onConfigureCharacter: (VoicePreset) -> Unit,
  onOpenVoicePicker: () -> Unit,
  onOpenSavePresetDialog: () -> Unit,
  onDeleteCustomPreset: (String) -> Unit,
  onLanguageChange: (String) -> Unit,
  onModelChange: (String) -> Unit,
  onTuningChange: (
    pitch: Float?,
    rate: Float?,
    pauseMs: Int?,
    stability: Float?,
    similarityBoost: Float?,
    style: Float?,
    useSpeakerBoost: Boolean?,
  ) -> Unit,
  modifier: Modifier = Modifier,
) {
  var fineTuneExpanded by rememberSaveable { mutableStateOf(false) }
  var showCustomModelInput by rememberSaveable { mutableStateOf(false) }

  val shape = RoundedCornerShape(20.dp)
  val activeProvider =
    remember(activePreset, configuredProviders) {
      activePreset.dedicatedApiConfig
        ?: configuredProviders.firstOrNull { it.id == activePreset.preferredProviderId }
    }
  val matchedVoice =
    remember(activePreset, availableVoices) {
      availableVoices.firstOrNull { it.id == activePreset.preferredVoiceProfileId }
    }
  val fallbackElevenProvider =
    remember(configuredProviders) {
      configuredProviders.firstOrNull {
        it.enabled &&
          (it.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE ||
            TtsEngineConstants.isElevenLabsUrl(it.baseUrl))
      }
    }
  val isRemoteOrElevenLabs =
    activeProvider != null ||
      activePreset.dedicatedApiConfig != null ||
      (matchedVoice != null && !matchedVoice.isBuiltIn) ||
      (activePreset.preferredModelName?.startsWith("eleven_", ignoreCase = true) == true) ||
      fallbackElevenProvider != null

  val effectiveModel =
    activePreset.preferredModelName?.takeIf {
      it.isNotBlank() && (!isRemoteOrElevenLabs || !TtsEngineConstants.isOpenAiPlaceholderModel(it))
    }
      ?: activePreset.dedicatedApiConfig?.defaultModel?.takeIf {
        it.isNotBlank() && (!isRemoteOrElevenLabs || !TtsEngineConstants.isOpenAiPlaceholderModel(it))
      }
      ?: matchedVoice?.modelId?.takeIf {
        it.isNotBlank() && (!isRemoteOrElevenLabs || !TtsEngineConstants.isOpenAiPlaceholderModel(it))
      }
      ?: activeProvider?.defaultModel?.takeIf {
        it.isNotBlank() && (!isRemoteOrElevenLabs || !TtsEngineConstants.isOpenAiPlaceholderModel(it))
      }
      ?: fallbackElevenProvider?.defaultModel?.takeIf {
        it.isNotBlank() && !TtsEngineConstants.isOpenAiPlaceholderModel(it)
      }
      ?: if (isRemoteOrElevenLabs) TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL else ""

  val effectiveLanguage =
    activePreset.preferredLanguageCode?.takeIf { it.isNotBlank() }
      ?: activePreset.dedicatedApiConfig?.defaultLanguageCode?.takeIf { it.isNotBlank() }
      ?: fallbackElevenProvider?.defaultLanguageCode?.takeIf { it.isNotBlank() }
      ?: TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT

  val activeVoiceSummary =
    remember(activePreset, activeProvider, matchedVoice, fallbackElevenProvider, effectiveLanguage) {
      val voiceIdHint = activePreset.preferredRemoteVoiceId?.takeIf { it.isNotBlank() }
      val defaultCharVoice = TtsEngineConstants.defaultElevenLabsVoiceForPreset(activePreset.id)
      when {
        activePreset.dedicatedApiConfig != null ->
          "${activePreset.dedicatedApiConfig.name} • ${voiceIdHint ?: defaultCharVoice.displayName}"
        activeProvider != null ->
          "${activeProvider.name} • ${voiceIdHint ?: matchedVoice?.name?.substringBefore(" •") ?: defaultCharVoice.displayName}"
        matchedVoice != null ->
          matchedVoice.name.substringBefore(" •")
        fallbackElevenProvider != null &&
          activePreset.preferredProviderId != TtsEngineConstants.BUILT_IN_PROVIDER_ID ->
          "${fallbackElevenProvider.name} • ${voiceIdHint ?: defaultCharVoice.displayName}"
        else ->
          stringResourceFallbackVoiceLabel(effectiveLanguage)
      }
    }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .studioGlassCard(shape = shape),
  ) {
    Column(
      modifier = Modifier.padding(vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header Row
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          StepBadgePill(
            stepNumber = stringResource(R.string.step_2_badge),
            isMintAccent = false,
          )
          Text(
            text = stringResource(R.string.step_2_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          IconButton(
            onClick = { onConfigureCharacter(activePreset) },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("configure_active_preset_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Tune,
              contentDescription = stringResource(R.string.action_configure_preset),
              tint = MaterialTheme.colorScheme.tertiary,
              modifier = Modifier.size(19.dp),
            )
          }
          OutlinedButton(
            onClick = onOpenSavePresetDialog,
            enabled = canSaveCustomPreset,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            border =
              BorderStroke(
                1.dp,
                if (canSaveCustomPreset) {
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.52f)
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
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = stringResource(R.string.action_save_preset),
              style = MaterialTheme.typography.labelMedium,
            )
          }
        }
      }

      // Character Preset Strip
      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag("voice_preset_lazy_row"),
      ) {
        items(presets, key = { it.id }) { preset ->
          StudioCharacterChip(
            preset = preset,
            isSelected = preset.id == activePreset.id,
            onClick = { onSelectCharacter(preset) },
            onConfigure = { onConfigureCharacter(preset) },
            onDelete = if (!preset.isBuiltIn) ({ onDeleteCustomPreset(preset.id) }) else null,
          )
        }
      }

      // Active Voice Source + Language Row
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clickable { onOpenVoicePicker() }
              .testTag("step2_voice_picker_button"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.background.copy(alpha = 0.62f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector =
                  if (activePreset.lockVoiceAndApi && (activeProvider != null || activePreset.dedicatedApiConfig != null)) {
                    Icons.Rounded.Lock
                  } else {
                    Icons.Rounded.RecordVoiceOver
                  },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.step_2_voice_source_label),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = activeVoiceSummary,
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          Surface(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clickable { onConfigureCharacter(activePreset) }
              .testTag("step2_edit_voice_id_button"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.42f)),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text(
                text = "Voice / API",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
              )
              Text(
                text = "Configure",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.tertiary,
              )
            }
          }
        }

        // Language Selector Chips (`bn` Bangla Default)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = stringResource(R.string.step_2_lang_label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 2.dp),
          )
          StudioSmallChip(
            label = stringResource(R.string.lang_bn_short),
            selected = effectiveLanguage.equals(TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT, ignoreCase = true),
            onClick = { onLanguageChange(TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT) },
            testTag = "step2_lang_bn",
          )
          StudioSmallChip(
            label = stringResource(R.string.lang_bn_bd),
            selected = effectiveLanguage.equals(TtsEngineConstants.DEFAULT_LANGUAGE_BN_BD, ignoreCase = true),
            onClick = { onLanguageChange(TtsEngineConstants.DEFAULT_LANGUAGE_BN_BD) },
            testTag = "step2_lang_bn_bd",
          )
          StudioSmallChip(
            label = "English (en-US)",
            selected = effectiveLanguage.startsWith("en", ignoreCase = true),
            onClick = { onLanguageChange(TtsEngineConstants.DEFAULT_LANGUAGE_EN) },
            testTag = "step2_lang_en",
          )
          StudioSmallChip(
            label = stringResource(R.string.char_config_lang_auto),
            selected = activePreset.preferredLanguageCode.isNullOrBlank(),
            onClick = { onLanguageChange("") },
            testTag = "step2_lang_auto",
          )
        }

        // Model Selector Strip (Quick ElevenLabs Models + Custom Model Input)
        if (isRemoteOrElevenLabs || effectiveModel.isNotBlank()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = stringResource(R.string.step_2_model_label),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(end = 2.dp),
            )
            TtsEngineConstants.ELEVENLABS_MODEL_OPTIONS.forEach { modelOpt ->
              StudioSmallChip(
                label = modelOpt,
                selected = effectiveModel.equals(modelOpt, ignoreCase = true),
                onClick = {
                  showCustomModelInput = false
                  onModelChange(modelOpt)
                },
                testTag = "step2_model_$modelOpt",
              )
            }
            val isCustomModel =
              effectiveModel.isNotBlank() &&
                TtsEngineConstants.ELEVENLABS_MODEL_OPTIONS.none { it.equals(effectiveModel, ignoreCase = true) }
            StudioSmallChip(
              label = if (isCustomModel) effectiveModel else stringResource(R.string.step_2_custom_model_hint),
              selected = showCustomModelInput || isCustomModel,
              onClick = { showCustomModelInput = !showCustomModelInput },
              testTag = "step2_model_custom_toggle",
            )
          }

          AnimatedVisibility(visible = showCustomModelInput) {
            var draftModel by remember(effectiveModel) { mutableStateOf(effectiveModel) }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = draftModel,
                onValueChange = { draftModel = it },
                label = { Text(stringResource(R.string.char_config_tts_model_label)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("step2_custom_model_input"),
              )
              OutlinedButton(
                onClick = {
                  onModelChange(draftModel)
                  showCustomModelInput = false
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("step2_custom_model_apply"),
              ) {
                Text("Apply")
              }
            }
          }
        }

        // Expandable Fine-Tune Voice & Timing Drawer (Collapsed by default to eliminate clutter)
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.background.copy(alpha = 0.56f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.34f)),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable { fineTuneExpanded = !fineTuneExpanded }
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("toggle_fine_tune_panel"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.step_2_fine_tune_title),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text =
                    String.format(
                      Locale.US,
                      "Pitch %.2fx • Speed %.2fx • Pause %dms",
                      activePreset.pitch,
                      activePreset.rate,
                      activePreset.pauseMs ?: AudioEngineConstants.DEFAULT_SILENCE_PAUSE_MS,
                    ),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Icon(
                imageVector = if (fineTuneExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            AnimatedVisibility(visible = fineTuneExpanded) {
              Column(
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceEvenly,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  RotaryStudioKnob(
                    label = stringResource(R.string.label_pitch),
                    value = activePreset.pitch,
                    minValue = VoiceProfile.MIN_PITCH,
                    maxValue = VoiceProfile.MAX_PITCH,
                    defaultValue = VoiceProfile.DEFAULT_PITCH,
                    stepSize = 0.05f,
                    valueFormatter = { v -> String.format(Locale.US, "%.2fx", v) },
                    onValueCommitted = { newPitch ->
                      onTuningChange(newPitch, null, null, null, null, null, null)
                    },
                    accentColor = MaterialTheme.colorScheme.primary,
                    testTagName = "studio_knob_pitch",
                  )
                  RotaryStudioKnob(
                    label = stringResource(R.string.label_rate),
                    value = activePreset.rate,
                    minValue = VoiceProfile.MIN_RATE,
                    maxValue = VoiceProfile.MAX_RATE,
                    defaultValue = VoiceProfile.DEFAULT_RATE,
                    stepSize = 0.05f,
                    valueFormatter = { v -> String.format(Locale.US, "%.2fx", v) },
                    onValueCommitted = { newRate ->
                      onTuningChange(null, newRate, null, null, null, null, null)
                    },
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    testTagName = "studio_knob_rate",
                  )
                  RotaryStudioKnob(
                    label = stringResource(R.string.label_pause),
                    value = (activePreset.pauseMs ?: AudioEngineConstants.DEFAULT_SILENCE_PAUSE_MS).toFloat(),
                    minValue = AudioEngineConstants.MIN_SILENCE_PAUSE_MS.toFloat(),
                    maxValue = AudioEngineConstants.MAX_SILENCE_PAUSE_MS.toFloat(),
                    defaultValue = AudioEngineConstants.DEFAULT_SILENCE_PAUSE_MS.toFloat(),
                    stepSize = 50f,
                    valueFormatter = { v -> "${v.roundToInt()}ms" },
                    onValueCommitted = { newPause ->
                      onTuningChange(null, null, newPause.roundToInt(), null, null, null, null)
                    },
                    accentColor = MaterialTheme.colorScheme.secondary,
                    testTagName = "studio_knob_pause",
                  )
                }

                Text(
                  text = stringResource(R.string.knob_reset_hint),
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                  color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                  modifier = Modifier.align(Alignment.CenterHorizontally),
                )

                if (isRemoteOrElevenLabs) {
                  ElevenLabsTuningCard(
                    stability = activePreset.stability,
                    onStabilityChange = { v -> onTuningChange(null, null, null, v, null, null, null) },
                    similarityBoost = activePreset.similarityBoost,
                    onSimilarityBoostChange = { v -> onTuningChange(null, null, null, null, v, null, null) },
                    style = activePreset.style,
                    onStyleChange = { v -> onTuningChange(null, null, null, null, null, v, null) },
                    useSpeakerBoost = activePreset.useSpeakerBoost,
                    onUseSpeakerBoostChange = { v -> onTuningChange(null, null, null, null, null, null, v) },
                  )
                }

                TextButton(
                  onClick = { onConfigureCharacter(activePreset) },
                  modifier = Modifier
                    .align(Alignment.End)
                    .minimumInteractiveComponentSize()
                    .testTag("step2_full_character_config_link"),
                ) {
                  Text("Edit Voice ID, API URL & Key →")
                }
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StudioCharacterChip(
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

  Surface(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .combinedClickable(
        onClick = onClick,
        onLongClick = onConfigure,
      )
      .testTag("voice_preset_chip_${preset.id}"),
    shape = RoundedCornerShape(14.dp),
    color =
      if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
      } else {
        MaterialTheme.colorScheme.background.copy(alpha = 0.62f)
      },
    border =
      if (isSelected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
      } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
      },
  ) {
    Row(
      modifier = Modifier.padding(start = 12.dp, end = if (onDelete != null) 4.dp else 12.dp, top = 8.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (hasDedicatedApi) {
        Icon(
          imageVector = Icons.Rounded.CloudQueue,
          contentDescription = stringResource(R.string.badge_locked_api),
          tint = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.size(14.dp),
        )
      } else if (hasLockedVoice) {
        Icon(
          imageVector = Icons.Rounded.Lock,
          contentDescription = stringResource(R.string.badge_locked_voice),
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(13.dp),
        )
      } else if (!preset.isBuiltIn) {
        Icon(
          imageVector = Icons.Rounded.Star,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.size(13.dp),
        )
      }

      Column(modifier = Modifier.widthIn(max = 136.dp)) {
        Text(
          text = preset.name,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color =
            if (isSelected) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurface
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = preset.subtitle.ifBlank { preset.preferredModelName ?: "Studio" },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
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
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun StudioSmallChip(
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
        containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.5f),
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

private fun stringResourceFallbackVoiceLabel(lang: String): String =
  if (lang.startsWith("en", ignoreCase = true)) {
    "Device English"
  } else {
    "Device Bangla ($lang)"
  }
