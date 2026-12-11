package com.example.models

import androidx.compose.runtime.Immutable
import com.squareup.moshi.JsonClass

/** Supported HTTP payload mapping templates for user-configured external TTS APIs. */
enum class RequestTemplateType {
  OPENAI_COMPATIBLE,
  ELEVENLABS_COMPATIBLE,
  GENERIC_JSON,
  QUERY_STRING_GET,
}

/**
 * Immutable configuration for a user-supplied custom HTTP/TTS API source.
 * Ordered by [priority] (lower number = tried earlier) with graceful fallback.
 */
@Immutable
@JsonClass(generateAdapter = true)
data class ApiProviderConfig(
  val id: String,
  val name: String,
  val baseUrl: String,
  val apiKey: String = "",
  val authHeaderName: String = "Authorization",
  val authPrefix: String = "Bearer",
  val defaultModel: String = "",
  val endpointPath: String = "/v1/audio/speech",
  val requestTemplateType: RequestTemplateType = RequestTemplateType.OPENAI_COMPATIBLE,
  val enabled: Boolean = true,
  val priority: Int = 1,
  val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) {
  companion object {
    const val DEFAULT_TIMEOUT_MS = 15_000L
  }
}
