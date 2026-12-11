package com.example.services.tts

/**
 * Shared constants for the TTS service layer (built-in OS TTS and custom HTTP providers).
 * Section 3 will implement [TtsProvider], device TTS, custom HTTP routing, and fallback here.
 */
object TtsEngineConstants {
  const val BUILT_IN_PROVIDER_ID = "device_tts"
  const val BUILT_IN_PROVIDER_NAME = "Built-in Device TTS (Free)"

  const val DEFAULT_LANGUAGE_EN = "en-US"
  const val DEFAULT_LANGUAGE_BN_BD = "bn-BD"
  const val DEFAULT_LANGUAGE_BN_IN = "bn-IN"
}
