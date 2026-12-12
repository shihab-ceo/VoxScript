package com.example.services.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Outcome of playing a single synthesized audio file. */
sealed interface AudioPlayResult {
  data object Completed : AudioPlayResult
  data object Stopped : AudioPlayResult
  data class Error(val message: String) : AudioPlayResult
}

/**
 * Lightweight audio playback interface for synthesized audio files, enabling zero-bloat
 * native playback on Android and deterministic testing in JVM unit tests.
 */
interface SegmentAudioPlayer {
  suspend fun playFile(filePath: String): AudioPlayResult
  suspend fun playFileFrom(filePath: String, startPositionMs: Int): AudioPlayResult = playFile(filePath)
  fun pause()
  fun resume()
  fun stop()
  fun release()
  fun currentPositionMs(): Int = 0
  fun durationMs(): Int = 0
  fun isAudioPlaying(): Boolean = false
  fun isAudioPaused(): Boolean = false
  fun seekTo(positionMs: Int) = Unit
}

/**
 * Low-overhead native Android [MediaPlayer] implementation.
 * Releases underlying native decoder resources immediately after each segment completes or stops.
 */
class AndroidMediaPlayerAdapter : SegmentAudioPlayer {
  @Volatile
  private var mediaPlayer: MediaPlayer? = null

  @Volatile
  private var activeCallback: ((AudioPlayResult) -> Unit)? = null

  @Volatile
  private var isPausedState = false

  @Volatile
  private var isPreparedState = false

  @Volatile
  private var preparedDurationMs = 0

  @Volatile
  private var lastKnownPositionMs = 0

  override suspend fun playFile(filePath: String): AudioPlayResult =
    playFileFrom(filePath, startPositionMs = 0)

  override suspend fun playFileFrom(filePath: String, startPositionMs: Int): AudioPlayResult {
    val file = File(filePath)
    if (!file.exists() || file.length() <= 0L) {
      return AudioPlayResult.Error("Audio file missing or empty: $filePath")
    }

    stop()

    return suspendCancellableCoroutine { continuation ->
      val player = MediaPlayer()
      mediaPlayer = player
      isPausedState = false
      isPreparedState = false
      preparedDurationMs = 0
      lastKnownPositionMs = startPositionMs.coerceAtLeast(0)

      fun finish(result: AudioPlayResult) {
        activeCallback = null
        releasePlayerInstance(player)
        if (continuation.isActive) {
          continuation.resume(result)
        }
      }

      activeCallback = { result -> finish(result) }

      continuation.invokeOnCancellation {
        activeCallback = null
        releasePlayerInstance(player)
      }

      try {
        player.setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        )
        player.setDataSource(filePath)
        player.setOnCompletionListener {
          activeCallback?.invoke(AudioPlayResult.Completed)
        }
        player.setOnErrorListener { _, what, extra ->
          activeCallback?.invoke(AudioPlayResult.Error("MediaPlayer error ($what/$extra)"))
          true
        }
        player.setOnPreparedListener { prepared ->
          if (!continuation.isActive) {
            releasePlayerInstance(prepared)
          } else {
            isPreparedState = true
            val total = runCatching { prepared.duration }.getOrDefault(0).coerceAtLeast(0)
            preparedDurationMs = total
            val targetStart = lastKnownPositionMs.coerceIn(0, total.coerceAtLeast(0))
            if (targetStart > 0 && total > 0) {
              runCatching { prepared.seekTo(targetStart) }
            }
            if (!isPausedState) {
              prepared.start()
            }
          }
        }
        player.prepareAsync()
      } catch (e: Exception) {
        finish(AudioPlayResult.Error(e.localizedMessage ?: "Failed to play audio file"))
      }
    }
  }

  override fun pause() {
    isPausedState = true
    runCatching {
      val player = mediaPlayer
      if (player != null && isPreparedState && player.isPlaying) {
        lastKnownPositionMs = runCatching { player.currentPosition }.getOrDefault(lastKnownPositionMs)
        player.pause()
      }
    }
  }

  override fun resume() {
    isPausedState = false
    runCatching {
      val player = mediaPlayer
      if (player != null && isPreparedState && !player.isPlaying) {
        player.start()
      }
    }
  }

  override fun stop() {
    isPausedState = false
    isPreparedState = false
    preparedDurationMs = 0
    lastKnownPositionMs = 0
    val cb = activeCallback
    activeCallback = null
    cb?.invoke(AudioPlayResult.Stopped)
    mediaPlayer?.let { releasePlayerInstance(it) }
  }

  override fun release() {
    stop()
  }

  override fun currentPositionMs(): Int {
    val player = mediaPlayer
    if (player != null && isPreparedState) {
      val pos = runCatching { player.currentPosition }.getOrNull()
      if (pos != null && pos >= 0) {
        lastKnownPositionMs = pos
        return pos
      }
    }
    return lastKnownPositionMs
  }

  override fun durationMs(): Int {
    val player = mediaPlayer
    if (player != null && isPreparedState) {
      val dur = runCatching { player.duration }.getOrNull()
      if (dur != null && dur > 0) {
        preparedDurationMs = dur
        return dur
      }
    }
    return preparedDurationMs
  }

  override fun isAudioPlaying(): Boolean {
    val player = mediaPlayer ?: return false
    return isPreparedState && runCatching { player.isPlaying }.getOrDefault(false)
  }

  override fun isAudioPaused(): Boolean = isPausedState && mediaPlayer != null

  override fun seekTo(positionMs: Int) {
    val safeTarget =
      if (preparedDurationMs > 0) {
        positionMs.coerceIn(0, preparedDurationMs)
      } else {
        positionMs.coerceAtLeast(0)
      }
    lastKnownPositionMs = safeTarget
    val player = mediaPlayer
    if (player != null && isPreparedState) {
      runCatching { player.seekTo(safeTarget) }
    }
  }

  private fun releasePlayerInstance(player: MediaPlayer) {
    if (mediaPlayer === player) {
      mediaPlayer = null
      isPreparedState = false
    }
    runCatching {
      if (player.isPlaying) {
        player.stop()
      }
    }
    runCatching { player.reset() }
    runCatching { player.release() }
  }
}
