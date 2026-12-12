package com.example.services.audio

import com.example.models.ApiProviderConfig
import com.example.models.SegmentStatus
import com.example.models.TextSegment
import com.example.models.VoiceProfile
import com.example.services.tts.ProviderTestResult
import com.example.services.tts.TtsEngineConstants
import com.example.services.tts.TtsErrorType
import com.example.services.tts.TtsProvider
import com.example.services.tts.TtsRouter
import com.example.services.tts.TtsSynthesisResult
import com.example.utils.ModelDefaults
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SequentialPlaybackControllerTest {

  private class FakeSynthesisProvider : TtsProvider {
    override val providerId: String = TtsEngineConstants.BUILT_IN_PROVIDER_ID
    override val displayName: String = "Fake Device TTS"
    val synthesizedTexts = mutableListOf<String>()

    override suspend fun synthesizeToAudioOrSpeak(
      text: String,
      voiceProfile: VoiceProfile,
      pitch: Float,
      rate: Float,
      outputFile: File?,
    ): TtsSynthesisResult {
      synthesizedTexts.add(text)
      val file = outputFile ?: File.createTempFile("fake_", ".wav")
      file.parentFile?.mkdirs()
      file.writeBytes(ByteArray(64) { 1 })
      return TtsSynthesisResult.AudioFile(
        filePath = file.absolutePath,
        providerId = providerId,
        mimeType = "audio/wav",
      )
    }

    override suspend fun getAvailableVoices(): List<VoiceProfile> = ModelDefaults.builtInPresetVoices

    override suspend fun testConnection(): ProviderTestResult =
      ProviderTestResult(true, providerId, 5L, "OK")

    override fun stop() = Unit

    override fun dispose() = Unit
  }

  private class FakeAudioPlayer : SegmentAudioPlayer {
    val playedPaths = mutableListOf<String>()
    var stopped = false

    override suspend fun playFile(filePath: String): AudioPlayResult {
      stopped = false
      playedPaths.add(filePath)
      delay(20L)
      return if (stopped) AudioPlayResult.Stopped else AudioPlayResult.Completed
    }

    override fun pause() = Unit

    override fun resume() = Unit

    override fun stop() {
      stopped = true
    }

    override fun release() = Unit
  }

  private class CapturingExportHook : AudioStitcherExporter {
    override val isSupported: Boolean = true
    var captured: List<ExportableSegmentAudio> = emptyList()

    override suspend fun exportCombinedAudio(
      segments: List<ExportableSegmentAudio>,
      outputFile: File,
    ): AudioExportResult {
      captured = segments
      outputFile.writeBytes(ByteArray(128))
      return AudioExportResult.Success(outputFile.absolutePath, segments.size, 128L)
    }
  }

  @Test
  fun `plays segments sequentially reuses cache on replay and triggers export hook`() = runBlocking {
    val cacheRoot = Files.createTempDirectory("vox_queue_test").toFile().apply { deleteOnExit() }
    val cacheManager = CacheManager(cacheRoot)
    val fakeProvider = FakeSynthesisProvider()
    val router = TtsRouter(builtInProvider = fakeProvider)
    val player = FakeAudioPlayer()
    val exportHook = CapturingExportHook()

    val controller =
      SequentialPlaybackController(
        ttsRouter = router,
        cacheManager = cacheManager,
        audioPlayer = player,
        exportHook = exportHook,
        scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Default),
        enableSingleLookaheadPrefetch = false,
      )

    val seg1 = TextSegment("s1", 0, "Host", "First line", ModelDefaults.defaultEnglishVoice.id, pauseAfterMs = 40)
    val seg2 = TextSegment("s2", 1, "Guest", "Second line", ModelDefaults.defaultEnglishVoice.id, pauseAfterMs = 0)
    controller.updateSegments(listOf(seg1, seg2))

    // First play synthesizes both and caches them
    controller.play(0)
    var guard = 0
    while ((controller.playbackState.value.isPlaying || controller.playbackState.value.isGenerating || controller.segments.value.any { it.status != SegmentStatus.COMPLETED }) && guard < 100) {
      delay(20L)
      guard++
    }

    assertEquals(listOf("First line", "Second line"), fakeProvider.synthesizedTexts)
    assertEquals(2, player.playedPaths.size)
    assertTrue(controller.segments.value.all { it.status == SegmentStatus.COMPLETED && !it.cachedAudioPath.isNullOrBlank() })
    assertFalse(controller.playbackState.value.isPlaying)

    // Second play hits cache without re-synthesizing
    controller.play(0)
    guard = 0
    delay(30L)
    while ((controller.playbackState.value.isPlaying || controller.playbackState.value.isGenerating) && guard < 100) {
      delay(20L)
      guard++
    }
    assertEquals(2, fakeProvider.synthesizedTexts.size) // still 2!
    assertEquals(4, player.playedPaths.size)

    // Export hook receives both cached segments in order
    val exportOut = File(cacheRoot, "export.wav")
    val exportRes = controller.exportAudio(exportOut)
    assertTrue(exportRes is AudioExportResult.Success)
    assertEquals(2, exportHook.captured.size)
    assertEquals(0, exportHook.captured[0].segmentIndex)
    assertEquals(1, exportHook.captured[1].segmentIndex)
  }

  @Test
  fun `routes each character preset to its own dedicated API and surfaces non-fatal Bangla fallback on failure`() =
    runBlocking {
      val cacheRoot = Files.createTempDirectory("vox_char_routing_test").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(cacheRoot)
      val deviceSynthLanguages = mutableListOf<String>()
      val deviceProvider =
        object : TtsProvider {
          override val providerId: String = TtsEngineConstants.BUILT_IN_PROVIDER_ID
          override val displayName: String = "Device"

          override suspend fun synthesizeToAudioOrSpeak(
            text: String,
            voiceProfile: VoiceProfile,
            pitch: Float,
            rate: Float,
            outputFile: File?,
          ): TtsSynthesisResult {
            deviceSynthLanguages.add(voiceProfile.languageCode)
            val file = outputFile ?: File.createTempFile("dev_fb_", ".wav")
            file.parentFile?.mkdirs()
            file.writeBytes(WavAudioTools.encodePcmToWavBytes(ShortArray(400) { 800 }, 16_000, 1))
            return TtsSynthesisResult.AudioFile(file.absolutePath, providerId, "audio/wav")
          }

          override suspend fun getAvailableVoices(): List<VoiceProfile> = ModelDefaults.builtInPresetVoices
          override suspend fun testConnection(): ProviderTestResult = ProviderTestResult(true, providerId, 1L, "OK")
          override fun stop() = Unit
          override fun dispose() = Unit
        }

      val maleCalls = mutableListOf<String>()
      val malePreset =
        ModelDefaults.builtInCharacterPresets.first { it.id == "preset_male_deep" }.copy(
          preferredModelName = "bn-male-model",
          preferredLanguageCode = "bn-BD",
          dedicatedApiConfig =
            ApiProviderConfig(
              id = "api_male",
              name = "Male API",
              baseUrl = "https://male.example.com",
              defaultModel = "bn-male-model",
            ),
          lockVoiceAndApi = true,
        )
      val femalePreset =
        ModelDefaults.builtInCharacterPresets.first { it.id == "preset_female_soft" }.copy(
          preferredModelName = "bn-female-model",
          preferredLanguageCode = "bn-BD",
          dedicatedApiConfig =
            ApiProviderConfig(
              id = "api_female_down",
              name = "Female Offline API",
              baseUrl = "https://female-down.example.com",
              defaultModel = "bn-female-model",
            ),
          lockVoiceAndApi = true,
        )

      val router =
        TtsRouter(
          builtInProvider = deviceProvider,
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
                return if (cfg.id == "api_male") {
                  maleCalls.add(voiceProfile.remoteVoiceId.orEmpty())
                  val file = outputFile ?: File.createTempFile("male_api_", ".wav")
                  file.parentFile?.mkdirs()
                  file.writeBytes(WavAudioTools.encodePcmToWavBytes(ShortArray(400) { 1200 }, 16_000, 1))
                  TtsSynthesisResult.AudioFile(file.absolutePath, providerId, "audio/wav")
                } else {
                  TtsSynthesisResult.Failure(TtsErrorType.NETWORK, "Host unreachable")
                }
              }

              override suspend fun getAvailableVoices(): List<VoiceProfile> = emptyList()
              override suspend fun testConnection(): ProviderTestResult = ProviderTestResult(false, cfg.id, 1L, "Down")
              override fun stop() = Unit
              override fun dispose() = Unit
            }
          },
        )

      val player = FakeAudioPlayer()
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = player,
          scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Default),
          enableSingleLookaheadPrefetch = false,
        )

      controller.updateVoiceAndProviderContext(
        voices = ModelDefaults.builtInPresetVoices,
        providers = emptyList(),
        presets = listOf(malePreset, femalePreset),
      )

      val s1 =
        TextSegment(
          id = "seg_male",
          index = 0,
          speakerLabel = "Male",
          text = "নমস্কার বন্ধু",
          voiceProfileId = ModelDefaults.dedicatedVoiceProfileId(malePreset.id),
          pauseAfterMs = 0,
          appliedPresetId = malePreset.id,
          appliedPresetName = malePreset.name,
        )
      val s2 =
        TextSegment(
          id = "seg_female",
          index = 1,
          speakerLabel = "Female",
          text = "কেমন আছেন?",
          voiceProfileId = ModelDefaults.dedicatedVoiceProfileId(femalePreset.id),
          pauseAfterMs = 0,
          appliedPresetId = femalePreset.id,
          appliedPresetName = femalePreset.name,
        )
      controller.updateSegments(listOf(s1, s2))

      controller.play(0)
      var guard = 0
      while ((controller.playbackState.value.isPlaying || controller.playbackState.value.isGenerating || controller.segments.value.any { it.status != SegmentStatus.COMPLETED }) && guard < 120) {
        delay(20L)
        guard++
      }

      assertEquals(listOf("bn-male-model"), maleCalls)
      assertEquals(listOf("bn-BD"), deviceSynthLanguages)
      val resultSegments = controller.segments.value
      assertEquals(SegmentStatus.COMPLETED, resultSegments[0].status)
      assertEquals(null, resultSegments[0].fallbackStatusMessage)
      assertEquals(SegmentStatus.COMPLETED, resultSegments[1].status)
      assertTrue(resultSegments[1].fallbackStatusMessage?.contains("bn-BD") == true)
      assertEquals(2, player.playedPaths.size)
    }
}
