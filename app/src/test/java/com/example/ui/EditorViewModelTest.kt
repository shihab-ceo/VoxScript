package com.example.ui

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

    override suspend fun synthesizeToAudioOrSpeak(
      text: String,
      voiceProfile: VoiceProfile,
      pitch: Float,
      rate: Float,
      outputFile: File?,
    ): TtsSynthesisResult {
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
      val router = TtsRouter(builtInProvider = FakeWavProvider())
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

      // Apply Child preset to second segment
      val secondSeg = vm.segments.value[1]
      vm.selectSegment(secondSeg.id)
      val childPreset = ModelDefaults.builtInCharacterPresets.first { it.name == "Child" }
      vm.applyPresetToSelectedSegment(childPreset)

      val updatedSecond = vm.segments.value[1]
      assertEquals(childPreset.pitch, updatedSecond.pitchOverride!!, 0.001f)
      assertEquals(childPreset.rate, updatedSecond.rateOverride!!, 0.001f)

      // Save custom preset from fine-tuned segment
      vm.updateSegmentPitch(secondSeg.id, 1.45f)
      vm.saveCustomPreset("Cartoon Kid")
      advanceUntilIdle()
      assertTrue(vm.allPresets.value.any { it.name == "Cartoon Kid" && !it.isBuiltIn })

      // Delete custom preset
      val customId = vm.allPresets.value.first { it.name == "Cartoon Kid" }.id
      vm.deleteCustomPreset(customId)
      advanceUntilIdle()
      assertTrue(vm.allPresets.value.none { it.id == customId })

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
}
