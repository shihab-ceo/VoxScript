package com.example.services.tts

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.models.ModelJsonSerializer
import com.example.models.WorkspaceSnapshot
import kotlinx.coroutines.flow.first

private val Context.workspaceAutoSaveDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "voxscript_workspace_autosave")

/**
 * Lightweight local auto-save repository storing the latest active script, parse mode,
 * segment list, voice mappings, and preset selection across restarts.
 */
interface WorkspaceAutoSaveRepository {
  suspend fun loadLatestSnapshot(): WorkspaceSnapshot?
  suspend fun saveSnapshot(snapshot: WorkspaceSnapshot)
  suspend fun clearSnapshot()
}

class DataStoreWorkspaceAutoSaveRepository(
  context: Context,
) : WorkspaceAutoSaveRepository {

  private val appContext = context.applicationContext
  private val keySnapshotJson = stringPreferencesKey("workspace_snapshot_json")

  override suspend fun loadLatestSnapshot(): WorkspaceSnapshot? {
    val prefs = appContext.workspaceAutoSaveDataStore.data.first()
    val raw = prefs[keySnapshotJson].orEmpty()
    if (raw.isBlank()) return null
    return ModelJsonSerializer.workspaceSnapshotFromJson(raw)
  }

  override suspend fun saveSnapshot(snapshot: WorkspaceSnapshot) {
    val json = ModelJsonSerializer.toJson(snapshot)
    appContext.workspaceAutoSaveDataStore.edit { prefs ->
      prefs[keySnapshotJson] = json
    }
  }

  override suspend fun clearSnapshot() {
    appContext.workspaceAutoSaveDataStore.edit { prefs ->
      prefs.remove(keySnapshotJson)
    }
  }
}
