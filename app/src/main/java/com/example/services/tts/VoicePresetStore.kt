package com.example.services.tts

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.models.ModelJsonSerializer
import com.example.models.VoicePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.voicePresetPrefsDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "voxscript_voice_presets")

/**
 * Persistence contract for user-created custom character voice presets.
 */
interface VoicePresetRepository {
  val customPresetsFlow: Flow<List<VoicePreset>>
  suspend fun addOrUpdatePreset(preset: VoicePreset)
  suspend fun deletePreset(presetId: String)
}

class DataStoreVoicePresetRepository(
  context: Context,
) : VoicePresetRepository {

  private val appContext = context.applicationContext
  private val keyPresetsJson = stringPreferencesKey("custom_voice_presets_json")

  override val customPresetsFlow: Flow<List<VoicePreset>> =
    appContext.voicePresetPrefsDataStore.data.map { prefs ->
      val raw = prefs[keyPresetsJson].orEmpty()
      if (raw.isBlank()) {
        emptyList()
      } else {
        ModelJsonSerializer.voicePresetsFromJson(raw)
      }
    }

  override suspend fun addOrUpdatePreset(preset: VoicePreset) {
    val normalized = preset.copy(isBuiltIn = false)
    appContext.voicePresetPrefsDataStore.edit { prefs ->
      val current =
        prefs[keyPresetsJson]
          ?.takeIf { it.isNotBlank() }
          ?.let(ModelJsonSerializer::voicePresetsFromJson)
          .orEmpty()
      val updated =
        if (current.any { it.id == normalized.id }) {
          current.map { if (it.id == normalized.id) normalized else it }
        } else {
          current + normalized
        }
      prefs[keyPresetsJson] = ModelJsonSerializer.voicePresetsToJson(updated)
    }
  }

  override suspend fun deletePreset(presetId: String) {
    appContext.voicePresetPrefsDataStore.edit { prefs ->
      val current =
        prefs[keyPresetsJson]
          ?.takeIf { it.isNotBlank() }
          ?.let(ModelJsonSerializer::voicePresetsFromJson)
          .orEmpty()
      val filtered = current.filterNot { it.id == presetId }
      prefs[keyPresetsJson] = ModelJsonSerializer.voicePresetsToJson(filtered)
    }
  }

  suspend fun loadCurrent(): List<VoicePreset> = customPresetsFlow.first()
}
