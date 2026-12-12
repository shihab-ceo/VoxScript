package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.models.ApiProviderConfig
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.services.audio.CacheStats
import com.example.services.audio.SequentialPlaybackController
import com.example.services.tts.ProviderConfigRepository
import com.example.services.tts.ProviderTestResult
import com.example.services.tts.TtsRouter
import com.example.services.tts.VoicePresetRepository
import com.example.utils.ModelDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel for the API & Voice Sources Manager screen.
 * Manages built-in free device TTS inspection, custom HTTP/TTS API CRUD,
 * priority reordering, connection & voice testing, voice-to-preset assignment,
 * and local audio cache clearing.
 */
class ApiSourcesViewModel(
  private val repository: ProviderConfigRepository,
  private val ttsRouter: TtsRouter,
  private val playbackController: SequentialPlaybackController,
  private val voicePresetRepository: VoicePresetRepository? = null,
) : ViewModel() {

  val providerConfigs: StateFlow<List<ApiProviderConfig>> =
    repository.configsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = emptyList(),
    )

  val presets: StateFlow<List<VoicePreset>> =
    (voicePresetRepository?.customPresetsFlow?.map { saved ->
      ModelDefaults.mergePresets(ModelDefaults.builtInCharacterPresets, saved)
    } ?: MutableStateFlow(ModelDefaults.builtInCharacterPresets))
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ModelDefaults.builtInCharacterPresets,
      )

  val cacheStats: StateFlow<CacheStats> = playbackController.cacheStats

  private val _builtInVoices = MutableStateFlow(ModelDefaults.builtInPresetVoices)
  val builtInVoices: StateFlow<List<VoiceProfile>> = _builtInVoices.asStateFlow()

  private val _customVoicesByProvider = MutableStateFlow<Map<String, List<VoiceProfile>>>(emptyMap())
  val customVoicesByProvider: StateFlow<Map<String, List<VoiceProfile>>> =
    _customVoicesByProvider.asStateFlow()

  private val _builtInTestResult = MutableStateFlow<ProviderTestResult?>(null)
  val builtInTestResult: StateFlow<ProviderTestResult?> = _builtInTestResult.asStateFlow()

  private val _isTestingBuiltIn = MutableStateFlow(false)
  val isTestingBuiltIn: StateFlow<Boolean> = _isTestingBuiltIn.asStateFlow()

  private val _testingVoiceId = MutableStateFlow<String?>(null)
  val testingVoiceId: StateFlow<String?> = _testingVoiceId.asStateFlow()

  private val _customTestResults = MutableStateFlow<Map<String, ProviderTestResult>>(emptyMap())
  val customTestResults: StateFlow<Map<String, ProviderTestResult>> = _customTestResults.asStateFlow()

  private val _testingProviderIds = MutableStateFlow<Set<String>>(emptySet())
  val testingProviderIds: StateFlow<Set<String>> = _testingProviderIds.asStateFlow()

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  init {
    refreshBuiltInVoicesAndCache()
    observeProviderVoices()
  }

  private fun observeProviderVoices() {
    viewModelScope.launch {
      providerConfigs.collectLatest { configs ->
        val enabled = configs.filter { it.enabled }
        if (enabled.isEmpty()) {
          _customVoicesByProvider.value = emptyMap()
          return@collectLatest
        }
        val voices =
          withContext(Dispatchers.IO) {
            runCatching { ttsRouter.getAllAvailableVoices(enabled) }
              .getOrDefault(emptyList())
              .filter { !it.isBuiltIn }
          }
        _customVoicesByProvider.value = voices.groupBy { it.providerId }
      }
    }
  }

  fun refreshBuiltInVoicesAndCache() {
    viewModelScope.launch {
      playbackController.refreshCacheStats()
      val voices =
        withContext(Dispatchers.IO) {
          runCatching { ttsRouter.getAllAvailableVoices(emptyList()) }
            .getOrDefault(ModelDefaults.builtInPresetVoices)
            .filter { it.isBuiltIn }
            .ifEmpty { ModelDefaults.builtInPresetVoices }
        }
      _builtInVoices.value = voices
    }
  }

  fun testBuiltInDeviceTts() {
    if (_isTestingBuiltIn.value) return
    viewModelScope.launch {
      _isTestingBuiltIn.value = true
      val result =
        withContext(Dispatchers.IO) {
          ttsRouter.testBuiltInProvider()
        }
      _builtInTestResult.value = result
      if (result.success) {
        val voices =
          withContext(Dispatchers.IO) {
            runCatching { ttsRouter.getAllAvailableVoices(emptyList()) }
              .getOrDefault(ModelDefaults.builtInPresetVoices)
              .filter { it.isBuiltIn }
              .ifEmpty { ModelDefaults.builtInPresetVoices }
          }
        _builtInVoices.value = voices
      }
      _isTestingBuiltIn.value = false
    }
  }

  fun testSingleVoice(voice: VoiceProfile) {
    if (_testingVoiceId.value != null) return
    viewModelScope.launch {
      _testingVoiceId.value = voice.id
      val sample =
        if (voice.languageCode.startsWith("bn", ignoreCase = true)) {
          "হ্যালো, এটি ভক্সস্ক্রিপ্ট স্টুডিওর ভয়েস প্রিভিউ।"
        } else {
          "Hello, this is a VoxScript Studio voice preview."
        }
      val error = playbackController.previewVoiceSample(voice, sample)
      _testingVoiceId.value = null
      _statusMessage.value =
        error ?: "Previewed '${voice.name.substringBefore(" •")}'"
    }
  }

  fun assignVoiceToPreset(voice: VoiceProfile, presetId: String) {
    val targetPreset = presets.value.firstOrNull { it.id == presetId } ?: return
    val shortVoiceLabel = voice.name.substringBefore(" •")
    val updatedPreset =
      targetPreset.copy(
        preferredVoiceProfileId = voice.id,
        preferredRemoteVoiceId = voice.remoteVoiceId ?: targetPreset.preferredRemoteVoiceId,
        preferredModelName = voice.modelId ?: voice.remoteVoiceId ?: targetPreset.preferredModelName,
        preferredProviderId = voice.providerId,
        preferredLanguageCode = voice.languageCode,
        dedicatedApiConfig = null,
        lockVoiceAndApi = true,
        stability = voice.stability,
        similarityBoost = voice.similarityBoost,
        style = voice.style,
        useSpeakerBoost = voice.useSpeakerBoost,
        fallbackToDeviceOnError = voice.isBuiltIn,
        subtitle = "$shortVoiceLabel • Locked",
      )
    viewModelScope.launch {
      voicePresetRepository?.addOrUpdatePreset(updatedPreset)
      _statusMessage.value = "Assigned '$shortVoiceLabel' to ${targetPreset.name} preset"
    }
  }

  fun saveProvider(config: ApiProviderConfig) {
    val sanitized = ModelDefaults.sanitize(config)
    val current = providerConfigs.value.toMutableList()
    val existingIndex = current.indexOfFirst { it.id == sanitized.id }

    if (existingIndex >= 0) {
      current[existingIndex] = sanitized
    } else {
      current.add(sanitized.copy(priority = current.size + 1))
    }

    val normalized = current.mapIndexed { idx, item -> item.copy(priority = idx + 1) }
    viewModelScope.launch {
      repository.saveConfigs(normalized)
      _customTestResults.update { it - sanitized.id }
      _statusMessage.value =
        if (existingIndex >= 0) "Updated '${sanitized.name}'" else "Added '${sanitized.name}'"
    }
  }

  fun toggleProviderEnabled(providerId: String, enabled: Boolean) {
    val updated =
      providerConfigs.value.map { cfg ->
        if (cfg.id == providerId) cfg.copy(enabled = enabled) else cfg
      }
    viewModelScope.launch {
      repository.saveConfigs(updated)
    }
  }

  fun moveProviderUp(providerId: String) {
    val list = providerConfigs.value.toMutableList()
    val index = list.indexOfFirst { it.id == providerId }
    if (index <= 0) return
    val item = list.removeAt(index)
    list.add(index - 1, item)
    persistNormalizedOrder(list)
  }

  fun moveProviderDown(providerId: String) {
    val list = providerConfigs.value.toMutableList()
    val index = list.indexOfFirst { it.id == providerId }
    if (index == -1 || index >= list.lastIndex) return
    val item = list.removeAt(index)
    list.add(index + 1, item)
    persistNormalizedOrder(list)
  }

  fun deleteProvider(providerId: String) {
    val removedName = providerConfigs.value.firstOrNull { it.id == providerId }?.name
    val remaining = providerConfigs.value.filterNot { it.id == providerId }
    persistNormalizedOrder(remaining)
    _customTestResults.update { it - providerId }
    if (removedName != null) {
      _statusMessage.value = "Deleted '$removedName'"
    }
  }

  fun testCustomProvider(config: ApiProviderConfig) {
    if (config.id in _testingProviderIds.value) return
    viewModelScope.launch {
      _testingProviderIds.update { it + config.id }
      val result =
        withContext(Dispatchers.IO) {
          ttsRouter.testCustomProvider(config)
        }
      _customTestResults.update { it + (config.id to result) }
      if (result.success) {
        val discovered =
          withContext(Dispatchers.IO) {
            runCatching { ttsRouter.getAllAvailableVoices(listOf(config.copy(enabled = true))) }
              .getOrDefault(emptyList())
              .filter { it.providerId == config.id }
          }
        if (discovered.isNotEmpty()) {
          _customVoicesByProvider.update { it + (config.id to discovered) }
        }
      }
      _testingProviderIds.update { it - config.id }
    }
  }

  fun refreshCacheStats() {
    viewModelScope.launch {
      playbackController.refreshCacheStats()
    }
  }

  fun clearLocalCache() {
    viewModelScope.launch {
      val removedCount = playbackController.clearCache()
      _statusMessage.value =
        if (removedCount > 0) {
          "Cleared $removedCount cached audio file(s)."
        } else {
          "Audio cache is already empty."
        }
    }
  }

  fun consumeStatusMessage() {
    _statusMessage.value = null
  }

  private fun persistNormalizedOrder(list: List<ApiProviderConfig>) {
    val normalized = list.mapIndexed { idx, item -> item.copy(priority = idx + 1) }
    viewModelScope.launch {
      repository.saveConfigs(normalized)
    }
  }

  class Factory(
    private val repository: ProviderConfigRepository,
    private val ttsRouter: TtsRouter,
    private val playbackController: SequentialPlaybackController,
    private val voicePresetRepository: VoicePresetRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return ApiSourcesViewModel(
        repository = repository,
        ttsRouter = ttsRouter,
        playbackController = playbackController,
        voicePresetRepository = voicePresetRepository,
      ) as T
    }
  }
}
