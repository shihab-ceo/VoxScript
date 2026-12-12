package com.example.models

import androidx.compose.runtime.Immutable
import com.squareup.moshi.JsonClass

/**
 * Reusable voice character preset combining vocal timbre (pitch), delivery speed (rate),
 * and an optional preferred/matched voice profile.
 */
@Immutable
@JsonClass(generateAdapter = true)
data class VoicePreset(
  val id: String,
  val name: String,
  val subtitle: String = "",
  val pitch: Float = VoiceProfile.DEFAULT_PITCH,
  val rate: Float = VoiceProfile.DEFAULT_RATE,
  val pauseMs: Int? = null,
  val preferredVoiceProfileId: String? = null,
  val preferredModelName: String? = null,
  val preferredProviderId: String? = null,
  val preferredLanguageCode: String? = null,
  val voiceMatchKeywords: List<String> = emptyList(),
  val isBuiltIn: Boolean = false,
  val dedicatedApiConfig: ApiProviderConfig? = null,
  val lockVoiceAndApi: Boolean = true,
  val preferredRemoteVoiceId: String? = null,
  val stability: Float = VoiceProfile.DEFAULT_STABILITY,
  val similarityBoost: Float = VoiceProfile.DEFAULT_SIMILARITY_BOOST,
  val style: Float = VoiceProfile.DEFAULT_STYLE,
  val useSpeakerBoost: Boolean = VoiceProfile.DEFAULT_SPEAKER_BOOST,
  val fallbackToDeviceOnError: Boolean = true,
)
