package com.example.services.audio

import com.example.models.SegmentStatus
import com.example.models.TextSegment
import com.example.models.VoiceProfile
import com.example.services.tts.ProviderTestResult
import com.example.services.tts.TtsEngineConstants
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
}
