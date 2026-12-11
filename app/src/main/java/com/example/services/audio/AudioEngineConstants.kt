package com.example.services.audio

/**
 * Shared constants for local audio caching and low-resource sequential queue playback.
 * Section 4 will implement cache management, sequential playback queue, and export hooks here.
 */
object AudioEngineConstants {
  const val AUDIO_CACHE_DIR_NAME = "tts_audio_cache"
  const val MAX_CONCURRENT_SYNTHESIS = 1
  const val DEFAULT_SILENCE_PAUSE_MS = 350
  const val MIN_SILENCE_PAUSE_MS = 0
  const val MAX_SILENCE_PAUSE_MS = 5_000
}
