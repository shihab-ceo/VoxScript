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
  fun pause()
  fun resume()
  fun stop()
  fun release()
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

  override suspend fun playFile(filePath: String): AudioPlayResult {
    val file = File(filePath)
    if (!file.exists() || file.length() <= 0L) {
      return AudioPlayResult.Error("Audio file missing or empty: $filePath")
    }

    stop()

    return suspendCancellableCoroutine { continuation ->
      val player = MediaPlayer()
      mediaPlayer = player
      isPausedState = false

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
          } else if (!isPausedState) {
            prepared.start()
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
      if (player != null && player.isPlaying) {
        player.pause()
      }
    }
  }

  override fun resume() {
    isPausedState = false
    runCatching {
      val player = mediaPlayer
      if (player != null && !player.isPlaying) {
        player.start()
      }
    }
  }

  override fun stop() {
    isPausedState = false
    val cb = activeCallback
    activeCallback = null
    cb?.invoke(AudioPlayResult.Stopped)
    mediaPlayer?.let { releasePlayerInstance(it) }
  }

  override fun release() {
    stop()
  }

  private fun releasePlayerInstance(player: MediaPlayer) {
    if (mediaPlayer === player) {
      mediaPlayer = null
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
