package com.example.services.tts

import androidx.compose.runtime.Immutable

/** Categorized failure types across built-in and custom HTTP TTS providers. */
enum class TtsErrorType {
  NETWORK,
  AUTH,
  RATE_LIMIT,
  SERVER_ERROR,
  BAD_REQUEST,
  INVALID_RESPONSE,
  ENGINE_UNAVAILABLE,
  CANCELLED,
  UNKNOWN,
}

/** Result returned by [TtsProvider.synthesizeToAudioOrSpeak]. */
sealed interface TtsSynthesisResult {
  @Immutable
  data class AudioFile(
    val filePath: String,
    val providerId: String,
    val mimeType: String,
  ) : TtsSynthesisResult

  @Immutable
  data class SpokenDirectly(
    val providerId: String,
  ) : TtsSynthesisResult

  @Immutable
  data class Failure(
    val errorType: TtsErrorType,
    val message: String,
    val httpStatusCode: Int? = null,
    val retryable: Boolean = true,
  ) : TtsSynthesisResult
}

/** Connection and voice discovery health check result for a TTS provider. */
@Immutable
data class ProviderTestResult(
  val success: Boolean,
  val providerId: String,
  val latencyMs: Long,
  val message: String,
  val errorType: TtsErrorType? = null,
  val discoveredVoicesCount: Int = 0,
)

/** Outcome returned by [TtsRouter] including fallback diagnostics. */
@Immutable
data class RoutedSynthesisOutcome(
  val result: TtsSynthesisResult,
  val attemptedProviders: List<String>,
  val usedFallback: Boolean,
  val fallbackReason: String? = null,
)
