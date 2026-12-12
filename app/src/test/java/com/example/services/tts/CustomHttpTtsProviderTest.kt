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
}

