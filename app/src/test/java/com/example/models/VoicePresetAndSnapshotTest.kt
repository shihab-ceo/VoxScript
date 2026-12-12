package com.example.models

import com.example.utils.ModelDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePresetAndSnapshotTest {

  @Test
  fun `builtInCharacterPresets include expected five studio presets`() {
    val names = ModelDefaults.builtInCharacterPresets.map { it.name }
    assertEquals(listOf("Male", "Female", "Child", "Narrator", "Elder"), names)
    assertTrue(ModelDefaults.builtInCharacterPresets.all { it.isBuiltIn })
  }

  @Test
  fun `resolveBestVoiceForPreset matches voice keywords while preferring current language`() {
    val voices =
      listOf(
        VoiceProfile("dev_en_male", "English Male (en-US)", "en-US", "builtin", "en-us-x-iol", isBuiltIn = true),
        VoiceProfile("dev_en_female", "English Female (en-US)", "en-US", "builtin", "en-us-x-sfg", isBuiltIn = true),
        VoiceProfile("dev_bn_female", "Bengali Female (bn-BD)", "bn-BD", "builtin", "bn-bd-female", isBuiltIn = true),
      )

    val malePreset = ModelDefaults.builtInCharacterPresets.first { it.name == "Male" }
    val resolvedEn = ModelDefaults.resolveBestVoiceForPreset(malePreset, voices, "dev_en_female")
    assertEquals("dev_en_male", resolvedEn)

    val femalePreset = ModelDefaults.builtInCharacterPresets.first { it.name == "Female" }
    val resolvedBn = ModelDefaults.resolveBestVoiceForPreset(femalePreset, voices, "dev_bn_female")
    assertEquals("dev_bn_female", resolvedBn)
  }

  @Test
  fun `VoicePreset and WorkspaceSnapshot serialize and deserialize cleanly via Moshi`() {
    val preset =
      VoicePreset(
        id = "custom_1",
        name = "Studio Host",
        subtitle = "Warm",
        pitch = 0.92f,
        rate = 1.05f,
        preferredVoiceProfileId = "builtin_en_us",
        isBuiltIn = false,
      )
    val presetJson = ModelJsonSerializer.voicePresetsToJson(listOf(preset))
    val restoredPresets = ModelJsonSerializer.voicePresetsFromJson(presetJson)
    assertEquals(listOf(preset), restoredPresets)

    val segment =
      TextSegment(
        id = "seg_1",
        index = 0,
        speakerLabel = "Host",
        text = "Testing auto-save",
        voiceProfileId = "builtin_en_us",
        pauseAfterMs = 450,
        pitchOverride = 0.9f,
        rateOverride = 1.1f,
      )
    val snapshot =
      WorkspaceSnapshot(
        rawScriptText = "[Host]: Testing auto-save",
        parseModeName = "SPEAKER_TAGS",
        segments = listOf(segment),
        speakerToVoiceMap = mapOf("Host" to "builtin_en_us"),
        selectedPresetId = "custom_1",
        selectedSegmentId = "seg_1",
      )

    val snapJson = ModelJsonSerializer.toJson(snapshot)
    val restoredSnap = ModelJsonSerializer.workspaceSnapshotFromJson(snapJson)
    assertNotNull(restoredSnap)
    assertEquals(snapshot, restoredSnap)
  }

  @Test
  fun `resolveVoiceAndParamsForPreset prioritizes exact voice ID then modelName and softens pitch when specialized`() {
    val voices =
      listOf(
        VoiceProfile("dev_en_std", "Device English (Standard)", "en-US", "builtin", isBuiltIn = true),
        VoiceProfile("api_onyx", "OpenAI: Onyx • Male", "en-US", "api_1", remoteVoiceId = "onyx", isBuiltIn = false),
        VoiceProfile("api_nova", "OpenAI: Nova • Female", "en-US", "api_1", remoteVoiceId = "nova", isBuiltIn = false),
      )

    val malePreset = ModelDefaults.builtInCharacterPresets.first { it.name == "Male" }
    val resolvedMale = ModelDefaults.resolveVoiceAndParamsForPreset(malePreset, voices, "dev_en_std")
    assertEquals("api_onyx", resolvedMale.voiceProfileId)
    assertTrue(resolvedMale.matchedSpecializedVoice)
    // Natural pitch stays gentler when a true Male model matches (0.955f vs raw 0.90f)
    assertTrue(resolvedMale.pitch in 0.94f..0.98f)
    assertTrue(resolvedMale.rate in 0.85f..1.15f)

    // Explicit preferredVoiceProfileId overrides keyword/model matching
    val customMappedMale =
      malePreset.copy(
        preferredVoiceProfileId = "api_nova",
        preferredProviderId = "api_1",
        preferredModelName = "nova",
      )
    val explicitResolved =
      ModelDefaults.resolveVoiceAndParamsForPreset(customMappedMale, voices, "dev_en_std")
    assertEquals("api_nova", explicitResolved.voiceProfileId)

    // Missing preferredVoiceProfileId falls back cleanly without crashing
    val missingPref = malePreset.copy(preferredVoiceProfileId = "deleted_voice_999")
    val fallbackResolved =
      ModelDefaults.resolveVoiceAndParamsForPreset(missingPref, voices, "dev_en_std")
    assertEquals("api_onyx", fallbackResolved.voiceProfileId)
  }

  @Test
  fun `clampPresetPitch and clampPresetRate enforce natural bounds and mergePresets preserves built-in order`() {
    assertEquals(ModelDefaults.NATURAL_PRESET_MIN_PITCH, ModelDefaults.clampPresetPitch(0.55f), 0.0001f)
    assertEquals(ModelDefaults.NATURAL_PRESET_MAX_PITCH, ModelDefaults.clampPresetPitch(1.60f, allowChildRange = false), 0.0001f)
    assertEquals(ModelDefaults.NATURAL_CHILD_MAX_PITCH, ModelDefaults.clampPresetPitch(1.60f, allowChildRange = true), 0.0001f)
    assertEquals(ModelDefaults.NATURAL_PRESET_MIN_RATE, ModelDefaults.clampPresetRate(0.50f), 0.0001f)
    assertEquals(ModelDefaults.NATURAL_PRESET_MAX_RATE, ModelDefaults.clampPresetRate(1.80f), 0.0001f)

    val builtInOverride =
      ModelDefaults.builtInCharacterPresets.first { it.id == "preset_female_soft" }.copy(
        preferredVoiceProfileId = "custom_nova",
        preferredModelName = "nova",
        isBuiltIn = false,
      )
    val customPreset =
      VoicePreset(
        id = "custom_99",
        name = "Podcast",
        pitch = 0.95f,
        rate = 1.0f,
        isBuiltIn = false,
      )
    val merged = ModelDefaults.mergePresets(savedPresets = listOf(builtInOverride, customPreset))
    assertEquals(6, merged.size)
    assertEquals("preset_male_deep", merged[0].id)
    assertEquals("preset_female_soft", merged[1].id)
    assertTrue(merged[1].isBuiltIn)
    assertEquals("custom_nova", merged[1].preferredVoiceProfileId)
    assertEquals("custom_99", merged[5].id)
  }

  @Test
  fun `builtInCharacterPresets use gentle natural defaults and match speaker aliases cleanly`() {
    for (preset in ModelDefaults.builtInCharacterPresets) {
      val isChild = preset.name == "Child"
      val maxPitch = if (isChild) 1.22f else 1.08f
      assertTrue("${preset.name} pitch ${preset.pitch}", preset.pitch in 0.88f..maxPitch)
      assertTrue("${preset.name} rate ${preset.rate}", preset.rate in 0.90f..1.10f)
    }

    assertEquals("Narrator", ModelDefaults.matchPresetForSpeakerTag("Narrator")?.name)
    assertEquals("Narrator", ModelDefaults.matchPresetForSpeakerTag("Storyteller")?.name)
    assertEquals("Male", ModelDefaults.matchPresetForSpeakerTag("Male")?.name)
    assertEquals("Male", ModelDefaults.matchPresetForSpeakerTag("King")?.name)
    assertEquals("Female", ModelDefaults.matchPresetForSpeakerTag("Female")?.name)
    assertEquals("Child", ModelDefaults.matchPresetForSpeakerTag("Child")?.name)
    assertEquals("Child", ModelDefaults.matchPresetForSpeakerTag("Boy")?.name)
    assertEquals("Elder", ModelDefaults.matchPresetForSpeakerTag("Elder")?.name)
    assertEquals("Elder", ModelDefaults.matchPresetForSpeakerTag("Dramatic")?.name)
    assertEquals(null, ModelDefaults.matchPresetForSpeakerTag("বাংলা"))
  }

  @Test
  fun `dedicated character API config and lockVoiceAndApi serialize and prioritize Bangla fallback`() {
    val dedicatedApi =
      ApiProviderConfig(
        id = "preset_cfg_male",
        name = "Bangla Male Server",
        baseUrl = "https://bangla-male.example.com",
        defaultModel = "bn-BD-PradeepNeural",
        endpointPath = "/v1/audio/speech",
      )
    val lockedPreset =
      ModelDefaults.builtInCharacterPresets.first { it.id == "preset_male_deep" }.copy(
        preferredModelName = "bn-BD-PradeepNeural",
        preferredLanguageCode = "bn-BD",
        dedicatedApiConfig = dedicatedApi,
        lockVoiceAndApi = true,
      )
    val json = ModelJsonSerializer.voicePresetsToJson(listOf(lockedPreset))
    val restored = ModelJsonSerializer.voicePresetsFromJson(json).single()
    assertEquals(dedicatedApi, restored.dedicatedApiConfig)
    assertTrue(restored.lockVoiceAndApi)

    val mergedVoices =
      ModelDefaults.mergeVoicesWithPresetDedicatedProfiles(
        baseVoices = ModelDefaults.builtInPresetVoices,
        presets = listOf(restored),
      )
    val resolved =
      ModelDefaults.resolveVoiceAndParamsForPreset(
        preset = restored,
        availableVoices = mergedVoices,
        fallbackVoiceId = ModelDefaults.defaultEnglishVoice.id,
      )
    assertEquals(ModelDefaults.dedicatedVoiceProfileId("preset_male_deep"), resolved.voiceProfileId)
    assertTrue(resolved.matchedSpecializedVoice)

    // Bangla fallback voice prioritized by default
    val bnFallback =
      ModelDefaults.resolveBanglaOrBestFallbackVoice(
        availableVoices = ModelDefaults.builtInPresetVoices,
        preferredLanguage = null,
      )
    assertEquals(ModelDefaults.defaultBengaliVoice.id, bnFallback.id)

    val segWithFallback =
      TextSegment(
        id = "s_fb",
        index = 0,
        speakerLabel = "Male",
        text = "হ্যালো",
        voiceProfileId = resolved.voiceProfileId,
        fallbackStatusMessage = "Fallback to Device Bengali (bn-BD)",
      )
    val segRestored = ModelJsonSerializer.textSegmentFromJson(ModelJsonSerializer.toJson(segWithFallback))
    assertEquals(segWithFallback, segRestored)
  }

  @Test
  fun `elevenlabs preset separates remoteVoiceId from modelId and preserves tuning fields in Moshi`() {
    val elevenPreset =
      ModelDefaults.builtInCharacterPresets.first { it.id == "preset_narrator" }.copy(
        preferredProviderId = "eleven_1",
        preferredRemoteVoiceId = "21m00Tcm4TlvDq8ikWAM",
        preferredModelName = "eleven_v4",
        preferredLanguageCode = "bn",
        stability = 0.62f,
        similarityBoost = 0.88f,
        style = 0.15f,
        useSpeakerBoost = false,
        fallbackToDeviceOnError = false,
        dedicatedApiConfig =
          ApiProviderConfig(
            id = "preset_cfg_narrator",
            name = "ElevenLabs",
            baseUrl = "https://api.elevenlabs.io",
            endpointPath = "/v1/text-to-speech/{voice_id}",
            defaultModel = "eleven_v4",
            defaultLanguageCode = "bn",
          ),
      )

    val restored =
      ModelJsonSerializer.voicePresetsFromJson(ModelJsonSerializer.voicePresetsToJson(listOf(elevenPreset))).single()
    assertEquals(elevenPreset, restored)

    val builtVoice = ModelDefaults.buildDedicatedVoiceProfile(restored)!!
    assertEquals("21m00Tcm4TlvDq8ikWAM", builtVoice.remoteVoiceId)
    assertEquals("eleven_v4", builtVoice.modelId)
    assertEquals("bn", builtVoice.languageCode)
    assertEquals(0.62f, builtVoice.stability, 0.001f)
    assertEquals(0.88f, builtVoice.similarityBoost, 0.001f)
    assertEquals(0.15f, builtVoice.style, 0.001f)
    assertEquals(false, builtVoice.useSpeakerBoost)
  }
}


