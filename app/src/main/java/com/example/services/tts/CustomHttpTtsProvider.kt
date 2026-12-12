package com.example.services.tts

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

  override val providerId: String = config.id
  override val displayName: String = config.name

  private val client: OkHttpClient =
    sharedClient
      .newBuilder()
      .connectTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
      .readTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
      .writeTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
      .callTimeout(config.timeoutMs + 2_000L, TimeUnit.MILLISECONDS)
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

      if (!config.enabled) {
        return@withContext TtsSynthesisResult.Failure(
          errorType = TtsErrorType.ENGINE_UNAVAILABLE,
          message = "Provider '${config.name}' is disabled.",
          retryable = true,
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
            message = "Invalid API base URL or endpoint for '${config.name}'.",
            retryable = false,
          )

      val call = client.newCall(request)
      activeCall = call

      try {
        call.execute().use { response ->
          val statusCode = response.code
          if (!response.isSuccessful) {
            val errorSnippet = runCatching { response.body?.string()?.take(220) }.getOrNull().orEmpty()
            return@withContext mapHttpFailure(statusCode, errorSnippet)
          }

          val body =
            response.body
              ?: return@withContext TtsSynthesisResult.Failure(
                errorType = TtsErrorType.INVALID_RESPONSE,
                message = "Empty response body from '${config.name}'.",
                httpStatusCode = statusCode,
                retryable = true,
              )

          val contentType =
            (response.header("Content-Type") ?: body.contentType()?.toString()).orEmpty().lowercase()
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
              message = "Provider '${config.name}' returned 0 bytes of audio.",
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
          message = "Request to '${config.name}' timed out after ${config.timeoutMs} ms.",
          retryable = true,
        )
      } catch (e: UnknownHostException) {
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.NETWORK,
          message = "Cannot reach host for '${config.name}'. Check URL or internet connection.",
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
            message = "Network error for '${config.name}': ${e.localizedMessage ?: "I/O failure"}",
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
      val defaultProfile =
        VoiceProfile(
          id = "${config.id}_default",
          name = "${config.name} (${config.defaultModel.ifBlank { "Default" }})",
          languageCode = TtsEngineConstants.DEFAULT_LANGUAGE_EN,
          providerId = config.id,
          remoteVoiceId = config.defaultModel.ifBlank { "alloy" },
          isBuiltIn = false,
        )

      val baseUrl =
        config.baseUrl.trim().trimEnd('/').toHttpUrlOrNull()
          ?: return@withContext listOf(defaultProfile)
      val voicesUrl = baseUrl.newBuilder().addPathSegments("v1/voices").build()
      val requestBuilder = Request.Builder().url(voicesUrl).get().tag(config.id)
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
        if (config.requestTemplateType == RequestTemplateType.OPENAI_COMPATIBLE) {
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
            val customModel = config.defaultModel.trim()
            if (customModel.isNotEmpty() &&
              !customModel.startsWith("tts-") &&
              openAiVoices.none { it.first.equals(customModel, ignoreCase = true) }
            ) {
              add(defaultProfile)
            }
            for ((voiceId, label) in openAiVoices) {
              add(
                VoiceProfile(
                  id = "${config.id}_$voiceId",
                  name = "${config.name}: $label",
                  languageCode = TtsEngineConstants.DEFAULT_LANGUAGE_EN,
                  providerId = config.id,
                  remoteVoiceId = voiceId,
                  isBuiltIn = false,
                )
              )
            }
          }
        } else {
          listOf(defaultProfile)
        }

      fetched.ifEmpty { fallbackVoices }
    }

  override suspend fun testConnection(): ProviderTestResult =
    withContext(Dispatchers.IO) {
      val startMs = System.currentTimeMillis()
      val sanitizedBase = config.baseUrl.trim().trimEnd('/')
      val httpUrl = sanitizedBase.toHttpUrlOrNull()
      if (httpUrl == null || (httpUrl.scheme != "http" && httpUrl.scheme != "https")) {
        return@withContext ProviderTestResult(
          success = false,
          providerId = config.id,
          latencyMs = 0L,
          message = "Invalid URL: must start with http:// or https://",
          errorType = TtsErrorType.BAD_REQUEST,
        )
      }

      val probeUrl =
        httpUrl.newBuilder().encodedPath(resolveEndpointPath(voiceId = "default")).build()
      val requestBuilder = Request.Builder().url(probeUrl).head().tag(config.id)
      applyAuthHeader(requestBuilder)

      try {
        client.newCall(requestBuilder.build()).execute().use { response ->
          val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
          return@withContext when (response.code) {
            in 200..299, 405 -> {
              val voices = getAvailableVoices()
              ProviderTestResult(
                success = true,
                providerId = config.id,
                latencyMs = latency,
                message = "Reachable (HTTP ${response.code}) in ${latency}ms",
                discoveredVoicesCount = voices.size,
              )
            }
            401, 403 ->
              ProviderTestResult(
                success = false,
                providerId = config.id,
                latencyMs = latency,
                message = "Authentication failed (HTTP ${response.code}). Check API key/header.",
                errorType = TtsErrorType.AUTH,
              )
            429 ->
              ProviderTestResult(
                success = false,
                providerId = config.id,
                latencyMs = latency,
                message = "Rate-limited by provider (HTTP 429).",
                errorType = TtsErrorType.RATE_LIMIT,
              )
            in 500..599 ->
              ProviderTestResult(
                success = false,
                providerId = config.id,
                latencyMs = latency,
                message = "Remote server error (HTTP ${response.code}).",
                errorType = TtsErrorType.SERVER_ERROR,
              )
            else ->
              ProviderTestResult(
                success = true,
                providerId = config.id,
                latencyMs = latency,
                message = "Endpoint responded (HTTP ${response.code}) in ${latency}ms",
                discoveredVoicesCount = 1,
              )
          }
        }
      } catch (e: SocketTimeoutException) {
        ProviderTestResult(
          success = false,
          providerId = config.id,
          latencyMs = (System.currentTimeMillis() - startMs),
          message = "Connection timed out after ${config.timeoutMs}ms.",
          errorType = TtsErrorType.NETWORK,
        )
      } catch (e: IOException) {
        ProviderTestResult(
          success = false,
          providerId = config.id,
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
      if (call.request().tag() == config.id) call.cancel()
    }
    for (call in client.dispatcher.runningCalls()) {
      if (call.request().tag() == config.id) call.cancel()
    }
  }

  internal fun buildSynthesisRequest(
    text: String,
    voiceProfile: VoiceProfile,
    pitch: Float,
    rate: Float,
  ): Request? {
    val cleanBase = config.baseUrl.trim().trimEnd('/')
    val baseHttpUrl = cleanBase.toHttpUrlOrNull() ?: return null
    val remoteVoice =
      voiceProfile.remoteVoiceId?.takeIf { it.isNotBlank() }
        ?: config.defaultModel.ifBlank { "default" }
    val resolvedPath = resolveEndpointPath(remoteVoice)

    val builder = Request.Builder().tag(config.id)
    applyAuthHeader(builder)

    if (config.requestTemplateType == RequestTemplateType.QUERY_STRING_GET) {
      val urlBuilder =
        baseHttpUrl
          .newBuilder()
          .encodedPath(resolvedPath)
          .addQueryParameter("text", text)
          .addQueryParameter("voice", remoteVoice)
          .addQueryParameter("lang", voiceProfile.languageCode)
          .addQueryParameter("rate", rate.toString())
          .addQueryParameter("pitch", pitch.toString())
      if (config.defaultModel.isNotBlank()) {
        urlBuilder.addQueryParameter("model", config.defaultModel)
      }
      return builder.url(urlBuilder.build()).get().build()
    }

    val url = baseHttpUrl.newBuilder().encodedPath(resolvedPath).build()
    val payloadMap: Map<String, Any> =
      when (config.requestTemplateType) {
        RequestTemplateType.OPENAI_COMPATIBLE ->
          mapOf(
            "model" to config.defaultModel.ifBlank { "tts-1" },
            "input" to text,
            "voice" to remoteVoice,
            "speed" to rate.toDouble(),
            "response_format" to "mp3",
          )
        RequestTemplateType.ELEVENLABS_COMPATIBLE ->
          buildMap {
            put("text", text)
            if (config.defaultModel.isNotBlank()) {
              put("model_id", config.defaultModel)
            }
            put(
              "voice_settings",
              mapOf("stability" to 0.5, "similarity_boost" to 0.75),
            )
          }
        RequestTemplateType.GENERIC_JSON ->
          buildMap {
            put("text", text)
            put("voice", remoteVoice)
            put("language", voiceProfile.languageCode)
            put("rate", rate.toDouble())
            put("pitch", pitch.toDouble())
            if (config.defaultModel.isNotBlank()) {
              put("model", config.defaultModel)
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
    val key = config.apiKey.trim()
    val headerName = config.authHeaderName.trim()
    if (key.isNotEmpty() && headerName.isNotEmpty()) {
      val prefix = config.authPrefix.trim()
      val headerValue = if (prefix.isNotEmpty()) "$prefix $key" else key
      builder.addHeader(headerName, headerValue)
    }
  }

  private fun resolveEndpointPath(voiceId: String): String {
    val raw = config.endpointPath.trim().ifEmpty { "/v1/audio/speech" }
    val normalized = if (raw.startsWith("/")) raw else "/$raw"
    return normalized.replace("{voice_id}", voiceId).replace("{voice}", voiceId)
  }

  private fun mapHttpFailure(statusCode: Int, snippet: String): TtsSynthesisResult.Failure {
    val detail = extractJsonErrorMessage(snippet) ?: snippet.ifBlank { "HTTP $statusCode" }
    return when (statusCode) {
      401, 403 ->
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.AUTH,
          message = "Auth rejected ($statusCode) by '${config.name}': $detail",
          httpStatusCode = statusCode,
          retryable = true,
        )
      429 ->
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.RATE_LIMIT,
          message = "Rate limit hit (429) on '${config.name}': $detail",
          httpStatusCode = statusCode,
          retryable = true,
        )
      in 500..599 ->
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.SERVER_ERROR,
          message = "Server error ($statusCode) on '${config.name}': $detail",
          httpStatusCode = statusCode,
          retryable = true,
        )
      else ->
        TtsSynthesisResult.Failure(
          errorType = TtsErrorType.BAD_REQUEST,
          message = "Request failed ($statusCode) on '${config.name}': $detail",
          httpStatusCode = statusCode,
          retryable = false,
        )
    }
  }

  private fun parseRemoteVoicesJson(rawJson: String): List<VoiceProfile> {
    val root = parseJsonMap(rawJson) ?: return emptyList()
    val rawList = (root["voices"] as? List<*>) ?: (root["data"] as? List<*>) ?: return emptyList()
    val list = ArrayList<VoiceProfile>(rawList.size.coerceAtMost(40))
    for (entry in rawList.take(40)) {
      val item = entry as? Map<*, *> ?: continue
      val remoteId =
        (item["voice_id"] as? String)?.takeIf { it.isNotBlank() }
          ?: (item["id"] as? String)?.takeIf { it.isNotBlank() }
          ?: continue
      val name = (item["name"] as? String)?.takeIf { it.isNotBlank() } ?: remoteId
      val lang =
        (item["language"] as? String)?.takeIf { it.isNotBlank() }
          ?: TtsEngineConstants.DEFAULT_LANGUAGE_EN
      val labelsMap = item["labels"] as? Map<*, *>
      val genderHint =
        (item["gender"] as? String)?.takeIf { it.isNotBlank() }
          ?: (labelsMap?.get("gender") as? String)?.takeIf { it.isNotBlank() }
      val displayName =
        if (genderHint != null && !name.contains(genderHint, ignoreCase = true)) {
          "${config.name}: $name • $genderHint"
        } else {
          "${config.name}: $name"
        }
      list.add(
        VoiceProfile(
          id = "${config.id}_$remoteId",
          name = displayName,
          languageCode = lang,
          providerId = config.id,
          remoteVoiceId = remoteId,
          isBuiltIn = false,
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
    return nestedMsg
      ?: (obj["message"] as? String)?.takeIf { it.isNotBlank() }
      ?: (obj["detail"] as? String)?.takeIf { it.isNotBlank() }
  }

  private fun parseJsonMap(raw: String): Map<String, Any?>? {
    if (!raw.trimStart().startsWith("{")) return null
    return runCatching { jsonReadMapAdapter.fromJson(raw) }.getOrNull()
  }

  companion object {
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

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
