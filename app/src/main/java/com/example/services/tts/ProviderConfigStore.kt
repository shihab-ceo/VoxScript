package com.example.services.tts

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.models.ApiProviderConfig
import com.example.models.ModelJsonSerializer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.providerPrefsDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "voxscript_provider_configs")

/**
 * Lightweight local DataStore persistence for user-configured custom HTTP/TTS APIs.
 */
interface ProviderConfigRepository {
  val configsFlow: Flow<List<ApiProviderConfig>>
  suspend fun saveConfigs(configs: List<ApiProviderConfig>)
}

class DataStoreProviderConfigRepository(
  context: Context,
) : ProviderConfigRepository {

  private val appContext = context.applicationContext
  private val keyConfigsJson = stringPreferencesKey("api_provider_configs_json")

  override val configsFlow: Flow<List<ApiProviderConfig>> =
    appContext.providerPrefsDataStore.data.map { prefs ->
      val raw = prefs[keyConfigsJson].orEmpty()
      if (raw.isBlank()) {
        emptyList()
      } else {
        ModelJsonSerializer.apiProviderConfigsFromJson(raw).sortedBy { it.priority }
      }
    }

  override suspend fun saveConfigs(configs: List<ApiProviderConfig>) {
    val normalized =
      configs.mapIndexed { index, cfg ->
        cfg.copy(priority = index + 1)
      }
    val json = ModelJsonSerializer.apiProviderConfigsToJson(normalized)
    appContext.providerPrefsDataStore.edit { prefs ->
      prefs[keyConfigsJson] = json
    }
  }
}
