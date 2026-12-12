package com.example.services.tts

/**
 * Shared constants for the TTS service layer (built-in OS TTS and custom HTTP providers).
 * Section 3 will implement [TtsProvider], device TTS, custom HTTP routing, and fallback here.
 */
object TtsEngineConstants {
  const val BUILT_IN_PROVIDER_ID = "device_tts"
  const val BUILT_IN_PROVIDER_NAME = "Built-in Device TTS (Free)"

  const val DEFAULT_LANGUAGE_EN = "en-US"
  const val DEFAULT_LANGUAGE_BN_BD = "bn-BD"
  const val DEFAULT_LANGUAGE_BN_IN = "bn-IN"
  const val DEFAULT_LANGUAGE_BN_SHORT = "bn"

  const val ELEVENLABS_BASE_URL = "https://api.elevenlabs.io"
  const val ELEVENLABS_DEFAULT_ENDPOINT = "/v1/text-to-speech/{voice_id}"
  const val ELEVENLABS_DEFAULT_MODEL = "eleven_v4"

  val ELEVENLABS_MODEL_OPTIONS: List<String> =
    listOf(
      "eleven_v4",
      "eleven_v3",
      "eleven_multilingual_v2",
      "eleven_flash_v2_5",
      "eleven_turbo_v2_5",
    )

  /**
   * Normalizes regional or descriptive tags (e.g. `bn-BD`, `bn_IN`, `Bangla`, `en-US`) into
   * ISO-639-1 two-letter codes expected by ElevenLabs (`bn`, `en`), or returns null for auto-detect.
   */
  fun normalizeElevenLabsLanguageCode(raw: String?): String? {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty() || clean.equals("auto", ignoreCase = true)) return null
    val lower = clean.lowercase()
    if (lower == "bn" ||
      lower.startsWith("bn-") ||
      lower.startsWith("bn_") ||
      lower.contains("bangla") ||
      lower.contains("bengali") ||
      clean.contains("বাংলা")
    ) {
      return DEFAULT_LANGUAGE_BN_SHORT
    }
    if (lower.startsWith("en-") || lower.startsWith("en_") || lower == "english") {
      return "en"
    }
    val primary = lower.substringBefore('-').substringBefore('_').trim()
    return primary.takeIf { it.length in 2..3 && it.all(Char::isLetter) }
  }

  /**
   * Normalizes user-entered ElevenLabs URLs:
   * - Rewrites web domain `elevenlabs.io` / `www.elevenlabs.io` to `https://api.elevenlabs.io`
   * - Upgrades `http://api.elevenlabs.io` to `https://api.elevenlabs.io`
   * - Strips mistakenly pasted endpoint suffixes (`/v1/text-to-speech/...`, `/v1/voices`, `/v1`)
   *   when targeting the official host so endpoint construction never duplicates `/v1` or hits web routes.
   */
  fun normalizeBaseUrlForTemplate(
    rawBaseUrl: String,
    isElevenLabs: Boolean,
  ): String {
    var trimmed = rawBaseUrl.trim().trimEnd('/')
    if (trimmed.isEmpty()) return ""
    val lower = trimmed.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
      if (isElevenLabs && (lower.startsWith("elevenlabs.io") || lower.startsWith("www.elevenlabs.io") || lower.startsWith("api.elevenlabs.io"))) {
        trimmed = "https://$trimmed"
      } else {
        return trimmed
      }
    }

    val afterScheme = trimmed.substringAfter("://")
    val scheme = trimmed.substringBefore("://").lowercase()
    val authority = afterScheme.substringBefore('/')
    val hostOnly = authority.substringBefore(':').lowercase()
    val rawPath = afterScheme.substringAfter('/', missingDelimiterValue = "")

    val looksLikeElevenHost =
      hostOnly == "elevenlabs.io" ||
        hostOnly == "www.elevenlabs.io" ||
        hostOnly == "api.elevenlabs.io"

    val normalizedScheme =
      if (isElevenLabs || looksLikeElevenHost) {
        if (looksLikeElevenHost) "https" else scheme
      } else {
        scheme
      }
    val normalizedAuthority =
      if (hostOnly == "elevenlabs.io" || hostOnly == "www.elevenlabs.io") {
        "api.elevenlabs.io"
      } else {
        authority
      }

    var cleanPath = rawPath.trim('/').replace(Regex("/+"), "/")
    if (isElevenLabs || looksLikeElevenHost) {
      cleanPath =
        cleanPath
          .replace(Regex("""(?i)(?:^|/)v1/text-to-speech(?:/.*)?$"""), "")
          .replace(Regex("""(?i)(?:^|/)text-to-speech(?:/.*)?$"""), "")
          .replace(Regex("""(?i)(?:^|/)v1/voices(?:/.*)?$"""), "")
          .replace(Regex("""(?i)(?:^|/)v1/?$"""), "")
          .trim('/')
    }

    return if (cleanPath.isEmpty()) {
      "$normalizedScheme://$normalizedAuthority"
    } else {
      "$normalizedScheme://$normalizedAuthority/$cleanPath"
    }
  }

  /**
   * Ensures ElevenLabs endpoints target `/v1/text-to-speech/{voice_id}` cleanly without
   * falling back to OpenAI's `/v1/audio/speech`, omitting `/v1`, or dropping `{voice_id}`.
   */
  fun normalizeElevenLabsEndpointPath(rawEndpointPath: String?): String {
    val clean = rawEndpointPath?.trim().orEmpty()
    if (clean.isEmpty() ||
      clean == "/" ||
      clean.equals("/v1/audio/speech", ignoreCase = true) ||
      clean.equals("v1/audio/speech", ignoreCase = true)
    ) {
      return ELEVENLABS_DEFAULT_ENDPOINT
    }
    var withSlash = if (clean.startsWith("/")) clean else "/$clean"
    withSlash = withSlash.replace(Regex("/+"), "/")
    if (withSlash.equals("/text-to-speech", ignoreCase = true) ||
      withSlash.startsWith("/text-to-speech/", ignoreCase = true)
    ) {
      withSlash = "/v1$withSlash"
    }
    val noTrailing = withSlash.trimEnd('/')
    if (noTrailing.equals("/v1/text-to-speech", ignoreCase = true) ||
      noTrailing.equals("/v1/tts", ignoreCase = true)
    ) {
      return "$noTrailing/{voice_id}"
    }
    return noTrailing
  }

  fun isElevenLabsUrl(rawUrl: String?): Boolean {
    val clean = rawUrl?.trim()?.lowercase().orEmpty()
    if (clean.isEmpty()) return false
    val withoutScheme = clean.substringAfter("://", clean)
    val host = withoutScheme.substringBefore('/').substringBefore(':')
    return host == "elevenlabs.io" ||
      host == "api.elevenlabs.io" ||
      host == "www.elevenlabs.io" ||
      host.endsWith(".elevenlabs.io")
  }

  private val OPENAI_PLACEHOLDER_MODELS: Set<String> =
    setOf("alloy", "onyx", "echo", "nova", "shimmer", "fable", "tts-1", "tts-1-hd", "gpt-4o-mini-tts")

  fun isOpenAiPlaceholderModel(modelOrVoice: String?): Boolean {
    val clean = modelOrVoice?.trim()?.lowercase().orEmpty()
    return clean in OPENAI_PLACEHOLDER_MODELS
  }

  data class ElevenLabsDefaultVoice(
    val presetId: String,
    val voiceId: String,
    val displayName: String,
    val keywords: List<String>,
  )

  val ELEVENLABS_CHAR_DEFAULT_VOICES: List<ElevenLabsDefaultVoice> =
    listOf(
      ElevenLabsDefaultVoice(
        presetId = "preset_narrator",
        voiceId = "nPczCjzI2devNBz1zQrb",
        displayName = "Brian • Narrator",
        keywords = listOf("narrator", "studio", "alloy"),
      ),
      ElevenLabsDefaultVoice(
        presetId = "preset_male_deep",
        voiceId = "JBFqnCBsd6RMkjVDRZzb",
        displayName = "George • Male",
        keywords = listOf("male", "deep", "onyx"),
      ),
      ElevenLabsDefaultVoice(
        presetId = "preset_female_soft",
        voiceId = "EXAVITQu4vr4xnSDxMaL",
        displayName = "Sarah • Female",
        keywords = listOf("female", "soft", "nova"),
      ),
      ElevenLabsDefaultVoice(
        presetId = "preset_child_bright",
        voiceId = "jBpfuIE2acCO8z3wKNLl",
        displayName = "Gigi • Child",
        keywords = listOf("child", "bright", "shimmer"),
      ),
      ElevenLabsDefaultVoice(
        presetId = "preset_elder",
        voiceId = "onwK4e9ZLuTAKqWW03F9",
        displayName = "Daniel • Elder",
        keywords = listOf("elder", "dramatic", "fable"),
      ),
    )

  fun defaultElevenLabsVoiceForPreset(presetId: String): ElevenLabsDefaultVoice =
    ELEVENLABS_CHAR_DEFAULT_VOICES.firstOrNull { it.presetId == presetId }
      ?: ELEVENLABS_CHAR_DEFAULT_VOICES.first()
}
