package com.example.models

/**
 * Defines how raw input script text is segmented into [TextSegment] entries.
 */
enum class ParseMode {
  /** Splits by inline speaker tags such as `[Voice 1]: ...` or `[Narrator] - ...`. */
  SPEAKER_TAGS,

  /** Splits on blank lines into paragraph segments. */
  PARAGRAPHS,

  /** Splits on each non-empty line. */
  LINES,
}
