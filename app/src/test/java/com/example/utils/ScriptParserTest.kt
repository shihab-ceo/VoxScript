package com.example.utils

import com.example.models.SegmentStatus
import com.example.models.VoiceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptParserTest {

  private val testVoices =
    listOf(
      ModelDefaults.defaultEnglishVoice,
      ModelDefaults.defaultBengaliVoice,
      VoiceProfile(
        id = "voice_alt_en",
        name = "Studio Host",
        languageCode = "en-GB",
        providerId = "device_tts",
        isBuiltIn = true,
      ),
    )

  @Test
  fun `parses inline speaker tags with colon dash and multi-line continuation`() {
    val script =
      """
      [Narrator]: Welcome to the story.
      It begins at dawn.

      [Voice 2] - Good morning everyone!
      [Studio Host]: Glad to be here. [Bengali]: স্বাগতম সবাইকে।
      """.trimIndent()

    val result =
      ScriptParser.parse(
        rawText = script,
        mode = ParseMode.SPEAKER_TAGS,
        availableVoices = testVoices,
        defaultVoiceId = ModelDefaults.defaultEnglishVoice.id,
      )

    assertEquals(4, result.segments.size)
    assertEquals("Narrator", result.segments[0].speakerLabel)
    assertEquals("Welcome to the story. It begins at dawn.", result.segments[0].text)
    assertEquals("Voice 2", result.segments[1].speakerLabel)
    assertEquals("Good morning everyone!", result.segments[1].text)
    assertEquals("Studio Host", result.segments[2].speakerLabel)
    assertEquals("voice_alt_en", result.segments[2].voiceProfileId)
    assertEquals("Bengali", result.segments[3].speakerLabel)
    assertEquals(ModelDefaults.defaultBengaliVoice.id, result.segments[3].voiceProfileId)
  }

  @Test
  fun `handles malformed brackets empty tags and blank lines safely`() {
    val script =
      """

      [Unclosed tag: still keeps this text

      [   ]: Blank tag keeps text too

      [Valid] -
      Next line belongs to Valid.
      """.trimIndent()

    val result =
      ScriptParser.parse(
        rawText = script,
        mode = ParseMode.SPEAKER_TAGS,
        availableVoices = testVoices,
      )

    assertEquals(3, result.segments.size)
    assertTrue(result.segments[0].text.contains("Unclosed tag: still keeps this text"))
    assertEquals("Blank tag keeps text too", result.segments[1].text)
    assertEquals("Valid", result.segments[2].speakerLabel)
    assertEquals("Next line belongs to Valid.", result.segments[2].text)
  }

  @Test
  fun `parses paragraphs and lines modes cleanly`() {
    val input =
      """
      First paragraph line one
      First paragraph line two

      Second paragraph here
      """.trimIndent()

    val paragraphResult = ScriptParser.parse(input, mode = ParseMode.PARAGRAPHS, availableVoices = testVoices)
    assertEquals(2, paragraphResult.segments.size)
    assertEquals("First paragraph line one First paragraph line two", paragraphResult.segments[0].text)
    assertEquals("Second paragraph here", paragraphResult.segments[1].text)

    val linesResult = ScriptParser.parse(input, mode = ParseMode.LINES, availableVoices = testVoices)
    assertEquals(3, linesResult.segments.size)
    assertEquals("First paragraph line one", linesResult.segments[0].text)
    assertEquals("First paragraph line two", linesResult.segments[1].text)
    assertEquals("Second paragraph here", linesResult.segments[2].text)
  }

  @Test
  fun `reparse preserves existing cache for unchanged segments`() {
    val initial =
      ScriptParser.parse(
        rawText = "[Narrator]: Line one\n[Narrator]: Line two",
        mode = ParseMode.SPEAKER_TAGS,
        availableVoices = testVoices,
      ).segments

    val cachedFirst =
      initial[0].copy(
        cachedAudioPath = "/cache/line_one.wav",
        status = SegmentStatus.READY,
      )

    val reparsed =
      ScriptParser.parsePreservingCache(
        rawText = "[Narrator]: Line one\n[Narrator]: Line two updated",
        existingSegments = listOf(cachedFirst, initial[1]),
        mode = ParseMode.SPEAKER_TAGS,
        availableVoices = testVoices,
      )

    assertEquals(2, reparsed.segments.size)
    assertEquals("/cache/line_one.wav", reparsed.segments[0].cachedAudioPath)
    assertEquals(SegmentStatus.READY, reparsed.segments[0].status)
    assertEquals(null, reparsed.segments[1].cachedAudioPath)
    assertEquals(SegmentStatus.PENDING, reparsed.segments[1].status)
  }

  @Test
  fun `auto maps character speaker tags to presets and matching voice profiles cleanly`() {
    val multiVoices =
      listOf(
        ModelDefaults.defaultEnglishVoice,
        ModelDefaults.defaultBengaliVoice,
        VoiceProfile("api_onyx", "OpenAI: Onyx • Male", "en-US", "api_1", remoteVoiceId = "onyx", isBuiltIn = false),
        VoiceProfile("api_nova", "OpenAI: Nova • Female", "en-US", "api_1", remoteVoiceId = "nova", isBuiltIn = false),
        VoiceProfile("api_shimmer", "OpenAI: Shimmer • Bright", "en-US", "api_1", remoteVoiceId = "shimmer", isBuiltIn = false),
        VoiceProfile("api_alloy", "OpenAI: Alloy • Narrator", "en-US", "api_1", remoteVoiceId = "alloy", isBuiltIn = false),
        VoiceProfile("api_fable", "OpenAI: Fable • Elder", "en-US", "api_1", remoteVoiceId = "fable", isBuiltIn = false),
      )

    val script =
      """
      [Narrator]: Welcome to the studio story.
      [Male]: Who is knocking at the gate?
      [Female]: It is only me, carrying news.
      [Child]: Look! The lanterns are glowing!
      [Dramatic]: Beware the storm beyond the ridge.
      [Male]: স্বাগতম প্রিয় বন্ধু।
      """.trimIndent()

    val parsed =
      ScriptParser.parse(
        rawText = script,
        mode = ParseMode.SPEAKER_TAGS,
        availableVoices = multiVoices,
      )

    assertEquals(6, parsed.segments.size)

    assertEquals("Narrator", parsed.segments[0].appliedPresetName)
    assertEquals("api_alloy", parsed.segments[0].voiceProfileId)
    assertEquals(1.00f, parsed.segments[0].pitchOverride!!, 0.02f)

    assertEquals("Male", parsed.segments[1].appliedPresetName)
    assertEquals("api_onyx", parsed.segments[1].voiceProfileId)
    assertTrue(parsed.segments[1].pitchOverride!! in 0.90f..1.00f)

    assertEquals("Female", parsed.segments[2].appliedPresetName)
    assertEquals("api_nova", parsed.segments[2].voiceProfileId)
    assertTrue(parsed.segments[2].pitchOverride!! in 1.00f..1.08f)

    assertEquals("Child", parsed.segments[3].appliedPresetName)
    assertEquals("api_shimmer", parsed.segments[3].voiceProfileId)
    assertTrue(parsed.segments[3].pitchOverride!! in 1.05f..1.22f)

    // [Dramatic] maps to Elder preset with longer pause
    assertEquals("Elder", parsed.segments[4].appliedPresetName)
    assertEquals("api_fable", parsed.segments[4].voiceProfileId)
    assertEquals(650, parsed.segments[4].pauseAfterMs)

    // Bengali text with [Male] still assigns Male preset while remaining crash-free and bounded
    assertEquals("Male", parsed.segments[5].appliedPresetName)
    assertTrue(parsed.segments[5].pitchOverride!! in 0.85f..1.20f)
  }
}

