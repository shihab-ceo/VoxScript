package com.example.utils

import androidx.compose.runtime.Immutable
import com.example.models.TextSegment

/** Supported strategies for splitting raw script text into [TextSegment] items. */
enum class ParseMode {
  SPEAKER_TAGS,
  PARAGRAPHS,
  LINES,
}

/**
 * Output of parsing raw text into speaker-mapped segments, including metadata about
 * discovered speaker labels so the UI can show mapping status cleanly.
 */
@Immutable
data class ParsedScriptResult(
  val segments: List<TextSegment>,
  val detectedSpeakers: List<String>,
  val speakerToVoiceMap: Map<String, String>,
)
