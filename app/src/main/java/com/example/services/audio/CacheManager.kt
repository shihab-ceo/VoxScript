package com.example.services.audio

import androidx.compose.runtime.Immutable
import com.example.models.TextSegment
import com.example.models.VoiceProfile
import com.example.utils.ModelDefaults
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class CacheStats(
  val fileCount: Int = 0,
  val totalBytes: Long = 0L,
) {
  val formattedSize: String
    get() =
      when {
        totalBytes < 1024L -> "$totalBytes B"
        totalBytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", totalBytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", totalBytes / (1024.0 * 1024.0))
      }
}

/**
 * Local audio cache manager with deterministic SHA-256 cache keys, atomic file writes,
 * storage inspection, bounded LRU eviction, and clean cache clearing.
 */
class CacheManager(
  cacheRootDir: File,
  private val maxCacheBytes: Long = DEFAULT_MAX_CACHE_BYTES,
) {
  val cacheDir: File = File(cacheRootDir, AudioEngineConstants.AUDIO_CACHE_DIR_NAME)

  private val supportedExtensions = listOf("audio", "mp3", "wav", "ogg")

  /**
   * Computes a deterministic SHA-256 cache key from normalized text, language,
   * character profile, voice/provider/model identity, effective rate, and effective pitch.
   */
  fun computeCacheKey(
    text: String,
    languageCode: String,
    voiceId: String,
    providerId: String,
    remoteVoiceId: String?,
    rate: Float,
    pitch: Float,
    characterProfileKey: String = "",
    modelId: String? = null,
    voiceSettingsKey: String = "",
  ): String {
    val normalizedText = text.trim().replace(multiWhitespaceRegex, " ")
    val normalizedLang = languageCode.trim().lowercase(Locale.US)
    val clampedRate = String.format(Locale.US, "%.2f", ModelDefaults.clampRate(rate))
    val clampedPitch = String.format(Locale.US, "%.2f", ModelDefaults.clampPitch(pitch))

    val parts =
      mutableListOf(
        normalizedText,
        normalizedLang,
        providerId.trim(),
        voiceId.trim(),
        remoteVoiceId.orEmpty().trim(),
        clampedRate,
        clampedPitch,
        characterProfileKey.trim(),
      )
    val cleanModel = modelId.orEmpty().trim()
    val cleanSettings = voiceSettingsKey.trim()
    if (cleanModel.isNotEmpty() || cleanSettings.isNotEmpty()) {
      parts.add(cleanModel)
      parts.add(cleanSettings)
    }
    val rawSignature = parts.joinToString(separator = "|")

    val digest =
      MessageDigest.getInstance("SHA-256").digest(rawSignature.toByteArray(Charsets.UTF_8))
    return buildString(digest.size * 2) {
      for (b in digest) {
        append(String.format(Locale.US, "%02x", b))
      }
    }
  }

  fun computeCacheKey(
    segment: TextSegment,
    voiceProfile: VoiceProfile,
    characterProfileKey: String = segment.appliedPresetId.orEmpty(),
  ): String {
    val isDefaultTuning =
      voiceProfile.stability == VoiceProfile.DEFAULT_STABILITY &&
        voiceProfile.similarityBoost == VoiceProfile.DEFAULT_SIMILARITY_BOOST &&
        voiceProfile.style == VoiceProfile.DEFAULT_STYLE &&
        voiceProfile.useSpeakerBoost == VoiceProfile.DEFAULT_SPEAKER_BOOST
    val settingsKey =
      if (voiceProfile.isBuiltIn || isDefaultTuning) {
        ""
      } else {
        String.format(
          Locale.US,
          "%.2f|%.2f|%.2f|%s",
          voiceProfile.stability,
          voiceProfile.similarityBoost,
          voiceProfile.style,
          voiceProfile.useSpeakerBoost,
        )
      }
    return computeCacheKey(
      text = segment.text,
      languageCode = voiceProfile.languageCode,
      voiceId = voiceProfile.id,
      providerId = voiceProfile.providerId,
      remoteVoiceId = voiceProfile.remoteVoiceId,
      rate = segment.rateOverride ?: voiceProfile.rate,
      pitch = segment.pitchOverride ?: voiceProfile.pitch,
      characterProfileKey = characterProfileKey,
      modelId = voiceProfile.modelId,
      voiceSettingsKey = settingsKey,
    )
  }

  /** Returns an existing non-empty cached audio file for [cacheKey], or null if missing. */
  suspend fun getCachedFile(cacheKey: String): File? =
    withContext(Dispatchers.IO) {
      if (!cacheDir.exists()) return@withContext null
      for (ext in supportedExtensions) {
        val candidate = File(cacheDir, "$cacheKey.$ext")
        if (candidate.exists() && candidate.isFile && candidate.length() > 0L) {
          candidate.setLastModified(System.currentTimeMillis())
          return@withContext candidate
        }
      }
      null
    }

  /** Resolves a target output [File] path for synthesizing [cacheKey] into the cache directory. */
  fun resolveTargetFile(cacheKey: String, extension: String = "audio"): File {
    if (!cacheDir.exists()) {
      cacheDir.mkdirs()
    }
    val safeExt = extension.trim().trimStart('.').ifEmpty { "audio" }
    return File(cacheDir, "$cacheKey.$safeExt")
  }

  /** Atomically writes [bytes] to cache under [cacheKey] and enforces [maxCacheBytes]. */
  suspend fun putBytes(
    cacheKey: String,
    bytes: ByteArray,
    extension: String = "mp3",
  ): File =
    withContext(Dispatchers.IO) {
      if (!cacheDir.exists()) {
        cacheDir.mkdirs()
      }
      val target = resolveTargetFile(cacheKey, extension)
      val temp = File(cacheDir, "$cacheKey.tmp")
      temp.writeBytes(bytes)
      if (target.exists()) {
        target.delete()
      }
      if (!temp.renameTo(target)) {
        temp.copyTo(target, overwrite = true)
        temp.delete()
      }
      evictIfNeededInternal()
      target
    }

  /** Inspects current cached file count and total size in bytes. */
  suspend fun inspectStats(): CacheStats =
    withContext(Dispatchers.IO) {
      if (!cacheDir.exists()) return@withContext CacheStats()
      val files = cacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }.orEmpty()
      val totalBytes = files.sumOf { it.length() }
      CacheStats(fileCount = files.size, totalBytes = totalBytes)
    }

  /** Removes oldest cached files if total size exceeds [maxBytes]. */
  suspend fun evictIfExceeds(maxBytes: Long = maxCacheBytes): Int =
    withContext(Dispatchers.IO) {
      evictIfNeededInternal(maxBytes)
    }

  /** Deletes a single cached entry for [cacheKey], returning true if any file was deleted. */
  suspend fun invalidate(cacheKey: String): Boolean =
    withContext(Dispatchers.IO) {
      if (!cacheDir.exists()) return@withContext false
      var deletedAny = false
      for (ext in supportedExtensions) {
        val candidate = File(cacheDir, "$cacheKey.$ext")
        if (candidate.exists() && candidate.delete()) {
          deletedAny = true
        }
      }
      deletedAny
    }

  /** Clears all cached audio files cleanly and returns the number of files deleted. */
  suspend fun clearCache(): Int =
    withContext(Dispatchers.IO) {
      if (!cacheDir.exists()) return@withContext 0
      val files = cacheDir.listFiles().orEmpty()
      var removed = 0
      for (file in files) {
        if (file.isFile && file.delete()) {
          removed++
        }
      }
      removed
    }

  private fun evictIfNeededInternal(limitBytes: Long = maxCacheBytes): Int {
    if (!cacheDir.exists() || limitBytes <= 0L) return 0
    val files =
      cacheDir
        .listFiles()
        ?.filter { it.isFile && !it.name.endsWith(".tmp") }
        ?.sortedBy { it.lastModified() }
        ?: return 0

    var total = files.sumOf { it.length() }
    var removed = 0
    for (file in files) {
      if (total <= limitBytes) break
      val len = file.length()
      if (file.delete()) {
        total -= len
        removed++
      }
    }
    return removed
  }

  companion object {
    const val DEFAULT_MAX_CACHE_BYTES = 50L * 1024L * 1024L // 50 MB budget for low-storage phones
    private val multiWhitespaceRegex = Regex("\\s+")
  }
}
