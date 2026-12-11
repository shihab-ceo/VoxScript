package com.example.models

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * Lightweight, allocation-conscious Moshi JSON serializer for all core data models.
 * Uses generated adapters via KSP with KotlinJsonAdapterFactory as fallback.
 */
object ModelJsonSerializer {
  val moshi: Moshi by lazy {
    Moshi.Builder()
      .addLast(KotlinJsonAdapterFactory())
      .build()
  }

  private val voiceProfileAdapter: JsonAdapter<VoiceProfile> by lazy {
    moshi.adapter(VoiceProfile::class.java)
  }

  private val voiceProfileListAdapter: JsonAdapter<List<VoiceProfile>> by lazy {
    val type = Types.newParameterizedType(List::class.java, VoiceProfile::class.java)
    moshi.adapter(type)
  }

  private val textSegmentAdapter: JsonAdapter<TextSegment> by lazy {
    moshi.adapter(TextSegment::class.java)
  }

  private val textSegmentListAdapter: JsonAdapter<List<TextSegment>> by lazy {
    val type = Types.newParameterizedType(List::class.java, TextSegment::class.java)
    moshi.adapter(type)
  }

  private val apiProviderConfigAdapter: JsonAdapter<ApiProviderConfig> by lazy {
    moshi.adapter(ApiProviderConfig::class.java)
  }

  private val apiProviderConfigListAdapter: JsonAdapter<List<ApiProviderConfig>> by lazy {
    val type = Types.newParameterizedType(List::class.java, ApiProviderConfig::class.java)
    moshi.adapter(type)
  }

  private val playbackStateAdapter: JsonAdapter<PlaybackState> by lazy {
    moshi.adapter(PlaybackState::class.java)
  }

  private val voicePresetAdapter: JsonAdapter<VoicePreset> by lazy {
    moshi.adapter(VoicePreset::class.java)
  }

  private val voicePresetListAdapter: JsonAdapter<List<VoicePreset>> by lazy {
    val type = Types.newParameterizedType(List::class.java, VoicePreset::class.java)
    moshi.adapter(type)
  }

  private val workspaceSnapshotAdapter: JsonAdapter<WorkspaceSnapshot> by lazy {
    moshi.adapter(WorkspaceSnapshot::class.java)
  }

  fun toJson(profile: VoiceProfile): String = voiceProfileAdapter.toJson(profile)

  fun voiceProfileFromJson(json: String): VoiceProfile? =
    runCatching { voiceProfileAdapter.fromJson(json) }.getOrNull()

  fun voiceProfilesToJson(profiles: List<VoiceProfile>): String =
    voiceProfileListAdapter.toJson(profiles)

  fun voiceProfilesFromJson(json: String): List<VoiceProfile> =
    runCatching { voiceProfileListAdapter.fromJson(json) }.getOrNull().orEmpty()

  fun toJson(segment: TextSegment): String = textSegmentAdapter.toJson(segment)

  fun textSegmentFromJson(json: String): TextSegment? =
    runCatching { textSegmentAdapter.fromJson(json) }.getOrNull()

  fun textSegmentsToJson(segments: List<TextSegment>): String =
    textSegmentListAdapter.toJson(segments)

  fun textSegmentsFromJson(json: String): List<TextSegment> =
    runCatching { textSegmentListAdapter.fromJson(json) }.getOrNull().orEmpty()

  fun toJson(config: ApiProviderConfig): String = apiProviderConfigAdapter.toJson(config)

  fun apiProviderConfigFromJson(json: String): ApiProviderConfig? =
    runCatching { apiProviderConfigAdapter.fromJson(json) }.getOrNull()

  fun apiProviderConfigsToJson(configs: List<ApiProviderConfig>): String =
    apiProviderConfigListAdapter.toJson(configs)

  fun apiProviderConfigsFromJson(json: String): List<ApiProviderConfig> =
    runCatching { apiProviderConfigListAdapter.fromJson(json) }.getOrNull().orEmpty()

  fun toJson(state: PlaybackState): String = playbackStateAdapter.toJson(state)

  fun playbackStateFromJson(json: String): PlaybackState? =
    runCatching { playbackStateAdapter.fromJson(json) }.getOrNull()

  fun toJson(preset: VoicePreset): String = voicePresetAdapter.toJson(preset)

  fun voicePresetFromJson(json: String): VoicePreset? =
    runCatching { voicePresetAdapter.fromJson(json) }.getOrNull()

  fun voicePresetsToJson(presets: List<VoicePreset>): String =
    voicePresetListAdapter.toJson(presets)

  fun voicePresetsFromJson(json: String): List<VoicePreset> =
    runCatching { voicePresetListAdapter.fromJson(json) }.getOrNull().orEmpty()

  fun toJson(snapshot: WorkspaceSnapshot): String = workspaceSnapshotAdapter.toJson(snapshot)

  fun workspaceSnapshotFromJson(json: String): WorkspaceSnapshot? =
    runCatching { workspaceSnapshotAdapter.fromJson(json) }.getOrNull()
}
