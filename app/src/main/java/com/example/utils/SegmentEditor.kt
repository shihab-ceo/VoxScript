package com.example.utils

import com.example.models.SegmentStatus
import com.example.models.TextSegment
import com.example.models.VoiceProfile

/**
 * Immutable manipulation helpers for [TextSegment] lists:
 * re-indexing, single-segment updates, merging, splitting, and reordering
 * while preserving cached audio paths whenever synthesis parameters are unchanged.
 */
object SegmentEditor {

  /**
   * Re-assigns sequential indices `0..N-1` while preserving segment IDs,
   * cached audio paths, statuses, and parameters.
   */
  fun reindexSegments(segments: List<TextSegment>): List<TextSegment> {
    if (segments.isEmpty()) return emptyList()
    return segments.mapIndexed { index, segment ->
      if (segment.index == index) segment else segment.copy(index = index)
    }
  }

  /**
   * Computes a normalized synthesis parameter signature for [segment].
   * Used to determine whether an edit requires cache invalidation.
   */
  fun segmentParameterSignature(
    segment: TextSegment,
    voiceProfile: VoiceProfile? = null,
  ): String {
    val normalizedText = ScriptParser.normalizeText(segment.text)
    val effectivePitch = segment.pitchOverride ?: voiceProfile?.pitch ?: VoiceProfile.DEFAULT_PITCH
    val effectiveRate = segment.rateOverride ?: voiceProfile?.rate ?: VoiceProfile.DEFAULT_RATE
    val providerPart =
      voiceProfile?.let {
        "${it.providerId}|${it.languageCode}|${it.remoteVoiceId.orEmpty()}|${it.modelId.orEmpty()}|${it.stability}|${it.similarityBoost}|${it.style}|${it.useSpeakerBoost}"
      }.orEmpty()
    val presetPart = segment.appliedPresetId.orEmpty()
    return "$normalizedText|${segment.voiceProfileId}|$providerPart|$presetPart|$effectivePitch|$effectiveRate"
  }

  /**
   * Updates a single segment matching [segmentId].
   * Preserves `cachedAudioPath` and `status` when synthesis-affecting fields
   * (`text`, `voiceProfileId`, `pitchOverride`, `rateOverride`) are unchanged
   * (for example, when changing only `pauseAfterMs` or `speakerLabel`).
   */
  fun updateSegment(
    segments: List<TextSegment>,
    segmentId: String,
    text: String? = null,
    speakerLabel: String? = null,
    voiceProfileId: String? = null,
    pauseAfterMs: Int? = null,
    pitchOverride: Float? = null,
    clearPitchOverride: Boolean = false,
    rateOverride: Float? = null,
    clearRateOverride: Boolean = false,
    appliedPresetId: String? = null,
    appliedPresetName: String? = null,
    appliedPresetIsCustom: Boolean? = null,
    clearAppliedPreset: Boolean = false,
    statusOverride: SegmentStatus? = null,
  ): List<TextSegment> {
    val targetIndex = segments.indexOfFirst { it.id == segmentId }
    if (targetIndex == -1) return segments

    val current = segments[targetIndex]
    val nextText =
      if (text != null) ScriptParser.normalizeText(text) else current.text
    val nextSpeaker = speakerLabel?.trim() ?: current.speakerLabel
    val nextVoiceId =
      voiceProfileId?.trim()?.takeIf { it.isNotEmpty() } ?: current.voiceProfileId
    val nextPause =
      if (pauseAfterMs != null) ModelDefaults.clampPauseMs(pauseAfterMs) else current.pauseAfterMs
    val nextPitch =
      when {
        clearPitchOverride -> null
        pitchOverride != null -> ModelDefaults.clampPitch(pitchOverride)
        else -> current.pitchOverride
      }
    val nextRate =
      when {
        clearRateOverride -> null
        rateOverride != null -> ModelDefaults.clampRate(rateOverride)
        else -> current.rateOverride
      }
    val nextPresetId =
      when {
        clearAppliedPreset -> null
        appliedPresetId != null -> appliedPresetId
        else -> current.appliedPresetId
      }
    val nextPresetName =
      when {
        clearAppliedPreset -> null
        appliedPresetName != null -> appliedPresetName
        else -> current.appliedPresetName
      }
    val nextPresetIsCustom =
      when {
        clearAppliedPreset -> false
        appliedPresetIsCustom != null -> appliedPresetIsCustom
        else -> current.appliedPresetIsCustom
      }

    val synthesisChanged =
      ScriptParser.normalizeText(current.text) != nextText ||
        current.voiceProfileId != nextVoiceId ||
        current.pitchOverride != nextPitch ||
        current.rateOverride != nextRate

    val updated =
      if (synthesisChanged) {
        current.copy(
          text = nextText,
          speakerLabel = nextSpeaker,
          voiceProfileId = nextVoiceId,
          pauseAfterMs = nextPause,
          pitchOverride = nextPitch,
          rateOverride = nextRate,
          appliedPresetId = nextPresetId,
          appliedPresetName = nextPresetName,
          appliedPresetIsCustom = nextPresetIsCustom,
          status = statusOverride ?: SegmentStatus.PENDING,
          cachedAudioPath = null,
          errorMessage = null,
          fallbackStatusMessage = null,
        )
      } else {
        current.copy(
          speakerLabel = nextSpeaker,
          pauseAfterMs = nextPause,
          appliedPresetId = nextPresetId,
          appliedPresetName = nextPresetName,
          appliedPresetIsCustom = nextPresetIsCustom,
          status = statusOverride ?: current.status,
        )
      }

    if (updated == current) return segments
    return segments.toMutableList().apply { set(targetIndex, updated) }
  }

  /**
   * Merges the segment at [firstIndex] with [firstIndex + 1] into a single segment.
   * Invalidates cache for the merged segment while preserving cache paths on all other segments.
   */
  fun mergeWithNext(
    segments: List<TextSegment>,
    firstIndex: Int,
  ): List<TextSegment> {
    if (firstIndex < 0 || firstIndex + 1 >= segments.size) return segments

    val first = segments[firstIndex]
    val second = segments[firstIndex + 1]
    val combinedText = ScriptParser.normalizeText("${first.text} ${second.text}")
    val merged =
      first.copy(
        speakerLabel = first.speakerLabel.ifBlank { second.speakerLabel },
        text = combinedText,
        pauseAfterMs = second.pauseAfterMs,
        status = SegmentStatus.PENDING,
        cachedAudioPath = null,
        errorMessage = null,
      )

    val result = ArrayList<TextSegment>(segments.size - 1)
    for (i in segments.indices) {
      when {
        i == firstIndex -> result.add(merged)
        i == firstIndex + 1 -> Unit
        else -> result.add(segments[i])
      }
    }
    return reindexSegments(result)
  }

  /**
   * Splits the segment at [index] into two segments at [splitAtCharIndex], or automatically
   * at a natural sentence/word midpoint when [splitAtCharIndex] is `null`.
   * Returns [segments] unchanged if the text cannot be cleanly split into two non-empty parts.
   */
  fun splitSegment(
    segments: List<TextSegment>,
    index: Int,
    splitAtCharIndex: Int? = null,
  ): List<TextSegment> {
    if (index !in segments.indices) return segments
    val target = segments[index]
    val text = target.text.trim()
    if (text.length < 2) return segments

    val splitPoint = resolveSplitIndex(text, splitAtCharIndex) ?: return segments
    val leftText = ScriptParser.normalizeText(text.substring(0, splitPoint))
    val rightText = ScriptParser.normalizeText(text.substring(splitPoint))
    if (leftText.isEmpty() || rightText.isEmpty()) return segments

    val firstPart =
      target.copy(
        text = leftText,
        status = SegmentStatus.PENDING,
        cachedAudioPath = null,
        errorMessage = null,
      )
    val secondPart =
      target.copy(
        id = ScriptParser.nextSegmentId(index + 1),
        text = rightText,
        status = SegmentStatus.PENDING,
        cachedAudioPath = null,
        errorMessage = null,
      )

    val result = ArrayList<TextSegment>(segments.size + 1)
    for (i in segments.indices) {
      if (i == index) {
        result.add(firstPart)
        result.add(secondPart)
      } else {
        result.add(segments[i])
      }
    }
    return reindexSegments(result)
  }

  /**
   * Removes the segment at [index] and re-indexes remaining segments without invalidating
   * their cached audio paths.
   */
  fun removeSegment(segments: List<TextSegment>, index: Int): List<TextSegment> {
    if (index !in segments.indices) return segments
    val result = segments.filterIndexed { i, _ -> i != index }
    return reindexSegments(result)
  }

  private fun resolveSplitIndex(text: String, requestedIndex: Int?): Int? {
    if (requestedIndex != null) {
      val clamped = requestedIndex.coerceIn(1, text.length - 1)
      return clamped
    }

    val mid = text.length / 2
    val sentenceDelimiters = charArrayOf('.', '!', '?', '।', ';', '\n')

    // Search outward from midpoint for punctuation followed by whitespace
    for (offset in 0..mid) {
      val right = mid + offset
      if (right in 1 until text.length - 1 && text[right - 1] in sentenceDelimiters && text[right].isWhitespace()) {
        return right
      }
      val left = mid - offset
      if (left in 1 until text.length - 1 && text[left - 1] in sentenceDelimiters && text[left].isWhitespace()) {
        return left
      }
    }

    // Fall back to nearest whitespace around midpoint
    for (offset in 0..mid) {
      val right = mid + offset
      if (right in 1 until text.length - 1 && text[right].isWhitespace()) {
        return right
      }
      val left = mid - offset
      if (left in 1 until text.length - 1 && text[left].isWhitespace()) {
        return left
      }
    }

    return mid.takeIf { it in 1 until text.length }
  }
}
