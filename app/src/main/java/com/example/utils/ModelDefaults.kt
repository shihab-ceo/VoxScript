package com.example.utils

import com.example.models.ApiProviderConfig
import com.example.models.RequestTemplateType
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

  const val NATURAL_PRESET_MIN_PITCH = 0.85f
  const val NATURAL_PRESET_MAX_PITCH = 1.20f
  const val NATURAL_CHILD_MAX_PITCH = 1.26f
  const val NATURAL_PRESET_MIN_RATE = 0.85f
  const val NATURAL_PRESET_MAX_RATE = 1.15f

  val builtInCharacterPresets: List<VoicePreset> =
    listOf(
      VoicePreset(
        id = "preset_male_deep",
        name = "Male",
        subtitle = "Deep / Natural",
        pitch = 0.93f,
        rate = 0.98f,
        pauseMs = 400,
        preferredModelName = "onyx",
        voiceMatchKeywords =
          listOf(
            "male", "man", "deep", "baritone", "david", "daniel", "guy",
            "onyx", "echo", "adam", "ryan", "iol", "iom", "tpf", "tpd", "bna",
          ),
        isBuiltIn = true,
      ),
      VoicePreset(
        id = "preset_female_soft",
        name = "Female",
        subtitle = "Soft / Clear",
        pitch = 1.05f,
        rate = 1.02f,
        pauseMs = 350,
        preferredModelName = "nova",
        voiceMatchKeywords =
          listOf(
            "female", "woman", "soft", "samantha", "aria", "jenny", "nova",
            "shimmer", "kalpana", "sfg", "tpc", "iob", "iog", "ban",
          ),
        isBuiltIn = true,
      ),
      VoicePreset(
        id = "preset_child_bright",
        name = "Child",
        subtitle = "High / Bright",
        pitch = 1.18f,
        rate = 1.07f,
        pauseMs = 280,
        preferredModelName = "shimmer",
        voiceMatchKeywords = listOf("child", "kid", "boy", "girl", "bright", "youth", "junior"),
        isBuiltIn = true,
      ),
      VoicePreset(
        id = "preset_narrator",
        name = "Narrator",
        subtitle = "Studio Balanced",
        pitch = 1.00f,
        rate = 1.00f,
        pauseMs = 450,
        preferredModelName = "alloy",
        voiceMatchKeywords =
          listOf("narrator", "studio", "news", "neural", "alloy", "en-gb", "en-us"),
        isBuiltIn = true,
      ),
      VoicePreset(
        id = "preset_elder",
        name = "Elder",
        subtitle = "Dramatic / Warm",
        pitch = 0.90f,
        rate = 0.92f,
        pauseMs = 650,
        preferredModelName = "fable",
        voiceMatchKeywords = listOf("elder", "dramatic", "senior", "wise", "old", "male", "fable", "onyx"),
        isBuiltIn = true,
      ),
    )

  private val builtInSpeakerTagAliases: Map<String, Set<String>> =
    mapOf(
      "preset_narrator" to setOf("narrator", "storyteller", "host", "announcer", "system", "voice 1", "speaker 1"),
      "preset_male_deep" to setOf("male", "man", "father", "dad", "brother", "king", "hero", "guy", "gentleman"),
      "preset_female_soft" to setOf("female", "woman", "mother", "mom", "sister", "queen", "lady"),
      "preset_child_bright" to setOf("child", "kid", "boy", "girl", "son", "daughter", "youth", "junior", "baby"),
      "preset_elder" to setOf("elder", "dramatic", "old", "senior", "grandpa", "grandfather", "grandma", "wizard", "sage", "wise"),
    )

  /**
   * Matches a speaker tag (e.g., "Narrator", "Male", "Female", "Child", "Elder", "Dramatic",
   * or a user-saved custom preset name) to the closest [VoicePreset].
   */
  fun matchPresetForSpeakerTag(
    speakerLabel: String,
    presets: List<VoicePreset> = builtInCharacterPresets,
  ): VoicePreset? {
    val cleaned = speakerLabel.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    if (cleaned.isEmpty() || presets.isEmpty()) return null

    // 1. Exact preset name match (supports both built-ins and custom saved presets)
    presets.firstOrNull { it.name.trim().lowercase(Locale.ROOT) == cleaned }?.let { return it }

    // 2. Semantic token aliases for character archetypes
    val tokens = cleaned.split(TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }.toSet()
    for ((presetId, aliases) in builtInSpeakerTagAliases) {
      if (cleaned in aliases || tokens.any { it in aliases }) {
        presets.firstOrNull { it.id == presetId }?.let { return it }
      }
    }

    // 3. Partial custom preset name match (for meaningful labels >= 3 chars)
    if (cleaned.length >= 3) {
      presets
        .firstOrNull { !it.isBuiltIn && it.name.trim().lowercase(Locale.ROOT).let { n -> n in tokens || cleaned.contains(n) } }
        ?.let { return it }
    }

    return null
  }

  data class ResolvedPresetVoice(
    val voiceProfileId: String,
    val pitch: Float,
    val rate: Float,
    val matchedSpecializedVoice: Boolean,
  )

  fun clampPresetPitch(pitch: Float, allowChildRange: Boolean = false): Float {
    val max = if (allowChildRange) NATURAL_CHILD_MAX_PITCH else NATURAL_PRESET_MAX_PITCH
    return pitch.coerceIn(NATURAL_PRESET_MIN_PITCH, max)
  }

  fun clampPresetRate(rate: Float): Float =
    rate.coerceIn(NATURAL_PRESET_MIN_RATE, NATURAL_PRESET_MAX_RATE)

  /**
   * Merges built-in character presets with user-saved overrides and custom presets cleanly,
   * preserving built-in slot ordering while adopting any user-assigned voice profiles.
   */
  fun mergePresets(
    builtIns: List<VoicePreset> = builtInCharacterPresets,
    savedPresets: List<VoicePreset>,
  ): List<VoicePreset> {
    if (savedPresets.isEmpty()) return builtIns
    val savedById = savedPresets.associateBy { it.id }
    val builtInIds = builtIns.map { it.id }.toSet()

    val mergedBuiltIns =
      builtIns.map { builtIn ->
        val override = savedById[builtIn.id]
        override?.copy(isBuiltIn = true) ?: builtIn
      }
    val extraCustom =
      savedPresets
        .filter { it.id !in builtInIds }
        .map { it.copy(isBuiltIn = false) }

    return mergedBuiltIns + extraCustom
  }

  /**
   * Resolves the best available [VoiceProfile.id] for a character [preset] and returns
   * natural pitch/rate parameters tuned for whether a specialized voice matched or a generic
   * fallback voice was used.
   */
  fun resolveVoiceAndParamsForPreset(
    preset: VoicePreset,
    availableVoices: List<VoiceProfile>,
    fallbackVoiceId: String,
    preferredLanguageHint: String? = null,
  ): ResolvedPresetVoice {
    val isChildPreset =
      preset.id.contains("child", ignoreCase = true) ||
        preset.name.contains("child", ignoreCase = true)

    if (preset.dedicatedApiConfig != null && preset.dedicatedApiConfig.baseUrl.isNotBlank()) {
      val dedicatedId = dedicatedVoiceProfileId(preset.id)
      val dedicatedProfile = availableVoices.firstOrNull { it.id == dedicatedId }
      if (dedicatedProfile != null || preset.lockVoiceAndApi) {
        val clampedPitch =
          if (preset.isBuiltIn) clampPresetPitch(preset.pitch, isChildPreset) else clampPitch(preset.pitch)
        val clampedRate =
          if (preset.isBuiltIn) clampPresetRate(preset.rate) else clampRate(preset.rate)
        return ResolvedPresetVoice(
          voiceProfileId = dedicatedProfile?.id ?: dedicatedId,
          pitch = clampedPitch,
          rate = clampedRate,
          matchedSpecializedVoice = true,
        )
      }
    }

    if (availableVoices.isEmpty()) {
      val basePitch =
        if (preset.isBuiltIn) clampPresetPitch(preset.pitch, isChildPreset) else clampPitch(preset.pitch)
      val baseRate =
        if (preset.isBuiltIn) clampPresetRate(preset.rate) else clampRate(preset.rate)
      return ResolvedPresetVoice(
        voiceProfileId = fallbackVoiceId,
        pitch = basePitch,
        rate = baseRate,
        matchedSpecializedVoice = false,
      )
    }

    val currentVoice = availableVoices.firstOrNull { it.id == fallbackVoiceId }
    val targetLangTag =
      (preset.preferredLanguageCode?.takeIf { it.isNotBlank() }
        ?: preferredLanguageHint?.takeIf { it.isNotBlank() }
        ?: currentVoice?.languageCode)
        .orEmpty()
    val targetLangPrimary = targetLangTag.substringBefore("-").lowercase(Locale.ROOT)

    val isPresetLockedToDevice =
      preset.preferredProviderId == TtsEngineConstants.BUILT_IN_PROVIDER_ID ||
        (!preset.preferredVoiceProfileId.isNullOrBlank() &&
          availableVoices.firstOrNull { it.id == preset.preferredVoiceProfileId }?.isBuiltIn == true)

    var bestVoice: VoiceProfile? = null
    var bestScore = Int.MIN_VALUE
    var matchedSpecialized = false

    for (voice in availableVoices) {
      var score = 0
      var specializedHit = false

      if (!preset.preferredVoiceProfileId.isNullOrBlank() && voice.id == preset.preferredVoiceProfileId) {
        score += if (preset.lockVoiceAndApi) 2_000 else 1_000
        specializedHit = true
      }

      if (!preset.preferredProviderId.isNullOrBlank() && voice.providerId == preset.preferredProviderId) {
        score += if (preset.lockVoiceAndApi) 600 else 300
      }

      val remoteVoiceHint = preset.preferredRemoteVoiceId?.trim()?.takeIf { it.isNotEmpty() }
      if (remoteVoiceHint != null) {
        val remote = voice.remoteVoiceId.orEmpty()
        if (remote.equals(remoteVoiceHint, ignoreCase = true) ||
          voice.id.contains(remoteVoiceHint, ignoreCase = true)
        ) {
          score += 700
          specializedHit = true
        }
      }

      val modelHint = preset.preferredModelName?.trim()?.takeIf { it.isNotEmpty() }
      if (modelHint != null) {
        val remote = voice.remoteVoiceId.orEmpty()
        val voiceModel = voice.modelId.orEmpty()
        if (voiceModel.equals(modelHint, ignoreCase = true) ||
          remote.equals(modelHint, ignoreCase = true) ||
          voice.id.contains(modelHint, ignoreCase = true) ||
          voice.name.contains(modelHint, ignoreCase = true)
        ) {
          score += 500
          specializedHit = true
        }
      }

      val voiceLangPrimary = voice.languageCode.substringBefore("-").lowercase(Locale.ROOT)
      if (targetLangTag.isNotBlank()) {
        when {
          voice.languageCode.equals(targetLangTag, ignoreCase = true) -> score += 260
          targetLangPrimary.isNotBlank() && voiceLangPrimary == targetLangPrimary -> score += 190
        }
      } else if (voiceLangPrimary == "bn") {
        // Prioritize Bangla voices by default when no explicit language override is active
        score += 30
      }

      if (preset.voiceMatchKeywords.isNotEmpty()) {
        val camelSeparated =
          "${voice.id} ${voice.name} ${voice.remoteVoiceId.orEmpty()} ${voice.languageCode}"
            .replace(CAMEL_CASE_REGEX, "$1 $2")
        val searchable = camelSeparated.lowercase(Locale.ROOT)
        val tokens = searchable.split(TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }.toSet()
        if (
          preset.voiceMatchKeywords.any { kw ->
            val cleanKw = kw.lowercase(Locale.ROOT)
            if (cleanKw.contains('-') || cleanKw.contains('_')) {
              searchable.contains(cleanKw)
            } else {
              cleanKw in tokens
            }
          }
        ) {
          score += 200
          specializedHit = true
        }
      }

      val isHighQualityOrCustom =
        !voice.isBuiltIn ||
          voice.name.contains("neural", ignoreCase = true) ||
          voice.name.contains("hq", ignoreCase = true) ||
          voice.name.contains("studio", ignoreCase = true)
      if (!voice.isBuiltIn && !isPresetLockedToDevice) {
        score += 320
      } else if (isHighQualityOrCustom) {
        score += 40
      }

      // Slight tie-breaker preferring current voice if scores are otherwise tied
      if (voice.id == fallbackVoiceId) {
        score += 10
      }

      if (score > bestScore) {
        bestScore = score
        bestVoice = voice
        matchedSpecialized = specializedHit
      }
    }

    val chosen = bestVoice ?: currentVoice ?: availableVoices.first()

    val resolvedPitch: Float
    val resolvedRate: Float
    if (preset.isBuiltIn) {
      val clampedBasePitch = clampPresetPitch(preset.pitch, allowChildRange = isChildPreset)
      val clampedBaseRate = clampPresetRate(preset.rate)
      if (matchedSpecialized) {
        // Real specialized voice matched: keep pitch/rate very gentle to preserve natural voice timbre
        resolvedPitch =
          clampPresetPitch(1.0f + (clampedBasePitch - 1.0f) * 0.45f, allowChildRange = isChildPreset)
        resolvedRate = clampPresetRate(1.0f + (clampedBaseRate - 1.0f) * 0.65f)
      } else {
        resolvedPitch = clampedBasePitch
        resolvedRate = clampedBaseRate
      }
    } else {
      resolvedPitch = clampPitch(preset.pitch)
      resolvedRate = clampRate(preset.rate)
    }

    return ResolvedPresetVoice(
      voiceProfileId = chosen.id,
      pitch = resolvedPitch,
      rate = resolvedRate,
      matchedSpecializedVoice = matchedSpecialized,
    )
  }

  /**
   * Convenience wrapper returning only the matched [VoiceProfile.id].
   */
  fun resolveBestVoiceForPreset(
    preset: VoicePreset,
    availableVoices: List<VoiceProfile>,
    fallbackVoiceId: String,
  ): String = resolveVoiceAndParamsForPreset(preset, availableVoices, fallbackVoiceId).voiceProfileId

  fun dedicatedVoiceProfileId(presetId: String): String = "preset_api_$presetId"

  fun buildDedicatedVoiceProfile(preset: VoicePreset): VoiceProfile? {
    val rawCfg = preset.dedicatedApiConfig ?: return null
    if (rawCfg.baseUrl.isBlank()) return null
    val cfg = sanitize(rawCfg)
    val resolvedVoiceId =
      if (cfg.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
        preset.preferredRemoteVoiceId?.trim()?.takeIf { it.isNotEmpty() }
      } else {
        preset.preferredRemoteVoiceId?.trim()?.takeIf { it.isNotEmpty() }
          ?: preset.preferredModelName?.trim()?.takeIf { it.isNotEmpty() }
          ?: cfg.defaultModel.trim().takeIf { it.isNotEmpty() }
      }
    val resolvedModelId =
      preset.preferredModelName?.trim()?.takeIf { it.isNotEmpty() }
        ?: cfg.defaultModel.trim().takeIf { it.isNotEmpty() }
    val language =
      preset.preferredLanguageCode?.trim()?.takeIf { it.isNotEmpty() }
        ?: cfg.defaultLanguageCode.trim().takeIf { it.isNotEmpty() }
        ?: TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT
    return VoiceProfile(
      id = dedicatedVoiceProfileId(preset.id),
      name = "${preset.name} • ${cfg.name}",
      languageCode = language,
      providerId = cfg.id,
      remoteVoiceId = resolvedVoiceId,
      pitch = clampPitch(preset.pitch),
      rate = clampRate(preset.rate),
      isBuiltIn = false,
      modelId = resolvedModelId,
      stability = preset.stability.coerceIn(0f, 1f),
      similarityBoost = preset.similarityBoost.coerceIn(0f, 1f),
      style = preset.style.coerceIn(0f, 1f),
      useSpeakerBoost = preset.useSpeakerBoost,
    )
  }

  /**
   * Applies locked character-level overrides (remote Voice ID, Model ID, Bangla `bn` language,
   * and ElevenLabs voice settings) onto a resolved provider or device [VoiceProfile].
   */
  fun applyPresetOverridesToVoice(
    preset: VoicePreset,
    baseVoice: VoiceProfile,
    providerConfig: ApiProviderConfig? = null,
  ): VoiceProfile {
    if (baseVoice.isBuiltIn) {
      val lang = preset.preferredLanguageCode?.trim()?.takeIf { it.isNotEmpty() } ?: baseVoice.languageCode
      return baseVoice.copy(
        languageCode = lang,
        pitch = clampPitch(preset.pitch),
        rate = clampRate(preset.rate),
      )
    }
    val isElevenContext =
      providerConfig?.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE ||
        TtsEngineConstants.isElevenLabsUrl(providerConfig?.baseUrl) ||
        baseVoice.modelId?.startsWith("eleven_", ignoreCase = true) == true
    val presetModelCandidate =
      preset.preferredModelName?.trim()?.takeIf { candidate ->
        candidate.isNotEmpty() && (!isElevenContext || !TtsEngineConstants.isOpenAiPlaceholderModel(candidate))
      }
    val resolvedVoiceId =
      preset.preferredRemoteVoiceId?.trim()?.takeIf { it.isNotEmpty() }
        ?: baseVoice.remoteVoiceId
    val resolvedModelId =
      presetModelCandidate
        ?: baseVoice.modelId?.takeIf { !isElevenContext || !TtsEngineConstants.isOpenAiPlaceholderModel(it) }
        ?: providerConfig?.defaultModel?.trim()?.takeIf {
          it.isNotEmpty() && (!isElevenContext || !TtsEngineConstants.isOpenAiPlaceholderModel(it))
        }
        ?: if (isElevenContext) TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL else null
    val resolvedLang =
      preset.preferredLanguageCode?.trim()?.takeIf { it.isNotEmpty() }
        ?: providerConfig?.defaultLanguageCode?.trim()?.takeIf { it.isNotEmpty() }
        ?: baseVoice.languageCode
    return baseVoice.copy(
      remoteVoiceId = resolvedVoiceId,
      modelId = resolvedModelId,
      languageCode = resolvedLang,
      pitch = clampPitch(preset.pitch),
      rate = clampRate(preset.rate),
      stability = preset.stability.coerceIn(0f, 1f),
      similarityBoost = preset.similarityBoost.coerceIn(0f, 1f),
      style = preset.style.coerceIn(0f, 1f),
      useSpeakerBoost = preset.useSpeakerBoost,
    )
  }

  fun mergeVoicesWithPresetDedicatedProfiles(
    baseVoices: List<VoiceProfile>,
    presets: List<VoicePreset>,
  ): List<VoiceProfile> {
    val filteredBase = baseVoices.filterNot { it.id.startsWith("preset_api_") }
    val dedicated = presets.mapNotNull(::buildDedicatedVoiceProfile)
    if (dedicated.isEmpty()) return filteredBase
    return filteredBase + dedicated
  }

  /**
   * Selects a built-in fallback voice prioritizing Bangla (`bn-BD` / `bn`) by default,
   * or English first only when explicitly requested via [preferredLanguage].
   */
  fun resolveBanglaOrBestFallbackVoice(
    availableVoices: List<VoiceProfile>,
    preferredLanguage: String? = null,
  ): VoiceProfile {
    val builtInCandidates = availableVoices.filter { it.isBuiltIn }.ifEmpty { builtInPresetVoices }
    val cleanPref = preferredLanguage?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (cleanPref.startsWith("en")) {
      return builtInCandidates.firstOrNull {
        it.languageCode.equals(TtsEngineConstants.DEFAULT_LANGUAGE_EN, ignoreCase = true)
      }
        ?: builtInCandidates.firstOrNull { it.languageCode.startsWith("en", ignoreCase = true) }
        ?: builtInCandidates.firstOrNull { it.languageCode.startsWith("bn", ignoreCase = true) }
        ?: builtInCandidates.first()
    }
    return builtInCandidates.firstOrNull {
      it.languageCode.equals(TtsEngineConstants.DEFAULT_LANGUAGE_BN_BD, ignoreCase = true)
    }
      ?: builtInCandidates.firstOrNull { it.languageCode.startsWith("bn", ignoreCase = true) }
      ?: defaultBengaliVoice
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

  fun sanitize(config: ApiProviderConfig): ApiProviderConfig {
    val isEleven =
      config.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE ||
        TtsEngineConstants.isElevenLabsUrl(config.baseUrl)
    val effectiveTemplate =
      if (isEleven) RequestTemplateType.ELEVENLABS_COMPATIBLE else config.requestTemplateType
    val normalizedBase =
      TtsEngineConstants.normalizeBaseUrlForTemplate(
        rawBaseUrl = config.baseUrl,
        isElevenLabs = isEleven,
      )
    val normalizedEndpoint =
      if (isEleven) {
        TtsEngineConstants.normalizeElevenLabsEndpointPath(config.endpointPath)
      } else {
        config.endpointPath.trim().let { path ->
          if (path.isEmpty() || path.startsWith("/")) path else "/$path"
        }
      }
    val rawHeader = config.authHeaderName.trim()
    val effectiveAuthHeader =
      if (isEleven && (rawHeader.isEmpty() || rawHeader.equals("Authorization", ignoreCase = true))) {
        "xi-api-key"
      } else {
        rawHeader
      }
    val effectiveAuthPrefix =
      if (isEleven && (rawHeader.isEmpty() || rawHeader.equals("Authorization", ignoreCase = true))) {
        ""
      } else {
        config.authPrefix.trim()
      }
    val effectiveModel =
      if (isEleven && (config.defaultModel.isBlank() || TtsEngineConstants.isOpenAiPlaceholderModel(config.defaultModel))) {
        TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
      } else {
        config.defaultModel.trim()
      }
    return config.copy(
      name = config.name.trim().ifEmpty { if (isEleven) "ElevenLabs" else "Custom API" },
      baseUrl = normalizedBase,
      endpointPath = normalizedEndpoint,
      authHeaderName = effectiveAuthHeader,
      authPrefix = effectiveAuthPrefix,
      defaultModel = effectiveModel,
      requestTemplateType = effectiveTemplate,
      priority = config.priority.coerceAtLeast(1),
      timeoutMs = config.timeoutMs.coerceIn(2_000L, 60_000L),
      defaultLanguageCode = config.defaultLanguageCode.trim(),
      stability = config.stability.coerceIn(0f, 1f),
      similarityBoost = config.similarityBoost.coerceIn(0f, 1f),
      style = config.style.coerceIn(0f, 1f),
    )
  }

  private val CAMEL_CASE_REGEX = Regex("([a-z0-9])([A-Z])")
  private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9]+")
}
