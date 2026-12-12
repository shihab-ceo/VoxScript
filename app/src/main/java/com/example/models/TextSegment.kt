package com.example.models

import androidx.compose.runtime.Immutable
import com.squareup.moshi.JsonClass

/** Lifecycle state for a single parsed speech segment during synthesis and playback. */
enum class SegmentStatus {
  PENDING,
  GENERATING,
  READY,
  PLAYING,
  COMPLETED,
  ERROR,
}

/**
 * Immutable script segment produced by parsing raw text into speaker-assigned chunks.
 * Supports per-segment pitch/rate overrides and post-segment silence intervals.
 */
@Immutable
@JsonClass(generateAdapter = true)
data class TextSegment(
  val id: String,
  val index: Int,
  val speakerLabel: String,
  val text: String,
  val voiceProfileId: String,
  val pauseAfterMs: Int = DEFAULT_PAUSE_MS,
  val status: SegmentStatus = SegmentStatus.PENDING,
  val cachedAudioPath: String? = null,
  val errorMessage: String? = null,
  val pitchOverride: Float? = null,
  val rateOverride: Float? = null,
  val appliedPresetId: String? = null,
  val appliedPresetName: String? = null,
  val appliedPresetIsCustom: Boolean = false,
  val fallbackStatusMessage: String? = null,
) {
  companion object {
    const val DEFAULT_PAUSE_MS = 350
  }
}
