package com.example.services.audio

import com.example.models.TextSegment
import com.example.utils.ModelDefaults
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheManagerTest {

  @Test
  fun `cache key is deterministic for normalized text and sensitive to voice rate pitch`() {
    val root = Files.createTempDirectory("vox_cache_key_test").toFile().apply { deleteOnExit() }
    val cache = CacheManager(root)
    val voice = ModelDefaults.defaultEnglishVoice

    val k1 = cache.computeCacheKey("  Hello   world  ", voice.languageCode, voice.id, voice.providerId, null, 1.0f, 1.0f)
    val k2 = cache.computeCacheKey("Hello world", voice.languageCode, voice.id, voice.providerId, null, 1.0f, 1.0f)
    assertEquals(k1, k2)

    val kRate = cache.computeCacheKey("Hello world", voice.languageCode, voice.id, voice.providerId, null, 1.25f, 1.0f)
    val kPitch = cache.computeCacheKey("Hello world", voice.languageCode, voice.id, voice.providerId, null, 1.0f, 0.85f)
    val kLang = cache.computeCacheKey("Hello world", "bn-BD", voice.id, voice.providerId, null, 1.0f, 1.0f)
    assertNotEquals(k1, kRate)
    assertNotEquals(k1, kPitch)
    assertNotEquals(k1, kLang)

    val seg = TextSegment("id1", 0, "Host", "Hello world", voice.id)
    assertEquals(k1, cache.computeCacheKey(seg, voice))

    val segMale = seg.copy(appliedPresetId = "preset_male_deep")
    val segElder = seg.copy(appliedPresetId = "preset_elder")
    val kMale = cache.computeCacheKey(segMale, voice)
    val kElder = cache.computeCacheKey(segElder, voice)
    assertNotEquals(k1, kMale)
    assertNotEquals(kMale, kElder)

    val elevenV4 =
      voice.copy(
        id = "eleven_v1",
        providerId = "eleven",
        remoteVoiceId = "21m00",
        languageCode = "bn",
        isBuiltIn = false,
        modelId = "eleven_v4",
      )
    val elevenV3 = elevenV4.copy(modelId = "eleven_v3")
    val elevenTuned = elevenV4.copy(stability = 0.85f)
    assertNotEquals(cache.computeCacheKey(seg, elevenV4), cache.computeCacheKey(seg, elevenV3))
    assertNotEquals(cache.computeCacheKey(seg, elevenV4), cache.computeCacheKey(seg, elevenTuned))
  }

  @Test
  fun `putBytes inspectStats evict and clearCache work cleanly`() = runBlocking {
    val root = Files.createTempDirectory("vox_cache_ops_test").toFile().apply { deleteOnExit() }
    val cache = CacheManager(root, maxCacheBytes = 15L)

    cache.putBytes("key1", ByteArray(10) { 1 })
    Thread.sleep(15)
    cache.putBytes("key2", ByteArray(10) { 2 })

    // key1 should be evicted because 10 + 10 > 15
    assertNull(cache.getCachedFile("key1"))
    assertNotNull(cache.getCachedFile("key2"))

    val stats = cache.inspectStats()
    assertEquals(1, stats.fileCount)
    assertEquals(10L, stats.totalBytes)
    assertTrue(stats.formattedSize.contains("B"))

    val cleared = cache.clearCache()
    assertEquals(1, cleared)
    assertEquals(0, cache.inspectStats().fileCount)
  }
}
