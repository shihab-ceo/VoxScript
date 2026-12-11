package com.example.services.audio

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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WavAudioStitcherTest {

  private class ToneWavFakeProvider : TtsProvider {
    override val providerId: String = TtsEngineConstants.BUILT_IN_PROVIDER_ID
    override val displayName: String = "Tone WAV Fake"

    override suspend fun synthesizeToAudioOrSpeak(
      text: String,
      voiceProfile: VoiceProfile,
      pitch: Float,
      rate: Float,
      outputFile: File?,
    ): TtsSynthesisResult {
      val file = outputFile ?: File.createTempFile("tone_", ".wav")
      file.parentFile?.mkdirs()
      // Write a valid 100ms 16kHz mono PCM WAV
      val samples = ShortArray(1600) { idx -> if (idx % 2 == 0) 3000 else -3000 }
      file.writeBytes(WavAudioTools.encodePcmToWavBytes(samples, sampleRate = 16_000, channels = 1))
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

  @Test
  fun `wav encode and parse roundtrips sample rate channels and samples`() {
    val samples = ShortArray(400) { i -> ((i * 50) % 10000).toShort() }
    val bytes = WavAudioTools.encodePcmToWavBytes(samples, sampleRate = 22_050, channels = 1)
    val temp = Files.createTempFile("wav_roundtrip_", ".wav").toFile().apply { deleteOnExit() }
    temp.writeBytes(bytes)

    val parsed = WavAudioTools.parseWavFile(temp)
    assertNotNull(parsed)
    assertEquals(22_050, parsed!!.sampleRate)
    assertEquals(1, parsed.channels)
    assertEquals(400, parsed.pcm16Samples.size)
    assertEquals(samples[15], parsed.pcm16Samples[15])
  }

  @Test
  fun `stitches mixed sample rate wav files with silence pause gaps`() = runBlocking {
    val dir = Files.createTempDirectory("wav_stitch_test").toFile().apply { deleteOnExit() }
    val seg1File = File(dir, "seg1.wav")
    val seg2File = File(dir, "seg2.wav")

    // Segment 1: 100ms @ 16kHz mono (1600 samples)
    seg1File.writeBytes(
      WavAudioTools.encodePcmToWavBytes(ShortArray(1600) { 4000 }, sampleRate = 16_000, channels = 1)
    )
    // Segment 2: 100ms @ 24kHz stereo (2400 frames * 2 channels)
    seg2File.writeBytes(
      WavAudioTools.encodePcmToWavBytes(ShortArray(4800) { -4000 }, sampleRate = 24_000, channels = 2)
    )

    val outWav = File(dir, "stitched.wav")
    val exporter = RealAudioStitcherExporter(compressedDecoder = { null })
    val result =
      exporter.exportCombinedAudio(
        segments =
          listOf(
            ExportableSegmentAudio(0, seg1File.absolutePath, pauseAfterMs = 250),
            ExportableSegmentAudio(1, seg2File.absolutePath, pauseAfterMs = 0),
          ),
        outputFile = outWav,
      )

    assertTrue(result is AudioExportResult.Success)
    val success = result as AudioExportResult.Success
    assertEquals(2, success.segmentCount)
    assertEquals("audio/wav", success.mimeType)

    val stitched = WavAudioTools.parseWavFile(outWav)!!
    assertEquals(16_000, stitched.sampleRate)
    assertEquals(1, stitched.channels)
    // Expected: 1600 (seg1) + 4000 (250ms @ 16kHz) + ~1600 (seg2 resampled from 24kHz stereo) = ~7200 samples
    assertTrue(stitched.pcm16Samples.size in 7100..7300)
    // Verify silence region mid-gap (sample index 3000 is inside 1600..5600 gap) is 0
    assertEquals(0.toShort(), stitched.pcm16Samples[3000])
  }

  @Test
  fun `controller exportSingleSegment and exportFullScript synthesize uncached segments and export wav`() =
    runBlocking {
      val dir = Files.createTempDirectory("ctrl_export_test").toFile().apply { deleteOnExit() }
      val cacheManager = CacheManager(File(dir, "cache"))
      val router = TtsRouter(builtInProvider = ToneWavFakeProvider())
      val controller =
        SequentialPlaybackController(
          ttsRouter = router,
          cacheManager = cacheManager,
          audioPlayer = IdleAudioPlayer(),
          exportHook = RealAudioStitcherExporter(compressedDecoder = { null }),
          scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Default),
          enableSingleLookaheadPrefetch = false,
        )

      val s1 = TextSegment("s1", 0, "Narrator", "Hello world", ModelDefaults.defaultEnglishVoice.id, pauseAfterMs = 200)
      val s2 = TextSegment("s2", 1, "Voice 2", "Second line", ModelDefaults.defaultEnglishVoice.id, pauseAfterMs = 0)
      controller.updateSegments(listOf(s1, s2))

      val singleOut = File(dir, "single.wav")
      val singleRes = controller.exportSingleSegment("s1", singleOut)
      assertTrue(singleRes is AudioExportResult.Success)
      assertTrue(singleOut.exists() && singleOut.length() > 44L)

      val fullOut = File(dir, "full.wav")
      val fullRes = controller.exportFullScript(fullOut)
      assertTrue(fullRes is AudioExportResult.Success)
      assertEquals(2, (fullRes as AudioExportResult.Success).segmentCount)
      val parsedFull = WavAudioTools.parseWavFile(fullOut)!!
      // 1600 + 3200 (200ms) + 1600 = 6400 samples
      assertEquals(6400, parsedFull.pcm16Samples.size)
    }
}
