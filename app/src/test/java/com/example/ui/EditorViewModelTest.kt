package com.example.ui

import com.example.models.ApiProviderConfig
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.models.WorkspaceSnapshot
import com.example.services.audio.AudioPlayResult
import com.example.services.audio.CacheManager
import com.example.services.audio.RealAudioStitcherExporter
import com.example.services.audio.SegmentAudioPlayer
import com.example.services.audio.SequentialPlaybackController
import com.example.services.audio.WavAudioTools
import com.example.services.tts.ProviderTestResult
import com.example.services.tts.TtsEngineConstants
import com.example.services.tts.TtsProvider
import com.example.services.tts.TtsRouter
import com.example.services.tts.TtsSynthesisResult
import com.example.services.tts.VoicePresetRepository
import com.example.services.tts.WorkspaceAutoSaveRepository
import com.example.utils.ModelDefaults
import com.example.utils.ParseMode
import java.io.File
import java.nio.file.Files
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {

  private val testDispatcher = StandardTestDispatcher()

  private class InMemoryPresetRepository : VoicePresetRepository {
    private val state = MutableStateFlow<List<VoicePreset>>(emptyList())
    override val customPresetsFlow: Flow<List<VoicePreset>> = state.asStateFlow()

    override suspend fun addOrUpdatePreset(preset: VoicePreset) {
      state.value = state.value.filterNot { it.id == preset.id } + preset
    }

    override suspend fun deletePreset(presetId: String) {
      state.value = state.value.filterNot { it.id == presetId }
    }
  }

  private class InMemoryWorkspaceRepository(
    initial: WorkspaceSnapshot? = null,
  ) : WorkspaceAutoSaveRepository {
    var savedSnapshot: WorkspaceSnapshot? = initial
    var saveCount: Int = 0

    override suspend fun loadLatestSnapshot(): WorkspaceSnapshot? = savedSnapshot

    override suspend fun saveSnapshot(snapshot: WorkspaceSnapshot) {
      savedSnapshot = snapshot
      saveCount++
    }

    override suspend fun clearSnapshot() {
      savedSnapshot = null
    }
  }

  private class FakeWavProvider : TtsProvider {
    override val providerId: String = TtsEngineConstants.BUILT_IN_PROVIDER_ID
    override val displayName: String = "Fake WAV Device"
    val recordedCalls = mutableListOf<Triple<String, Float, Float>>()

    override suspend fun synthesizeToAudioOrSpeak(
      text: String,
      voiceProfile: VoiceProfile,
      pitch: Float,
      rate: Float,
      outputFile: File?,
    ): TtsSynthesisResult {
      recordedCalls.add(Triple(voiceProfile.id, pitch, rate))
      val file = outputFile ?: File.createTempFile("vm_test_", ".wav")
      file.parentFile?.mkdirs()
      file.writeBytes(WavAudioTools.encodePcmToWavBytes(ShortArray(800) { 1200 }, 16_000, 1))
      return TtsSynthesisResult.AudioFile(file.absolutePath, providerId, "audio/wav")
    }

    override suspend fun getAvailableVoices(): List<VoiceProfile> = ModelDefaults.builtInPresetVoices

    override suspend fun testConnection(): ProviderTestResult =
      ProviderTestResult(true, providerId, 1L, "Ready")

    override fun stop() = Unit

    override fun dispose() = Unit
  }

  private class IdleAudioPlayer : SegmentAudioPlayer {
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
  fun `presets apply to selected segment custom presets persist and workspace auto-saves and restores`() =
    runTest(testDispatcher) {
      val tmpDir = Files.createTempDirectory("editor_vm_test").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(File(tmpDir, "cache"))
      val fakeProvider = FakeWavProvider()
      val router = TtsRouter(builtInProvider = fakeProvider)
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = IdleAudioPlayer(),
          exportHook = RealAudioStitcherExporter(compressedDecoder = { null }),
          scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
          enableSingleLookaheadPrefetch = false,
        )
      val presetRepo = InMemoryPresetRepository()
      val workspaceRepo = InMemoryWorkspaceRepository()

      val vm =
        EditorViewModel(
          playbackController = controller,
          ttsRouter = router,
          voicePresetRepository = presetRepo,
          workspaceAutoSaveRepository = workspaceRepo,
          audioDownloadManager = null,
          exportTempDir = File(tmpDir, "exports"),
        )

      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      // Default script parsed into 3 segments
      assertEquals(3, vm.segments.value.size)

      // Apply Child preset to second segment -> updates pitch, rate, pause, status, and preset metadata
      val secondSeg = vm.segments.value[1]
      vm.selectSegment(secondSeg.id)
      val childPreset = ModelDefaults.builtInCharacterPresets.first { it.name == "Child" }
      vm.applyPresetToSelectedSegment(childPreset)

      val updatedSecond = vm.segments.value[1]
      assertEquals(childPreset.pitch, updatedSecond.pitchOverride!!, 0.001f)
      assertEquals(childPreset.rate, updatedSecond.rateOverride!!, 0.001f)
      assertEquals(childPreset.pauseMs!!, updatedSecond.pauseAfterMs)
      assertEquals("Child", updatedSecond.appliedPresetName)
      assertEquals(com.example.models.SegmentStatus.READY, updatedSecond.status)
      assertEquals(false, updatedSecond.appliedPresetIsCustom)

      // Toggle Play from active selected segment uses Child preset pitch & rate immediately
      fakeProvider.recordedCalls.clear()
      vm.togglePlayPause()
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(60L) }
      advanceUntilIdle()
      assertTrue(
        fakeProvider.recordedCalls.any { (_, pitch, rate) ->
          kotlin.math.abs(pitch - childPreset.pitch) < 0.01f &&
            kotlin.math.abs(rate - childPreset.rate) < 0.01f
        }
      )

      // Save custom preset from fine-tuned segment (capturing pitch, rate, and pause)
      vm.selectSegment(secondSeg.id)
      vm.updateSegmentPitch(secondSeg.id, 1.45f)
      vm.updateSegmentPause(secondSeg.id, 600)
      vm.saveCustomPreset("Cartoon Kid")
      advanceUntilIdle()
      val savedCustom = vm.allPresets.value.first { it.name == "Cartoon Kid" && !it.isBuiltIn }
      assertEquals(600, savedCustom.pauseMs)
      assertEquals(true, vm.segments.value[1].appliedPresetIsCustom)
      assertEquals("Cartoon Kid", vm.segments.value[1].appliedPresetName)

      // Apply saved custom preset to segment 0
      val firstSeg = vm.segments.value[0]
      vm.selectSegment(firstSeg.id)
      vm.applyPresetToSelectedSegment(savedCustom)
      assertEquals(1.45f, vm.segments.value[0].pitchOverride!!, 0.001f)
      assertEquals(600, vm.segments.value[0].pauseAfterMs)
      assertEquals(true, vm.segments.value[0].appliedPresetIsCustom)

      // Delete custom preset
      val customId = savedCustom.id
      vm.deleteCustomPreset(customId)
      advanceUntilIdle()
      assertTrue(vm.allPresets.value.none { it.id == customId })
      assertEquals(null, vm.segments.value[0].appliedPresetName)

      // Change parse mode + wait past debounce for auto-save
      vm.onScriptTextChanged("First line\nSecond line")
      vm.onParseModeSelected(ParseMode.LINES)
      vm.parseText()
      advanceTimeBy(500L)
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      assertNotNull(workspaceRepo.savedSnapshot)
      assertEquals("First line\nSecond line", workspaceRepo.savedSnapshot!!.rawScriptText)
      assertEquals("LINES", workspaceRepo.savedSnapshot!!.parseModeName)

      // Re-create ViewModel using same workspaceRepo -> restores exact workspace
      val controller2 =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = IdleAudioPlayer(),
          exportHook = RealAudioStitcherExporter(compressedDecoder = { null }),
          scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
          enableSingleLookaheadPrefetch = false,
        )
      val restoredVm =
        EditorViewModel(
          playbackController = controller2,
          ttsRouter = router,
          voicePresetRepository = presetRepo,
          workspaceAutoSaveRepository = workspaceRepo,
          audioDownloadManager = null,
          exportTempDir = File(tmpDir, "exports"),
        )
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      assertEquals("First line\nSecond line", restoredVm.rawScriptText.value)
      assertEquals(ParseMode.LINES, restoredVm.parseMode.value)
      assertEquals(2, restoredVm.segments.value.size)

      // Verify full script export emits success event
      val events = mutableListOf<ExportUiEvent>()
      val job = backgroundScope.launch { restoredVm.exportEvents.collect { events.add(it) } }
      restoredVm.exportFullScript()
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()
      assertTrue(events.any { it is ExportUiEvent.Success })
      job.cancel()
    }

  @Test
  fun `male preset picks matching male voice with gentle natural pitch and assignVoiceToActiveSegment works`() =
    runTest(testDispatcher) {
      val tmpDir = Files.createTempDirectory("editor_voice_map").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(File(tmpDir, "cache"))
      val multiVoiceProvider =
        object : TtsProvider {
          override val providerId: String = TtsEngineConstants.BUILT_IN_PROVIDER_ID
          override val displayName: String = "MultiVoice Device"
          private val list =
            listOf(
              VoiceProfile("dev_en_std", "English Standard (en-US)", "en-US", providerId, isBuiltIn = true),
              VoiceProfile("dev_en_male_hq", "English Male • HQ (en-US)", "en-US", providerId, remoteVoiceId = "en-us-male-hq", isBuiltIn = true),
              VoiceProfile("dev_en_female_hq", "English Female • HQ (en-US)", "en-US", providerId, remoteVoiceId = "en-us-female-hq", isBuiltIn = true),
            )

          override suspend fun synthesizeToAudioOrSpeak(
            text: String,
            voiceProfile: VoiceProfile,
            pitch: Float,
            rate: Float,
            outputFile: File?,
          ): TtsSynthesisResult = TtsSynthesisResult.SpokenDirectly(providerId)

          override suspend fun getAvailableVoices(): List<VoiceProfile> = list
          override suspend fun testConnection(): ProviderTestResult = ProviderTestResult(true, providerId, 1L, "OK")
          override fun stop() = Unit
          override fun dispose() = Unit
        }

      val router = TtsRouter(builtInProvider = multiVoiceProvider)
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = IdleAudioPlayer(),
          scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
          enableSingleLookaheadPrefetch = false,
        )
      val vm = EditorViewModel(playbackController = controller, ttsRouter = router)
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()
      vm.refreshVoicesAndProviders(emptyList())
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      val seg0 = vm.segments.value.first()
      vm.selectSegment(seg0.id)
      val malePreset = ModelDefaults.builtInCharacterPresets.first { it.name == "Male" }
      vm.applyPresetToSelectedSegment(malePreset)

      val updated = vm.segments.value.first()
      assertEquals("dev_en_male_hq", updated.voiceProfileId)
      // Pitch stays gentle (~0.955f) because real Male HQ voice matched
      assertTrue(updated.pitchOverride!! in 0.94f..0.99f)

      vm.assignVoiceToActiveSegment("dev_en_female_hq")
      assertEquals("dev_en_female_hq", vm.segments.value.first().voiceProfileId)
    }

  @Test
  fun `speaker tag auto-maps presets on parse and falls back cleanly when custom voice disappears`() =
    runTest(testDispatcher) {
      val tmpDir = Files.createTempDirectory("editor_fallback_test").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(File(tmpDir, "cache"))
      val customOnyx =
        VoiceProfile("custom_onyx", "Custom Onyx • Male", "en-US", "custom_api", remoteVoiceId = "onyx", isBuiltIn = false)
      var dynamicVoices =
        listOf(
          ModelDefaults.defaultEnglishVoice,
          ModelDefaults.defaultBengaliVoice,
          customOnyx,
        )

      val dynamicProvider =
        object : TtsProvider {
          override val providerId: String = TtsEngineConstants.BUILT_IN_PROVIDER_ID
          override val displayName: String = "Dynamic"

          override suspend fun synthesizeToAudioOrSpeak(
            text: String,
            voiceProfile: VoiceProfile,
            pitch: Float,
            rate: Float,
            outputFile: File?,
          ): TtsSynthesisResult = TtsSynthesisResult.SpokenDirectly(providerId)

          override suspend fun getAvailableVoices(): List<VoiceProfile> = dynamicVoices
          override suspend fun testConnection(): ProviderTestResult = ProviderTestResult(true, providerId, 1L, "OK")
          override fun stop() = Unit
          override fun dispose() = Unit
        }

      val router = TtsRouter(builtInProvider = dynamicProvider)
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = IdleAudioPlayer(),
          scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
          enableSingleLookaheadPrefetch = false,
        )
      val presetRepo = InMemoryPresetRepository()
      val vm =
        EditorViewModel(
          playbackController = controller,
          ttsRouter = router,
          voicePresetRepository = presetRepo,
        )

      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()
      vm.refreshVoicesAndProviders(emptyList())
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      vm.onScriptTextChanged("[Male]: Custom voice test.\n[Elder]: Dramatic wisdom.")
      vm.parseText()
      advanceUntilIdle()
      withContext(Dispatchers.Default) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      assertEquals(2, vm.segments.value.size)
      assertEquals("Male", vm.segments.value[0].appliedPresetName)
      assertEquals("custom_onyx", vm.segments.value[0].voiceProfileId)
      assertEquals("Elder", vm.segments.value[1].appliedPresetName)

      // Now simulate custom API voice becoming unavailable -> gracefully falls back to device voice
      dynamicVoices = listOf(ModelDefaults.defaultEnglishVoice, ModelDefaults.defaultBengaliVoice)
      vm.refreshVoicesAndProviders(emptyList())
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      val fallbackId = vm.segments.value[0].voiceProfileId
      assertTrue(fallbackId == ModelDefaults.defaultEnglishVoice.id || fallbackId == ModelDefaults.defaultBengaliVoice.id)
    }

  @Test
  fun `savePresetConfiguration binds dedicated API locks speaker tags across parse and resets cleanly`() =
    runTest(testDispatcher) {
      val tmpDir = Files.createTempDirectory("editor_char_api_test").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(File(tmpDir, "cache"))
      val fakeProvider = FakeWavProvider()
      val router = TtsRouter(builtInProvider = fakeProvider)
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = IdleAudioPlayer(),
          scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
          enableSingleLookaheadPrefetch = false,
        )
      val presetRepo = InMemoryPresetRepository()
      val vm =
        EditorViewModel(
          playbackController = controller,
          ttsRouter = router,
          voicePresetRepository = presetRepo,
        )

      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      val maleBase = vm.allPresets.value.first { it.id == "preset_male_deep" }
      val configuredMale =
        maleBase.copy(
          preferredModelName = "bn-BD-PradeepNeural",
          preferredLanguageCode = "bn-BD",
          dedicatedApiConfig =
            ApiProviderConfig(
              id = "preset_cfg_male",
              name = "Bangla Male API",
              baseUrl = "https://male-bn.example.com",
              defaultModel = "bn-BD-PradeepNeural",
            ),
          lockVoiceAndApi = true,
        )

      vm.savePresetConfiguration(configuredMale, applyToActiveSegment = true)
      advanceUntilIdle()

      val expectedVoiceId = ModelDefaults.dedicatedVoiceProfileId("preset_male_deep")
      assertTrue(vm.availableVoices.value.any { it.id == expectedVoiceId })
      assertEquals(expectedVoiceId, vm.segments.value.first().voiceProfileId)

      // Speaker tag [Male] automatically binds to locked dedicated API voice profile
      vm.onScriptTextChanged("[Male]: স্বাগতম ভক্সস্ক্রিপ্ট স্টুডিওতে।")
      vm.parseText()
      advanceUntilIdle()
      withContext(Dispatchers.Default) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      assertEquals(1, vm.segments.value.size)
      assertEquals("Male", vm.segments.value[0].appliedPresetName)
      assertEquals(expectedVoiceId, vm.segments.value[0].voiceProfileId)

      // Resetting built-in preset restores default config cleanly
      vm.resetBuiltInPreset("preset_male_deep")
      advanceUntilIdle()
      val resetMale = vm.allPresets.value.first { it.id == "preset_male_deep" }
      assertEquals(null, resetMale.dedicatedApiConfig)
    }

  @Test
  fun `previewPresetConfiguration tests live Bangla synthesis with locked ElevenLabs model and tuning`() =
    runTest(testDispatcher) {
      val tmpDir = Files.createTempDirectory("editor_eleven_preview").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(File(tmpDir, "cache"))
      var capturedVoice: VoiceProfile? = null
      var capturedText: String? = null
      val router =
        TtsRouter(
          builtInProvider = FakeWavProvider(),
          customProviderFactory = { cfg ->
            object : TtsProvider {
              override val providerId: String = cfg.id
              override val displayName: String = cfg.name
              override suspend fun synthesizeToAudioOrSpeak(
                text: String,
                voiceProfile: VoiceProfile,
                pitch: Float,
                rate: Float,
                outputFile: File?,
              ): TtsSynthesisResult {
                capturedText = text
                capturedVoice = voiceProfile
                val file = outputFile ?: File.createTempFile("el_prev_", ".wav")
                file.parentFile?.mkdirs()
                file.writeBytes(WavAudioTools.encodePcmToWavBytes(ShortArray(400) { 700 }, 16_000, 1))
                return TtsSynthesisResult.AudioFile(file.absolutePath, providerId, "audio/wav")
              }

              override suspend fun getAvailableVoices(): List<VoiceProfile> = emptyList()
              override suspend fun testConnection(): ProviderTestResult = ProviderTestResult(true, cfg.id, 1L, "OK")
              override fun stop() = Unit
              override fun dispose() = Unit
            }
          },
        )
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = IdleAudioPlayer(),
          scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
          enableSingleLookaheadPrefetch = false,
        )
      val vm = EditorViewModel(playbackController = controller, ttsRouter = router)
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      val elevenFemale =
        vm.allPresets.value.first { it.id == "preset_female_soft" }.copy(
          preferredRemoteVoiceId = "Xb7hH8MSUJpSbSDYk0k2",
          preferredModelName = "eleven_v4",
          preferredLanguageCode = "bn",
          stability = 0.55f,
          similarityBoost = 0.80f,
          style = 0.10f,
          useSpeakerBoost = true,
          dedicatedApiConfig =
            ApiProviderConfig(
              id = "eleven_female",
              name = "ElevenLabs",
              baseUrl = "https://api.elevenlabs.io",
              defaultModel = "eleven_v4",
              defaultLanguageCode = "bn",
            ),
        )

      var previewRes: ProviderTestResult? = null
      vm.previewPresetConfiguration(elevenFemale) { previewRes = it }
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(60L) }
      advanceUntilIdle()

      assertTrue(previewRes?.success == true)
      assertTrue(capturedText?.contains("ভক্সস্ক্রিপ্ট") == true)
      assertEquals("Xb7hH8MSUJpSbSDYk0k2", capturedVoice?.remoteVoiceId)
      assertEquals("eleven_v4", capturedVoice?.modelId)
      assertEquals("bn", capturedVoice?.languageCode)
      assertEquals(0.55f, capturedVoice?.stability ?: 0f, 0.001f)
      assertEquals(0.80f, capturedVoice?.similarityBoost ?: 0f, 0.001f)
    }

  @Test
  fun `simplified 3-step studio workflow renders plain Bangla text tracks modifications re-renders and downloads`() =
    runTest(testDispatcher) {
      val tmpDir = Files.createTempDirectory("editor_studio_3step").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(File(tmpDir, "cache"))
      val fakeProvider = FakeWavProvider()
      val router = TtsRouter(builtInProvider = fakeProvider)
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = IdleAudioPlayer(),
          exportHook = RealAudioStitcherExporter(compressedDecoder = { null }),
          scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
          enableSingleLookaheadPrefetch = false,
        )
      val presetRepo = InMemoryPresetRepository()
      val vm =
        EditorViewModel(
          playbackController = controller,
          ttsRouter = router,
          voicePresetRepository = presetRepo,
          exportTempDir = File(tmpDir, "exports"),
        )

      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      // Step 1: Enter plain Bangla text (no speaker tags required)
      vm.onScriptTextChanged("স্বাগতম! আজকের বাংলা পডকাস্ট শুরু হচ্ছে।")
      advanceUntilIdle()
      assertEquals(0, vm.detectedTagCount.value)

      // Step 2: Pick Character, Model, and Bangla (`bn`) language
      val femalePreset = vm.allPresets.value.first { it.id == "preset_female_soft" }
      vm.selectStudioCharacter(femalePreset)
      vm.updateActiveCharacterModel("eleven_v4")
      vm.updateActiveCharacterLanguage("bn")
      advanceUntilIdle()

      assertEquals("Female", vm.activePreset.value.name)
      assertEquals("eleven_v4", vm.activePreset.value.preferredModelName)
      assertEquals("bn", vm.activePreset.value.preferredLanguageCode)

      // Step 3: Render Studio Audio -> populates previewState & marks clean (not modified)
      vm.renderStudioAudio()
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(60L) }
      advanceUntilIdle()

      assertTrue(vm.previewState.value.hasAudio)
      assertTrue(!vm.isModifiedSinceRender.value)
      assertTrue(vm.previewState.value.renderedLabel.contains("Female"))
      assertTrue(vm.previewState.value.renderedLabel.contains("eleven_v4"))
      assertTrue(vm.previewState.value.renderedLabel.contains("bn"))

      // Modify text -> isModifiedSinceRender flips true for Re-render prompt
      vm.onScriptTextChanged("নতুন আপডেটেড বাংলা স্ক্রিপ্ট।")
      advanceUntilIdle()
      assertTrue(vm.isModifiedSinceRender.value)

      // Change model -> stays dirty until Re-render
      vm.updateActiveCharacterModel("eleven_v3")
      advanceUntilIdle()
      assertTrue(vm.isModifiedSinceRender.value)

      // Re-render updates preview & clears modified flag
      vm.renderStudioAudio()
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(60L) }
      advanceUntilIdle()
      assertTrue(!vm.isModifiedSinceRender.value)
      assertTrue(vm.previewState.value.renderedLabel.contains("eleven_v3"))

      // Save Custom Preset even when starting fresh with empty parsed segments
      vm.clearScript()
      vm.saveCustomPreset("Studio Lead")
      advanceUntilIdle()
      assertTrue(vm.allPresets.value.any { it.name == "Studio Lead" && !it.isBuiltIn })

      // Re-render & Download emits Success event
      vm.onScriptTextChanged("ডাউনলোড টেস্ট অডিও।")
      vm.renderStudioAudio()
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(60L) }
      advanceUntilIdle()

      val events = mutableListOf<ExportUiEvent>()
      val job = backgroundScope.launch { vm.exportEvents.collect { events.add(it) } }
      vm.downloadRenderedPreview()
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      assertTrue(events.any { it is ExportUiEvent.Success })
      job.cancel()
    }

  @Test
  fun `built-in Female preset with configured ElevenLabs API routes Bangla render to text-to-speech voice endpoint`() =
    runTest(testDispatcher) {
      val tmpDir = Files.createTempDirectory("editor_eleven_e2e").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(File(tmpDir, "cache"))
      var capturedUrl = ""
      var capturedBody = ""
      val mockClient =
        okhttp3.OkHttpClient.Builder()
          .addInterceptor { chain ->
            val req = chain.request()
            if (req.url.encodedPath.endsWith("/voices")) {
              okhttp3.Response.Builder()
                .request(req)
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(404)
                .message("Not Found")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
            } else {
              capturedUrl = req.url.toString()
              val buf = okio.Buffer()
              req.body?.writeTo(buf)
              capturedBody = buf.readUtf8()
              okhttp3.Response.Builder()
                .request(req)
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("FAKE_MP3_STREAM".toResponseBody("audio/mpeg".toMediaType()))
                .build()
            }
          }
          .build()

      val router =
        TtsRouter(
          builtInProvider = FakeWavProvider(),
          httpClient = mockClient,
        )
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = IdleAudioPlayer(),
          scope = kotlinx.coroutines.CoroutineScope(testDispatcher),
          enableSingleLookaheadPrefetch = false,
        )
      val vm =
        EditorViewModel(
          playbackController = controller,
          ttsRouter = router,
          exportTempDir = File(tmpDir, "exports"),
        )
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(50L) }
      advanceUntilIdle()

      // Simulate user saving ElevenLabs URL without manually clicking ElevenLabs template chip
      val rawSavedEleven =
        ApiProviderConfig(
          id = "el_user",
          name = "ElevenLabs",
          baseUrl = "https://api.elevenlabs.io",
          apiKey = "xi-user-key",
          endpointPath = "/v1/audio/speech",
          requestTemplateType = com.example.models.RequestTemplateType.OPENAI_COMPATIBLE,
          defaultModel = "tts-1",
          defaultLanguageCode = "bn",
        )
      vm.refreshVoicesAndProviders(listOf(rawSavedEleven))
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(60L) }
      advanceUntilIdle()

      val femalePreset = vm.allPresets.value.first { it.id == "preset_female_soft" }
      vm.selectStudioCharacter(femalePreset)
      vm.onScriptTextChanged("নমস্কার, এটি বাংলা ভয়েস রেন্ডার টেস্ট।")
      vm.renderStudioAudio()
      advanceUntilIdle()
      withContext(Dispatchers.IO) { kotlinx.coroutines.delay(60L) }
      advanceUntilIdle()

      assertEquals(
        "https://api.elevenlabs.io/v1/text-to-speech/EXAVITQu4vr4xnSDxMaL",
        capturedUrl,
      )
      assertTrue(capturedBody.contains(""""model_id":"eleven_v4""""))
      assertTrue(capturedBody.contains(""""language_code":"bn""""))
      assertTrue(!capturedBody.contains("nova"))
      assertTrue(vm.previewState.value.hasAudio)
      assertTrue(vm.previewState.value.renderedLabel.contains("eleven_v4"))
    }
}
