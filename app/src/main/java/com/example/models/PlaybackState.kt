package com.example.models

import androidx.compose.runtime.Immutable
import com.squareup.moshi.JsonClass

/**
 * Immutable snapshot of the sequential TTS queue and audio playback controller state.
 */
@Immutable
@JsonClass(generateAdapter = true)
data class PlaybackState(
  val isPlaying: Boolean = false,
  val isPaused: Boolean = false,
  val isGenerating: Boolean = false,
  val currentSegmentIndex: Int = -1,
  val totalSegments: Int = 0,
  val progressMessage: String = "",
  val lastError: String? = null,
) {
  val hasActiveSession: Boolean
    get() = isPlaying || isPaused || isGenerating

  val progressFraction: Float
    get() =
      if (totalSegments <= 0 || currentSegmentIndex < 0) {
        0f
      } else {
        ((currentSegmentIndex + 1).toFloat() / totalSegments.toFloat()).coerceIn(0f, 1f)
      }
}
