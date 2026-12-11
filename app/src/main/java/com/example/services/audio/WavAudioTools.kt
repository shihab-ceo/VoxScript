package com.example.services.audio

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Raw 16-bit signed little-endian PCM audio buffer with format metadata. */
data class DecodedPcmAudio(
  val pcm16Samples: ShortArray,
  val sampleRate: Int,
  val channels: Int,
)

enum class DetectedAudioFormat(val extension: String, val mimeType: String) {
  WAV("wav", "audio/wav"),
  MP3("mp3", "audio/mpeg"),
  OGG("ogg", "audio/ogg"),
  UNKNOWN("wav", "audio/wav"),
}

/**
 * Pure Kotlin WAV RIFF parser, PCM resampler/channel converter, silence generator,
 * and streaming WAV writer. Runs on Android and pure JVM without native libraries.
 */
object WavAudioTools {

  fun detectFormat(file: File): DetectedAudioFormat {
    if (!file.exists() || file.length() < 4L) return DetectedAudioFormat.UNKNOWN
    val header = ByteArray(12)
    val read =
      file.inputStream().use { input ->
        input.read(header)
      }
    if (read >= 12 &&
      header[0] == 'R'.code.toByte() &&
      header[1] == 'I'.code.toByte() &&
      header[2] == 'F'.code.toByte() &&
      header[3] == 'F'.code.toByte() &&
      header[8] == 'W'.code.toByte() &&
      header[9] == 'A'.code.toByte() &&
      header[10] == 'V'.code.toByte() &&
      header[11] == 'E'.code.toByte()
    ) {
      return DetectedAudioFormat.WAV
    }
    if (read >= 3 &&
      header[0] == 'I'.code.toByte() &&
      header[1] == 'D'.code.toByte() &&
      header[2] == '3'.code.toByte()
    ) {
      return DetectedAudioFormat.MP3
    }
    if (read >= 2 &&
      (header[0].toInt() and 0xFF) == 0xFF &&
      (header[1].toInt() and 0xE0) == 0xE0
    ) {
      return DetectedAudioFormat.MP3
    }
    if (read >= 4 &&
      header[0] == 'O'.code.toByte() &&
      header[1] == 'g'.code.toByte() &&
      header[2] == 'g'.code.toByte() &&
      header[3] == 'S'.code.toByte()
    ) {
      return DetectedAudioFormat.OGG
    }
    return DetectedAudioFormat.UNKNOWN
  }

  /** Parses an uncompressed PCM WAV file (8-bit or 16-bit) into normalized 16-bit PCM. */
  fun parseWavFile(file: File): DecodedPcmAudio? {
    if (detectFormat(file) != DetectedAudioFormat.WAV) return null
    val bytes = file.readBytes()
    if (bytes.size < 44) return null

    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    var audioFormat = 1
    var channels = 1
    var sampleRate = 22050
    var bitsPerSample = 16
    var dataOffset = -1
    var dataSize = 0

    var pos = 12
    while (pos + 8 <= bytes.size) {
      val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
      val chunkSize = buf.getInt(pos + 4).coerceAtLeast(0)
      val payloadStart = pos + 8
      if (chunkId == "fmt " && payloadStart + 16 <= bytes.size) {
        audioFormat = buf.getShort(payloadStart).toInt() and 0xFFFF
        channels = (buf.getShort(payloadStart + 2).toInt() and 0xFFFF).coerceAtLeast(1)
        sampleRate = buf.getInt(payloadStart + 4).coerceAtLeast(8000)
        bitsPerSample = (buf.getShort(payloadStart + 14).toInt() and 0xFFFF).coerceAtLeast(8)
      } else if (chunkId == "data") {
        dataOffset = payloadStart
        dataSize = chunkSize.coerceAtMost(bytes.size - payloadStart)
        break
      }
      val paddedSize = if (chunkSize % 2 == 1) chunkSize + 1 else chunkSize
      pos = payloadStart + paddedSize
    }

    if (audioFormat != 1 || dataOffset < 0 || dataSize <= 0) return null

    val samples: ShortArray =
      when (bitsPerSample) {
        16 -> {
          val count = dataSize / 2
          ShortArray(count).also { out ->
            val dataBuf = ByteBuffer.wrap(bytes, dataOffset, count * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) {
              out[i] = dataBuf.getShort()
            }
          }
        }
        8 -> {
          ShortArray(dataSize) { i ->
            (((bytes[dataOffset + i].toInt() and 0xFF) - 128) shl 8).toShort()
          }
        }
        else -> return null
      }

    return DecodedPcmAudio(
      pcm16Samples = samples,
      sampleRate = sampleRate,
      channels = channels,
    )
  }

  /** Converts channel count and linearly resamples [audio] to match [targetSampleRate] & [targetChannels]. */
  fun normalizeFormat(
    audio: DecodedPcmAudio,
    targetSampleRate: Int,
    targetChannels: Int,
  ): DecodedPcmAudio {
    if (audio.sampleRate == targetSampleRate && audio.channels == targetChannels) {
      return audio
    }

    val channelConverted: ShortArray =
      when {
        audio.channels == targetChannels -> audio.pcm16Samples
        audio.channels == 1 && targetChannels == 2 -> {
          ShortArray(audio.pcm16Samples.size * 2).also { out ->
            for (i in audio.pcm16Samples.indices) {
              val s = audio.pcm16Samples[i]
              out[i * 2] = s
              out[i * 2 + 1] = s
            }
          }
        }
        audio.channels >= 2 && targetChannels == 1 -> {
          val frameCount = audio.pcm16Samples.size / audio.channels
          ShortArray(frameCount).also { out ->
            for (f in 0 until frameCount) {
              var sum = 0
              for (c in 0 until audio.channels) {
                sum += audio.pcm16Samples[f * audio.channels + c].toInt()
              }
              out[f] = (sum / audio.channels).toShort()
            }
          }
        }
        else -> audio.pcm16Samples
      }

    if (audio.sampleRate == targetSampleRate) {
      return DecodedPcmAudio(channelConverted, targetSampleRate, targetChannels)
    }

    val srcFrames = channelConverted.size / targetChannels
    if (srcFrames <= 1) {
      return DecodedPcmAudio(channelConverted, targetSampleRate, targetChannels)
    }
    val dstFrames =
      ((srcFrames.toDouble() * targetSampleRate.toDouble()) / audio.sampleRate.toDouble())
        .roundToInt()
        .coerceAtLeast(1)
    val resampled = ShortArray(dstFrames * targetChannels)
    val ratio = (srcFrames - 1).toDouble() / (dstFrames - 1).coerceAtLeast(1).toDouble()

    for (df in 0 until dstFrames) {
      val srcPos = df * ratio
      val idx0 = srcPos.toInt().coerceIn(0, srcFrames - 1)
      val idx1 = (idx0 + 1).coerceAtMost(srcFrames - 1)
      val frac = srcPos - idx0
      for (c in 0 until targetChannels) {
        val s0 = channelConverted[idx0 * targetChannels + c].toDouble()
        val s1 = channelConverted[idx1 * targetChannels + c].toDouble()
        resampled[df * targetChannels + c] = (s0 + (s1 - s0) * frac).roundToInt().toShort()
      }
    }

    return DecodedPcmAudio(resampled, targetSampleRate, targetChannels)
  }

  /** Writes a list of (DecodedPcmAudio, pauseAfterMs) entries into a valid 16-bit PCM WAV file. */
  fun writeStitchedWav(
    parts: List<Pair<DecodedPcmAudio, Int>>,
    outputFile: File,
  ): Long {
    require(parts.isNotEmpty()) { "Cannot write empty WAV file" }
    outputFile.parentFile?.mkdirs()

    val targetRate = parts.first().first.sampleRate
    val targetChannels = parts.first().first.channels.coerceIn(1, 2)

    FileOutputStream(outputFile).use { fos ->
      // Reserve 44-byte RIFF/WAV header
      fos.write(ByteArray(44))

      var totalDataBytes = 0L
      val chunkBuf = ByteArray(16 * 1024)

      for ((index, pair) in parts.withIndex()) {
        val (rawPcm, pauseMs) = pair
        val normalized = normalizeFormat(rawPcm, targetRate, targetChannels)
        totalDataBytes += writeShortsLittleEndian(fos, normalized.pcm16Samples, chunkBuf)

        if (index < parts.lastIndex && pauseMs > 0) {
          val silenceFrames = ((targetRate.toLong() * pauseMs.toLong()) / 1000L).coerceAtLeast(0L)
          val silenceBytes = silenceFrames * targetChannels * 2L
          writeZeroBytes(fos, silenceBytes, chunkBuf)
          totalDataBytes += silenceBytes
        }
      }
      fos.flush()

      writeWavHeader(
        outputFile = outputFile,
        totalAudioDataBytes = totalDataBytes,
        sampleRate = targetRate,
        channels = targetChannels,
        bitsPerSample = 16,
      )
      return 44L + totalDataBytes
    }
  }

  /** Strips ID3v2 prefix if present when concatenating raw MP3 frames as fallback. */
  fun stripId3v2Header(bytes: ByteArray): ByteArray {
    if (bytes.size >= 10 &&
      bytes[0] == 'I'.code.toByte() &&
      bytes[1] == 'D'.code.toByte() &&
      bytes[2] == '3'.code.toByte()
    ) {
      val size =
        ((bytes[6].toInt() and 0x7F) shl 21) or
          ((bytes[7].toInt() and 0x7F) shl 14) or
          ((bytes[8].toInt() and 0x7F) shl 7) or
          (bytes[9].toInt() and 0x7F)
      val offset = (10 + size).coerceAtMost(bytes.size)
      return bytes.copyOfRange(offset, bytes.size)
    }
    return bytes
  }

  /** Builds a minimal valid 16-bit PCM WAV byte array (useful for unit tests and synthesis helpers). */
  fun encodePcmToWavBytes(samples: ShortArray, sampleRate: Int = 22050, channels: Int = 1): ByteArray {
    val dataBytes = samples.size * 2
    val out = ByteArrayOutputStream(44 + dataBytes)
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    val byteRate = sampleRate * channels * 2
    header.put("RIFF".toByteArray(Charsets.US_ASCII))
    header.putInt(36 + dataBytes)
    header.put("WAVE".toByteArray(Charsets.US_ASCII))
    header.put("fmt ".toByteArray(Charsets.US_ASCII))
    header.putInt(16)
    header.putShort(1)
    header.putShort(channels.toShort())
    header.putInt(sampleRate)
    header.putInt(byteRate)
    header.putShort((channels * 2).toShort())
    header.putShort(16)
    header.put("data".toByteArray(Charsets.US_ASCII))
    header.putInt(dataBytes)
    out.write(header.array())
    val sampleBuf = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
    for (s in samples) sampleBuf.putShort(s)
    out.write(sampleBuf.array())
    return out.toByteArray()
  }

  private fun writeShortsLittleEndian(
    fos: FileOutputStream,
    samples: ShortArray,
    reusableBuf: ByteArray,
  ): Long {
    var written = 0L
    var idx = 0
    while (idx < samples.size) {
      var bytePos = 0
      while (idx < samples.size && bytePos + 1 < reusableBuf.size) {
        val s = samples[idx++].toInt()
        reusableBuf[bytePos++] = (s and 0xFF).toByte()
        reusableBuf[bytePos++] = ((s ushr 8) and 0xFF).toByte()
      }
      fos.write(reusableBuf, 0, bytePos)
      written += bytePos
    }
    return written
  }

  private fun writeZeroBytes(
    fos: FileOutputStream,
    count: Long,
    reusableBuf: ByteArray,
  ) {
    reusableBuf.fill(0)
    var remaining = count
    while (remaining > 0L) {
      val chunk = remaining.coerceAtMost(reusableBuf.size.toLong()).toInt()
      fos.write(reusableBuf, 0, chunk)
      remaining -= chunk
    }
  }

  private fun writeWavHeader(
    outputFile: File,
    totalAudioDataBytes: Long,
    sampleRate: Int,
    channels: Int,
    bitsPerSample: Int,
  ) {
    val byteRate = sampleRate * channels * (bitsPerSample / 8)
    val blockAlign = channels * (bitsPerSample / 8)
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    header.put("RIFF".toByteArray(Charsets.US_ASCII))
    header.putInt((36L + totalAudioDataBytes).toInt())
    header.put("WAVE".toByteArray(Charsets.US_ASCII))
    header.put("fmt ".toByteArray(Charsets.US_ASCII))
    header.putInt(16)
    header.putShort(1)
    header.putShort(channels.toShort())
    header.putInt(sampleRate)
    header.putInt(byteRate)
    header.putShort(blockAlign.toShort())
    header.putShort(bitsPerSample.toShort())
    header.put("data".toByteArray(Charsets.US_ASCII))
    header.putInt(totalAudioDataBytes.toInt())

    RandomAccessFile(outputFile, "rw").use { raf ->
      raf.seek(0L)
      raf.write(header.array())
    }
  }
}
