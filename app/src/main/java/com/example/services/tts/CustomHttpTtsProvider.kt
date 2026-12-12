package com.example.services.tts

import android.util.Log
import com.example.models.ApiProviderConfig
import com.example.models.ModelJsonSerializer
import com.example.models.RequestTemplateType
import com.example.models.VoiceProfile
import com.example.utils.ModelDefaults
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Types
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64

/**
 * Executes user-configured custom HTTP/TTS API endpoints with strict timeouts,
 * flexible auth headers, dynamic payload templates, and categorized error reporting.
 */
class CustomHttpTtsProvider(
  val config: ApiProviderConfig,
  sharedClient: OkHttpClient = defaultHttpClient,
) : TtsProvider {

  internal val effectiveConfig: ApiProviderConfig = ModelDefaults.sanitize(config)

  override val providerId: String = effectiveConfig.id
  override val displayName: String = effectiveConfig.name

  private val client: OkHttpClient =
    sharedClient
      .newBuilder()
      .connectTimeout(effectiveConfig.timeoutMs, TimeUnit.MILLISECONDS)
      .readTimeout(effectiveConfig.timeoutMs, TimeUnit.MILLISECONDS)
      .writeTimeout(effectiveConfig.timeoutMs, TimeUnit.MILLISECONDS)
      .callTimeout(effectiveConfig.timeoutMs + 2_000L, TimeUnit.MILLISECONDS)
      .build()

  @Volatile
  private var activeCall: Call? = null

  override suspend fun synthesizeToAudioOrSpeak(
    text: String,
    voiceProfile: VoiceProfile,
    pitch: Float,
    rate: Float,
    outputFile: File?,
  ): TtsSynthesisResult =
    withContext(Dispatchers.IO) {
      val cleanText = text.trim()
      if (cleanText.isEmpty()) {
        return@withContext TtsSynthesisResult.Failure(
          errorType = TtsErrorType.BAD_REQUEST,
          message = "Cannot synthesize empty text.",
          retryable = false,
        )
      }

      if (!effectiveConfig.enabled) {
        return@withContext TtsSynthesisResult.Failure(
          errorType = TtsErrorType.ENGINE_UNAVAILABLE,
          message = "Provider '${effectiveConfig.name}' is disabled.",
          retryable = true,
        )
      }

      if (effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE &&
        TtsEngineConstants.isElevenLabsUrl(effectiveConfig.baseUrl) &&
        effectiveConfig.apiKey.isBlank()
      ) {
        return@withContext TtsSynthesisResult.Failure(
          errorType = TtsErrorType.AUTH,
          message = "Missing ElevenLabs API Key for '${effectiveConfig.name}'. Open Voice / API Configure or API & Voices to add your xi-api-key.",
          retryable = false,
        )
      }

      if (effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE &&
        cleanRemoteVoiceId(voiceProfile.remoteVoiceId) == null
      ) {
        return@withContext TtsSynthesisResult.Failure(
          errorType = TtsErrorType.BAD_REQUEST,
          message = "Missing or invalid ElevenLabs Voice ID for '${effectiveConfig.name}'. Open Voice / API Configure to enter a valid Voice ID (e.g. 21m00Tcm4TlvDq8ikWAM).",
          retryable = false,
        )
      }

      val request =
        buildSynthesisRequest(
          text = cleanText,
          voiceProfile = voiceProfile,
          pitch = ModelDefaults.clampPitch(pitch),
          rate = ModelDefaults.clampRate(rate),
        )
          ?: return@withContext TtsSynthesisResult.Failure(
            errorType = TtsErrorType.BAD_REQUEST,
            message = "Invalid API base URL or endpoint for '${effectiveConfig.name}'. Use https://api.elevenlabs.io with /v1/text-to-speech/{voice_id}.",
            retryable = false,
          )

      val redactedUrl = redactUrlForLog(request.url)
      logDebug("Synthesizing via ${request.method} $redactedUrl (provider=${effectiveConfig.id}, template=${effectiveConfig.requestTemplateType})")

      val call = client.newCall(request)
      activeCall = call

      try {
        call.execute().use { response ->
          val statusCode = response.code
          val contentType =
            (response.header("Content-Type") ?: response.body?.contentType()?.toString()).orEmpty().lowercase()
          if (!response.isSuccessful) {
            val errorSnippet = runCatching { response.body?.string()?.take(4096) }.getOrNull().orEmpty()
            logWarn("TTS HTTP $statusCode from $redactedUrl (contentType=$contentType)")
            return@withContext mapHttpFailure(
              statusCode = statusCode,
              rawBody = errorSnippet,
              contentType = contentType,
              resolvedUrl = request.url,
            )
          }

          val body =
            response.body
              ?: return@withContext TtsSynthesisResult.Failure(
                errorType = TtsErrorType.INVALID_RESPONSE,
                message = "Empty response body from '${effectiveConfig.name}'.",
                httpStatusCode = statusCode,
                retryable = true,
              )

          val targetFile = outputFile ?: File.createTempFile("vox_http_", ".audio")
          targetFile.parentFile?.mkdirs()

          if (contentType.contains("application/json")) {
            val rawJson = body.string()
            val audioBytes = extractBase64Audio(rawJson)
            if (audioBytes == null || audioBytes.isEmpty()) {
              val apiError = extractJsonErrorMessage(rawJson)
              return@withContext TtsSynthesisResult.Failure(
                errorType = TtsErrorType.INVALID_RESPONSE,
                message = apiError ?: "JSON response did not contain audio data.",
                httpStatusCode = statusCode,
                retryable = false,
              )
            }
            targetFile.writeBytes(audioBytes)
            return@withContext TtsSynthesisResult.AudioFile(
              filePath = targetFile.absolutePath,
              providerId = providerId,
              mimeType = "audio/mpeg",
            )
          }

          var totalBytes = 0L
          body.byteStream().use { input ->
            targetFile.outputStream().use { output ->
              val buffer = ByteArray(8192)
              while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                output.write(buffer, 0, read)
                totalBytes += read
              }
            }
          }

          if (totalBytes <= 0L) {
            targetFile.delete()
            return@withContext TtsSynthesisResult.Failure(
              errorType = TtsErrorType.INVALID_RESPONSE,
              message = "Provider '${effectiveConfig.name}' returned 0 bytes of audio.",
              httpStatusCode = statusCode,
              retryable = true,
            )
          }

          val resolvedMime =
            contentType.substringBefore(';').takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
          TtsSynthesisResult.AudioFile(
            filePath = targetFile.absolutePath,
            providerId = providerId,
            mimeType = resolvedMime,
          )
        }
      } catch (e: SocketTimeoutException) {
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.NETWORK,
          message = "Request to '${effectiveConfig.name}' timed out after ${effectiveConfig.timeoutMs} ms.",
          retryable = true,
        )
      } catch (e: UnknownHostException) {
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.NETWORK,
          message = "Cannot reach host for '${effectiveConfig.name}'. Check URL or internet connection.",
          retryable = true,
        )
      } catch (e: IOException) {
        if (call.isCanceled()) {
          TtsSynthesisResult.Failure(
            errorType = TtsErrorType.CANCELLED,
            message = "Request cancelled.",
            retryable = false,
          )
        } else {
          TtsSynthesisResult.Failure(
            errorType = TtsErrorType.NETWORK,
            message = "Network error for '${effectiveConfig.name}': ${e.localizedMessage ?: "I/O failure"}",
            retryable = true,
          )
        }
      } finally {
        if (activeCall === call) {
          activeCall = null
        }
      }
    }

  override suspend fun getAvailableVoices(): List<VoiceProfile> =
    withContext(Dispatchers.IO) {
      val preferredLang =
        effectiveConfig.defaultLanguageCode.trim().ifBlank { TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT }
      val configuredModel = effectiveConfig.defaultModel.trim().ifBlank { null }
      val defaultProfile =
        VoiceProfile(
          id = "${effectiveConfig.id}_default",
          name = "${effectiveConfig.name} (${effectiveConfig.defaultModel.ifBlank { "Default" }})",
          languageCode = preferredLang,
          providerId = effectiveConfig.id,
          remoteVoiceId =
            if (effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
              null
            } else {
              effectiveConfig.defaultModel.ifBlank { "alloy" }
            },
          isBuiltIn = false,
          modelId = configuredModel,
          stability = effectiveConfig.stability,
          similarityBoost = effectiveConfig.similarityBoost,
          style = effectiveConfig.style,
          useSpeakerBoost = effectiveConfig.useSpeakerBoost,
        )

      val voicesUrl =
        resolveVoicesHttpUrl()
          ?: return@withContext listOf(defaultProfile)
      val requestBuilder = Request.Builder().url(voicesUrl).get().tag(effectiveConfig.id)
      applyAuthHeader(requestBuilder)

      val fetched =
        runCatching {
          client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) return@use emptyList()
            val body = response.body?.string().orEmpty()
            parseRemoteVoicesJson(body)
          }
        }.getOrDefault(emptyList())

      val fallbackVoices =
        when (effectiveConfig.requestTemplateType) {
          RequestTemplateType.OPENAI_COMPATIBLE -> {
            val openAiVoices =
              listOf(
                "alloy" to "Alloy • Narrator",
                "onyx" to "Onyx • Male",
                "echo" to "Echo • Male",
                "nova" to "Nova • Female",
                "shimmer" to "Shimmer • Bright",
                "fable" to "Fable • Elder",
              )
            buildList {
              val customModel = effectiveConfig.defaultModel.trim()
              if (customModel.isNotEmpty() &&
                !customModel.startsWith("tts-") &&
                openAiVoices.none { it.first.equals(customModel, ignoreCase = true) }
              ) {
                add(defaultProfile)
              }
              for ((voiceId, label) in openAiVoices) {
                add(
                  VoiceProfile(
                    id = "${effectiveConfig.id}_$voiceId",
                    name = "${effectiveConfig.name}: $label",
                    languageCode = TtsEngineConstants.DEFAULT_LANGUAGE_EN,
                    providerId = effectiveConfig.id,
                    remoteVoiceId = voiceId,
                    isBuiltIn = false,
                    modelId = configuredModel,
                  )
                )
              }
            }
          }
          RequestTemplateType.ELEVENLABS_COMPATIBLE ->
            TtsEngineConstants.ELEVENLABS_CHAR_DEFAULT_VOICES.map { presetVoice ->
              VoiceProfile(
                id = "${effectiveConfig.id}_${presetVoice.voiceId}",
                name = "${effectiveConfig.name}: ${presetVoice.displayName}",
                languageCode = preferredLang,
                providerId = effectiveConfig.id,
                remoteVoiceId = presetVoice.voiceId,
                isBuiltIn = false,
                modelId = configuredModel ?: TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL,
                stability = effectiveConfig.stability,
                similarityBoost = effectiveConfig.similarityBoost,
                style = effectiveConfig.style,
                useSpeakerBoost = effectiveConfig.useSpeakerBoost,
              )
            }
          else -> listOf(defaultProfile)
        }

      fetched.ifEmpty { fallbackVoices }
    }

  override suspend fun testConnection(): ProviderTestResult =
    withContext(Dispatchers.IO) {
      val startMs = System.currentTimeMillis()
      val httpUrl = resolveNormalizedBaseHttpUrl()
      if (httpUrl == null || (httpUrl.scheme != "http" && httpUrl.scheme != "https")) {
        return@withContext ProviderTestResult(
          success = false,
          providerId = effectiveConfig.id,
          latencyMs = 0L,
          message = "Invalid URL: must start with http:// or https://",
          errorType = TtsErrorType.BAD_REQUEST,
        )
      }

      val isElevenLabs = effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE
      if (isElevenLabs &&
        TtsEngineConstants.isElevenLabsUrl(effectiveConfig.baseUrl) &&
        effectiveConfig.apiKey.isBlank()
      ) {
        return@withContext ProviderTestResult(
          success = false,
          providerId = effectiveConfig.id,
          latencyMs = 0L,
          message = "Missing ElevenLabs API Key. Enter your xi-api-key in API & Voices or Character Configure.",
          errorType = TtsErrorType.AUTH,
        )
      }

      val targetProbeUrl =
        if (isElevenLabs) {
          resolveVoicesHttpUrl() ?: httpUrl.newBuilder().addPathSegments("v1/voices").build()
        } else {
          resolveSynthesisHttpUrl(baseHttpUrl = httpUrl, remoteVoice = "default") ?: httpUrl
        }
      val requestBuilder =
        if (isElevenLabs) {
          Request.Builder().url(targetProbeUrl).get().tag(effectiveConfig.id)
        } else {
          Request.Builder().url(targetProbeUrl).head().tag(effectiveConfig.id)
        }
      applyAuthHeader(requestBuilder)
      val probeUrlStr = redactUrlForLog(targetProbeUrl)
      logDebug("Testing connection via ${if (isElevenLabs) "GET" else "HEAD"} $probeUrlStr (provider=${effectiveConfig.id})")

      try {
        client.newCall(requestBuilder.build()).execute().use { response ->
          val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
          val errContentType =
            (response.header("Content-Type") ?: response.body?.contentType()?.toString()).orEmpty().lowercase()
          val rawErrorBody =
            if (!response.isSuccessful) {
              runCatching { response.body?.string()?.take(4096) }.getOrNull().orEmpty()
            } else {
              ""
            }
          val parsedErr =
            if (!response.isSuccessful) {
              extractReadableErrorDetail(
                rawBody = rawErrorBody,
                statusCode = response.code,
                contentType = errContentType,
                resolvedUrl = targetProbeUrl,
              )
            } else {
              null
            }
          if (!response.isSuccessful) {
            logWarn("Test probe HTTP ${response.code} from $probeUrlStr")
          }
          return@withContext when (response.code) {
            in 200..299 -> {
              val voices =
                if (isElevenLabs) {
                  val body = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                  parseRemoteVoicesJson(body).ifEmpty { getAvailableVoices() }
                } else {
                  getAvailableVoices()
                }
              ProviderTestResult(
                success = true,
                providerId = effectiveConfig.id,
                latencyMs = latency,
                message =
                  if (isElevenLabs) {
                    "ElevenLabs connected (${voices.size} voice(s)) in ${latency}ms"
                  } else {
                    "Reachable (HTTP ${response.code}) in ${latency}ms"
                  },
                discoveredVoicesCount = voices.size,
              )
            }
            405 -> {
              val voices = getAvailableVoices()
              ProviderTestResult(
                success = true,
                providerId = effectiveConfig.id,
                latencyMs = latency,
                message = "Reachable (HTTP ${response.code}) in ${latency}ms",
                discoveredVoicesCount = voices.size,
              )
            }
            401, 403 ->
              ProviderTestResult(
                success = false,
                providerId = effectiveConfig.id,
                latencyMs = latency,
                message = parsedErr ?: "Authentication failed (HTTP ${response.code}). Check API key/header.",
                errorType = TtsErrorType.AUTH,
              )
            402, 429 ->
              ProviderTestResult(
                success = false,
                providerId = effectiveConfig.id,
                latencyMs = latency,
                message = parsedErr ?: "Quota or rate limit exceeded (HTTP ${response.code}).",
                errorType = TtsErrorType.RATE_LIMIT,
              )
            in 500..599 ->
              ProviderTestResult(
                success = false,
                providerId = effectiveConfig.id,
                latencyMs = latency,
                message = parsedErr ?: "Remote server error (HTTP ${response.code}).",
                errorType = TtsErrorType.SERVER_ERROR,
              )
            else ->
              if (isElevenLabs) {
                ProviderTestResult(
                  success = false,
                  providerId = effectiveConfig.id,
                  latencyMs = latency,
                  message = parsedErr ?: "ElevenLabs error (HTTP ${response.code}).",
                  errorType = TtsErrorType.BAD_REQUEST,
                )
              } else {
                ProviderTestResult(
                  success = true,
                  providerId = effectiveConfig.id,
                  latencyMs = latency,
                  message = "Endpoint responded (HTTP ${response.code}) in ${latency}ms",
                  discoveredVoicesCount = 1,
                )
              }
          }
        }
      } catch (e: SocketTimeoutException) {
        ProviderTestResult(
          success = false,
          providerId = effectiveConfig.id,
          latencyMs = (System.currentTimeMillis() - startMs),
          message = "Connection timed out after ${effectiveConfig.timeoutMs}ms.",
          errorType = TtsErrorType.NETWORK,
        )
      } catch (e: IOException) {
        ProviderTestResult(
          success = false,
          providerId = effectiveConfig.id,
          latencyMs = (System.currentTimeMillis() - startMs),
          message = "Network unreachable: ${e.localizedMessage ?: "I/O error"}",
          errorType = TtsErrorType.NETWORK,
        )
      }
    }

  override fun stop() {
    activeCall?.cancel()
    activeCall = null
  }

  override fun dispose() {
    stop()
    for (call in client.dispatcher.queuedCalls()) {
      if (call.request().tag() == effectiveConfig.id) call.cancel()
    }
    for (call in client.dispatcher.runningCalls()) {
      if (call.request().tag() == effectiveConfig.id) call.cancel()
    }
  }

  internal fun buildSynthesisRequest(
    text: String,
    voiceProfile: VoiceProfile,
    pitch: Float,
    rate: Float,
  ): Request? {
    val baseHttpUrl = resolveNormalizedBaseHttpUrl() ?: return null
    val isEleven = effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE
    val remoteVoice =
      if (isEleven) {
        cleanRemoteVoiceId(voiceProfile.remoteVoiceId) ?: return null
      } else {
        cleanRemoteVoiceId(voiceProfile.remoteVoiceId)
          ?: effectiveConfig.defaultModel.trim().ifBlank { "default" }
      }
    val synthesisUrl = resolveSynthesisHttpUrl(baseHttpUrl, remoteVoice) ?: return null

    val builder = Request.Builder().tag(effectiveConfig.id)
    applyAuthHeader(builder)

    if (effectiveConfig.requestTemplateType == RequestTemplateType.QUERY_STRING_GET) {
      val urlBuilder =
        synthesisUrl
          .newBuilder()
          .addQueryParameter("text", text)
          .addQueryParameter("voice", remoteVoice)
          .addQueryParameter("lang", voiceProfile.languageCode)
          .addQueryParameter("rate", rate.toString())
          .addQueryParameter("pitch", pitch.toString())
      if (effectiveConfig.defaultModel.isNotBlank()) {
        urlBuilder.addQueryParameter("model", effectiveConfig.defaultModel)
      }
      return builder.url(urlBuilder.build()).get().build()
    }

    val url = synthesisUrl
    val payloadMap: Map<String, Any> =
      when (effectiveConfig.requestTemplateType) {
        RequestTemplateType.OPENAI_COMPATIBLE ->
          mapOf(
            "model" to (voiceProfile.modelId?.trim()?.takeIf { it.isNotEmpty() } ?: effectiveConfig.defaultModel.ifBlank { "tts-1" }),
            "input" to text,
            "voice" to remoteVoice,
            "speed" to roundTwoDecimals(rate),
            "response_format" to "mp3",
          )
        RequestTemplateType.ELEVENLABS_COMPATIBLE ->
          buildMap {
            val resolvedModelId =
              voiceProfile.modelId?.trim()?.takeIf {
                it.isNotEmpty() && !TtsEngineConstants.isOpenAiPlaceholderModel(it)
              }
                ?: effectiveConfig.defaultModel.trim().takeIf {
                  it.isNotEmpty() && !TtsEngineConstants.isOpenAiPlaceholderModel(it)
                }
                ?: TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
            val rawLang = voiceProfile.languageCode.ifBlank { effectiveConfig.defaultLanguageCode }
            val resolvedLanguageCode = TtsEngineConstants.normalizeElevenLabsLanguageCode(rawLang)
            put("text", text)
            put("model_id", resolvedModelId)
            if (!resolvedLanguageCode.isNullOrBlank()) {
              put("language_code", resolvedLanguageCode)
            }
            val voiceSettings =
              buildMap<String, Any> {
                put("stability", roundTwoDecimals(voiceProfile.stability.coerceIn(0f, 1f)))
                put("similarity_boost", roundTwoDecimals(voiceProfile.similarityBoost.coerceIn(0f, 1f)))
                put("style", roundTwoDecimals(voiceProfile.style.coerceIn(0f, 1f)))
                put("use_speaker_boost", voiceProfile.useSpeakerBoost)
                if (kotlin.math.abs(rate - 1.0f) >= 0.02f) {
                  put("speed", roundTwoDecimals(rate.coerceIn(0.7f, 1.2f)))
                }
              }
            put("voice_settings", voiceSettings)
          }
        RequestTemplateType.GENERIC_JSON ->
          buildMap {
            put("text", text)
            put("voice", remoteVoice)
            put("language", voiceProfile.languageCode.ifBlank { effectiveConfig.defaultLanguageCode })
            put("rate", roundTwoDecimals(rate))
            put("pitch", roundTwoDecimals(pitch))
            val resolvedModel =
              voiceProfile.modelId?.trim()?.takeIf { it.isNotEmpty() }
                ?: effectiveConfig.defaultModel.trim().takeIf { it.isNotEmpty() }
            if (resolvedModel != null) {
              put("model", resolvedModel)
            }
          }
        RequestTemplateType.QUERY_STRING_GET -> emptyMap()
      }

    val jsonString = jsonMapAdapter.toJson(payloadMap)
    val requestBody = jsonString.toRequestBody(JSON_MEDIA_TYPE)
    return builder
      .url(url)
      .addHeader("Accept", "audio/*, application/json")
      .post(requestBody)
      .build()
  }

  private fun applyAuthHeader(builder: Request.Builder) {
    val key = effectiveConfig.apiKey.trim()
    val headerName = effectiveConfig.authHeaderName.trim()
    if (key.isNotEmpty() && headerName.isNotEmpty()) {
      val prefix = effectiveConfig.authPrefix.trim()
      val headerValue = if (prefix.isNotEmpty()) "$prefix $key" else key
      builder.addHeader(headerName, headerValue)
    }
  }

  private fun resolveNormalizedBaseHttpUrl(): HttpUrl? {
    val isEleven = effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE
    val normalized =
      TtsEngineConstants.normalizeBaseUrlForTemplate(
        rawBaseUrl = effectiveConfig.baseUrl,
        isElevenLabs = isEleven,
      )
    val parsed = normalized.toHttpUrlOrNull() ?: return null
    if ((parsed.scheme != "http" && parsed.scheme != "https") || parsed.host.isBlank()) {
      return null
    }
    return parsed
  }

  private fun resolveVoicesHttpUrl(): HttpUrl? {
    val baseHttpUrl = resolveNormalizedBaseHttpUrl() ?: return null
    val strippedBaseSegments =
      baseHttpUrl.pathSegments
        .filter { it.isNotEmpty() }
        .dropLastWhile { seg ->
          seg.equals("voices", ignoreCase = true) ||
            seg.equals("speech", ignoreCase = true) ||
            seg.equals("audio", ignoreCase = true) ||
            seg.equals("text-to-speech", ignoreCase = true) ||
            seg.equals("v1", ignoreCase = true)
        }
    return buildMergedHttpUrl(
      baseHttpUrl = baseHttpUrl,
      baseSegments = strippedBaseSegments,
      endpointSegments = listOf("v1", "voices"),
      queryString = null,
    )
  }

  private fun resolveSynthesisHttpUrl(
    baseHttpUrl: HttpUrl,
    remoteVoice: String,
  ): HttpUrl? {
    val templatePath = resolveEndpointPathTemplate()
    val pathPart = templatePath.substringBefore('?')
    val queryPart = templatePath.substringAfter('?', missingDelimiterValue = "").takeIf { it.isNotBlank() }

    val baseSegments = baseHttpUrl.pathSegments.filter { it.isNotEmpty() }
    val rawTemplateSegments = pathPart.split('/').filter { it.isNotEmpty() }
    val substitutedSegments =
      rawTemplateSegments.map { seg ->
        seg
          .replace("{voice_id}", remoteVoice)
          .replace("{voice}", remoteVoice)
      }

    return buildMergedHttpUrl(
      baseHttpUrl = baseHttpUrl,
      baseSegments = baseSegments,
      endpointSegments = substitutedSegments,
      queryString = queryPart,
    )
  }

  private fun buildMergedHttpUrl(
    baseHttpUrl: HttpUrl,
    baseSegments: List<String>,
    endpointSegments: List<String>,
    queryString: String?,
  ): HttpUrl {
    // Deduplicate overlapping suffix/prefix path segments (e.g. base ends with /v1 and endpoint starts with /v1)
    var overlap = 0
    val maxCheck = minOf(baseSegments.size, endpointSegments.size)
    for (len in maxCheck downTo 1) {
      val baseTail = baseSegments.subList(baseSegments.size - len, baseSegments.size)
      val endpointHead = endpointSegments.subList(0, len)
      if (baseTail.indices.all { idx -> baseTail[idx].equals(endpointHead[idx], ignoreCase = true) }) {
        overlap = len
        break
      }
    }
    val combinedSegments = baseSegments + endpointSegments.drop(overlap)
    val builder = baseHttpUrl.newBuilder().encodedPath("/")
    for (segment in combinedSegments) {
      builder.addPathSegment(segment)
    }
    if (!queryString.isNullOrBlank()) {
      builder.encodedQuery(queryString)
    }
    return builder.build()
  }

  private fun resolveEndpointPathTemplate(): String {
    return if (effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
      TtsEngineConstants.normalizeElevenLabsEndpointPath(effectiveConfig.endpointPath)
    } else {
      val raw = effectiveConfig.endpointPath.trim().ifEmpty { "/v1/audio/speech" }
      val withSlash = if (raw.startsWith("/")) raw else "/$raw"
      withSlash.replace(Regex("/+"), "/")
    }
  }

  private fun cleanRemoteVoiceId(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val unwrapped =
      if (trimmed.startsWith("{") && trimmed.endsWith("}") && trimmed.length > 2) {
        trimmed.substring(1, trimmed.length - 1).trim()
      } else {
        trimmed
      }
    if (unwrapped.isEmpty() ||
      unwrapped.equals("voice_id", ignoreCase = true) ||
      unwrapped.equals("voice", ignoreCase = true) ||
      unwrapped.equals("default", ignoreCase = true) ||
      unwrapped.contains('/')
    ) {
      return null
    }
    return unwrapped
  }

  private fun mapHttpFailure(
    statusCode: Int,
    rawBody: String,
    contentType: String,
    resolvedUrl: HttpUrl?,
  ): TtsSynthesisResult.Failure {
    val detail =
      extractReadableErrorDetail(
        rawBody = rawBody,
        statusCode = statusCode,
        contentType = contentType,
        resolvedUrl = resolvedUrl,
      )
    return when (statusCode) {
      401, 403 ->
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.AUTH,
          message = "API Key rejected (HTTP $statusCode) by '${effectiveConfig.name}': $detail. Check API Key in Voice / API Configure or API & Voices.",
          httpStatusCode = statusCode,
          retryable = true,
        )
      402, 429 ->
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.RATE_LIMIT,
          message = "Quota/rate limit (HTTP $statusCode) on '${effectiveConfig.name}': $detail",
          httpStatusCode = statusCode,
          retryable = true,
        )
      in 500..599 ->
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.SERVER_ERROR,
          message = "Server error (HTTP $statusCode) on '${effectiveConfig.name}': $detail",
          httpStatusCode = statusCode,
          retryable = true,
        )
      else ->
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.BAD_REQUEST,
          message = "Request failed (HTTP $statusCode) on '${effectiveConfig.name}': $detail",
          httpStatusCode = statusCode,
          retryable = false,
        )
    }
  }

  private fun extractReadableErrorDetail(
    rawBody: String,
    statusCode: Int,
    contentType: String,
    resolvedUrl: HttpUrl?,
  ): String {
    extractJsonErrorMessage(rawBody)?.let { jsonMsg ->
      if (statusCode == 404 && resolvedUrl != null) {
        return "$jsonMsg (${resolvedUrl.host}${resolvedUrl.encodedPath}). Check Endpoint Path and Voice ID."
      }
      return jsonMsg
    }

    val hostSummary =
      resolvedUrl?.let { "${it.host}${it.encodedPath}" }
    val trimmed = rawBody.trim()
    val looksHtml =
      contentType.contains("html") ||
        trimmed.startsWith("<!doctype", ignoreCase = true) ||
        trimmed.startsWith("<html", ignoreCase = true) ||
        trimmed.contains("<title", ignoreCase = true) ||
        trimmed.contains("<body", ignoreCase = true) ||
        trimmed.contains("</html", ignoreCase = true)

    val hint404 =
      if (statusCode == 404) {
        if (effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
          "Check Base URL (use https://api.elevenlabs.io), Endpoint Path (/v1/text-to-speech/{voice_id}), and Voice ID."
        } else {
          "Check Base URL, Endpoint Path, and Voice ID."
        }
      } else {
        null
      }

    if (looksHtml) {
      val extractedTitle = extractHtmlSummary(trimmed)
      return buildString {
        append("HTTP $statusCode")
        if (!hostSummary.isNullOrBlank()) {
          append(" from $hostSummary")
        }
        if (!extractedTitle.isNullOrBlank()) {
          append(" — $extractedTitle")
        }
        if (!hint404.isNullOrBlank()) {
          append(". $hint404")
        }
      }
    }

    val cleanPlain =
      trimmed
        .replace(Regex("\\s+"), " ")
        .take(200)
        .ifBlank { "HTTP $statusCode" }
    return if (!hint404.isNullOrBlank()) {
      "$cleanPlain${if (!hostSummary.isNullOrBlank()) " ($hostSummary)" else ""}. $hint404"
    } else {
      cleanPlain
    }
  }

  private fun extractHtmlSummary(html: String): String? {
    val titleMatch = HTML_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
    val rawSummary =
      if (!titleMatch.isNullOrBlank()) {
        titleMatch
      } else {
        val h1Match = HTML_H1_REGEX.find(html)?.groupValues?.getOrNull(1)
        if (!h1Match.isNullOrBlank()) {
          h1Match
        } else {
          html
            .replace(HTML_SCRIPT_STYLE_REGEX, " ")
            .replace(HTML_TAG_REGEX, " ")
        }
      }
    val decoded =
      rawSummary
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
        .replace(HTML_TAG_REGEX, " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(140)
    return decoded.takeIf { it.isNotBlank() }
  }

  private fun redactUrlForLog(url: HttpUrl): String {
    if (url.querySize == 0) return url.toString()
    val builder = url.newBuilder().query(null)
    for (i in 0 until url.querySize) {
      val name = url.queryParameterName(i)
      val value = url.queryParameterValue(i)
      val isSensitive =
        name.contains("key", ignoreCase = true) ||
          name.contains("token", ignoreCase = true) ||
          name.contains("secret", ignoreCase = true) ||
          name.contains("auth", ignoreCase = true)
      builder.addQueryParameter(name, if (isSensitive) "***" else value)
    }
    return builder.build().toString()
  }

  private fun logDebug(message: String) {
    runCatching { Log.d(TAG, message) }
  }

  private fun logWarn(message: String) {
    runCatching { Log.w(TAG, message) }
  }

  private fun parseRemoteVoicesJson(rawJson: String): List<VoiceProfile> {
    val root = parseJsonMap(rawJson) ?: return emptyList()
    val rawList = (root["voices"] as? List<*>) ?: (root["data"] as? List<*>) ?: return emptyList()
    val fallbackLang =
      if (effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
        effectiveConfig.defaultLanguageCode.trim().ifBlank { TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT }
      } else {
        TtsEngineConstants.DEFAULT_LANGUAGE_EN
      }
    val configuredModel =
      effectiveConfig.defaultModel.trim().ifBlank {
        if (effectiveConfig.requestTemplateType == RequestTemplateType.ELEVENLABS_COMPATIBLE) {
          TtsEngineConstants.ELEVENLABS_DEFAULT_MODEL
        } else {
          ""
        }
      }.takeIf { it.isNotEmpty() }

    val list = ArrayList<VoiceProfile>(rawList.size.coerceAtMost(40))
    for (entry in rawList.take(40)) {
      val item = entry as? Map<*, *> ?: continue
      val remoteId =
        (item["voice_id"] as? String)?.takeIf { it.isNotBlank() }
          ?: (item["id"] as? String)?.takeIf { it.isNotBlank() }
          ?: continue
      val name = (item["name"] as? String)?.takeIf { it.isNotBlank() } ?: remoteId
      val labelsMap = item["labels"] as? Map<*, *>
      val lang =
        (item["language"] as? String)?.takeIf { it.isNotBlank() }
          ?: (labelsMap?.get("language") as? String)?.takeIf { it.isNotBlank() }
          ?: fallbackLang
      val genderHint =
        (item["gender"] as? String)?.takeIf { it.isNotBlank() }
          ?: (labelsMap?.get("gender") as? String)?.takeIf { it.isNotBlank() }
      val displayName =
        if (genderHint != null && !name.contains(genderHint, ignoreCase = true)) {
          "${effectiveConfig.name}: $name • $genderHint"
        } else {
          "${effectiveConfig.name}: $name"
        }
      list.add(
        VoiceProfile(
          id = "${effectiveConfig.id}_$remoteId",
          name = displayName,
          languageCode = lang,
          providerId = effectiveConfig.id,
          remoteVoiceId = remoteId,
          isBuiltIn = false,
          modelId = configuredModel,
          stability = effectiveConfig.stability,
          similarityBoost = effectiveConfig.similarityBoost,
          style = effectiveConfig.style,
          useSpeakerBoost = effectiveConfig.useSpeakerBoost,
        )
      )
    }
    return list
  }

  private fun extractBase64Audio(rawJson: String): ByteArray? {
    val obj = parseJsonMap(rawJson) ?: return null
    val encoded =
      (obj["audioContent"] as? String)?.takeIf { it.isNotBlank() }
        ?: (obj["audio"] as? String)?.takeIf { it.isNotBlank() }
        ?: (obj["data"] as? String)?.takeIf { it.isNotBlank() }
        ?: return null
    val pureBase64 = encoded.substringAfter("base64,", encoded).trim()
    return pureBase64.decodeBase64()?.toByteArray()
  }

  private fun extractJsonErrorMessage(raw: String): String? {
    val obj = parseJsonMap(raw) ?: return null
    val nested = obj["error"] as? Map<*, *>
    val nestedMsg = (nested?.get("message") as? String)?.takeIf { it.isNotBlank() }
    if (nestedMsg != null) return nestedMsg

    val detailMap = obj["detail"] as? Map<*, *>
    if (detailMap != null) {
      val detailMsg = (detailMap["message"] as? String)?.takeIf { it.isNotBlank() }
      val detailStatus = (detailMap["status"] as? String)?.takeIf { it.isNotBlank() }
      return when {
        detailMsg != null && detailStatus != null -> "$detailStatus: $detailMsg"
        detailMsg != null -> detailMsg
        detailStatus != null -> detailStatus
        else -> null
      }
    }

    return (obj["message"] as? String)?.takeIf { it.isNotBlank() }
      ?: (obj["detail"] as? String)?.takeIf { it.isNotBlank() }
  }

  private fun parseJsonMap(raw: String): Map<String, Any?>? {
    if (!raw.trimStart().startsWith("{")) return null
    return runCatching { jsonReadMapAdapter.fromJson(raw) }.getOrNull()
  }

  private fun roundTwoDecimals(value: Float): Double = kotlin.math.round(value * 100.0) / 100.0

  companion object {
    private const val TAG = "CustomHttpTtsProvider"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val HTML_TITLE_REGEX = Regex("""(?is)<title[^>]*>(.*?)</title>""")
    private val HTML_H1_REGEX = Regex("""(?is)<h1[^>]*>(.*?)</h1>""")
    private val HTML_SCRIPT_STYLE_REGEX = Regex("""(?is)<(?:script|style|svg)[^>]*>.*?</(?:script|style|svg)>""")
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")

    private val jsonMapAdapter: JsonAdapter<Map<String, Any>> by lazy {
      val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
      ModelJsonSerializer.moshi.adapter(type)
    }

    private val jsonReadMapAdapter: JsonAdapter<Map<String, Any?>> by lazy {
      val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
      ModelJsonSerializer.moshi.adapter(type)
    }

    val defaultHttpClient: OkHttpClient by lazy {
      OkHttpClient.Builder()
        .retryOnConnectionFailure(true)
        .build()
    }
  }
}
