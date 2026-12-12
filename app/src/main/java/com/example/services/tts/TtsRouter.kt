package com.example.services.tts

import com.example.models.ApiProviderConfig
import com.example.models.VoiceProfile
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import okhttp3.OkHttpClient

/**
 * Priority-ordered TTS router and fallback manager.
 * Respects provider `enabled` flags and `priority` ordering (lower priority number first),
 * falling back cleanly across enabled custom HTTP providers and finally to built-in free device TTS
 * if a provider fails, times out, or rate-limits.
 */
class TtsRouter(
  private val builtInProvider: TtsProvider,
  private val httpClient: OkHttpClient = CustomHttpTtsProvider.defaultHttpClient,
  private val customProviderFactory: (ApiProviderConfig) -> TtsProvider = { config ->
    CustomHttpTtsProvider(config = config, sharedClient = httpClient)
  },
) {

  private val customProviders = ConcurrentHashMap<String, Pair<ApiProviderConfig, TtsProvider>>()

  /**
   * Synthesizes [text] with [voiceProfile] and optional fallback across enabled [providerConfigs].
   * When [dedicatedProviderConfig] is supplied (e.g., from a Character Preset), routing targets that
   * endpoint directly first and falls back cleanly to [fallbackDeviceVoice] (or built-in OS TTS)
   * if unreachable.
   */
  suspend fun synthesizeWithFallback(
    text: String,
    voiceProfile: VoiceProfile,
    providerConfigs: List<ApiProviderConfig> = emptyList(),
    pitch: Float = voiceProfile.pitch,
    rate: Float = voiceProfile.rate,
    outputFile: File? = null,
    allowFallbackToDevice: Boolean = true,
    fallbackDeviceVoice: VoiceProfile? = null,
    dedicatedProviderConfig: ApiProviderConfig? = null,
  ): RoutedSynthesisOutcome {
    val activeDedicated =
      dedicatedProviderConfig
        ?.takeIf { it.baseUrl.isNotBlank() }
        ?.copy(enabled = true)

    val orderedEnabledConfigs =
      providerConfigs
        .filter { it.enabled }
        .sortedBy { it.priority }

    val candidateChain =
      buildCandidateChain(
        voiceProfile = voiceProfile,
        orderedEnabledConfigs = orderedEnabledConfigs,
        allowFallbackToDevice = allowFallbackToDevice,
        dedicatedConfig = activeDedicated,
      )
    val attempted = ArrayList<String>(candidateChain.size)
    var firstFailure: TtsSynthesisResult.Failure? = null

    for ((index, provider) in candidateChain.withIndex()) {
      attempted.add(provider.providerId)

      val targetProfile =
        when {
          provider.providerId == builtInProvider.providerId && index > 0 && fallbackDeviceVoice != null ->
            fallbackDeviceVoice.copy(pitch = pitch, rate = rate)
          provider.providerId == voiceProfile.providerId -> voiceProfile
          else -> {
            val fallbackConfig = orderedEnabledConfigs.firstOrNull { it.id == provider.providerId }
            val isBuiltInFallback = provider.providerId == builtInProvider.providerId
            voiceProfile.copy(
              providerId = provider.providerId,
              remoteVoiceId =
                if (isBuiltInFallback) {
                  null
                } else {
                  fallbackConfig?.defaultModel?.takeIf { it.isNotBlank() }
                },
              modelId =
                if (isBuiltInFallback) {
                  null
                } else {
                  fallbackConfig?.defaultModel?.takeIf { it.isNotBlank() }
                },
              isBuiltIn = isBuiltInFallback,
            )
          }
        }

      val result =
        provider.synthesizeToAudioOrSpeak(
          text = text,
          voiceProfile = targetProfile,
          pitch = pitch,
          rate = rate,
          outputFile = outputFile,
        )

      when (result) {
        is TtsSynthesisResult.AudioFile,
        is TtsSynthesisResult.SpokenDirectly -> {
          return RoutedSynthesisOutcome(
            result = result,
            attemptedProviders = attempted,
            usedFallback = index > 0,
            fallbackReason = firstFailure?.message,
          )
        }
        is TtsSynthesisResult.Failure -> {
          if (result.errorType == TtsErrorType.CANCELLED) {
            return RoutedSynthesisOutcome(
              result = result,
              attemptedProviders = attempted,
              usedFallback = index > 0,
              fallbackReason = firstFailure?.message,
            )
          }
          if (firstFailure == null) {
            firstFailure = result
          }
        }
      }
    }

    val terminalFailure =
      firstFailure
        ?: TtsSynthesisResult.Failure(
          errorType = TtsErrorType.ENGINE_UNAVAILABLE,
          message = "No enabled TTS provider could synthesize this segment.",
          retryable = false,
        )

    return RoutedSynthesisOutcome(
      result = terminalFailure,
      attemptedProviders = attempted,
      usedFallback = attempted.size > 1,
      fallbackReason = terminalFailure.message,
    )
  }

  /** Collects voices from the built-in free OS TTS plus all enabled custom HTTP providers. */
  suspend fun getAllAvailableVoices(providerConfigs: List<ApiProviderConfig>): List<VoiceProfile> {
    val allVoices = mutableListOf<VoiceProfile>()
    allVoices.addAll(builtInProvider.getAvailableVoices())

    val enabledOrdered = providerConfigs.filter { it.enabled }.sortedBy { it.priority }
    for (config in enabledOrdered) {
      val provider = getOrCreateCustomProvider(config)
      val remoteVoices = runCatching { provider.getAvailableVoices() }.getOrDefault(emptyList())
      allVoices.addAll(remoteVoices)
    }
    return allVoices
  }

  suspend fun testBuiltInProvider(): ProviderTestResult = builtInProvider.testConnection()

  suspend fun testCustomProvider(config: ApiProviderConfig): ProviderTestResult =
    getOrCreateCustomProvider(config).testConnection()

  fun stopAll() {
    builtInProvider.stop()
    customProviders.values.forEach { (_, provider) -> provider.stop() }
  }

  fun dispose() {
    builtInProvider.dispose()
    customProviders.values.forEach { (_, provider) -> provider.dispose() }
    customProviders.clear()
  }

  private fun buildCandidateChain(
    voiceProfile: VoiceProfile,
    orderedEnabledConfigs: List<ApiProviderConfig>,
    allowFallbackToDevice: Boolean,
    dedicatedConfig: ApiProviderConfig? = null,
  ): List<TtsProvider> {
    if (dedicatedConfig != null) {
      val chain = ArrayList<TtsProvider>(2)
      chain.add(getOrCreateCustomProvider(dedicatedConfig))
      if (allowFallbackToDevice) {
        chain.add(builtInProvider)
      }
      return chain
    }

    if (voiceProfile.providerId == builtInProvider.providerId) {
      return listOf(builtInProvider)
    }

    val chain = ArrayList<TtsProvider>(orderedEnabledConfigs.size + 1)
    val preferredConfig = orderedEnabledConfigs.firstOrNull { it.id == voiceProfile.providerId }
    if (preferredConfig != null) {
      chain.add(getOrCreateCustomProvider(preferredConfig))
    }

    for (config in orderedEnabledConfigs) {
      if (config.id != voiceProfile.providerId) {
        chain.add(getOrCreateCustomProvider(config))
      }
    }

    if (allowFallbackToDevice) {
      chain.add(builtInProvider)
    }
    return chain
  }

  private fun getOrCreateCustomProvider(config: ApiProviderConfig): TtsProvider {
    val existing = customProviders[config.id]
    if (existing != null && existing.first == config) {
      return existing.second
    }
    existing?.second?.dispose()
    val created = customProviderFactory(config)
    customProviders[config.id] = config to created
    return created
  }
}
