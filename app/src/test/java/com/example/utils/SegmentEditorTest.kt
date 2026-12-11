package com.example.utils

import com.example.models.SegmentStatus
import com.example.models.TextSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SegmentEditorTest {

  private fun sampleSegments(): List<TextSegment> =
    listOf(
      TextSegment(
        id = "s1",
        index = 0,
        speakerLabel = "Host",
        text = "First sentence. Second sentence here.",
        voiceProfileId = ModelDefaults.defaultEnglishVoice.id,
        pauseAfterMs = 300,
        status = SegmentStatus.READY,
        cachedAudioPath = "/cache/s1.wav",
      ),
      TextSegment(
        id = "s2",
        index = 1,
        speakerLabel = "Guest",
        text = "Thank you for having me.",
        voiceProfileId = ModelDefaults.defaultEnglishVoice.id,
        pauseAfterMs = 500,
        status = SegmentStatus.READY,
        cachedAudioPath = "/cache/s2.wav",
      ),
    )

  @Test
  fun `updating pause or speaker label preserves cached audio path`() {
    val segments = sampleSegments()
    val updated =
      SegmentEditor.updateSegment(
        segments = segments,
        segmentId = "s1",
        speakerLabel = "Narrator",
        pauseAfterMs = 800,
      )

    assertEquals("Narrator", updated[0].speakerLabel)
    assertEquals(800, updated[0].pauseAfterMs)
    assertEquals("/cache/s1.wav", updated[0].cachedAudioPath)
    assertEquals(SegmentStatus.READY, updated[0].status)
  }

  @Test
  fun `updating text voice pitch or rate invalidates cached audio`() {
    val segments = sampleSegments()

    val textChanged = SegmentEditor.updateSegment(segments, segmentId = "s1", text = "New text.")
    assertNull(textChanged[0].cachedAudioPath)
    assertEquals(SegmentStatus.PENDING, textChanged[0].status)
    assertEquals("/cache/s2.wav", textChanged[1].cachedAudioPath)

    val pitchChanged = SegmentEditor.updateSegment(segments, segmentId = "s2", pitchOverride = 1.3f)
    assertNull(pitchChanged[1].cachedAudioPath)
    assertEquals(SegmentStatus.PENDING, pitchChanged[1].status)
  }

  @Test
  fun `mergeWithNext combines adjacent segments and reindexes cleanly`() {
    val merged = SegmentEditor.mergeWithNext(sampleSegments(), firstIndex = 0)
    assertEquals(1, merged.size)
    assertEquals(0, merged[0].index)
    assertEquals("First sentence. Second sentence here. Thank you for having me.", merged[0].text)
    assertEquals(500, merged[0].pauseAfterMs)
    assertNull(merged[0].cachedAudioPath)
    assertEquals(SegmentStatus.PENDING, merged[0].status)
  }

  @Test
  fun `splitSegment splits at punctuation and preserves untouched neighbors`() {
    val split = SegmentEditor.splitSegment(sampleSegments(), index = 0)
    assertEquals(3, split.size)
    assertEquals(0, split[0].index)
    assertEquals(1, split[1].index)
    assertEquals(2, split[2].index)
    assertEquals("First sentence.", split[0].text)
    assertEquals("Second sentence here.", split[1].text)
    assertEquals("/cache/s2.wav", split[2].cachedAudioPath)
    assertEquals(SegmentStatus.READY, split[2].status)
  }
}
