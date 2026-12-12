package com.example.services.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.models.VoiceProfile
import com.example.utils.ModelDefaults
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Zero-setup, 100% free built-in Android OS TextToSpeech provider.
 * Supports offline and system voices (including Bengali and English when installed),
 * per-utterance pitch/rate, and both file synthesis (`synthesizeToFile`) and direct `speak`.
 */
class BuiltInDeviceTtsProvider(
  context: Context,
) : TtsProvider {

  private val appContext = context.applicationContext
  override val providerId: String = TtsEngineConstants.BUILT_IN_PROVIDER_ID
  override val displayName: String = TtsEngineConstants.BUILT_IN_PROVIDER_NAME

  private val initMutex = Mutex()
  private val utteranceCounter = AtomicLong(0L)
  private val activeContinuations = ConcurrentHashMap<String, (UtteranceOutcome) -> Unit>()

  @Volatile
  private var ttsEngine: TextToSpeech? = null

  @Volatile
  private var isDisposed = false

  private sealed interface UtteranceOutcome {
    data object Done : UtteranceOutcome
    data class Error(val errorCode: Int) : UtteranceOutcome
  }

  private suspend fun ensureInitialized(): TextToSpeech? =
    initMutex.withLock {
      if (isDisposed) return null
      ttsEngine?.let { return it }

      val readySignal = CompletableDeferred<Boolean>()
      lateinit var instance: TextToSpeech

      withContext(Dispatchers.Main) {
        instance =
          TextToSpeech(appContext) { status ->
            if (!readySignal.isCompleted) {
              readySignal.complete(status == TextToSpeech.SUCCESS)
            }
          }
      }

      val initialized = withTimeoutOrNull(8_000L) { readySignal.await() } == true
      if (!initialized || isDisposed) {
        runCatching {
          instance.stop()
          instance.shutdown()
        }
        return null
      }

      instance.setOnUtteranceProgressListener(
        object : UtteranceProgressListener() {
          override fun onStart(utteranceId: String?) = Unit

          override fun onDone(utteranceId: String?) {
            if (utteranceId != null) {
              activeContinuations.remove(utteranceId)?.invoke(UtteranceOutcome.Done)
            }
          }

          @Deprecated("Deprecated in Java")
          override fun onError(utteranceId: String?) {
            if (utteranceId != null) {
              activeContinuations.remove(utteranceId)?.invoke(UtteranceOutcome.Error(-1))
            }
          }

          override fun onError(utteranceId: String?, errorCode: Int) {
            if (utteranceId != null) {
              activeContinuations.remove(utteranceId)?.invoke(UtteranceOutcome.Error(errorCode))
            }
          }

          override fun onStop(utteranceId: String?, interrupted: Boolean) {
            if (utteranceId != null) {
              activeContinuations.remove(utteranceId)?.invoke(UtteranceOutcome.Error(-2))
            }
          }
        }
      )

      ttsEngine = instance
      instance
    }

  override suspend fun synthesizeToAudioOrSpeak(
    text: String,
    voiceProfile: VoiceProfile,
    pitch: Float,
    rate: Float,
    outputFile: File?,
  ): TtsSynthesisResult {
    val cleanText = text.trim()
    if (cleanText.isEmpty()) {
      return TtsSynthesisResult.Failure(
        errorType = TtsErrorType.BAD_REQUEST,
        message = "Cannot synthesize empty text segment.",
        retryable = false,
      )
    }

    val tts =
      ensureInitialized()
        ?: return TtsSynthesisResult.Failure(
          errorType = TtsErrorType.ENGINE_UNAVAILABLE,
          message = "Device Text-to-Speech engine failed to initialize.",
          retryable = true,
        )

    configureEngineForVoice(tts, voiceProfile, pitch, rate)

    if (outputFile != null) {
      val fileResult = synthesizeToWavFile(tts, cleanText, outputFile)
      if (fileResult is TtsSynthesisResult.AudioFile) {
        return fileResult
      }
      // Some OEM engines fail synthesizeToFile; fall back seamlessly to direct speak
      if (fileResult is TtsSynthesisResult.Failure &&
        fileResult.errorType != TtsErrorType.CANCELLED
      ) {
        return speakDirectly(tts, cleanText)
      }
      return fileResult
    }

    return speakDirectly(tts, cleanText)
  }

  private suspend fun synthesizeToWavFile(
    tts: TextToSpeech,
    text: String,
    outputFile: File,
  ): TtsSynthesisResult =
    withContext(Dispatchers.IO) {
      outputFile.parentFile?.mkdirs()
      if (outputFile.exists()) {
        outputFile.delete()
      }

      val utteranceId = "utt_file_${utteranceCounter.incrementAndGet()}"
      val outcome =
        awaitUtterance(utteranceId) {
          val params = Bundle()
          val queued = tts.synthesizeToFile(text, params, outputFile, utteranceId)
          queued == TextToSpeech.SUCCESS
        }

      when (outcome) {
        UtteranceOutcome.Done -> {
          if (outputFile.exists() && outputFile.length() > 44L) {
            TtsSynthesisResult.AudioFile(
              filePath = outputFile.absolutePath,
              providerId = providerId,
              mimeType = "audio/wav",
            )
          } else {
            outputFile.delete()
            TtsSynthesisResult.Failure(
              errorType = TtsErrorType.INVALID_RESPONSE,
              message = "Device TTS produced an empty audio file.",
              retryable = true,
            )
          }
        }
        is UtteranceOutcome.Error -> {
          outputFile.delete()
          if (outcome.errorCode == -2) {
            TtsSynthesisResult.Failure(
              errorType = TtsErrorType.CANCELLED,
              message = "Synthesis cancelled.",
              retryable = false,
            )
          } else {
            TtsSynthesisResult.Failure(
              errorType = TtsErrorType.ENGINE_UNAVAILABLE,
              message = "Device TTS file synthesis error (${outcome.errorCode}).",
              retryable = true,
            )
          }
        }
      }
    }

  private suspend fun speakDirectly(
    tts: TextToSpeech,
    text: String,
  ): TtsSynthesisResult {
    val utteranceId = "utt_speak_${utteranceCounter.incrementAndGet()}"
    val outcome =
      awaitUtterance(utteranceId) {
        val params = Bundle()
        val queued = tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        queued == TextToSpeech.SUCCESS
      }

    return when (outcome) {
      UtteranceOutcome.Done -> TtsSynthesisResult.SpokenDirectly(providerId = providerId)
      is UtteranceOutcome.Error -> {
        if (outcome.errorCode == -2) {
          TtsSynthesisResult.Failure(
            errorType = TtsErrorType.CANCELLED,
            message = "Playback stopped.",
            retryable = false,
          )
        } else {
          TtsSynthesisResult.Failure(
            errorType = TtsErrorType.ENGINE_UNAVAILABLE,
            message = "Device TTS playback error (${outcome.errorCode}).",
            retryable = true,
          )
        }
      }
    }
  }

  private suspend fun awaitUtterance(
    utteranceId: String,
    enqueueAction: () -> Boolean,
  ): UtteranceOutcome =
    suspendCancellableCoroutine { continuation ->
      activeContinuations[utteranceId] = { outcome ->
        if (continuation.isActive) {
          continuation.resume(outcome)
        }
      }

      continuation.invokeOnCancellation {
        activeContinuations.remove(utteranceId)
        runCatching { ttsEngine?.stop() }
      }

      val queued = runCatching { enqueueAction() }.getOrDefault(false)
      if (!queued) {
        activeContinuations.remove(utteranceId)
        if (continuation.isActive) {
          continuation.resume(UtteranceOutcome.Error(-3))
        }
      }
    }

  private fun configureEngineForVoice(
    tts: TextToSpeech,
    voiceProfile: VoiceProfile,
    pitch: Float,
    rate: Float,
  ) {
    tts.setPitch(ModelDefaults.clampPitch(pitch))
    tts.setSpeechRate(ModelDefaults.clampRate(rate))

    val targetRemoteId = voiceProfile.remoteVoiceId
    val voices = runCatching { tts.voices }.getOrNull().orEmpty()
    if (!targetRemoteId.isNullOrBlank()) {
      val exactVoice = voices.firstOrNull { it.name == targetRemoteId }
      if (exactVoice != null) {
        runCatching { tts.voice = exactVoice }
        return
      }
    }

    val locale = Locale.forLanguageTag(voiceProfile.languageCode)
    val langVoices =
      voices.filter {
        it.locale.language.equals(locale.language, ignoreCase = true)
      }
    val preferredOffline =
      langVoices.firstOrNull { !it.isNetworkConnectionRequired } ?: langVoices.firstOrNull()
    if (preferredOffline != null) {
      runCatching { tts.voice = preferredOffline }
    } else {
      runCatching { tts.language = locale }
    }
  }

  override suspend fun getAvailableVoices(): List<VoiceProfile> =
    withContext(Dispatchers.IO) {
      val tts = ensureInitialized() ?: return@withContext ModelDefaults.builtInPresetVoices
      val rawVoices = runCatching { tts.voices }.getOrNull().orEmpty()

      if (rawVoices.isEmpty()) {
        return@withContext discoverLocaleFallbackVoices(tts)
      }

      // Prioritize English & Bengali, higher/neural voice quality first, then offline availability
      val sortedVoices =
        rawVoices
          .filter { it.locale != null && it.name.isNotBlank() }
          .sortedWith(
            compareBy<Voice>(
              {
                val lang = it.locale.language.lowercase(Locale.ROOT)
                when (lang) {
                  "bn" -> 0
                  "en" -> 1
                  else -> 2
                }
              },
              { -it.quality },
              { it.isNetworkConnectionRequired },
              { it.locale.toLanguageTag() },
              { it.name },
            )
          )
          .take(40)

      if (sortedVoices.isEmpty()) {
        return@withContext discoverLocaleFallbackVoices(tts)
      }

      sortedVoices.map { voice ->
        val tag = voice.locale.toLanguageTag()
        val offlineTag = if (!voice.isNetworkConnectionRequired) "Offline" else "Network"
        val displayLang = voice.locale.getDisplayLanguage(Locale.ENGLISH).ifBlank { tag }
        val lowerName = voice.name.lowercase(Locale.ROOT)
        val featuresJoined = voice.features.orEmpty().joinToString(" ").lowercase(Locale.ROOT)
        val isNeuralOrHq =
          voice.quality >= Voice.QUALITY_HIGH ||
            lowerName.contains("neural") ||
            lowerName.contains("studio") ||
            lowerName.contains("wavenet")
        val qualityTag = if (isNeuralOrHq) "HQ" else "Std"

        val genderHint =
          when {
            featuresJoined.contains("female") ||
              lowerName.contains("female") ||
              lowerName.contains("-sfg-") ||
              lowerName.contains("-tpc-") ||
              lowerName.contains("-iob-") ||
              lowerName.contains("-iog-") -> "Female"
            featuresJoined.contains("male") ||
              lowerName.contains("male") ||
              lowerName.contains("-iol-") ||
              lowerName.contains("-iom-") ||
              lowerName.contains("-tpf-") ||
              lowerName.contains("-tpd-") -> "Male"
            else -> null
          }

        val label =
          buildList {
            add("$displayLang ($tag)")
            add(qualityTag)
            add(offlineTag)
            if (genderHint != null) add(genderHint)
          }.joinToString(" • ")

        VoiceProfile(
          id = "device_${voice.name}",
          name = label,
          languageCode = tag,
          providerId = providerId,
          remoteVoiceId = voice.name,
          pitch = VoiceProfile.DEFAULT_PITCH,
          rate = VoiceProfile.DEFAULT_RATE,
          isBuiltIn = true,
        )
      }
    }

  private fun discoverLocaleFallbackVoices(tts: TextToSpeech): List<VoiceProfile> {
    val result = mutableListOf<VoiceProfile>()
    val candidates =
      listOf(
        Triple(
          TtsEngineConstants.DEFAULT_LANGUAGE_BN_BD,
          "Device Bengali (BD)",
          ModelDefaults.defaultBengaliVoice.id,
        ),
        Triple(
          TtsEngineConstants.DEFAULT_LANGUAGE_BN_IN,
          "Device Bengali (IN)",
          "builtin_bn_in",
        ),
        Triple(
          TtsEngineConstants.DEFAULT_LANGUAGE_EN,
          "Device English (US)",
          ModelDefaults.defaultEnglishVoice.id,
        ),
      )

    for ((tag, label, id) in candidates) {
      val status = runCatching { tts.isLanguageAvailable(Locale.forLanguageTag(tag)) }.getOrDefault(-1)
      if (status >= TextToSpeech.LANG_AVAILABLE) {
        result.add(
          VoiceProfile(
            id = id,
            name = label,
            languageCode = tag,
            providerId = providerId,
            remoteVoiceId = null,
            isBuiltIn = true,
          )
        )
      }
    }

    return result.ifEmpty { ModelDefaults.builtInPresetVoices }
  }

  override suspend fun testConnection(): ProviderTestResult {
    val startMs = System.currentTimeMillis()
    val tts = ensureInitialized()
    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

    if (tts == null) {
      return ProviderTestResult(
        success = false,
        providerId = providerId,
        latencyMs = elapsed,
        message = "Built-in Android TTS engine is unavailable on this device.",
        errorType = TtsErrorType.ENGINE_UNAVAILABLE,
      )
    }

    val voices = getAvailableVoices()
    val hasEn =
      voices.any { it.languageCode.lowercase(Locale.ROOT).startsWith("en") }
    val hasBn =
      voices.any { it.languageCode.lowercase(Locale.ROOT).startsWith("bn") }

    val langSummary =
      buildList {
        if (hasEn) add("English")
        if (hasBn) add("Bengali")
      }.joinToString(" & ").ifEmpty { "System default" }

    return ProviderTestResult(
      success = true,
      providerId = providerId,
      latencyMs = elapsed,
      message = "Ready ($langSummary • ${voices.size} voice(s) available)",
      discoveredVoicesCount = voices.size,
    )
  }

  override fun stop() {
    val pendingKeys = activeContinuations.keys.toList()
    for (key in pendingKeys) {
      activeContinuations.remove(key)?.invoke(UtteranceOutcome.Error(-2))
    }
    runCatching { ttsEngine?.stop() }
  }

  override fun dispose() {
    isDisposed = true
    stop()
    runCatching {
      ttsEngine?.shutdown()
      ttsEngine = null
    }
  }
}
