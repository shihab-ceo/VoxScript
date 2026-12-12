package com.example.models

import androidx.compose.runtime.Immutable
import com.squareup.moshi.JsonClass

/**
 * Immutable voice configuration representing either a free built-in device/OS voice
 * or a voice exposed by a user-configured custom HTTP/TTS API provider.
 */
@Immutable
@JsonClass(generateAdapter = true)
data class VoiceProfile(
  val id: String,
  val name: String,
  val languageCode: String,
  val providerId: String,
  val remoteVoiceId: String? = null,
  val pitch: Float = DEFAULT_PITCH,
  val rate: Float = DEFAULT_RATE,
  val isBuiltIn: Boolean = true,
  val modelId: String? = null,
  val stability: Float = DEFAULT_STABILITY,
  val similarityBoost: Float = DEFAULT_SIMILARITY_BOOST,
  val style: Float = DEFAULT_STYLE,
  val useSpeakerBoost: Boolean = DEFAULT_SPEAKER_BOOST,
) {
  companion object {
    const val DEFAULT_PITCH = 1.0f
    const val DEFAULT_RATE = 1.0f
    const val MIN_PITCH = 0.5f
    const val MAX_PITCH = 2.0f
    const val MIN_RATE = 0.5f
    const val MAX_RATE = 2.0f

    const val DEFAULT_STABILITY = 0.50f
    const val DEFAULT_SIMILARITY_BOOST = 0.75f
    const val DEFAULT_STYLE = 0.00f
    const val DEFAULT_SPEAKER_BOOST = true
  }
}
