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
}
