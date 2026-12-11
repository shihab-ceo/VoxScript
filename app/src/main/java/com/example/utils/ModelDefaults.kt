package com.example.utils

import com.example.models.ApiProviderConfig
import com.example.models.TextSegment
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.services.audio.AudioEngineConstants
import com.example.services.tts.TtsEngineConstants
import java.util.Locale

/**
 * Lightweight default presets and parameter sanitization helpers for core models.
 */
object ModelDefaults {
  val defaultEnglishVoice =
    VoiceProfile(
      id = "builtin_en_us",
      name = "Device English (Default)",
      languageCode = TtsEngineConstants.DEFAULT_LANGUAGE_EN,
      providerId = TtsEngineConstants.BUILT_IN_PROVIDER_ID,
      remoteVoiceId = null,
      pitch = VoiceProfile.DEFAULT_PITCH,
      rate = VoiceProfile.DEFAULT_RATE,
      isBuiltIn = true,
    )

  val defaultBengaliVoice =
    VoiceProfile(
      id = "builtin_bn_bd",
      name = "Device Bengali (bn-BD)",
      languageCode = TtsEngineConstants.DEFAULT_LANGUAGE_BN_BD,
      providerId = TtsEngineConstants.BUILT_IN_PROVIDER_ID,
      remoteVoiceId = null,
      pitch = VoiceProfile.DEFAULT_PITCH,
      rate = VoiceProfile.DEFAULT_RATE,
      isBuiltIn = true,
    )

  val builtInPresetVoices: List<VoiceProfile> = listOf(defaultEnglishVoice, defaultBengaliVoice)

  val builtInCharacterPresets: List<VoicePreset> =
    listOf(
      VoicePreset(
        id = "preset_male_deep",
        name = "Male",
        subtitle = "Deep / Natural",
        pitch = 0.80f,
        rate = 0.95f,
        voiceMatchKeywords =
          listOf("male", "man", "deep", "baritone", "david", "daniel", "guy", "iol", "tpf", "iom"),
        isBuiltIn = true,
      ),
      VoicePreset(
        id = "preset_female_soft",
        name = "Female",
        subtitle = "Soft / Clear",
        pitch = 1.14f,
        rate = 0.98f,
        voiceMatchKeywords =
          listOf("female", "woman", "soft", "samantha", "aria", "jenny", "sfg", "tpc", "iob", "iol"),
        isBuiltIn = true,
      ),
      VoicePreset(
        id = "preset_child_bright",
        name = "Child",
        subtitle = "High / Bright",
        pitch = 1.38f,
        rate = 1.08f,
        voiceMatchKeywords = listOf("child", "kid", "boy", "girl", "bright", "youth", "junior"),
        isBuiltIn = true,
      ),
      VoicePreset(
        id = "preset_narrator",
        name = "Narrator",
        subtitle = "Studio Balanced",
        pitch = 0.94f,
        rate = 0.92f,
        voiceMatchKeywords = listOf("narrator", "studio", "news", "en-gb", "en-us"),
        isBuiltIn = true,
      ),
      VoicePreset(
        id = "preset_elder",
        name = "Elder",
        subtitle = "Warm / Measured",
        pitch = 0.74f,
        rate = 0.84f,
        voiceMatchKeywords = listOf("elder", "senior", "wise", "old", "male"),
        isBuiltIn = true,
      ),
    )

  /**
   * Resolves the best available [VoiceProfile.id] for a character [preset], honoring an explicit
   * [VoicePreset.preferredVoiceProfileId] first, then matching keywords across voice metadata,
   * and preserving the segment's current language family when possible.
   */
  fun resolveBestVoiceForPreset(
    preset: VoicePreset,
    availableVoices: List<VoiceProfile>,
    fallbackVoiceId: String,
  ): String {
    if (availableVoices.isEmpty()) return fallbackVoiceId

    preset.preferredVoiceProfileId?.let { preferredId ->
      if (availableVoices.any { it.id == preferredId }) {
        return preferredId
      }
    }

    val currentVoice = availableVoices.firstOrNull { it.id == fallbackVoiceId }
    val currentLangPrefix = currentVoice?.languageCode?.substringBefore("-")?.lowercase(Locale.ROOT)
    val sameLangVoices =
      if (currentLangPrefix != null) {
        availableVoices.filter {
          it.languageCode.substringBefore("-").lowercase(Locale.ROOT) == currentLangPrefix
        }.ifEmpty { availableVoices }
      } else {
        availableVoices
      }

    if (preset.voiceMatchKeywords.isNotEmpty()) {
      for (pool in listOf(sameLangVoices, availableVoices)) {
        val matched =
          pool.firstOrNull { voice ->
            val searchable =
              "${voice.id} ${voice.name} ${voice.remoteVoiceId.orEmpty()} ${voice.languageCode}"
                .lowercase(Locale.ROOT)
            preset.voiceMatchKeywords.any { kw -> searchable.contains(kw.lowercase(Locale.ROOT)) }
          }
        if (matched != null) {
          return matched.id
        }
      }
    }

    return currentVoice?.id ?: availableVoices.first().id
  }

  fun clampPitch(pitch: Float): Float =
    pitch.coerceIn(VoiceProfile.MIN_PITCH, VoiceProfile.MAX_PITCH)

  fun clampRate(rate: Float): Float =
    rate.coerceIn(VoiceProfile.MIN_RATE, VoiceProfile.MAX_RATE)

  fun clampPauseMs(pauseMs: Int): Int =
    pauseMs.coerceIn(
      AudioEngineConstants.MIN_SILENCE_PAUSE_MS,
      AudioEngineConstants.MAX_SILENCE_PAUSE_MS,
    )

  fun sanitize(profile: VoiceProfile): VoiceProfile =
    profile.copy(
      name = profile.name.trim().ifEmpty { "Unnamed Voice" },
      languageCode = profile.languageCode.trim().ifEmpty { TtsEngineConstants.DEFAULT_LANGUAGE_EN },
      pitch = clampPitch(profile.pitch),
      rate = clampRate(profile.rate),
    )

  fun sanitize(segment: TextSegment): TextSegment =
    segment.copy(
      pauseAfterMs = clampPauseMs(segment.pauseAfterMs),
      pitchOverride = segment.pitchOverride?.let(::clampPitch),
      rateOverride = segment.rateOverride?.let(::clampRate),
    )

  fun sanitize(config: ApiProviderConfig): ApiProviderConfig =
    config.copy(
      name = config.name.trim().ifEmpty { "Custom API" },
      baseUrl = config.baseUrl.trim().trimEnd('/'),
      endpointPath =
        config.endpointPath.trim().let { path ->
          if (path.isEmpty() || path.startsWith("/")) path else "/$path"
        },
      priority = config.priority.coerceAtLeast(1),
      timeoutMs = config.timeoutMs.coerceIn(2_000L, 60_000L),
    )
}
