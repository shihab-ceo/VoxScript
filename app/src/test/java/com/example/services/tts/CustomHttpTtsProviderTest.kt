package com.example.services.tts

import com.example.models.ApiProviderConfig
import com.example.models.RequestTemplateType
import com.example.models.VoiceProfile
import java.io.File
import java.net.SocketTimeoutException
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomHttpTtsProviderTest {

  private fun clientWithResponse(handler: (okhttp3.Request) -> Response): OkHttpClient =
    OkHttpClient.Builder()
      .addInterceptor(
        Interceptor { chain ->
          handler(chain.request())
        }
      )
      .build()

  private fun sampleConfig(
    template: RequestTemplateType = RequestTemplateType.OPENAI_COMPATIBLE,
    endpoint: String = "/v1/audio/speech",
  ): ApiProviderConfig =
    ApiProviderConfig(
      id = "custom_tts",
      name = "Test TTS API",
      baseUrl = "https://tts.example.org",
      apiKey = "secret-token",
      authHeaderName = "Authorization",
      authPrefix = "Bearer",
      defaultModel = "tts-1",
      endpointPath = endpoint,
      requestTemplateType = template,
      enabled = true,
      priority = 1,
      timeoutMs = 5_000L,
    )

  private val sampleVoice =
    VoiceProfile(
      id = "custom_tts_alloy",
      name = "Alloy",
      languageCode = "en-US",
      providerId = "custom_tts",
      remoteVoiceId = "alloy",
      isBuiltIn = false,
    )

  @Test
  fun `synthesizes binary audio stream to output file and sends auth header`() = runBlocking {
    var capturedAuth: String? = null
    val client =
      clientWithResponse { req ->
        capturedAuth = req.header("Authorization")
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("FAKE_MP3_BYTES".toByteArray().toResponseBody("audio/mpeg".toMediaType()))
          .build()
      }

    val provider = CustomHttpTtsProvider(sampleConfig(), sharedClient = client)
    val outFile = File.createTempFile("tts_test_", ".mp3").apply { deleteOnExit() }

    val result =
      provider.synthesizeToAudioOrSpeak(
        text = "Hello world",
        voiceProfile = sampleVoice,
        outputFile = outFile,
      )

    assertEquals("Bearer secret-token", capturedAuth)
    assertTrue(result is TtsSynthesisResult.AudioFile)
    assertEquals(outFile.absolutePath, (result as TtsSynthesisResult.AudioFile).filePath)
    assertEquals("FAKE_MP3_BYTES", outFile.readText())
  }

  @Test
  fun `decodes base64 json audio response`() = runBlocking {
    val client =
      clientWithResponse { req ->
        // "SGVsbG8=" is base64 for "Hello"
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("""{"audioContent":"SGVsbG8="}""".toResponseBody("application/json".toMediaType()))
          .build()
      }

    val provider = CustomHttpTtsProvider(sampleConfig(), sharedClient = client)
    val outFile = File.createTempFile("tts_b64_", ".mp3").apply { deleteOnExit() }

    val result = provider.synthesizeToAudioOrSpeak("Hello", sampleVoice, outputFile = outFile)
    assertTrue(result is TtsSynthesisResult.AudioFile)
    assertEquals("Hello", outFile.readText())
  }

  @Test
  fun `maps 401 429 and timeout errors to explicit TtsErrorType`() = runBlocking {
    val authClient =
      clientWithResponse { req ->
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(401)
          .message("Unauthorized")
          .body("""{"error":{"message":"Invalid key"}}""".toResponseBody("application/json".toMediaType()))
          .build()
      }
    val authRes = CustomHttpTtsProvider(sampleConfig(), authClient).synthesizeToAudioOrSpeak("Hi", sampleVoice)
    assertEquals(TtsErrorType.AUTH, (authRes as TtsSynthesisResult.Failure).errorType)

    val rateClient =
      clientWithResponse { req ->
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(429)
          .message("Too Many Requests")
          .body("Slow down".toResponseBody("text/plain".toMediaType()))
          .build()
      }
    val rateRes = CustomHttpTtsProvider(sampleConfig(), rateClient).synthesizeToAudioOrSpeak("Hi", sampleVoice)
    assertEquals(TtsErrorType.RATE_LIMIT, (rateRes as TtsSynthesisResult.Failure).errorType)

    val timeoutClient =
      clientWithResponse { _ ->
        throw SocketTimeoutException("Simulated timeout")
      }
    val timeoutRes = CustomHttpTtsProvider(sampleConfig(), timeoutClient).synthesizeToAudioOrSpeak("Hi", sampleVoice)
    assertEquals(TtsErrorType.NETWORK, (timeoutRes as TtsSynthesisResult.Failure).errorType)

    val testAuth = CustomHttpTtsProvider(sampleConfig(), authClient).testConnection()
    assertFalse(testAuth.success)
    assertEquals(TtsErrorType.AUTH, testAuth.errorType)
  }

  @Test
  fun `builds query string GET and elevenlabs path substitution`() {
    val elevenConfig =
      sampleConfig(
        template = RequestTemplateType.ELEVENLABS_COMPATIBLE,
        endpoint = "/v1/text-to-speech/{voice_id}",
      )
    val elevenReq =
      CustomHttpTtsProvider(elevenConfig).buildSynthesisRequest("Test", sampleVoice, 1.0f, 1.0f)!!
    assertEquals("/v1/text-to-speech/alloy", elevenReq.url.encodedPath)
    assertEquals("POST", elevenReq.method)

    val getConfig =
      sampleConfig(
        template = RequestTemplateType.QUERY_STRING_GET,
        endpoint = "/speak",
      )
    val getReq =
      CustomHttpTtsProvider(getConfig).buildSynthesisRequest("Hello", sampleVoice, 1.1f, 0.9f)!!
    assertEquals("GET", getReq.method)
    assertEquals("Hello", getReq.url.queryParameter("text"))
    assertEquals("alloy", getReq.url.queryParameter("voice"))
  }

  @Test
  fun `discovers openai compatible voice list on 404 and parses remote gender metadata`() = runBlocking {
    val fallbackClient =
      clientWithResponse { req ->
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(404)
          .message("Not Found")
          .body("".toResponseBody("text/plain".toMediaType()))
          .build()
      }
    val openAiVoices = CustomHttpTtsProvider(sampleConfig(), fallbackClient).getAvailableVoices()
    val remoteIds = openAiVoices.mapNotNull { it.remoteVoiceId }
    assertTrue(remoteIds.containsAll(listOf("alloy", "onyx", "echo", "nova", "shimmer", "fable")))

    val remoteJsonClient =
      clientWithResponse { req ->
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(
            """{"voices":[{"voice_id":"v_bn_1","name":"Rafi","language":"bn-BD","labels":{"gender":"male"}}]}"""
              .toResponseBody("application/json".toMediaType())
          )
          .build()
      }
    val discovered = CustomHttpTtsProvider(sampleConfig(), remoteJsonClient).getAvailableVoices()
    assertEquals(1, discovered.size)
    assertEquals("v_bn_1", discovered[0].remoteVoiceId)
    assertEquals("bn-BD", discovered[0].languageCode)
    assertTrue(discovered[0].name.contains("male", ignoreCase = true))
  }

  @Test
  fun `elevenlabs request sends model_id language_code bn and voice_settings tuning`() = runBlocking {
    val elevenConfig =
      ApiProviderConfig(
        id = "eleven_1",
        name = "ElevenLabs",
        baseUrl = "https://api.elevenlabs.io",
        apiKey = "xi-secret",
        authHeaderName = "xi-api-key",
        authPrefix = "",
        defaultModel = "eleven_v4",
        endpointPath = "/v1/text-to-speech/{voice_id}",
        requestTemplateType = RequestTemplateType.ELEVENLABS_COMPATIBLE,
        defaultLanguageCode = "bn-BD",
      )
    val elevenVoice =
      VoiceProfile(
        id = "eleven_1_voiceA",
        name = "Bangla Male",
        languageCode = "bn-BD",
        providerId = "eleven_1",
        remoteVoiceId = "21m00Tcm4TlvDq8ikWAM",
        isBuiltIn = false,
        modelId = "eleven_v4",
        stability = 0.65f,
        similarityBoost = 0.85f,
        style = 0.25f,
        useSpeakerBoost = false,
      )

    var capturedBody = ""
    var capturedHeader: String? = null
    val client =
      clientWithResponse { req ->
        capturedHeader = req.header("xi-api-key")
        val buf = okio.Buffer()
        req.body?.writeTo(buf)
        capturedBody = buf.readUtf8()
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("AUDIO_BYTES".toByteArray().toResponseBody("audio/mpeg".toMediaType()))
          .build()
      }

    val provider = CustomHttpTtsProvider(elevenConfig, client)
    val outFile = File.createTempFile("eleven_", ".mp3").apply { deleteOnExit() }
    val result = provider.synthesizeToAudioOrSpeak("হ্যালো বাংলা", elevenVoice, outputFile = outFile)

    assertTrue(result is TtsSynthesisResult.AudioFile)
    assertEquals("xi-secret", capturedHeader)
    assertTrue(capturedBody.contains(""""model_id":"eleven_v4""""))
    assertTrue(capturedBody.contains(""""language_code":"bn""""))
    assertTrue(capturedBody.contains(""""stability":0.65"""))
    assertTrue(capturedBody.contains(""""similarity_boost":0.85"""))
    assertTrue(capturedBody.contains(""""style":0.25"""))
    assertTrue(capturedBody.contains(""""use_speaker_boost":false"""))
  }

  @Test
  fun `elevenlabs parses nested detail error json tests GET voices and rejects blank voice id`() = runBlocking {
    val elevenConfig =
      ApiProviderConfig(
        id = "eleven_err",
        name = "ElevenLabs",
        baseUrl = "https://api.elevenlabs.io",
        apiKey = "xi-secret",
        authHeaderName = "xi-api-key",
        authPrefix = "",
        defaultModel = "eleven_v4",
        endpointPath = "/v1/text-to-speech/{voice_id}",
        requestTemplateType = RequestTemplateType.ELEVENLABS_COMPATIBLE,
        defaultLanguageCode = "bn",
      )

    // Missing voice_id fails fast with BAD_REQUEST instead of hitting /default
    val missingVoiceRes =
      CustomHttpTtsProvider(elevenConfig).synthesizeToAudioOrSpeak(
        text = "হ্যালো",
        voiceProfile = VoiceProfile("no_vid", "No ID", "bn", "eleven_err", remoteVoiceId = null, isBuiltIn = false),
      )
    assertTrue(missingVoiceRes is TtsSynthesisResult.Failure)
    assertEquals(TtsErrorType.BAD_REQUEST, (missingVoiceRes as TtsSynthesisResult.Failure).errorType)

    // Nested ElevenLabs {"detail":{"status":"quota_exceeded","message":"..."}} parses cleanly
    val quotaClient =
      clientWithResponse { req ->
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(429)
          .message("Too Many Requests")
          .body("""{"detail":{"status":"quota_exceeded","message":"Character quota exceeded"}}""".toResponseBody("application/json".toMediaType()))
          .build()
      }
    val quotaRes =
      CustomHttpTtsProvider(elevenConfig, quotaClient).synthesizeToAudioOrSpeak(
        text = "হ্যালো",
        voiceProfile = VoiceProfile("vid", "Voice", "bn", "eleven_err", remoteVoiceId = "abc123", isBuiltIn = false),
      )
    assertTrue(quotaRes is TtsSynthesisResult.Failure)
    val failure = quotaRes as TtsSynthesisResult.Failure
    assertEquals(TtsErrorType.RATE_LIMIT, failure.errorType)
    assertTrue(failure.message.contains("quota_exceeded"))
    assertTrue(failure.message.contains("Character quota exceeded"))

    // testConnection uses GET /v1/voices for ElevenLabs
    var probedMethod = ""
    var probedPath = ""
    val testClient =
      clientWithResponse { req ->
        probedMethod = req.method
        probedPath = req.url.encodedPath
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("""{"voices":[{"voice_id":"bn_v1","name":"Tariq"}]}""".toResponseBody("application/json".toMediaType()))
          .build()
      }
    val testRes = CustomHttpTtsProvider(elevenConfig, testClient).testConnection()
    assertTrue(testRes.success)
    assertEquals("GET", probedMethod)
    assertEquals("/v1/voices", probedPath)
    assertEquals(1, testRes.discoveredVoicesCount)
  }

  @Test
  fun `normalizes web host elevenlabs io duplicate v1 proxy prefixes and audio speech fallback`() {
    val voice =
      VoiceProfile(
        id = "el_v",
        name = "Voice",
        languageCode = "Bangla",
        providerId = "el",
        remoteVoiceId = "21m00Tcm4TlvDq8ikWAM",
        isBuiltIn = false,
      )

    // 1. Web domain elevenlabs.io + accidental OpenAI /v1/audio/speech endpoint -> https://api.elevenlabs.io/v1/text-to-speech/{voiceId}
    val webHostCfg =
      ApiProviderConfig(
        id = "el1",
        name = "EL Web",
        baseUrl = "https://elevenlabs.io/",
        endpointPath = "/v1/audio/speech",
        requestTemplateType = RequestTemplateType.ELEVENLABS_COMPATIBLE,
      )
    val webReq = CustomHttpTtsProvider(webHostCfg).buildSynthesisRequest("নমস্কার", voice, 1f, 1f)!!
    assertEquals("https", webReq.url.scheme)
    assertEquals("api.elevenlabs.io", webReq.url.host)
    assertEquals("/v1/text-to-speech/21m00Tcm4TlvDq8ikWAM", webReq.url.encodedPath)

    // 2. Base URL containing /v1 + endpoint /v1/text-to-speech/{voice_id} must NOT duplicate /v1/v1
    val dupV1Cfg =
      webHostCfg.copy(
        baseUrl = "https://api.elevenlabs.io/v1",
        endpointPath = "/v1/text-to-speech/{voice_id}",
      )
    val dupV1Req = CustomHttpTtsProvider(dupV1Cfg).buildSynthesisRequest("নমস্কার", voice, 1f, 1f)!!
    assertEquals("https://api.elevenlabs.io/v1/text-to-speech/21m00Tcm4TlvDq8ikWAM", dupV1Req.url.toString())

    // 3. Pasted full endpoint in baseUrl + missing {voice_id} in endpointPath
    val fullUrlBaseCfg =
      webHostCfg.copy(
        baseUrl = "https://api.elevenlabs.io/v1/text-to-speech/oldVoiceId",
        endpointPath = "/text-to-speech",
      )
    val fullUrlReq = CustomHttpTtsProvider(fullUrlBaseCfg).buildSynthesisRequest("নমস্কার", voice, 1f, 1f)!!
    assertEquals("https://api.elevenlabs.io/v1/text-to-speech/21m00Tcm4TlvDq8ikWAM", fullUrlReq.url.toString())

    // 4. Custom proxy prefix preserved without duplicating /v1
    val proxyCfg =
      webHostCfg.copy(
        baseUrl = "https://proxy.example.com/eleven/v1",
        endpointPath = "/v1/text-to-speech/{voice_id}",
      )
    val proxyReq = CustomHttpTtsProvider(proxyCfg).buildSynthesisRequest("নমস্কার", voice, 1f, 1f)!!
    assertEquals("https://proxy.example.com/eleven/v1/text-to-speech/21m00Tcm4TlvDq8ikWAM", proxyReq.url.toString())

    // 5. Voice ID braces trimmed safely & Bangla variants normalized to "bn"
    val bracedVoice = voice.copy(remoteVoiceId = "{21m00Tcm4TlvDq8ikWAM}", languageCode = "bn_IN")
    val bracedReq = CustomHttpTtsProvider(webHostCfg).buildSynthesisRequest("বাংলা", bracedVoice, 1f, 1f)!!
    assertEquals("/v1/text-to-speech/21m00Tcm4TlvDq8ikWAM", bracedReq.url.encodedPath)
    val buf = okio.Buffer()
    bracedReq.body!!.writeTo(buf)
    assertTrue(buf.readUtf8().contains(""""language_code":"bn""""))
    assertEquals("bn", TtsEngineConstants.normalizeElevenLabsLanguageCode("Bangla"))
    assertEquals("bn", TtsEngineConstants.normalizeElevenLabsLanguageCode("bn-BD"))
  }

  @Test
  fun `sanitizes raw HTML 404 error responses in both synthesis and testConnection and blocks modelId as ElevenLabs voiceId`() =
    runBlocking {
      val html404Body =
        """
        <!DOCTYPE html>
        <html lang="en">
          <head>
            <meta charset="utf-8" />
            <title>Page not found | ElevenLabs</title>
            <style>body { background: #000; }</style>
          </head>
          <body>
            <h1>404 - Page Not Found</h1>
            <script>console.log('ignored');</script>
          </body>
        </html>
        """.trimIndent()

      var probedPath = ""
      val html404Client =
        clientWithResponse { req ->
          probedPath = req.url.encodedPath
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(404)
            .message("Not Found")
            .body(html404Body.toResponseBody("text/html; charset=utf-8".toMediaType()))
            .build()
        }

      val cfg =
        ApiProviderConfig(
          id = "el_html",
          name = "ElevenLabs",
          baseUrl = "https://elevenlabs.io/v1",
          apiKey = "xi-secret",
          authHeaderName = "xi-api-key",
          authPrefix = "",
          defaultModel = "eleven_v4",
          endpointPath = "/v1/text-to-speech/{voice_id}",
          requestTemplateType = RequestTemplateType.ELEVENLABS_COMPATIBLE,
          defaultLanguageCode = "bn-BD",
        )

      val synthFailure =
        CustomHttpTtsProvider(cfg, html404Client).synthesizeToAudioOrSpeak(
          text = "নমস্কার",
          voiceProfile =
            VoiceProfile(
              id = "v1",
              name = "Voice",
              languageCode = "bn-BD",
              providerId = "el_html",
              remoteVoiceId = "21m00Tcm4TlvDq8ikWAM",
              isBuiltIn = false,
            ),
        ) as TtsSynthesisResult.Failure

      assertEquals(404, synthFailure.httpStatusCode)
      assertFalse(synthFailure.message.contains("<!DOCTYPE", ignoreCase = true))
      assertFalse(synthFailure.message.contains("<html", ignoreCase = true))
      assertFalse(synthFailure.message.contains("<style", ignoreCase = true))
      assertTrue(synthFailure.message.contains("HTTP 404"))
      assertTrue(synthFailure.message.contains("Page not found | ElevenLabs"))
      assertTrue(synthFailure.message.contains("api.elevenlabs.io"))

      // testConnection hits /v1/voices (not /v1/v1/voices) and also strips HTML cleanly
      val testFailure = CustomHttpTtsProvider(cfg, html404Client).testConnection()
      assertFalse(testFailure.success)
      assertEquals("/v1/voices", probedPath)
      assertFalse(testFailure.message.contains("<!DOCTYPE", ignoreCase = true))
      assertFalse(testFailure.message.contains("<html", ignoreCase = true))
      assertTrue(testFailure.message.contains("Page not found | ElevenLabs"))

      // Dedicated ElevenLabs preset without preferredRemoteVoiceId must NOT substitute modelId ("eleven_v4")
      val noVoicePreset =
        com.example.utils.ModelDefaults.builtInCharacterPresets.first().copy(
          preferredRemoteVoiceId = null,
          preferredModelName = "eleven_v4",
          dedicatedApiConfig = cfg,
        )
      val dedicatedVoice = com.example.utils.ModelDefaults.buildDedicatedVoiceProfile(noVoicePreset)!!
      assertEquals(null, dedicatedVoice.remoteVoiceId)
    }

  @Test
  fun `auto-upgrades legacy elevenlabs openai-template config guards blank api key and maps default character voices`() =
    runBlocking {
      // Legacy config saved as OPENAI_COMPATIBLE with /v1/audio/speech & Bearer auth targeting api.elevenlabs.io
      val misconfiguredEleven =
        ApiProviderConfig(
          id = "legacy_eleven",
          name = "ElevenLabs",
          baseUrl = "https://api.elevenlabs.io",
          apiKey = "xi-live-key",
          authHeaderName = "Authorization",
          authPrefix = "Bearer",
          defaultModel = "tts-1",
          endpointPath = "/v1/audio/speech",
          requestTemplateType = RequestTemplateType.OPENAI_COMPATIBLE,
          defaultLanguageCode = "bn-BD",
        )

      val femaleVoice =
        VoiceProfile(
          id = "legacy_eleven_EXAVITQu4vr4xnSDxMaL",
          name = "ElevenLabs: Sarah • Female",
          languageCode = "bn",
          providerId = "legacy_eleven",
          remoteVoiceId = "EXAVITQu4vr4xnSDxMaL",
          isBuiltIn = false,
          modelId = "nova", // OpenAI placeholder hint from built-in preset must be ignored
        )

      val provider = CustomHttpTtsProvider(misconfiguredEleven)
      val req = provider.buildSynthesisRequest("বাংলা ভয়েস টেস্ট", femaleVoice, 1.0f, 1.0f)!!
      assertEquals("https://api.elevenlabs.io/v1/text-to-speech/EXAVITQu4vr4xnSDxMaL", req.url.toString())
      assertEquals("xi-live-key", req.header("xi-api-key"))
      assertEquals(null, req.header("Authorization"))
      val bodyBuf = okio.Buffer()
      req.body!!.writeTo(bodyBuf)
      val bodyStr = bodyBuf.readUtf8()
      assertTrue(bodyStr.contains(""""model_id":"eleven_v4""""))
      assertTrue(bodyStr.contains(""""language_code":"bn""""))

      // Blank API key on ElevenLabs fails fast with AUTH guidance without hitting network
      val missingKeyRes =
        CustomHttpTtsProvider(misconfiguredEleven.copy(apiKey = "")).synthesizeToAudioOrSpeak(
          text = "নমস্কার",
          voiceProfile = femaleVoice,
        )
      assertTrue(missingKeyRes is TtsSynthesisResult.Failure)
      val authFailure = missingKeyRes as TtsSynthesisResult.Failure
      assertEquals(TtsErrorType.AUTH, authFailure.errorType)
      assertTrue(authFailure.message.contains("API Key", ignoreCase = true))

      // Fallback voice list when GET /v1/voices fails includes mapped default character voices
      val emptyClient =
        clientWithResponse { r ->
          Response.Builder()
            .request(r)
            .protocol(Protocol.HTTP_1_1)
            .code(404)
            .message("Not Found")
            .body("{}".toResponseBody("application/json".toMediaType()))
            .build()
        }
      val fallbackVoices = CustomHttpTtsProvider(misconfiguredEleven, emptyClient).getAvailableVoices()
      assertEquals(5, fallbackVoices.size)
      assertTrue(fallbackVoices.any { it.remoteVoiceId == "nPczCjzI2devNBz1zQrb" && it.name.contains("Narrator") })
      assertTrue(fallbackVoices.any { it.remoteVoiceId == "EXAVITQu4vr4xnSDxMaL" && it.name.contains("Female") })
    }
}
