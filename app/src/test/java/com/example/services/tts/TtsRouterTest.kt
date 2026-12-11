package com.example.services.tts

import com.example.models.ApiProviderConfig
import com.example.models.VoiceProfile
import com.example.utils.ModelDefaults
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsRouterTest {

  private class FakeTtsProvider(
    override val providerId: String,
    override val displayName: String,
    private val resultFactory: () -> TtsSynthesisResult,
    private val voices: List<VoiceProfile> = emptyList(),
  ) : TtsProvider {
    var callCount = 0

    override suspend fun synthesizeToAudioOrSpeak(
      text: String,
      voiceProfile: VoiceProfile,
      pitch: Float,
      rate: Float,
      outputFile: File?,
    ): TtsSynthesisResult {
      callCount++
      return resultFactory()
    }

    override suspend fun getAvailableVoices(): List<VoiceProfile> = voices

    override suspend fun testConnection(): ProviderTestResult =
      ProviderTestResult(success = true, providerId = providerId, latencyMs = 10L, message = "OK")

    override fun stop() = Unit

    override fun dispose() = Unit
  }

  @Test
  fun `respects enabled flag and priority order then falls back to device tts`() = runBlocking {
    val deviceProvider =
      FakeTtsProvider(
        providerId = TtsEngineConstants.BUILT_IN_PROVIDER_ID,
        displayName = "Device TTS",
        resultFactory = { TtsSynthesisResult.SpokenDirectly(TtsEngineConstants.BUILT_IN_PROVIDER_ID) },
        voices = listOf(ModelDefaults.defaultEnglishVoice),
      )

    val configDisabled =
      ApiProviderConfig(
        id = "disabled_p0",
        name = "Disabled",
        baseUrl = "https://disabled.example",
        enabled = false,
        priority = 0,
      )
    val configRateLimited =
      ApiProviderConfig(
        id = "primary_p1",
        name = "Primary",
        baseUrl = "https://primary.example",
        enabled = true,
        priority = 1,
      )
    val configBackup =
      ApiProviderConfig(
        id = "backup_p2",
        name = "Backup",
        baseUrl = "https://backup.example",
        enabled = true,
        priority = 2,
      )

    val disabledProvider =
      FakeTtsProvider("disabled_p0", "Disabled", { error("Should not be called") })
    val rateLimitedProvider =
      FakeTtsProvider(
        "primary_p1",
        "Primary",
        {
          TtsSynthesisResult.Failure(
            errorType = TtsErrorType.RATE_LIMIT,
            message = "429 Too Many Requests",
            httpStatusCode = 429,
          )
        },
      )
    val backupProvider =
      FakeTtsProvider(
        "backup_p2",
        "Backup",
        {
          TtsSynthesisResult.AudioFile(
            filePath = "/tmp/backup.mp3",
            providerId = "backup_p2",
            mimeType = "audio/mpeg",
          )
        },
      )

    val router =
      TtsRouter(
        builtInProvider = deviceProvider,
        customProviderFactory = { cfg ->
          when (cfg.id) {
            "disabled_p0" -> disabledProvider
            "primary_p1" -> rateLimitedProvider
            else -> backupProvider
          }
        },
      )

    val requestedVoice =
      VoiceProfile(
        id = "primary_p1_v1",
        name = "Primary Voice",
        languageCode = "en-US",
        providerId = "primary_p1",
        remoteVoiceId = "v1",
        isBuiltIn = false,
      )

    val outcome =
      router.synthesizeWithFallback(
        text = "Test fallback",
        voiceProfile = requestedVoice,
        providerConfigs = listOf(configBackup, configDisabled, configRateLimited),
      )

    assertEquals(0, disabledProvider.callCount)
    assertEquals(1, rateLimitedProvider.callCount)
    assertEquals(1, backupProvider.callCount)
    assertEquals(0, deviceProvider.callCount)
    assertTrue(outcome.usedFallback)
    assertEquals(listOf("primary_p1", "backup_p2"), outcome.attemptedProviders)
    assertTrue(outcome.result is TtsSynthesisResult.AudioFile)

    // When backup also fails, falls back cleanly to built-in device TTS
    val failingBackup =
      FakeTtsProvider(
        "backup_p2",
        "Backup",
        { TtsSynthesisResult.Failure(TtsErrorType.NETWORK, "Offline") },
      )
    val routerToDevice =
      TtsRouter(
        builtInProvider = deviceProvider,
        customProviderFactory = { cfg ->
          if (cfg.id == "primary_p1") rateLimitedProvider else failingBackup
        },
      )
    val deviceOutcome =
      routerToDevice.synthesizeWithFallback(
        text = "Fallback to OS",
        voiceProfile = requestedVoice,
        providerConfigs = listOf(configRateLimited, configBackup),
      )
    assertTrue(deviceOutcome.usedFallback)
    assertEquals(
      listOf("primary_p1", "backup_p2", TtsEngineConstants.BUILT_IN_PROVIDER_ID),
      deviceOutcome.attemptedProviders,
    )
    assertTrue(deviceOutcome.result is TtsSynthesisResult.SpokenDirectly)

    // Direct built-in voice skips custom providers cleanly
    val directOutcome =
      router.synthesizeWithFallback(
        text = "Built-in direct",
        voiceProfile = ModelDefaults.defaultEnglishVoice,
        providerConfigs = listOf(configRateLimited, configBackup),
      )
    assertFalse(directOutcome.usedFallback)
    assertEquals(listOf(TtsEngineConstants.BUILT_IN_PROVIDER_ID), directOutcome.attemptedProviders)
  }
}
