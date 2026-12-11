package com.example.utils

import com.example.models.VoiceProfile
import java.util.Locale

/**
 * Resolves speaker labels (e.g. "Narrator", "Voice 1", "Bengali Host") to available
 * [VoiceProfile] IDs with deterministic multi-voice distribution and safe fallback.
 */
object VoiceMapper {

  private val bengaliRange = '\u0980'..'\u09FF'

  /**
   * Builds a normalized speaker -> voiceProfileId map for a list of detected speakers.
   * Respects [explicitSpeakerMap] first, then smart name/language matching, then round-robin
   * distribution across [availableVoices], always falling back to a valid voice ID.
   */
  fun buildSpeakerVoiceMap(
    speakers: List<String>,
    availableVoices: List<VoiceProfile>,
    explicitSpeakerMap: Map<String, String> = emptyMap(),
    defaultVoiceId: String? = null,
  ): Map<String, String> {
    val safeVoices = availableVoices.ifEmpty { ModelDefaults.builtInPresetVoices }
    val fallbackVoice = resolveFallbackVoice(safeVoices, defaultVoiceId)
    val normalizedExplicit =
      explicitSpeakerMap.entries.associate { (k, v) -> normalizeKey(k) to v }
    val validIds = safeVoices.map { it.id }.toSet()

    val resolved = LinkedHashMap<String, String>()
    var roundRobinCursor = 0

    for (rawSpeaker in speakers) {
      val speaker = rawSpeaker.trim()
      if (speaker.isEmpty() || resolved.containsKey(speaker)) continue
      val key = normalizeKey(speaker)

      // 1. Explicit user mapping if voice still exists
      val explicitId = normalizedExplicit[key]
      if (explicitId != null && explicitId in validIds) {
        resolved[speaker] = explicitId
        continue
      }

      // 2. Smart match by voice name, language hint, or speaker number
      val smartMatch = findSmartMatch(speaker, key, safeVoices, fallbackVoice)
      if (smartMatch != null) {
        resolved[speaker] = smartMatch.id
        continue
      }

      // 3. Deterministic distribution across available voices so multi-speaker scripts sound distinct
      if (key == "narrator" || key == "default" || key == "system") {
        resolved[speaker] = fallbackVoice.id
      } else {
        val candidate = safeVoices[roundRobinCursor % safeVoices.size]
        roundRobinCursor++
        resolved[speaker] = candidate.id
      }
    }

    return resolved
  }

  /**
   * Resolves the best voice ID for a single segment given its [speakerLabel] and [text].
   * Guarantees a non-empty valid voice ID via safe fallback.
   */
  fun resolveVoiceForSegment(
    speakerLabel: String,
    text: String,
    availableVoices: List<VoiceProfile>,
    speakerToVoiceMap: Map<String, String> = emptyMap(),
    defaultVoiceId: String? = null,
  ): String {
    val safeVoices = availableVoices.ifEmpty { ModelDefaults.builtInPresetVoices }
    val validIds = safeVoices.map { it.id }.toSet()
    val trimmedSpeaker = speakerLabel.trim()

    if (trimmedSpeaker.isNotEmpty()) {
      val mapped =
        speakerToVoiceMap[trimmedSpeaker]
          ?: speakerToVoiceMap.entries
            .firstOrNull { normalizeKey(it.key) == normalizeKey(trimmedSpeaker) }
            ?.value
      if (mapped != null && mapped in validIds) {
        return mapped
      }

      val smart = findSmartMatch(trimmedSpeaker, normalizeKey(trimmedSpeaker), safeVoices, null)
      if (smart != null) return smart.id
    }

    // If text is predominantly Bengali and no explicit speaker mapped it away, prefer a Bengali voice
    if (containsSignificantBengali(text)) {
      val bengaliVoice =
        safeVoices.firstOrNull { it.languageCode.lowercase(Locale.ROOT).startsWith("bn") }
      if (bengaliVoice != null) return bengaliVoice.id
    }

    return resolveFallbackVoice(safeVoices, defaultVoiceId).id
  }

  private fun findSmartMatch(
    rawSpeaker: String,
    normalizedKey: String,
    voices: List<VoiceProfile>,
    fallbackVoice: VoiceProfile?,
  ): VoiceProfile? {
    // Exact or substring match against VoiceProfile name
    voices
      .firstOrNull { normalizeKey(it.name) == normalizedKey }
      ?.let {
        return it
      }

    // Language hints inside speaker tag (e.g. "Bengali", "Bangla", "bn-BD", "English", "en-US")
    when {
      normalizedKey.contains("bengali") ||
        normalizedKey.contains("bangla") ||
        normalizedKey == "bn" ||
        normalizedKey.startsWith("bn-") ||
        containsSignificantBengali(rawSpeaker) -> {
        voices
          .firstOrNull { it.languageCode.lowercase(Locale.ROOT).startsWith("bn") }
          ?.let {
            return it
          }
      }
      normalizedKey.contains("english") ||
        normalizedKey == "en" ||
        normalizedKey.startsWith("en-") -> {
        voices
          .firstOrNull { it.languageCode.lowercase(Locale.ROOT).startsWith("en") }
          ?.let {
            return it
          }
      }
    }

    // Partial match against voice name tokens (only for meaningful tokens >= 3 chars)
    if (normalizedKey.length >= 3) {
      voices
        .firstOrNull {
          val voiceKey = normalizeKey(it.name)
          voiceKey.contains(normalizedKey) || normalizedKey.contains(voiceKey)
        }
        ?.let {
          return it
        }
    }

    // Numbered speaker tags like "Voice 2", "Speaker 2" -> deterministic index
    val numberMatch = Regex("(\\d+)$").find(normalizedKey)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (numberMatch != null && numberMatch >= 1 && voices.size > 1) {
      return voices[(numberMatch - 1) % voices.size]
    }

    return fallbackVoice?.takeIf { normalizedKey == "narrator" }
  }

  fun resolveFallbackVoice(
    availableVoices: List<VoiceProfile>,
    defaultVoiceId: String?,
  ): VoiceProfile {
    val safeVoices = availableVoices.ifEmpty { ModelDefaults.builtInPresetVoices }
    if (!defaultVoiceId.isNullOrBlank()) {
      safeVoices.firstOrNull { it.id == defaultVoiceId }?.let {
        return it
      }
    }
    return safeVoices.first()
  }

  fun containsSignificantBengali(text: String): Boolean {
    if (text.isEmpty()) return false
    var bengaliCount = 0
    var letterCount = 0
    for (ch in text) {
      if (ch.isLetter()) {
        letterCount++
        if (ch in bengaliRange) {
          bengaliCount++
        }
      }
    }
    return letterCount > 0 && bengaliCount * 3 >= letterCount
  }

  fun normalizeKey(value: String): String =
    value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
}
