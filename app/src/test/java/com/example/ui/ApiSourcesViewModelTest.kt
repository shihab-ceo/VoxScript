package com.example.ui

import com.example.models.ApiProviderConfig
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.services.audio.AudioPlayResult
import com.example.services.audio.CacheManager
import com.example.services.audio.SegmentAudioPlayer
import com.example.services.audio.SequentialPlaybackController
import com.example.services.tts.ProviderConfigRepository
import com.example.services.tts.ProviderTestResult
import com.example.services.tts.TtsEngineConstants
import com.example.services.tts.TtsProvider
import com.example.services.tts.TtsRouter
import com.example.services.tts.TtsSynthesisResult
import com.example.services.tts.VoicePresetRepository
import com.example.utils.ModelDefaults
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiSourcesViewModelTest {

  private val testDispatcher = StandardTestDispatcher()

  private class InMemoryProviderRepository : ProviderConfigRepository {
    private val state = MutableStateFlow<List<ApiProviderConfig>>(emptyList())
    override val configsFlow: Flow<List<ApiProviderConfig>> = state.asStateFlow()

    override suspend fun saveConfigs(configs: List<ApiProviderConfig>) {
      state.value = configs
    }
  }

  private class StubDeviceTtsProvider : TtsProvider {
    override val providerId: String = TtsEngineConstants.BUILT_IN_PROVIDER_ID
    override val displayName: String = "Stub Device TTS"

    override suspend fun synthesizeToAudioOrSpeak(
      text: String,
      voiceProfile: VoiceProfile,
      pitch: Float,
      rate: Float,
      outputFile: File?,
    ): TtsSynthesisResult = TtsSynthesisResult.SpokenDirectly(providerId)

    override suspend fun getAvailableVoices(): List<VoiceProfile> =
      ModelDefaults.builtInPresetVoices

    override suspend fun testConnection(): ProviderTestResult =
      ProviderTestResult(true, providerId, 5L, "Ready", discoveredVoicesCount = 2)

    override fun stop() = Unit

    override fun dispose() = Unit
  }

  private class StubAudioPlayer : SegmentAudioPlayer {
    override suspend fun playFile(filePath: String): AudioPlayResult = AudioPlayResult.Completed
    override fun pause() = Unit
    override fun resume() = Unit
    override fun stop() = Unit
    override fun release() = Unit
  }

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `supports add toggle priority reorder delete and clear cache`() = runTest(testDispatcher) {
    val cacheRoot = Files.createTempDirectory("vox_vm_test").toFile().apply { deleteOnExit() }
    val cacheManager = CacheManager(cacheRoot)
    cacheManager.putBytes("sample", ByteArray(32) { 7 })

    val repo = InMemoryProviderRepository()
    val router = TtsRouter(builtInProvider = StubDeviceTtsProvider())
    val controller =
      SequentialPlaybackController(
        ttsRouter = router,
        cacheManager = cacheManager,
        audioPlayer = StubAudioPlayer(),
        scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
      )

    val viewModel = ApiSourcesViewModel(repo, router, controller)
    val collectJob = backgroundScope.launch { viewModel.providerConfigs.collect {} }
    kotlinx.coroutines.withContext(Dispatchers.IO) { controller.refreshCacheStats() }
    advanceUntilIdle()

    assertEquals(1, viewModel.cacheStats.value.fileCount)

    val api1 = ApiProviderConfig(id = "a1", name = "First API", baseUrl = "https://one.example")
    val api2 = ApiProviderConfig(id = "a2", name = "Second API", baseUrl = "https://two.example")
    viewModel.saveProvider(api1)
    advanceUntilIdle()
    viewModel.saveProvider(api2)
    advanceUntilIdle()

    assertEquals(listOf("a1", "a2"), viewModel.providerConfigs.value.map { it.id })
    assertEquals(listOf(1, 2), viewModel.providerConfigs.value.map { it.priority })

    // Reorder a2 above a1
    viewModel.moveProviderUp("a2")
    advanceUntilIdle()
    assertEquals(listOf("a2", "a1"), viewModel.providerConfigs.value.map { it.id })
    assertEquals(listOf(1, 2), viewModel.providerConfigs.value.map { it.priority })

    // Toggle disabled
    viewModel.toggleProviderEnabled("a2", false)
    advanceUntilIdle()
    assertFalse(viewModel.providerConfigs.value.first { it.id == "a2" }.enabled)

    // Delete a2
    viewModel.deleteProvider("a2")
    advanceUntilIdle()
    assertEquals(listOf("a1"), viewModel.providerConfigs.value.map { it.id })
    assertEquals(1, viewModel.providerConfigs.value.first().priority)

    // Clear cache
    viewModel.clearLocalCache()
    advanceUntilIdle()
    kotlinx.coroutines.withContext(Dispatchers.IO) { controller.refreshCacheStats() }
    assertEquals(0, viewModel.cacheStats.value.fileCount)

    // Built-in test
    viewModel.testBuiltInDeviceTts()
    advanceUntilIdle()
    kotlinx.coroutines.withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
    advanceUntilIdle()
    assertTrue(viewModel.builtInTestResult.value?.success == true)

    collectJob.cancel()
  }

  @Test
  fun `assignVoiceToPreset persists voice mapping and testSingleVoice previews cleanly`() =
    runTest(testDispatcher) {
      val cacheRoot = Files.createTempDirectory("vox_vm_voice_test").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(cacheRoot)
      val repo = InMemoryProviderRepository()
      val presetRepo =
        object : VoicePresetRepository {
          private val state = MutableStateFlow<List<VoicePreset>>(emptyList())
          override val customPresetsFlow: Flow<List<VoicePreset>> = state.asStateFlow()

          override suspend fun addOrUpdatePreset(preset: VoicePreset) {
            state.value = state.value.filterNot { it.id == preset.id } + preset
          }

          override suspend fun deletePreset(presetId: String) {
            state.value = state.value.filterNot { it.id == presetId }
          }
        }

      val router = TtsRouter(builtInProvider = StubDeviceTtsProvider())
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = StubAudioPlayer(),
          scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
        )

      val viewModel = ApiSourcesViewModel(repo, router, controller, presetRepo)
      val presetCollectJob = backgroundScope.launch { viewModel.presets.collect {} }
      advanceUntilIdle()

      val customVoice =
        VoiceProfile(
          id = "api_1_onyx",
          name = "OpenAI: Onyx • Male",
          languageCode = "en-US",
          providerId = "api_1",
          remoteVoiceId = "onyx",
          isBuiltIn = false,
        )

      viewModel.assignVoiceToPreset(customVoice, "preset_male_deep")
      advanceUntilIdle()

      val updatedMale = viewModel.presets.value.first { it.id == "preset_male_deep" }
      assertEquals("api_1_onyx", updatedMale.preferredVoiceProfileId)
      assertEquals("onyx", updatedMale.preferredModelName)
      assertEquals("api_1", updatedMale.preferredProviderId)
      assertTrue(updatedMale.isBuiltIn)

      viewModel.testSingleVoice(ModelDefaults.defaultEnglishVoice)
      advanceUntilIdle()
      kotlinx.coroutines.withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()
      assertEquals(null, viewModel.testingVoiceId.value)
      assertTrue(viewModel.statusMessage.value?.contains("Previewed") == true)

      presetCollectJob.cancel()
    }
}

