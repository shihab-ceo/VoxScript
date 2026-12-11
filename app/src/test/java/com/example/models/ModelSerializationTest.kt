package com.example.models

import com.example.utils.ModelDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelSerializationTest {

  @Test
  fun `voice profile supports copy equality and json round trip`() {
    val original = ModelDefaults.defaultEnglishVoice
    val modified = original.copy(pitch = 1.25f, rate = 0.9f)

    assertNotEquals(original, modified)
    assertEquals(1.25f, modified.pitch, 0.001f)

    val json = ModelJsonSerializer.toJson(modified)
    val decoded = ModelJsonSerializer.voiceProfileFromJson(json)
    assertEquals(modified, decoded)
  }

  @Test
  fun `text segment supports copy equality and json round trip`() {
    val segment =
      TextSegment(
        id = "seg_1",
        index = 0,
        speakerLabel = "Narrator",
        text = "Welcome to VoxScript.",
        voiceProfileId = ModelDefaults.defaultEnglishVoice.id,
        pauseAfterMs = 450,
        status = SegmentStatus.READY,
        cachedAudioPath = "/cache/seg_1.wav",
      )
    val updated = segment.copy(status = SegmentStatus.PLAYING)

    assertNotEquals(segment, updated)
    val decoded = ModelJsonSerializer.textSegmentFromJson(ModelJsonSerializer.toJson(updated))
    assertEquals(updated, decoded)
  }

  @Test
  fun `api provider config supports copy equality and json round trip`() {
    val config =
      ApiProviderConfig(
        id = "custom_1",
        name = "Local Piper HTTP",
        baseUrl = "http://127.0.0.1:5000",
        apiKey = "",
        defaultModel = "en_US-lessac-medium",
        endpointPath = "/api/tts",
        requestTemplateType = RequestTemplateType.GENERIC_JSON,
        enabled = true,
        priority = 1,
        timeoutMs = 12_000L,
      )
    val sanitized = ModelDefaults.sanitize(config.copy(baseUrl = "http://127.0.0.1:5000/"))
    assertEquals("http://127.0.0.1:5000", sanitized.baseUrl)

    val listJson = ModelJsonSerializer.apiProviderConfigsToJson(listOf(sanitized))
    val decodedList = ModelJsonSerializer.apiProviderConfigsFromJson(listJson)
    assertEquals(listOf(sanitized), decodedList)
  }

  @Test
  fun `playback state calculates progress fraction safely`() {
    val idle = PlaybackState()
    assertEquals(0f, idle.progressFraction, 0.001f)

    val active = PlaybackState(isPlaying = true, currentSegmentIndex = 1, totalSegments = 4)
    assertTrue(active.hasActiveSession)
    assertEquals(0.5f, active.progressFraction, 0.001f)

    val decoded = ModelJsonSerializer.playbackStateFromJson(ModelJsonSerializer.toJson(active))
    assertEquals(active, decoded)
  }
}
