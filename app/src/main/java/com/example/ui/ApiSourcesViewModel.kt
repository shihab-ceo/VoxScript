package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.models.ApiProviderConfig
import com.example.models.VoiceProfile
import com.example.services.audio.CacheStats
import com.example.services.audio.SequentialPlaybackController
import com.example.services.tts.ProviderConfigRepository
import com.example.services.tts.ProviderTestResult
import com.example.services.tts.TtsRouter
import com.example.utils.ModelDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel for the API & Voice Sources Manager screen.
 * Manages built-in free device TTS inspection, custom HTTP/TTS API CRUD,
 * priority reordering, connection testing, and local audio cache clearing.
 */
class ApiSourcesViewModel(
  private val repository: ProviderConfigRepository,
  private val ttsRouter: TtsRouter,
  private val playbackController: SequentialPlaybackController,
) : ViewModel() {

  val providerConfigs: StateFlow<List<ApiProviderConfig>> =
    repository.configsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = emptyList(),
    )

  val cacheStats: StateFlow<CacheStats> = playbackController.cacheStats

  private val _builtInVoices = MutableStateFlow(ModelDefaults.builtInPresetVoices)
  val builtInVoices: StateFlow<List<VoiceProfile>> = _builtInVoices.asStateFlow()

  private val _builtInTestResult = MutableStateFlow<ProviderTestResult?>(null)
  val builtInTestResult: StateFlow<ProviderTestResult?> = _builtInTestResult.asStateFlow()

  private val _isTestingBuiltIn = MutableStateFlow(false)
  val isTestingBuiltIn: StateFlow<Boolean> = _isTestingBuiltIn.asStateFlow()

  private val _customTestResults = MutableStateFlow<Map<String, ProviderTestResult>>(emptyMap())
  val customTestResults: StateFlow<Map<String, ProviderTestResult>> = _customTestResults.asStateFlow()

  private val _testingProviderIds = MutableStateFlow<Set<String>>(emptySet())
  val testingProviderIds: StateFlow<Set<String>> = _testingProviderIds.asStateFlow()

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  init {
    refreshBuiltInVoicesAndCache()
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
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return ApiSourcesViewModel(
        repository = repository,
        ttsRouter = ttsRouter,
        playbackController = playbackController,
      ) as T
    }
  }
}
