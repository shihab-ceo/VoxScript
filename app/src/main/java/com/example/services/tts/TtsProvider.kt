package com.example.services.tts

import com.example.models.VoiceProfile
import java.io.File

/**
 * Common abstraction for all TTS engines (built-in free OS TTS and user-configured HTTP APIs).
 * Implementations must never block the UI thread and must release resources in [dispose].
 */
interface TtsProvider {
  val providerId: String
  val displayName: String

  /**
   * Synthesizes [text] using [voiceProfile], applying clamped [pitch] and [rate].
   * When [outputFile] is provided, writes audio bytes to [outputFile] when supported and returns
   * [TtsSynthesisResult.AudioFile]. When [outputFile] is null (or file synthesis is unsupported
   * on a device TTS engine), speaks directly if possible and returns [TtsSynthesisResult.SpokenDirectly].
   */
  suspend fun synthesizeToAudioOrSpeak(
    text: String,
    voiceProfile: VoiceProfile,
    pitch: Float = voiceProfile.pitch,
    rate: Float = voiceProfile.rate,
    outputFile: File? = null,
  ): TtsSynthesisResult

  /** Returns available voices exposed by this provider. */
  suspend fun getAvailableVoices(): List<VoiceProfile>

  /** Tests engine readiness or remote API reachability and authentication. */
  suspend fun testConnection(): ProviderTestResult

  /** Stops any active playback or cancels in-flight synthesis requests immediately. */
  fun stop()

  /** Releases underlying native engine or HTTP call resources. */
  fun dispose()
}
