package com.example.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.models.ApiProviderConfig
import com.example.models.PlaybackState
import com.example.models.SegmentStatus
import com.example.models.TextSegment
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.models.WorkspaceSnapshot
import com.example.services.audio.AudioDownloadManager
import com.example.services.audio.AudioExportResult
import com.example.services.audio.CacheStats
import com.example.services.audio.SavedExportResult
import com.example.services.audio.SequentialPlaybackController
import com.example.services.audio.StudioPreviewState
import com.example.services.tts.ProviderTestResult
import com.example.services.tts.TtsEngineConstants
import com.example.services.tts.TtsRouter
import com.example.services.tts.VoicePresetRepository
import com.example.services.tts.WorkspaceAutoSaveRepository
import com.example.utils.ModelDefaults
import com.example.utils.ParseMode
import com.example.utils.ScriptParser
import com.example.utils.SegmentEditor
import com.example.utils.VoiceMapper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
sealed interface ExportUiEvent {
  @Immutable
  data class Success(
    val saved: SavedExportResult?,
    val message: String,
  ) : ExportUiEvent

  @Immutable
  data class Error(val message: String) : ExportUiEvent
}

/**
 * Lightweight ViewModel managing script editing, multi-voice parsing, character presets,
 * segment updates, sequential playback control, real WAV/MP3 export, and automatic workspace persistence.
 */
@OptIn(FlowPreview::class)
class EditorViewModel(
  private val playbackController: SequentialPlaybackController,
  private val ttsRouter: TtsRouter,
  private val voicePresetRepository: VoicePresetRepository? = null,
  private val workspaceAutoSaveRepository: WorkspaceAutoSaveRepository? = null,
  private val audioDownloadManager: AudioDownloadManager? = null,
  private val exportTempDir: File? = null,
) : ViewModel() {

  private val _rawScriptText = MutableStateFlow(DEFAULT_SAMPLE_SCRIPT)
  val rawScriptText: StateFlow<String> = _rawScriptText.asStateFlow()

  private val _parseMode = MutableStateFlow(ParseMode.SPEAKER_TAGS)
  val parseMode: StateFlow<ParseMode> = _parseMode.asStateFlow()

  private val _availableVoices = MutableStateFlow(ModelDefaults.builtInPresetVoices)
  val availableVoices: StateFlow<List<VoiceProfile>> = _availableVoices.asStateFlow()

  private val _speakerToVoiceMap = MutableStateFlow<Map<String, String>>(emptyMap())
  val speakerToVoiceMap: StateFlow<Map<String, String>> = _speakerToVoiceMap.asStateFlow()

  private val _isParsing = MutableStateFlow(false)
  val isParsing: StateFlow<Boolean> = _isParsing.asStateFlow()

  private val _savedPresets = MutableStateFlow<List<VoicePreset>>(emptyList())
  val allPresets: StateFlow<List<VoicePreset>> =
    combine(_savedPresets) { lists ->
      ModelDefaults.mergePresets(
        builtIns = ModelDefaults.builtInCharacterPresets,
        savedPresets = lists[0],
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = ModelDefaults.builtInCharacterPresets,
    )

  private val _selectedPresetId = MutableStateFlow<String?>(null)
  val selectedPresetId: StateFlow<String?> = _selectedPresetId.asStateFlow()

  private val _selectedSegmentId = MutableStateFlow<String?>(null)
  val selectedSegmentId: StateFlow<String?> = _selectedSegmentId.asStateFlow()

  private val _isExporting = MutableStateFlow(false)
  val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

  private val _exportEvents = MutableSharedFlow<ExportUiEvent>(extraBufferCapacity = 4)
  val exportEvents: SharedFlow<ExportUiEvent> = _exportEvents.asSharedFlow()

  val segments: StateFlow<List<TextSegment>> = playbackController.segments
  val playbackState: StateFlow<PlaybackState> = playbackController.playbackState
  val previewState: StateFlow<StudioPreviewState> = playbackController.previewState
  val cacheStats: StateFlow<CacheStats> = playbackController.cacheStats

  private val _configuredProviders = MutableStateFlow<List<ApiProviderConfig>>(emptyList())
  val configuredProviders: StateFlow<List<ApiProviderConfig>> = _configuredProviders.asStateFlow()

  val activePreset: StateFlow<VoicePreset> =
    combine(allPresets, _selectedPresetId) { presets, selId ->
      presets.firstOrNull { it.id == selId }
        ?: presets.firstOrNull { it.id == "preset_narrator" }
        ?: presets.firstOrNull()
        ?: ModelDefaults.builtInCharacterPresets.first()
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = ModelDefaults.builtInCharacterPresets.first(),
    )

  val detectedTagCount: StateFlow<Int> =
    combine(_rawScriptText) { arr ->
      SPEAKER_TAG_REGEX.findAll(arr[0]).count()
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = 0,
    )

  val isModifiedSinceRender: StateFlow<Boolean> =
    combine(
      previewState,
      _rawScriptText,
      activePreset,
      segments,
      _configuredProviders,
    ) { preview, raw, preset, segs, providers ->
      if (!preview.hasAudio) {
        false
      } else {
        preview.renderedSignature != computeStudioSignature(raw, preset, segs, providers)
      }
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = false,
    )

  private val _manualSpeakerVoiceOverrides = MutableStateFlow<Map<String, String>>(emptyMap())
  private var rawDiscoveredVoices: List<VoiceProfile> = ModelDefaults.builtInPresetVoices
  private var currentProviderConfigs: List<ApiProviderConfig> = emptyList()
  private var lastParsedRawText: String = DEFAULT_SAMPLE_SCRIPT
  private val _workspaceInitialized = MutableStateFlow(false)

  init {
    observeCustomPresets()
    restoreWorkspaceAndStartAutoSave()
    viewModelScope.launch {
      playbackController.refreshCacheStats()
    }
  }

  private fun observeCustomPresets() {
    val repo = voicePresetRepository ?: return
    viewModelScope.launch {
      repo.customPresetsFlow.collectLatest { saved ->
        _savedPresets.value = saved
        val merged = ModelDefaults.mergePresets(ModelDefaults.builtInCharacterPresets, saved)
        syncVoicesAndControllerContext(merged)
        reconcileSegmentsWithVoicesAndPresets(_availableVoices.value, merged)
      }
    }
  }

  private fun syncVoicesAndControllerContext(presets: List<VoicePreset> = allPresets.value) {
    val mergedVoices = ModelDefaults.mergeVoicesWithPresetDedicatedProfiles(rawDiscoveredVoices, presets)
    _availableVoices.value = mergedVoices
    playbackController.updateVoiceAndProviderContext(
      voices = mergedVoices,
      providers = currentProviderConfigs,
      presets = presets,
    )
  }

  private fun restoreWorkspaceAndStartAutoSave() {
    viewModelScope.launch {
      val snapshot =
        withContext(Dispatchers.IO) {
          runCatching { workspaceAutoSaveRepository?.loadLatestSnapshot() }.getOrNull()
        }

      if (snapshot != null && (snapshot.rawScriptText.isNotBlank() || snapshot.segments.isNotEmpty())) {
        val restoredMode =
          ParseMode.entries.firstOrNull { it.name == snapshot.parseModeName }
            ?: ParseMode.SPEAKER_TAGS
        val validatedSegments =
          withContext(Dispatchers.IO) {
            snapshot.segments.mapIndexed { idx, seg ->
              val path = seg.cachedAudioPath
              val hasValidFile = !path.isNullOrBlank() && File(path).exists()
              val normalizedStatus =
                when {
                  !hasValidFile -> SegmentStatus.PENDING
                  seg.status == SegmentStatus.PLAYING || seg.status == SegmentStatus.GENERATING ->
                    SegmentStatus.READY
                  else -> seg.status
                }
              seg.copy(
                index = idx,
                cachedAudioPath = if (hasValidFile) path else null,
                status = normalizedStatus,
                errorMessage = null,
              )
            }
          }

        _rawScriptText.value = snapshot.rawScriptText
        _parseMode.value = restoredMode
        _speakerToVoiceMap.value = snapshot.speakerToVoiceMap
        _selectedPresetId.value = snapshot.selectedPresetId
        lastParsedRawText = snapshot.rawScriptText
        playbackController.updateSegments(validatedSegments)
        _selectedSegmentId.value =
          snapshot.selectedSegmentId
            ?.takeIf { id -> validatedSegments.any { it.id == id } }
            ?: validatedSegments.firstOrNull()?.id
      } else {
        performParseInternal()
      }

      _workspaceInitialized.value = true

      if (workspaceAutoSaveRepository != null) {
        val stateFlowBundle =
          combine(
            _rawScriptText,
            _parseMode,
            segments,
            _speakerToVoiceMap,
            _selectedPresetId,
          ) { raw, mode, segList, speakerMap, presetId ->
            WorkspaceSnapshot(
              rawScriptText = raw,
              parseModeName = mode.name,
              segments = segList,
              speakerToVoiceMap = speakerMap,
              selectedPresetId = presetId,
            )
          }

        combine(stateFlowBundle, _selectedSegmentId) { base, selSegId ->
          base.copy(selectedSegmentId = selSegId)
        }
          .debounce(350L)
          .collectLatest { snap ->
            if (_workspaceInitialized.value) {
              withContext(Dispatchers.IO) {
                runCatching { workspaceAutoSaveRepository.saveSnapshot(snap) }
              }
            }
          }
      }
    }
  }

  fun refreshVoicesAndProviders(configs: List<ApiProviderConfig>) {
    val sanitizedConfigs = configs.map(ModelDefaults::sanitize)
    currentProviderConfigs = sanitizedConfigs
    _configuredProviders.value = sanitizedConfigs
    viewModelScope.launch {
      val voices =
        withContext(Dispatchers.IO) {
          runCatching { ttsRouter.getAllAvailableVoices(sanitizedConfigs) }
            .getOrDefault(ModelDefaults.builtInPresetVoices)
            .ifEmpty { ModelDefaults.builtInPresetVoices }
        }
      rawDiscoveredVoices = voices
      val currentPresets = allPresets.value
      syncVoicesAndControllerContext(currentPresets)
      reconcileSegmentsWithVoicesAndPresets(_availableVoices.value, currentPresets)
    }
  }

  private fun reconcileSegmentsWithVoicesAndPresets(
    voices: List<VoiceProfile>,
    presets: List<VoicePreset>,
  ) {
    val list = segments.value
    if (list.isEmpty() || voices.isEmpty()) return

    val validIds = voices.map { it.id }.toSet()
    val presetById = presets.associateBy { it.id }
    val updatedMap = _speakerToVoiceMap.value.toMutableMap()
    var anyChanged = false

    val reconciled =
      list.map { seg ->
        val hasValidVoice = seg.voiceProfileId in validIds
        val linkedPreset = seg.appliedPresetId?.let { presetById[it] }
        val textLangHint =
          if (VoiceMapper.containsSignificantBengali(seg.text)) "bn-BD" else null

        val targetDedicatedId =
          linkedPreset?.dedicatedApiConfig
            ?.takeIf { it.baseUrl.isNotBlank() }
            ?.let { ModelDefaults.dedicatedVoiceProfileId(linkedPreset.id) }

        when {
          // If linked preset has a dedicated API and lockVoiceAndApi, bind to its dedicated profile
          linkedPreset != null &&
            linkedPreset.lockVoiceAndApi &&
            targetDedicatedId != null &&
            seg.voiceProfileId != targetDedicatedId -> {
            anyChanged = true
            val resolved =
              ModelDefaults.resolveVoiceAndParamsForPreset(
                preset = linkedPreset,
                availableVoices = voices,
                fallbackVoiceId = seg.voiceProfileId,
                preferredLanguageHint = textLangHint,
              )
            if (seg.speakerLabel.isNotBlank()) {
              updatedMap[seg.speakerLabel] = resolved.voiceProfileId
            }
            seg.copy(
              voiceProfileId = resolved.voiceProfileId,
              pitchOverride = resolved.pitch,
              rateOverride = resolved.rate,
              pauseAfterMs = linkedPreset.pauseMs ?: seg.pauseAfterMs,
              appliedPresetName = linkedPreset.name,
              cachedAudioPath = null,
              fallbackStatusMessage = null,
              status = if (seg.status == SegmentStatus.ERROR) SegmentStatus.PENDING else seg.status,
              errorMessage = null,
            )
          }
          // If linked preset now points to a different explicit preferred voice ID that is available, adopt it
          linkedPreset != null &&
            !linkedPreset.preferredVoiceProfileId.isNullOrBlank() &&
            linkedPreset.preferredVoiceProfileId in validIds &&
            seg.voiceProfileId != linkedPreset.preferredVoiceProfileId -> {
            anyChanged = true
            val resolved =
              ModelDefaults.resolveVoiceAndParamsForPreset(
                preset = linkedPreset,
                availableVoices = voices,
                fallbackVoiceId = seg.voiceProfileId,
                preferredLanguageHint = textLangHint,
              )
            if (seg.speakerLabel.isNotBlank()) {
              updatedMap[seg.speakerLabel] = resolved.voiceProfileId
            }
            seg.copy(
              voiceProfileId = resolved.voiceProfileId,
              pitchOverride = resolved.pitch,
              rateOverride = resolved.rate,
              pauseAfterMs = linkedPreset.pauseMs ?: seg.pauseAfterMs,
              appliedPresetName = linkedPreset.name,
              cachedAudioPath = null,
              fallbackStatusMessage = null,
              status = if (seg.status == SegmentStatus.ERROR) SegmentStatus.PENDING else seg.status,
              errorMessage = null,
            )
          }
          // If the segment's assigned voice disappeared (deleted API or uninstalled voice), fall back safely
          !hasValidVoice -> {
            anyChanged = true
            val fallbackId =
              if (linkedPreset != null) {
                ModelDefaults.resolveVoiceAndParamsForPreset(
                  preset = linkedPreset,
                  availableVoices = voices,
                  fallbackVoiceId = voices.first().id,
                  preferredLanguageHint = textLangHint,
                ).voiceProfileId
              } else {
                VoiceMapper.resolveVoiceForSegment(
                  speakerLabel = seg.speakerLabel,
                  text = seg.text,
                  availableVoices = voices,
                )
              }
            if (seg.speakerLabel.isNotBlank()) {
              updatedMap[seg.speakerLabel] = fallbackId
            }
            seg.copy(
              voiceProfileId = fallbackId,
              cachedAudioPath = null,
              status = SegmentStatus.PENDING,
              errorMessage = null,
            )
          }
          else -> seg
        }
      }

    if (anyChanged) {
      _speakerToVoiceMap.value = updatedMap
      playbackController.updateSegments(reconciled)
    }
  }

  fun onScriptTextChanged(text: String) {
    _rawScriptText.value = text
    playbackController.clearPreviewError()
  }

  fun onParseModeSelected(mode: ParseMode) {
    if (_parseMode.value != mode) {
      _parseMode.value = mode
    }
  }

  fun loadSampleScript() {
    _rawScriptText.value = DEFAULT_SAMPLE_SCRIPT
    _parseMode.value = ParseMode.SPEAKER_TAGS
    _manualSpeakerVoiceOverrides.value = emptyMap()
    playbackController.clearPreviewError()
    parseText()
  }

  fun clearScript() {
    playbackController.stop()
    playbackController.stopPreview()
    playbackController.clearPreviewError()
    _rawScriptText.value = ""
    lastParsedRawText = ""
    _speakerToVoiceMap.value = emptyMap()
    _manualSpeakerVoiceOverrides.value = emptyMap()
    _selectedSegmentId.value = null
    playbackController.updateSegments(emptyList())
  }

  fun parseText() {
    viewModelScope.launch {
      performParseInternal()
    }
  }

  private suspend fun performParseInternal() {
    val raw = _rawScriptText.value
    val mode = _parseMode.value
    val voices = _availableVoices.value
    val explicitMap = _manualSpeakerVoiceOverrides.value
    val existing = segments.value
    val currentPresets = allPresets.value

    _isParsing.value = true
    val parsed =
      withContext(Dispatchers.Default) {
        ScriptParser.parsePreservingCache(
          rawText = raw,
          existingSegments = existing,
          mode = mode,
          availableVoices = voices,
          explicitSpeakerMap = explicitMap,
          presets = currentPresets,
        )
      }
    lastParsedRawText = raw
    _speakerToVoiceMap.value = parsed.speakerToVoiceMap
    playbackController.updateSegments(parsed.segments)
    _selectedSegmentId.value =
      _selectedSegmentId.value
        ?.takeIf { id -> parsed.segments.any { it.id == id } }
        ?: parsed.segments.firstOrNull()?.id
    val selectedSeg = parsed.segments.firstOrNull { it.id == _selectedSegmentId.value }
    if (selectedSeg?.appliedPresetId != null) {
      _selectedPresetId.value = selectedSeg.appliedPresetId
    }
    _isParsing.value = false
  }

  fun selectSegment(segmentId: String) {
    _selectedSegmentId.value = segmentId
    val seg = segments.value.firstOrNull { it.id == segmentId }
    _selectedPresetId.value = seg?.appliedPresetId
    if (seg != null) {
      val label = seg.speakerLabel.ifBlank { "Segment ${seg.index + 1}" }
      playbackController.updateIdleStatusMessage("Target: #${seg.index + 1} $label")
    }
  }

  private fun currentActivePresetSync(): VoicePreset {
    val merged =
      ModelDefaults.mergePresets(
        ModelDefaults.builtInCharacterPresets,
        _savedPresets.value,
      )
    val selId = _selectedPresetId.value
    return merged.firstOrNull { it.id == selId }
      ?: merged.firstOrNull { it.id == "preset_narrator" }
      ?: merged.firstOrNull()
      ?: ModelDefaults.builtInCharacterPresets.first()
  }

  fun selectStudioCharacter(preset: VoicePreset) {
    _selectedPresetId.value = preset.id
    playbackController.clearPreviewError()
    if (segments.value.isNotEmpty()) {
      applyPresetToSelectedSegment(preset)
    }
  }

  fun updateActiveCharacterLanguage(languageCode: String) {
    val current = currentActivePresetSync()
    val normalized = languageCode.trim().takeIf { it.isNotEmpty() }
    val updatedDedicated =
      current.dedicatedApiConfig?.copy(defaultLanguageCode = normalized.orEmpty())
    val updated =
      current.copy(
        preferredLanguageCode = normalized,
        dedicatedApiConfig = updatedDedicated,
      )
    _selectedPresetId.value = updated.id
    savePresetConfiguration(updated, applyToActiveSegment = true)
  }

  fun updateActiveCharacterModel(modelId: String) {
    val current = currentActivePresetSync()
    val cleanModel = modelId.trim().takeIf { it.isNotEmpty() }
    val updatedDedicated =
      current.dedicatedApiConfig?.copy(defaultModel = cleanModel.orEmpty())
    val updated =
      current.copy(
        preferredModelName = cleanModel,
        dedicatedApiConfig = updatedDedicated,
      )
    _selectedPresetId.value = updated.id
    savePresetConfiguration(updated, applyToActiveSegment = true)
  }

  fun updateActiveCharacterVoice(voice: VoiceProfile) {
    val current = currentActivePresetSync()
    val resolvedLang =
      current.preferredLanguageCode?.takeIf { it.isNotBlank() }
        ?: voice.languageCode.takeIf { it.isNotBlank() }
        ?: TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT
    val resolvedModel =
      voice.modelId?.takeIf { it.isNotBlank() }
        ?: current.preferredModelName?.takeIf { it.isNotBlank() }
    val updated =
      current.copy(
        preferredVoiceProfileId = voice.id,
        preferredProviderId = voice.providerId,
        preferredRemoteVoiceId = voice.remoteVoiceId,
        preferredModelName = resolvedModel,
        preferredLanguageCode = resolvedLang,
        dedicatedApiConfig = null,
        lockVoiceAndApi = true,
        fallbackToDeviceOnError = voice.isBuiltIn,
      )
    _selectedPresetId.value = updated.id
    savePresetConfiguration(updated, applyToActiveSegment = true)
  }

  fun updateActiveStudioTuning(
    pitch: Float? = null,
    rate: Float? = null,
    pauseMs: Int? = null,
    stability: Float? = null,
    similarityBoost: Float? = null,
    style: Float? = null,
    useSpeakerBoost: Boolean? = null,
  ) {
    val current = currentActivePresetSync()
    val updated =
      current.copy(
        pitch = pitch?.let(ModelDefaults::clampPitch) ?: current.pitch,
        rate = rate?.let(ModelDefaults::clampRate) ?: current.rate,
        pauseMs = pauseMs?.let(ModelDefaults::clampPauseMs) ?: current.pauseMs,
        stability = stability?.coerceIn(0f, 1f) ?: current.stability,
        similarityBoost = similarityBoost?.coerceIn(0f, 1f) ?: current.similarityBoost,
        style = style?.coerceIn(0f, 1f) ?: current.style,
        useSpeakerBoost = useSpeakerBoost ?: current.useSpeakerBoost,
      )
    _selectedPresetId.value = updated.id
    savePresetConfiguration(updated, applyToActiveSegment = true)
  }

  fun applyPresetToSelectedSegment(preset: VoicePreset) {
    val list = segments.value
    val target =
      list.firstOrNull { it.id == _selectedSegmentId.value }
        ?: list.firstOrNull()
        ?: run {
          _selectedPresetId.value = preset.id
          return
        }

    _selectedSegmentId.value = target.id
    _selectedPresetId.value = preset.id

    // Reset paused session if user switched voice preset so next Play uses fresh preset parameters
    if (playbackState.value.isPaused) {
      playbackController.stop()
    }

    val mergedVoices =
      ModelDefaults.mergeVoicesWithPresetDedicatedProfiles(
        baseVoices = _availableVoices.value,
        presets = listOf(preset),
      ).let { candidateList ->
        val dedicated = ModelDefaults.buildDedicatedVoiceProfile(preset)
        if (dedicated != null && candidateList.none { it.id == dedicated.id }) {
          candidateList + dedicated
        } else {
          candidateList
        }
      }
    _availableVoices.value = mergedVoices
    val effectivePresets =
      allPresets.value.map { if (it.id == preset.id) preset else it }
        .let { list -> if (list.any { it.id == preset.id }) list else list + preset }
    playbackController.updateVoiceAndProviderContext(
      voices = mergedVoices,
      providers = currentProviderConfigs,
      presets = effectivePresets,
    )

    val textLangHint =
      if (VoiceMapper.containsSignificantBengali(target.text)) "bn-BD" else null
    val resolved =
      ModelDefaults.resolveVoiceAndParamsForPreset(
        preset = preset,
        availableVoices = mergedVoices,
        fallbackVoiceId = target.voiceProfileId,
        preferredLanguageHint = textLangHint,
      )

    if (target.speakerLabel.isNotBlank()) {
      _manualSpeakerVoiceOverrides.value =
        _manualSpeakerVoiceOverrides.value.toMutableMap().apply {
          remove(target.speakerLabel)
        }
      _speakerToVoiceMap.value =
        _speakerToVoiceMap.value.toMutableMap().apply {
          put(target.speakerLabel, resolved.voiceProfileId)
        }
    }

    val updated =
      SegmentEditor.updateSegment(
        segments = list,
        segmentId = target.id,
        voiceProfileId = resolved.voiceProfileId,
        pauseAfterMs = preset.pauseMs,
        pitchOverride = resolved.pitch,
        rateOverride = resolved.rate,
        appliedPresetId = preset.id,
        appliedPresetName = preset.name,
        appliedPresetIsCustom = !preset.isBuiltIn,
        statusOverride = SegmentStatus.READY,
      )
    playbackController.updateSegments(updated)
    val matchedVoiceName =
      mergedVoices.firstOrNull { it.id == resolved.voiceProfileId }?.name
    val statusMsg =
      when {
        preset.dedicatedApiConfig != null && preset.dedicatedApiConfig.baseUrl.isNotBlank() ->
          "${preset.name} (${if (preset.lockVoiceAndApi) "Locked API" else "API"}) → ${preset.dedicatedApiConfig.name}"
        resolved.matchedSpecializedVoice && matchedVoiceName != null ->
          "${preset.name} preset → ${matchedVoiceName.substringBefore(" •")}"
        else ->
          "${preset.name} preset applied to #${target.index + 1}"
      }
    playbackController.updateIdleStatusMessage(statusMsg)
  }

  fun assignVoiceToActiveSegment(voiceProfileId: String) {
    val list = segments.value
    val target =
      list.firstOrNull { it.id == _selectedSegmentId.value }
        ?: list.firstOrNull()
        ?: return
    updateSegmentVoice(target.id, voiceProfileId)
  }

  fun saveCustomPreset(name: String) {
    val cleanName = name.trim()
    if (cleanName.isEmpty()) return

    val list = segments.value
    val target =
      list.firstOrNull { it.id == _selectedSegmentId.value }
        ?: list.firstOrNull()
    val currentPreset = currentActivePresetSync()
    val targetVoiceId = target?.voiceProfileId ?: currentPreset.preferredVoiceProfileId
    val voice =
      targetVoiceId?.let { vid -> _availableVoices.value.firstOrNull { it.id == vid } }
        ?: _availableVoices.value.firstOrNull()
    val pitch = target?.pitchOverride ?: currentPreset.pitch
    val rate = target?.rateOverride ?: currentPreset.rate
    val pauseMs = target?.pauseAfterMs ?: currentPreset.pauseMs ?: TextSegment.DEFAULT_PAUSE_MS

    val preset =
      VoicePreset(
        id = "custom_${System.currentTimeMillis()}",
        name = cleanName,
        subtitle = String.format(Locale.US, "P %.2fx • S %.2fx • %dms", pitch, rate, pauseMs),
        pitch = pitch,
        rate = rate,
        pauseMs = pauseMs,
        preferredVoiceProfileId = targetVoiceId ?: voice?.id,
        preferredModelName =
          currentPreset.preferredModelName ?: voice?.modelId ?: voice?.remoteVoiceId,
        preferredRemoteVoiceId =
          currentPreset.preferredRemoteVoiceId ?: voice?.remoteVoiceId,
        preferredProviderId =
          currentPreset.preferredProviderId ?: voice?.providerId,
        preferredLanguageCode =
          currentPreset.preferredLanguageCode ?: voice?.languageCode,
        isBuiltIn = false,
        dedicatedApiConfig = currentPreset.dedicatedApiConfig,
        stability = currentPreset.stability,
        similarityBoost = currentPreset.similarityBoost,
        style = currentPreset.style,
        useSpeakerBoost = currentPreset.useSpeakerBoost,
        fallbackToDeviceOnError = currentPreset.fallbackToDeviceOnError,
      )

    val sanitized =
      preset.copy(
        dedicatedApiConfig =
          preset.dedicatedApiConfig
            ?.takeIf { it.baseUrl.isNotBlank() }
            ?.let(ModelDefaults::sanitize),
        lockVoiceAndApi = true,
      )
    _selectedPresetId.value = sanitized.id
    if (target != null) {
      val updated =
        SegmentEditor.updateSegment(
          segments = list,
          segmentId = target.id,
          appliedPresetId = sanitized.id,
          appliedPresetName = sanitized.name,
          appliedPresetIsCustom = true,
        )
      playbackController.updateSegments(updated)
    }

    if (voicePresetRepository != null) {
      viewModelScope.launch {
        voicePresetRepository.addOrUpdatePreset(sanitized)
      }
    } else {
      val nextSaved = _savedPresets.value + sanitized
      _savedPresets.value = nextSaved
      syncVoicesAndControllerContext(ModelDefaults.mergePresets(savedPresets = nextSaved))
    }
    playbackController.updateIdleStatusMessage("Saved custom preset \"$cleanName\"")
  }

  /**
   * Saves edited settings (name, pitch, rate, pause, locked voice/API, and optional dedicated HTTP API)
   * for any built-in or custom Character Preset and refreshes matching segments cleanly.
   */
  fun savePresetConfiguration(
    updatedPreset: VoicePreset,
    applyToActiveSegment: Boolean = false,
  ) {
    val cleanName = updatedPreset.name.trim().ifEmpty { "Character" }
    val cleanDedicatedApi =
      updatedPreset.dedicatedApiConfig
        ?.takeIf { it.baseUrl.isNotBlank() }
        ?.let(ModelDefaults::sanitize)
    val cleanRemoteVoiceId =
      updatedPreset.preferredRemoteVoiceId?.trim()?.takeIf { it.isNotEmpty() }
    val cleanModelName =
      updatedPreset.preferredModelName?.trim()?.takeIf { it.isNotEmpty() }
        ?: cleanDedicatedApi?.defaultModel?.takeIf { it.isNotBlank() }
    val sanitizedPreset =
      updatedPreset.copy(
        name = cleanName,
        pitch = ModelDefaults.clampPitch(updatedPreset.pitch),
        rate = ModelDefaults.clampRate(updatedPreset.rate),
        pauseMs = updatedPreset.pauseMs?.let(ModelDefaults::clampPauseMs),
        dedicatedApiConfig = cleanDedicatedApi,
        preferredVoiceProfileId =
          if (cleanDedicatedApi != null) {
            ModelDefaults.dedicatedVoiceProfileId(updatedPreset.id)
          } else {
            updatedPreset.preferredVoiceProfileId?.takeIf { it.isNotBlank() }
          },
        preferredProviderId =
          if (cleanDedicatedApi != null) {
            cleanDedicatedApi.id
          } else {
            updatedPreset.preferredProviderId?.takeIf { it.isNotBlank() }
          },
        preferredRemoteVoiceId = cleanRemoteVoiceId,
        preferredModelName = cleanModelName,
        preferredLanguageCode = updatedPreset.preferredLanguageCode?.trim()?.takeIf { it.isNotEmpty() },
        stability = updatedPreset.stability.coerceIn(0f, 1f),
        similarityBoost = updatedPreset.similarityBoost.coerceIn(0f, 1f),
        style = updatedPreset.style.coerceIn(0f, 1f),
        useSpeakerBoost = updatedPreset.useSpeakerBoost,
        fallbackToDeviceOnError = updatedPreset.fallbackToDeviceOnError,
      )

    if (playbackState.value.isPaused) {
      playbackController.stop()
    }

    val nextSaved =
      _savedPresets.value
        .filterNot { it.id == sanitizedPreset.id }
        .plus(sanitizedPreset)
    _savedPresets.value = nextSaved
    val mergedPresets = ModelDefaults.mergePresets(ModelDefaults.builtInCharacterPresets, nextSaved)
    syncVoicesAndControllerContext(mergedPresets)

    if (voicePresetRepository != null) {
      viewModelScope.launch {
        voicePresetRepository.addOrUpdatePreset(sanitizedPreset)
      }
    }

    // Refresh any segments bound to this preset so edited voice/API/parameters apply cleanly
    val currentVoices = _availableVoices.value
    val activeSegId = _selectedSegmentId.value
    val updatedSegments =
      segments.value.map { seg ->
        val shouldApply =
          seg.appliedPresetId == sanitizedPreset.id ||
            (applyToActiveSegment && seg.id == activeSegId)
        if (!shouldApply) {
          seg
        } else {
          val textLangHint =
            if (VoiceMapper.containsSignificantBengali(seg.text)) "bn-BD" else null
          val resolved =
            ModelDefaults.resolveVoiceAndParamsForPreset(
              preset = sanitizedPreset,
              availableVoices = currentVoices,
              fallbackVoiceId = seg.voiceProfileId,
              preferredLanguageHint = textLangHint,
            )
          if (seg.speakerLabel.isNotBlank()) {
            _speakerToVoiceMap.value =
              _speakerToVoiceMap.value.toMutableMap().apply {
                put(seg.speakerLabel, resolved.voiceProfileId)
              }
          }
          seg.copy(
            voiceProfileId = resolved.voiceProfileId,
            pitchOverride = resolved.pitch,
            rateOverride = resolved.rate,
            pauseAfterMs = sanitizedPreset.pauseMs ?: seg.pauseAfterMs,
            appliedPresetId = sanitizedPreset.id,
            appliedPresetName = sanitizedPreset.name,
            appliedPresetIsCustom = !sanitizedPreset.isBuiltIn,
            cachedAudioPath = null,
            fallbackStatusMessage = null,
            errorMessage = null,
            status = SegmentStatus.READY,
          )
        }
      }
    playbackController.updateSegments(updatedSegments)

    val suffix =
      if (cleanDedicatedApi != null) " (${cleanDedicatedApi.name})" else ""
    playbackController.updateIdleStatusMessage("Saved ${sanitizedPreset.name}$suffix")
  }

  /** Restores a built-in Character Preset to its factory defaults by removing saved overrides. */
  fun resetBuiltInPreset(presetId: String) {
    val factoryPreset = ModelDefaults.builtInCharacterPresets.firstOrNull { it.id == presetId } ?: return
    val nextSaved = _savedPresets.value.filterNot { it.id == presetId }
    _savedPresets.value = nextSaved
    val merged = ModelDefaults.mergePresets(ModelDefaults.builtInCharacterPresets, nextSaved)
    syncVoicesAndControllerContext(merged)
    if (voicePresetRepository != null) {
      viewModelScope.launch {
        voicePresetRepository.deletePreset(presetId)
      }
    }
    val updatedSegments =
      segments.value.map { seg ->
        if (seg.appliedPresetId == presetId) {
          val resolved =
            ModelDefaults.resolveVoiceAndParamsForPreset(
              preset = factoryPreset,
              availableVoices = _availableVoices.value,
              fallbackVoiceId = seg.voiceProfileId,
            )
          seg.copy(
            voiceProfileId = resolved.voiceProfileId,
            pitchOverride = resolved.pitch,
            rateOverride = resolved.rate,
            pauseAfterMs = factoryPreset.pauseMs ?: seg.pauseAfterMs,
            appliedPresetName = factoryPreset.name,
            cachedAudioPath = null,
            fallbackStatusMessage = null,
            errorMessage = null,
            status = SegmentStatus.PENDING,
          )
        } else {
          seg
        }
      }
    playbackController.updateSegments(updatedSegments)
    playbackController.updateIdleStatusMessage("Reset ${factoryPreset.name} to defaults")
  }

  fun testDedicatedPresetApi(
    config: ApiProviderConfig,
    onResult: (ProviderTestResult) -> Unit,
  ) {
    viewModelScope.launch {
      val result =
        withContext(Dispatchers.IO) {
          ttsRouter.testCustomProvider(ModelDefaults.sanitize(config.copy(enabled = true)))
        }
      onResult(result)
    }
  }

  /**
   * Synthesizes and plays a live Bangla/English sample directly through the exact [preset]
   * configuration (provider, voice ID, model ID, `language_code = bn`, and voice tuning) so
   * users can verify natural human-like speech right from the character sheet.
   */
  fun previewPresetConfiguration(
    preset: VoicePreset,
    onResult: (ProviderTestResult) -> Unit,
  ) {
    viewModelScope.launch {
      val lang = preset.preferredLanguageCode?.trim().orEmpty()
      val sample =
        if (lang.isEmpty() || lang.startsWith("bn", ignoreCase = true)) {
          "হ্যালো, এটি ভক্সস্ক্রিপ্ট স্টুডিওর বাংলা ভয়েস প্রিভিউ।"
        } else {
          "Hello, this is a VoxScript Studio voice preview."
        }
      val sanitizedDedicated =
        preset.dedicatedApiConfig
          ?.takeIf { it.baseUrl.isNotBlank() }
          ?.let(ModelDefaults::sanitize)
      val preparedPreset =
        preset.copy(
          dedicatedApiConfig = sanitizedDedicated,
          preferredRemoteVoiceId = preset.preferredRemoteVoiceId?.trim()?.takeIf { it.isNotEmpty() },
          preferredModelName =
            preset.preferredModelName?.trim()?.takeIf { it.isNotEmpty() }
              ?: sanitizedDedicated?.defaultModel?.takeIf { it.isNotBlank() },
          preferredLanguageCode = lang.ifEmpty { TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT },
        )
      val result = playbackController.previewPreset(preparedPreset, sample)
      onResult(result)
    }
  }

  fun deleteCustomPreset(presetId: String) {
    if (_selectedPresetId.value == presetId) {
      _selectedPresetId.value = null
    }
    val clearedSegments =
      segments.value.map { seg ->
        if (seg.appliedPresetId == presetId) {
          seg.copy(appliedPresetId = null, appliedPresetName = null, appliedPresetIsCustom = false)
        } else {
          seg
        }
      }
    playbackController.updateSegments(clearedSegments)
    if (voicePresetRepository != null) {
      viewModelScope.launch {
        voicePresetRepository.deletePreset(presetId)
      }
    } else {
      val remaining = _savedPresets.value.filterNot { it.id == presetId }
      _savedPresets.value = remaining
      syncVoicesAndControllerContext(ModelDefaults.mergePresets(savedPresets = remaining))
    }
  }

  fun updateSegmentText(segmentId: String, newText: String) {
    _selectedSegmentId.value = segmentId
    val updated = SegmentEditor.updateSegment(segments.value, segmentId = segmentId, text = newText)
    playbackController.updateSegments(updated)
  }

  fun updateSegmentVoice(segmentId: String, voiceProfileId: String) {
    _selectedSegmentId.value = segmentId
    _selectedPresetId.value = null
    val target = segments.value.firstOrNull { it.id == segmentId }
    if (target != null && target.speakerLabel.isNotBlank()) {
      _manualSpeakerVoiceOverrides.value =
        _manualSpeakerVoiceOverrides.value.toMutableMap().apply {
          put(target.speakerLabel, voiceProfileId)
        }
      _speakerToVoiceMap.value =
        _speakerToVoiceMap.value.toMutableMap().apply {
          put(target.speakerLabel, voiceProfileId)
        }
    }
    val updated =
      SegmentEditor.updateSegment(
        segments = segments.value,
        segmentId = segmentId,
        voiceProfileId = voiceProfileId,
        clearAppliedPreset = true,
      )
    playbackController.updateSegments(updated)
  }

  fun updateSegmentPitch(segmentId: String, pitch: Float) {
    _selectedSegmentId.value = segmentId
    _selectedPresetId.value = null
    val updated =
      SegmentEditor.updateSegment(
        segments = segments.value,
        segmentId = segmentId,
        pitchOverride = pitch,
        clearAppliedPreset = true,
      )
    playbackController.updateSegments(updated)
  }

  fun updateSegmentRate(segmentId: String, rate: Float) {
    _selectedSegmentId.value = segmentId
    _selectedPresetId.value = null
    val updated =
      SegmentEditor.updateSegment(
        segments = segments.value,
        segmentId = segmentId,
        rateOverride = rate,
        clearAppliedPreset = true,
      )
    playbackController.updateSegments(updated)
  }

  fun updateSegmentPause(segmentId: String, pauseAfterMs: Int) {
    _selectedSegmentId.value = segmentId
    _selectedPresetId.value = null
    val updated =
      SegmentEditor.updateSegment(
        segments = segments.value,
        segmentId = segmentId,
        pauseAfterMs = pauseAfterMs,
        clearAppliedPreset = true,
      )
    playbackController.updateSegments(updated)
  }

  fun splitSegment(index: Int) {
    val updated = SegmentEditor.splitSegment(segments.value, index = index)
    playbackController.updateSegments(updated)
  }

  fun mergeSegmentWithNext(index: Int) {
    val updated = SegmentEditor.mergeWithNext(segments.value, firstIndex = index)
    playbackController.updateSegments(updated)
  }

  fun removeSegment(index: Int) {
    val updated = SegmentEditor.removeSegment(segments.value, index = index)
    playbackController.updateSegments(updated)
    if (_selectedSegmentId.value != null && updated.none { it.id == _selectedSegmentId.value }) {
      val fallback = updated.firstOrNull()
      _selectedSegmentId.value = fallback?.id
      _selectedPresetId.value = fallback?.appliedPresetId
    }
  }

  fun playFromSegment(index: Int) {
    segments.value.getOrNull(index)?.let { seg ->
      _selectedSegmentId.value = seg.id
      _selectedPresetId.value = seg.appliedPresetId
    }
    playbackController.play(startIndex = index)
  }

  fun togglePlayPause() {
    val state = playbackState.value
    if (state.isPlaying || state.isPaused) {
      playbackController.togglePlayPause()
    } else {
      val list = segments.value
      val targetIndex =
        _selectedSegmentId.value
          ?.let { selId -> list.indexOfFirst { it.id == selId } }
          ?.takeIf { it >= 0 }
          ?: 0
      playbackController.play(startIndex = targetIndex)
    }
  }

  fun stopPlayback() {
    playbackController.stop()
  }

  fun skipNext() {
    playbackController.skipNext()
  }

  fun skipPrevious() {
    playbackController.skipPrevious()
  }

  fun downloadSegment(segmentId: String) {
    if (_isExporting.value) return
    val segment = segments.value.firstOrNull { it.id == segmentId } ?: return
    _selectedSegmentId.value = segmentId

    viewModelScope.launch {
      _isExporting.value = true
      val tempDir = resolveExportTempDir()
      val tempFile = File(tempDir, "vox_seg_${segment.index + 1}_${System.currentTimeMillis()}.wav")
      try {
        when (val result = playbackController.exportSingleSegment(segmentId, tempFile)) {
          is AudioExportResult.Success -> {
            val outFile = File(result.outputFilePath)
            val speakerPart =
              segment.speakerLabel.ifBlank { "segment" }.replace(Regex("[^A-Za-z0-9]+"), "_")
            val baseName = "voxscript_${segment.index + 1}_$speakerPart"
            publishExportFile(
              sourceFile = outFile,
              baseName = baseName,
              mimeType = result.mimeType,
              successPrefix = "Segment #${segment.index + 1} saved",
            )
          }
          is AudioExportResult.Unavailable -> _exportEvents.tryEmit(ExportUiEvent.Error(result.reason))
          is AudioExportResult.Failure -> _exportEvents.tryEmit(ExportUiEvent.Error(result.message))
        }
      } finally {
        tempFile.delete()
        _isExporting.value = false
      }
    }
  }

  fun exportFullScript() {
    if (_isExporting.value || segments.value.isEmpty()) return

    viewModelScope.launch {
      _isExporting.value = true
      val tempDir = resolveExportTempDir()
      val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
      val tempFile = File(tempDir, "voxscript_mix_$stamp.wav")
      try {
        when (val result = playbackController.exportFullScript(tempFile)) {
          is AudioExportResult.Success -> {
            val outFile = File(result.outputFilePath)
            publishExportFile(
              sourceFile = outFile,
              baseName = "voxscript_mix_$stamp",
              mimeType = result.mimeType,
              successPrefix = "Mix (${result.segmentCount} segments) exported",
            )
          }
          is AudioExportResult.Unavailable -> _exportEvents.tryEmit(ExportUiEvent.Error(result.reason))
          is AudioExportResult.Failure -> _exportEvents.tryEmit(ExportUiEvent.Error(result.message))
        }
      } finally {
        tempFile.delete()
        _isExporting.value = false
      }
    }
  }

  private suspend fun publishExportFile(
    sourceFile: File,
    baseName: String,
    mimeType: String,
    successPrefix: String,
  ) {
    val downloader = audioDownloadManager
    if (downloader == null) {
      _exportEvents.tryEmit(
        ExportUiEvent.Success(
          saved = null,
          message = "$successPrefix (${sourceFile.name})",
        )
      )
      return
    }

    val savedResult = downloader.saveToPublicDownloads(sourceFile, baseName, mimeType)
    savedResult
      .onSuccess { saved ->
        _exportEvents.tryEmit(
          ExportUiEvent.Success(
            saved = saved,
            message = "$successPrefix: ${saved.locationLabel}",
          )
        )
      }
      .onFailure { err ->
        _exportEvents.tryEmit(
          ExportUiEvent.Error(err.localizedMessage ?: "Failed to save exported audio.")
        )
      }
  }

  private fun resolveExportTempDir(): File {
    val dir = exportTempDir ?: File(System.getProperty("java.io.tmpdir"), "voxscript_exports")
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  /**
   * Step 3 primary action: prepares current script text with selected Character + Model + Bangla (`bn`),
   * renders the audio to a previewable file, and populates [previewState] for play/pause/scrubbing.
   */
  fun renderStudioAudio() {
    if (previewState.value.isRendering || _isExporting.value) return
    val raw = _rawScriptText.value.trim()
    if (raw.isEmpty()) {
      _exportEvents.tryEmit(ExportUiEvent.Error("Enter Bangla or English text in Step 1 first."))
      return
    }

    viewModelScope.launch {
      playbackController.clearPreviewError()
      val hasSpeakerTags = SPEAKER_TAG_REGEX.containsMatchIn(raw)
      val preset = currentActivePresetSync()

      if (hasSpeakerTags) {
        if (raw != lastParsedRawText || segments.value.isEmpty()) {
          performParseInternal()
        }
      } else {
        // Single-voice Studio flow: bind the raw text directly to the active Character + Model + Language
        val mergedVoices =
          ModelDefaults.mergeVoicesWithPresetDedicatedProfiles(
            baseVoices = _availableVoices.value,
            presets = listOf(preset),
          )
        _availableVoices.value = mergedVoices
        val effectivePresets =
          ModelDefaults.mergePresets(ModelDefaults.builtInCharacterPresets, _savedPresets.value)
        playbackController.updateVoiceAndProviderContext(
          voices = mergedVoices,
          providers = currentProviderConfigs,
          presets = effectivePresets,
        )
        val langHint =
          if (VoiceMapper.containsSignificantBengali(raw)) {
            TtsEngineConstants.DEFAULT_LANGUAGE_BN_BD
          } else {
            null
          }
        val resolved =
          ModelDefaults.resolveVoiceAndParamsForPreset(
            preset = preset,
            availableVoices = mergedVoices,
            fallbackVoiceId = mergedVoices.firstOrNull()?.id ?: ModelDefaults.defaultBengaliVoice.id,
            preferredLanguageHint = langHint,
          )
        val existingSeg = segments.value.firstOrNull()
        val singleSegment =
          TextSegment(
            id = existingSeg?.id ?: "studio_seg_0",
            index = 0,
            speakerLabel = preset.name,
            text = raw,
            voiceProfileId = resolved.voiceProfileId,
            pauseAfterMs = preset.pauseMs ?: TextSegment.DEFAULT_PAUSE_MS,
            pitchOverride = resolved.pitch,
            rateOverride = resolved.rate,
            appliedPresetId = preset.id,
            appliedPresetName = preset.name,
            appliedPresetIsCustom = !preset.isBuiltIn,
            status = SegmentStatus.PENDING,
            cachedAudioPath = null,
          )
        lastParsedRawText = _rawScriptText.value
        playbackController.updateSegments(listOf(singleSegment))
        _selectedSegmentId.value = singleSegment.id
      }

      val currentSegs = segments.value
      val latestPreset = currentActivePresetSync()
      val signature =
        computeStudioSignature(
          rawText = _rawScriptText.value,
          preset = latestPreset,
          segments = currentSegs,
          providers = currentProviderConfigs,
        )
      val renderedLabel =
        if (hasSpeakerTags && currentSegs.size > 1) {
          "${currentSegs.size} segments • Multi-Voice"
        } else {
          val resolvedVoice =
            availableVoices.value.firstOrNull { it.id == currentSegs.firstOrNull()?.voiceProfileId }
          val resolvedProvider =
            preset.dedicatedApiConfig
              ?: currentProviderConfigs.firstOrNull { it.id == resolvedVoice?.providerId }
          val isElevenContext =
            resolvedProvider?.requestTemplateType == com.example.models.RequestTemplateType.ELEVENLABS_COMPATIBLE ||
              TtsEngineConstants.isElevenLabsUrl(resolvedProvider?.baseUrl) ||
              resolvedVoice?.modelId?.startsWith("eleven_", ignoreCase = true) == true
          val modelPart =
            preset.preferredModelName?.takeIf {
              it.isNotBlank() && (!isElevenContext || !TtsEngineConstants.isOpenAiPlaceholderModel(it))
            }
              ?: preset.dedicatedApiConfig?.defaultModel?.takeIf {
                it.isNotBlank() && (!isElevenContext || !TtsEngineConstants.isOpenAiPlaceholderModel(it))
              }
              ?: resolvedVoice?.modelId?.takeIf {
                it.isNotBlank() && (!isElevenContext || !TtsEngineConstants.isOpenAiPlaceholderModel(it))
              }
              ?: resolvedProvider?.defaultModel?.takeIf { it.isNotBlank() }
              ?: resolvedVoice?.name?.substringBefore(" •")
              ?: "Voice"
          val langPart =
            preset.preferredLanguageCode?.takeIf { it.isNotBlank() }
              ?: TtsEngineConstants.DEFAULT_LANGUAGE_BN_SHORT
          "${preset.name} • $modelPart • $langPart"
        }

      val previewOut = File(resolveExportTempDir(), "voxscript_studio_preview.wav")
      playbackController.renderStudioPreview(
        outputFile = previewOut,
        renderedLabel = renderedLabel,
        signature = signature,
      )
    }
  }

  fun togglePreviewPlayPause() {
    playbackController.togglePreviewPlayPause()
  }

  fun seekPreview(positionMs: Int) {
    playbackController.seekPreview(positionMs)
  }

  fun stopPreview() {
    playbackController.stopPreview()
  }

  fun downloadRenderedPreview() {
    if (_isExporting.value) return
    val currentPreview = previewState.value
    val path = currentPreview.audioFilePath
    if (path.isNullOrBlank()) {
      _exportEvents.tryEmit(ExportUiEvent.Error("Render audio before downloading."))
      return
    }
    val sourceFile = File(path)
    if (!sourceFile.exists() || sourceFile.length() <= 0L) {
      _exportEvents.tryEmit(ExportUiEvent.Error("Rendered audio file missing. Please re-render."))
      return
    }

    viewModelScope.launch {
      _isExporting.value = true
      try {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val presetSlug =
          currentActivePresetSync().name
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "studio" }
        publishExportFile(
          sourceFile = sourceFile,
          baseName = "voxscript_${presetSlug}_$stamp",
          mimeType = currentPreview.mimeType,
          successPrefix = "Audio saved",
        )
      } finally {
        _isExporting.value = false
      }
    }
  }

  private fun computeStudioSignature(
    rawText: String,
    preset: VoicePreset,
    segments: List<TextSegment>,
    providers: List<ApiProviderConfig>,
  ): String {
    val segPart =
      segments.joinToString("|") {
        "${it.text}:${it.voiceProfileId}:${it.pitchOverride}:${it.rateOverride}:${it.pauseAfterMs}:${it.appliedPresetId}"
      }
    val provPart =
      providers.joinToString("|") {
        "${it.id}:${it.baseUrl}:${it.defaultModel}:${it.defaultLanguageCode}:${it.stability}:${it.similarityBoost}:${it.style}:${it.useSpeakerBoost}"
      }
    return listOf(
      rawText.trim(),
      preset.id,
      preset.preferredVoiceProfileId.orEmpty(),
      preset.preferredProviderId.orEmpty(),
      preset.preferredRemoteVoiceId.orEmpty(),
      preset.preferredModelName.orEmpty(),
      preset.preferredLanguageCode.orEmpty(),
      preset.pitch.toString(),
      preset.rate.toString(),
      preset.pauseMs?.toString().orEmpty(),
      preset.stability.toString(),
      preset.similarityBoost.toString(),
      preset.style.toString(),
      preset.useSpeakerBoost.toString(),
      preset.dedicatedApiConfig?.baseUrl.orEmpty(),
      preset.dedicatedApiConfig?.defaultModel.orEmpty(),
      preset.dedicatedApiConfig?.defaultLanguageCode.orEmpty(),
      segPart,
      provPart,
    ).joinToString("#")
  }

  fun refreshCacheStats() {
    viewModelScope.launch {
      playbackController.refreshCacheStats()
    }
  }

  class Factory(
    private val playbackController: SequentialPlaybackController,
    private val ttsRouter: TtsRouter,
    private val voicePresetRepository: VoicePresetRepository? = null,
    private val workspaceAutoSaveRepository: WorkspaceAutoSaveRepository? = null,
    private val audioDownloadManager: AudioDownloadManager? = null,
    private val exportTempDir: File? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return EditorViewModel(
        playbackController = playbackController,
        ttsRouter = ttsRouter,
        voicePresetRepository = voicePresetRepository,
        workspaceAutoSaveRepository = workspaceAutoSaveRepository,
        audioDownloadManager = audioDownloadManager,
        exportTempDir = exportTempDir,
      ) as T
    }
  }

  companion object {
    private val SPEAKER_TAG_REGEX = Regex("""\[([^\[\]\r\n]{1,64})\]\s*(?:[:\-–—]+\s*)?""")

    val DEFAULT_SAMPLE_SCRIPT =
      """
      [Narrator]: Welcome to VoxScript, your free multi-voice text-to-speech studio.
      [Voice 2]: Each speaker tag automatically maps to a voice with custom pitch, speed, and pauses.
      [বাংলা]: বাংলা ও ইংরেজি ভয়েস সহজেই একসাথে ব্যবহার করুন।
      """.trimIndent()
  }
}
