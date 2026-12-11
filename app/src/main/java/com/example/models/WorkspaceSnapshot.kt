package com.example.models

import androidx.compose.runtime.Immutable
import com.squareup.moshi.JsonClass

/**
 * Serializable snapshot of the user's active editor workspace for automatic local persistence
 * across app restarts.
 */
@Immutable
@JsonClass(generateAdapter = true)
data class WorkspaceSnapshot(
  val rawScriptText: String = "",
  val parseModeName: String = "SPEAKER_TAGS",
  val segments: List<TextSegment> = emptyList(),
  val speakerToVoiceMap: Map<String, String> = emptyMap(),
  val selectedPresetId: String? = null,
  val selectedSegmentId: String? = null,
)
