package com.example.services.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.compose.runtime.Immutable
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Metadata for a cached segment audio asset eligible for stitching/export. */
@Immutable
data class ExportableSegmentAudio(
  val segmentIndex: Int,
  val filePath: String,
  val pauseAfterMs: Int,
)

/** Result of invoking the audio stitching/export hook. */
sealed interface AudioExportResult {
  @Immutable
  data class Success(
    val outputFilePath: String,
    val segmentCount: Int,
    val totalBytes: Long,
    val mimeType: String = "audio/wav",
  ) : AudioExportResult

  @Immutable
  data class Unavailable(val reason: String) : AudioExportResult

  @Immutable
  data class Failure(val message: String) : AudioExportResult
}

/**
 * Clean extension hook for multi-segment audio stitching and file export
 * without modifying [SequentialPlaybackController] queue orchestration.
 */
interface AudioStitcherExporter {
  val isSupported: Boolean

  suspend fun exportCombinedAudio(
    segments: List<ExportableSegmentAudio>,
    outputFile: File,
  ): AudioExportResult
}

/**
 * Lightweight placeholder hook kept for tests or environments without an export implementation.
 */
class PendingAudioExportHook : AudioStitcherExporter {
  override val isSupported: Boolean = false

  override suspend fun exportCombinedAudio(
    segments: List<ExportableSegmentAudio>,
    outputFile: File,
  ): AudioExportResult =
    AudioExportResult.Unavailable(
      reason = "Audio stitching/export module is not yet attached (${segments.size} segment(s) ready)."
    )
}

/**
 * Production multi-segment audio stitcher and exporter.
 * - For single-file export, preserves native WAV/MP3 format cleanly.
 * - For multi-segment stitching, decodes segments to 16-bit PCM (natively for WAV, and via
 *   [compressedDecoder] on Android for MP3/OGG), normalizes sample rate/channels, inserts
 *   exact silence gaps for [ExportableSegmentAudio.pauseAfterMs], and writes a unified WAV file.
 */
class RealAudioStitcherExporter(
  private val compressedDecoder: suspend (File) -> DecodedPcmAudio? = ::decodeWithAndroidMediaCodec,
) : AudioStitcherExporter {

  override val isSupported: Boolean = true

  override suspend fun exportCombinedAudio(
    segments: List<ExportableSegmentAudio>,
    outputFile: File,
  ): AudioExportResult =
    withContext(Dispatchers.IO) {
      val validFiles =
        segments.mapNotNull { seg ->
          val f = File(seg.filePath)
          if (f.exists() && f.length() > 0L) seg to f else null
        }

      if (validFiles.isEmpty()) {
        return@withContext AudioExportResult.Failure("No synthesized audio files available to export.")
      }

      runCatching {
        outputFile.parentFile?.mkdirs()

        // Single-segment export: copy directly preserving native format (.wav or .mp3)
        if (validFiles.size == 1) {
          val (_, sourceFile) = validFiles.first()
          val format = WavAudioTools.detectFormat(sourceFile)
          sourceFile.copyTo(outputFile, overwrite = true)
          return@withContext AudioExportResult.Success(
            outputFilePath = outputFile.absolutePath,
            segmentCount = 1,
            totalBytes = outputFile.length(),
            mimeType = format.mimeType,
          )
        }

        // Multi-segment stitching: decode each segment to PCM and stitch with silence gaps
        val pcmParts = ArrayList<Pair<DecodedPcmAudio, Int>>(validFiles.size)
        var allDecoded = true
        for ((seg, file) in validFiles) {
          val decoded =
            WavAudioTools.parseWavFile(file)
              ?: runCatching { compressedDecoder(file) }.getOrNull()
          if (decoded == null || decoded.pcm16Samples.isEmpty()) {
            allDecoded = false
            break
          }
          pcmParts.add(decoded to seg.pauseAfterMs)
        }

        if (allDecoded && pcmParts.isNotEmpty()) {
          val totalBytes = WavAudioTools.writeStitchedWav(pcmParts, outputFile)
          return@withContext AudioExportResult.Success(
            outputFilePath = outputFile.absolutePath,
            segmentCount = validFiles.size,
            totalBytes = totalBytes,
            mimeType = "audio/wav",
          )
        }

        // Fallback if all segments are raw MP3 streams and compressed decoder wasn't available
        val allMp3 = validFiles.all { (_, f) -> WavAudioTools.detectFormat(f) == DetectedAudioFormat.MP3 }
        if (allMp3) {
          outputFile.outputStream().use { fos ->
            validFiles.forEachIndexed { idx, (_, file) ->
              val raw = file.readBytes()
              val payload = if (idx == 0) raw else WavAudioTools.stripId3v2Header(raw)
              fos.write(payload)
            }
          }
          return@withContext AudioExportResult.Success(
            outputFilePath = outputFile.absolutePath,
            segmentCount = validFiles.size,
            totalBytes = outputFile.length(),
            mimeType = "audio/mpeg",
          )
        }

        AudioExportResult.Failure("Unable to decode mixed audio formats for stitching.")
      }.getOrElse { err ->
        AudioExportResult.Failure(err.localizedMessage ?: "Audio export failed.")
      }
    }

  companion object {
    /** Decodes compressed audio (MP3/AAC/OGG/M4A) to 16-bit PCM using Android MediaExtractor + MediaCodec. */
    fun decodeWithAndroidMediaCodec(file: File): DecodedPcmAudio? {
      val extractor = MediaExtractor()
      var codec: MediaCodec? = null
      try {
        extractor.setDataSource(file.absolutePath)
        var audioTrackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
          val trackFormat = extractor.getTrackFormat(i)
          val mime = trackFormat.getString(MediaFormat.KEY_MIME).orEmpty()
          if (mime.startsWith("audio/")) {
            audioTrackIndex = i
            format = trackFormat
            break
          }
        }
        if (audioTrackIndex == -1 || format == null) return null

        extractor.selectTrack(audioTrackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val pcmBytesOut = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var sawInputEos = false
        var sawOutputEos = false

        while (!sawOutputEos) {
          if (!sawInputEos) {
            val inIdx = codec.dequeueInputBuffer(10_000L)
            if (inIdx >= 0) {
              val inBuf = codec.getInputBuffer(inIdx) ?: continue
              val sampleSize = extractor.readSampleData(inBuf, 0)
              if (sampleSize < 0) {
                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                sawInputEos = true
              } else {
                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                extractor.advance()
              }
            }
          }

          val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
          when {
            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
              val outFmt = codec.outputFormat
              sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
              channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
            outIdx >= 0 -> {
              val outBuf = codec.getOutputBuffer(outIdx)
              if (outBuf != null && info.size > 0) {
                outBuf.position(info.offset)
                outBuf.limit(info.offset + info.size)
                val chunk = ByteArray(info.size)
                outBuf.get(chunk)
                pcmBytesOut.write(chunk)
              }
              codec.releaseOutputBuffer(outIdx, false)
              if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                sawOutputEos = true
              }
            }
          }
        }

        val rawBytes = pcmBytesOut.toByteArray()
        val shortCount = rawBytes.size / 2
        val shorts = ShortArray(shortCount)
        java.nio.ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        return DecodedPcmAudio(
          pcm16Samples = shorts,
          sampleRate = sampleRate,
          channels = channels.coerceAtLeast(1),
        )
      } catch (_: Throwable) {
        return null
      } finally {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor.release() }
      }
    }
  }
}
