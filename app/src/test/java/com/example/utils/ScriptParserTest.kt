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
}
