package com.example.utils

import com.example.models.SegmentStatus
import com.example.models.TextSegment
import com.example.models.VoiceProfile
import com.example.services.audio.AudioEngineConstants
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight, allocation-conscious multi-voice script parser supporting:
 * - [ParseMode.SPEAKER_TAGS]: `[Voice 1]: ...`, `[Speaker A] - ...`, inline & multi-line tags
 * - [ParseMode.PARAGRAPHS]: Blank-line separated blocks
 * - [ParseMode.LINES]: Single non-empty lines
 *
 * Safely handles malformed brackets, empty tags, and blank lines without dropping text.
 */
object ScriptParser {

  private val idCounter = AtomicLong(0L)

  // Matches valid bracketed tags like:
  // [Voice 1]: Hello   |   [Speaker A] - Hello   |   [Narrator] — Hello   |   [Host] Hello
  // Rejects nested/unclosed brackets inside the tag name.
  private val inlineTagRegex = Regex("""\[([^\[\]\r\n]{1,64})\]\s*(?:[:\-–—]+\s*)?""")

  private val whitespaceCollapseRegex = Regex("""[ \t]+""")

  fun parse(
    rawText: String,
    mode: ParseMode = ParseMode.SPEAKER_TAGS,
    availableVoices: List<VoiceProfile> = ModelDefaults.builtInPresetVoices,
    explicitSpeakerMap: Map<String, String> = emptyMap(),
    defaultVoiceId: String? = null,
    defaultPauseMs: Int = AudioEngineConstants.DEFAULT_SILENCE_PAUSE_MS,
  ): ParsedScriptResult {
    val trimmedInput = rawText.trim()
    if (trimmedInput.isEmpty()) {
      return ParsedScriptResult(
        segments = emptyList(),
        detectedSpeakers = emptyList(),
        speakerToVoiceMap = emptyMap(),
      )
    }

    val safeVoices = availableVoices.ifEmpty { ModelDefaults.builtInPresetVoices }
    val safePause = ModelDefaults.clampPauseMs(defaultPauseMs)

    val rawChunks: List<Pair<String, String>> =
      when (mode) {
        ParseMode.SPEAKER_TAGS -> extractSpeakerTagChunks(trimmedInput)
        ParseMode.PARAGRAPHS -> extractParagraphChunks(trimmedInput)
        ParseMode.LINES -> extractLineChunks(trimmedInput)
      }

    if (rawChunks.isEmpty()) {
      return ParsedScriptResult(
        segments = emptyList(),
        detectedSpeakers = emptyList(),
        speakerToVoiceMap = emptyMap(),
      )
    }

    val detectedSpeakers = rawChunks.map { it.first }.filter { it.isNotBlank() }.distinct()
    val speakerVoiceMap =
      VoiceMapper.buildSpeakerVoiceMap(
        speakers = detectedSpeakers,
        availableVoices = safeVoices,
        explicitSpeakerMap = explicitSpeakerMap,
        defaultVoiceId = defaultVoiceId,
      )

    val segments =
      rawChunks.mapIndexed { index, (speaker, spokenText) ->
        val voiceId =
          VoiceMapper.resolveVoiceForSegment(
            speakerLabel = speaker,
            text = spokenText,
            availableVoices = safeVoices,
            speakerToVoiceMap = speakerVoiceMap,
            defaultVoiceId = defaultVoiceId,
          )
        TextSegment(
          id = nextSegmentId(index),
          index = index,
          speakerLabel = speaker,
          text = spokenText,
          voiceProfileId = voiceId,
          pauseAfterMs = safePause,
          status = SegmentStatus.PENDING,
          cachedAudioPath = null,
          errorMessage = null,
        )
      }

    return ParsedScriptResult(
      segments = segments,
      detectedSpeakers = detectedSpeakers,
      speakerToVoiceMap = speakerVoiceMap,
    )
  }

  /**
   * Parses [rawText] and preserves existing cached audio paths & READY/COMPLETED status
   * for any resulting segment whose synthesis parameters match an item in [existingSegments].
   */
  fun parsePreservingCache(
    rawText: String,
    existingSegments: List<TextSegment>,
    mode: ParseMode = ParseMode.SPEAKER_TAGS,
    availableVoices: List<VoiceProfile> = ModelDefaults.builtInPresetVoices,
    explicitSpeakerMap: Map<String, String> = emptyMap(),
    defaultVoiceId: String? = null,
    defaultPauseMs: Int = AudioEngineConstants.DEFAULT_SILENCE_PAUSE_MS,
  ): ParsedScriptResult {
    val parsed =
      parse(
        rawText = rawText,
        mode = mode,
        availableVoices = availableVoices,
        explicitSpeakerMap = explicitSpeakerMap,
        defaultVoiceId = defaultVoiceId,
        defaultPauseMs = defaultPauseMs,
      )
    if (existingSegments.isEmpty() || parsed.segments.isEmpty()) {
      return parsed
    }

    val cachedBySignature = HashMap<String, TextSegment>()
    for (existing in existingSegments) {
      if (!existing.cachedAudioPath.isNullOrBlank()) {
        val sig = SegmentEditor.segmentParameterSignature(existing)
        cachedBySignature.putIfAbsent(sig, existing)
      }
    }
    if (cachedBySignature.isEmpty()) return parsed

    val mergedSegments =
      parsed.segments.map { segment ->
        val sig = SegmentEditor.segmentParameterSignature(segment)
        val match = cachedBySignature[sig]
        if (match != null) {
          segment.copy(
            cachedAudioPath = match.cachedAudioPath,
            status = SegmentStatus.READY,
          )
        } else {
          segment
        }
      }

    return parsed.copy(segments = mergedSegments)
  }

  private fun extractSpeakerTagChunks(input: String): List<Pair<String, String>> {
    val lines = input.split(Regex("\\r?\\n"))
    val chunks = ArrayList<Pair<String, String>>()
    var currentSpeaker = ""
    val buffer = StringBuilder()

    fun flushBuffer() {
      val content = normalizeText(buffer.toString())
      buffer.setLength(0)
      if (content.isNotEmpty()) {
        chunks.add(currentSpeaker to content)
      }
    }

    for (rawLine in lines) {
      val line = rawLine.trim()
      if (line.isEmpty()) {
        // Blank line closes current utterance block while keeping speaker context clean
        flushBuffer()
        continue
      }

      val matches = inlineTagRegex.findAll(line).toList()
      if (matches.isEmpty()) {
        // Plain continuation line (or malformed bracket without closing ']')
        if (buffer.isNotEmpty()) buffer.append(' ')
        buffer.append(line)
        continue
      }

      // Check if there is spoken text before the first tag on this line
      val firstMatch = matches.first()
      if (firstMatch.range.first > 0) {
        val prefix = line.substring(0, firstMatch.range.first).trim()
        if (prefix.isNotEmpty()) {
          if (buffer.isNotEmpty()) buffer.append(' ')
          buffer.append(prefix)
        }
      }

      // Flush whatever accumulated before the first tag
      flushBuffer()

      for (i in matches.indices) {
        val match = matches[i]
        val rawTag = match.groupValues[1].trim()
        // Empty tag like `[]` or `[   ]` does not switch speaker; keep previous or blank
        if (rawTag.isNotEmpty()) {
          currentSpeaker = rawTag
        }

        val textStart = match.range.last + 1
        val textEnd = if (i + 1 < matches.size) matches[i + 1].range.first else line.length
        if (textStart < textEnd) {
          val segmentSlice = line.substring(textStart, textEnd).trim()
          if (segmentSlice.isNotEmpty()) {
            buffer.append(segmentSlice)
          }
        }

        // If another tag follows on the same line, flush this speaker's slice immediately
        if (i + 1 < matches.size) {
          flushBuffer()
        }
      }
    }

    flushBuffer()
    return chunks
  }

  private fun extractParagraphChunks(input: String): List<Pair<String, String>> {
    val paragraphs = input.split(Regex("""\r?\n\s*\r?\n+"""))
    val result = ArrayList<Pair<String, String>>(paragraphs.size)
    for (paragraph in paragraphs) {
      val normalized = normalizeText(paragraph.replace(Regex("""\r?\n"""), " "))
      if (normalized.isNotEmpty()) {
        result.add("" to normalized)
      }
    }
    return result
  }

  private fun extractLineChunks(input: String): List<Pair<String, String>> {
    val lines = input.split(Regex("""\r?\n"""))
    val result = ArrayList<Pair<String, String>>(lines.size)
    for (line in lines) {
      val normalized = normalizeText(line)
      if (normalized.isNotEmpty()) {
        result.add("" to normalized)
      }
    }
    return result
  }

  internal fun normalizeText(raw: String): String =
    raw.trim().replace(whitespaceCollapseRegex, " ")

  internal fun nextSegmentId(index: Int): String =
    "seg_${index}_${idCounter.incrementAndGet()}"
}
