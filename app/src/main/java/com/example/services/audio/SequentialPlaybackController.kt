package com.example.services.audio

import com.example.models.ApiProviderConfig
import com.example.models.PlaybackState
import com.example.models.SegmentStatus
import com.example.models.TextSegment
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.services.tts.RoutedSynthesisOutcome
import com.example.services.tts.TtsErrorType
import com.example.services.tts.TtsRouter
import com.example.services.tts.TtsSynthesisResult
import com.example.utils.ModelDefaults
import com.example.utils.VoiceMapper
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Sequential low-resource TTS queue & playback controller.
 * Processes 1-2 segments at a time (current + optional 1-segment lookahead),
 * uses [CacheManager] to avoid redundant synthesis, supports pause/resume/stop/skip,
 * respects per-segment [TextSegment.pauseAfterMs] silence gaps, and exposes a clean
 * [AudioStitcherExporter] hook for future audio export.
 */
class SequentialPlaybackController(
  private val ttsRouter: TtsRouter,
  private val cacheManager: CacheManager,
  private val audioPlayer: SegmentAudioPlayer,
  private val exportHook: AudioStitcherExporter = RealAudioStitcherExporter(),
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
  private val enableSingleLookaheadPrefetch: Boolean = true,
) {

  private val _segments = MutableStateFlow<List<TextSegment>>(emptyList())
  val segments: StateFlow<List<TextSegment>> = _segments.asStateFlow()

  private val _playbackState = MutableStateFlow(PlaybackState())
  val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

  private val _cacheStats = MutableStateFlow(CacheStats())
  val cacheStats: StateFlow<CacheStats> = _cacheStats.asStateFlow()

  private var availableVoices: List<VoiceProfile> = ModelDefaults.builtInPresetVoices
  private var providerConfigs: List<ApiProviderConfig> = emptyList()
  private var characterPresets: List<VoicePreset> = ModelDefaults.builtInCharacterPresets

  private var queueJob: Job? = null
  private var prefetchJob: kotlinx.coroutines.Deferred<Unit>? = null

  @Volatile
  private var pausedFlag = false

  @Volatile
  private var currentActiveIndex = -1

  fun updateSegments(newSegments: List<TextSegment>) {
    _segments.value = newSegments
    _playbackState.update { it.copy(totalSegments = newSegments.size) }
  }

  fun updateIdleStatusMessage(message: String) {
    _playbackState.update { state ->
      if (!state.isPlaying && !state.isGenerating && !state.isPaused) {
        state.copy(progressMessage = message, lastError = null)
      } else {
        state
      }
    }
  }

  /**
   * Plays a short one-shot sample using [voice] across [ttsRouter] and [audioPlayer] so users can
   * preview any installed neural/device voice or custom HTTP API voice directly from settings.
   * Returns `null` on success or an error description on failure.
   */
  suspend fun previewVoiceSample(voice: VoiceProfile, sampleText: String): String? {
    stop()
    val outcome =
      ttsRouter.synthesizeWithFallback(
        text = sampleText,
        voiceProfile = voice,
        providerConfigs = providerConfigs,
        pitch = voice.pitch,
        rate = voice.rate,
        outputFile = if (voice.isBuiltIn) null else cacheManager.resolveTargetFile("preview_${voice.id.hashCode()}"),
        allowFallbackToDevice = !voice.isBuiltIn,
      )
    return when (val res = outcome.result) {
      is TtsSynthesisResult.SpokenDirectly -> null
      is TtsSynthesisResult.AudioFile -> {
        when (val playRes = audioPlayer.playFile(res.filePath)) {
          AudioPlayResult.Completed, AudioPlayResult.Stopped -> null
          is AudioPlayResult.Error -> playRes.message
        }
      }
      is TtsSynthesisResult.Failure -> res.message
    }
  }

  fun updateVoiceAndProviderContext(
    voices: List<VoiceProfile>,
    providers: List<ApiProviderConfig>,
    presets: List<VoicePreset> = characterPresets,
  ) {
    characterPresets = presets.ifEmpty { ModelDefaults.builtInCharacterPresets }
    availableVoices =
      ModelDefaults.mergeVoicesWithPresetDedicatedProfiles(
        baseVoices = voices.ifEmpty { ModelDefaults.builtInPresetVoices },
        presets = characterPresets,
      )
    providerConfigs = providers
  }

  suspend fun refreshCacheStats() {
    _cacheStats.value = cacheManager.inspectStats()
  }

  suspend fun clearCache(): Int {
    val removed = cacheManager.clearCache()
    _segments.update { list ->
      list.map { seg ->
        if (seg.cachedAudioPath != null) {
          seg.copy(cachedAudioPath = null, status = SegmentStatus.PENDING)
        } else {
          seg
        }
      }
    }
    refreshCacheStats()
    return removed
  }

  fun play(startIndex: Int = 0) {
    val currentList = _segments.value
    if (currentList.isEmpty()) {
      _playbackState.value =
        PlaybackState(
          totalSegments = 0,
          progressMessage = "Add and parse script text first.",
        )
      return
    }

    val safeStart = startIndex.coerceIn(0, currentList.lastIndex)
    cancelActiveJobs()
    pausedFlag = false
    currentActiveIndex = safeStart

    queueJob =
      scope.launch {
        runSequentialQueue(safeStart)
      }
  }

  fun pause() {
    val state = _playbackState.value
    if (!state.isPlaying && !state.isGenerating) return
    pausedFlag = true
    audioPlayer.pause()
    _playbackState.update {
      it.copy(
        isPlaying = false,
        isPaused = true,
        progressMessage = "Paused at segment ${it.currentSegmentIndex + 1} of ${it.totalSegments}",
      )
    }
  }

  fun resume() {
    val state = _playbackState.value
    if (!state.isPaused) return
    pausedFlag = false
    audioPlayer.resume()
    _playbackState.update {
      it.copy(
        isPlaying = true,
        isPaused = false,
        progressMessage = "Playing segment ${it.currentSegmentIndex + 1} of ${it.totalSegments}",
      )
    }
  }

  fun togglePlayPause() {
    val state = _playbackState.value
    when {
      state.isPlaying -> pause()
      state.isPaused -> resume()
      else -> play(if (currentActiveIndex >= 0) currentActiveIndex else 0)
    }
  }

  fun stop() {
    pausedFlag = false
    cancelActiveJobs()
    currentActiveIndex = -1

    _segments.update { list ->
      list.map { seg ->
        if (seg.status == SegmentStatus.PLAYING || seg.status == SegmentStatus.GENERATING) {
          seg.copy(
            status = if (!seg.cachedAudioPath.isNullOrBlank()) SegmentStatus.READY else SegmentStatus.PENDING
          )
        } else {
          seg
        }
      }
    }

    _playbackState.value =
      PlaybackState(
        isPlaying = false,
        isPaused = false,
        isGenerating = false,
        currentSegmentIndex = -1,
        totalSegments = _segments.value.size,
        progressMessage = "Stopped",
        lastError = null,
      )
  }

  fun skipNext() {
    val list = _segments.value
    if (list.isEmpty()) return
    val base = if (currentActiveIndex >= 0) currentActiveIndex else 0
    val next = (base + 1).coerceAtMost(list.lastIndex)
    play(next)
  }

  fun skipPrevious() {
    val list = _segments.value
    if (list.isEmpty()) return
    val base = if (currentActiveIndex >= 0) currentActiveIndex else 0
    val prev = (base - 1).coerceAtLeast(0)
    play(prev)
  }

  /** Delegates export of already-cached segments to the configured [AudioStitcherExporter] hook. */
  suspend fun exportAudio(outputFile: File): AudioExportResult {
    val exportables =
      _segments.value.mapNotNull { seg ->
        val path = seg.cachedAudioPath
        if (!path.isNullOrBlank() && File(path).exists()) {
          ExportableSegmentAudio(
            segmentIndex = seg.index,
            filePath = path,
            pauseAfterMs = seg.pauseAfterMs,
          )
        } else {
          null
        }
      }
    return exportHook.exportCombinedAudio(exportables, outputFile)
  }

  /**
   * Synthesizes a single segment (if not already cached) and exports it to [outputFile].
   */
  suspend fun exportSingleSegment(segmentId: String, outputFile: File): AudioExportResult {
    val segment = _segments.value.firstOrNull { it.id == segmentId }
      ?: return AudioExportResult.Failure("Segment not found.")

    _playbackState.update {
      it.copy(
        isGenerating = true,
        progressMessage = "Preparing segment ${segment.index + 1} for download...",
        lastError = null,
      )
    }

    val outcome = synthesizeForExportIfNeeded(segment)
    val file = outcome.first
    if (file == null) {
      val reason = outcome.second ?: "Could not render segment audio to file."
      _playbackState.update {
        it.copy(isGenerating = false, progressMessage = "Export failed", lastError = reason)
      }
      return AudioExportResult.Failure(reason)
    }

    val result =
      exportHook.exportCombinedAudio(
        segments =
          listOf(
            ExportableSegmentAudio(
              segmentIndex = segment.index,
              filePath = file.absolutePath,
              pauseAfterMs = 0,
            )
          ),
        outputFile = outputFile,
      )

    _playbackState.update {
      it.copy(
        isGenerating = false,
        progressMessage = if (result is AudioExportResult.Success) "Segment exported" else "Export failed",
        lastError = (result as? AudioExportResult.Failure)?.message,
      )
    }
    return result
  }

  /**
   * Sequentially ensures every segment in the script is synthesized to a cached audio file
   * (1 segment at a time for low RAM/CPU), then stitches all segments and silence pauses
   * into a unified audio file via [exportHook].
   */
  suspend fun exportFullScript(outputFile: File): AudioExportResult {
    val listSnapshot = _segments.value
    if (listSnapshot.isEmpty()) {
      return AudioExportResult.Failure("Add and parse script text before exporting.")
    }

    val exportables = ArrayList<ExportableSegmentAudio>(listSnapshot.size)
    for ((idx, seg) in listSnapshot.withIndex()) {
      _playbackState.update {
        it.copy(
          isGenerating = true,
          currentSegmentIndex = idx,
          totalSegments = listSnapshot.size,
          progressMessage = "Rendering ${idx + 1}/${listSnapshot.size} for export...",
          lastError = null,
        )
      }

      val (file, failureReason) = synthesizeForExportIfNeeded(seg)
      if (file == null) {
        val message = failureReason ?: "Segment ${idx + 1} did not produce an audio file."
        _playbackState.update {
          it.copy(
            isGenerating = false,
            progressMessage = "Export failed on segment ${idx + 1}",
            lastError = message,
          )
        }
        return AudioExportResult.Failure(message)
      }

      exportables.add(
        ExportableSegmentAudio(
          segmentIndex = seg.index,
          filePath = file.absolutePath,
          pauseAfterMs = seg.pauseAfterMs,
        )
      )
    }

    _playbackState.update {
      it.copy(
        isGenerating = true,
        progressMessage = "Stitching ${exportables.size} segment(s)...",
      )
    }

    val result = exportHook.exportCombinedAudio(exportables, outputFile)
    _playbackState.update {
      it.copy(
        isGenerating = false,
        currentSegmentIndex = -1,
        progressMessage =
          when (result) {
            is AudioExportResult.Success -> "Exported ${result.segmentCount} segment(s)"
            is AudioExportResult.Unavailable -> result.reason
            is AudioExportResult.Failure -> "Export failed"
          },
        lastError = (result as? AudioExportResult.Failure)?.message,
      )
    }
    return result
  }

  private suspend fun synthesizeForExportIfNeeded(segment: TextSegment): Pair<File?, String?> {
    val routing = resolveRoutingForSegment(segment)
    val voice = routing.voiceProfile
    val cached = resolveCachedFileForSegment(segment, voice, routing.characterCacheKey)
    if (cached != null) {
      updateSegmentReady(segment.id, cached.absolutePath, fallbackMessage = null)
      return cached to null
    }

    updateSegmentStatus(segment.id, SegmentStatus.GENERATING, errorMessage = null, fallbackMessage = null)
    val cacheKey = cacheManager.computeCacheKey(segment, voice, routing.characterCacheKey)
    val targetFile = cacheManager.resolveTargetFile(cacheKey)
    val outcome =
      ttsRouter.synthesizeWithFallback(
        text = segment.text,
        voiceProfile = voice,
        providerConfigs = providerConfigs,
        pitch = segment.pitchOverride ?: voice.pitch,
        rate = segment.rateOverride ?: voice.rate,
        outputFile = targetFile,
        fallbackDeviceVoice = routing.fallbackDeviceVoice,
        dedicatedProviderConfig = routing.dedicatedProviderConfig,
      )

    return when (val res = outcome.result) {
      is TtsSynthesisResult.AudioFile -> {
        val file = File(res.filePath)
        val fallbackNote = buildFallbackNotice(outcome, routing.fallbackDeviceVoice)
        updateSegmentReady(segment.id, res.filePath, fallbackMessage = fallbackNote)
        refreshCacheStats()
        file to null
      }
      is TtsSynthesisResult.SpokenDirectly -> {
        val fallbackNote = buildFallbackNotice(outcome, routing.fallbackDeviceVoice)
        updateSegmentStatus(segment.id, SegmentStatus.PENDING, errorMessage = null, fallbackMessage = fallbackNote)
        null to "Device TTS engine does not support file export on this voice."
      }
      is TtsSynthesisResult.Failure -> {
        updateSegmentStatus(segment.id, SegmentStatus.ERROR, errorMessage = res.message)
        null to res.message
      }
    }
  }

  fun dispose() {
    stop()
    scope.cancel()
    audioPlayer.release()
    ttsRouter.dispose()
  }

  private suspend fun runSequentialQueue(startIndex: Int) {
    var index = startIndex
    try {
      while (index < _segments.value.size) {
        waitWhilePaused()
        val listSnapshot = _segments.value
        if (index !in listSnapshot.indices) break

        val segment = listSnapshot[index]
        currentActiveIndex = index
        val routing = resolveRoutingForSegment(segment)
        val voice = routing.voiceProfile

        // 1. Check cache or synthesize current segment
        var cachedFile = resolveCachedFileForSegment(segment, voice, routing.characterCacheKey)
        var spokenDirectly = false
        var activeFallbackNote: String? = null

        if (cachedFile == null) {
          updateSegmentStatus(segment.id, SegmentStatus.GENERATING, errorMessage = null, fallbackMessage = null)
          _playbackState.value =
            PlaybackState(
              isPlaying = false,
              isPaused = false,
              isGenerating = true,
              currentSegmentIndex = index,
              totalSegments = listSnapshot.size,
              progressMessage = "Synthesizing ${index + 1}/${listSnapshot.size}...",
            )

          val cacheKey = cacheManager.computeCacheKey(segment, voice, routing.characterCacheKey)
          val targetFile = cacheManager.resolveTargetFile(cacheKey)
          val outcome =
            ttsRouter.synthesizeWithFallback(
              text = segment.text,
              voiceProfile = voice,
              providerConfigs = providerConfigs,
              pitch = segment.pitchOverride ?: voice.pitch,
              rate = segment.rateOverride ?: voice.rate,
              outputFile = targetFile,
              fallbackDeviceVoice = routing.fallbackDeviceVoice,
              dedicatedProviderConfig = routing.dedicatedProviderConfig,
            )

          activeFallbackNote = buildFallbackNotice(outcome, routing.fallbackDeviceVoice)

          when (val result = outcome.result) {
            is TtsSynthesisResult.AudioFile -> {
              cachedFile = File(result.filePath)
              updateSegmentReady(segment.id, result.filePath, fallbackMessage = activeFallbackNote)
              refreshCacheStats()
            }
            is TtsSynthesisResult.SpokenDirectly -> {
              // Built-in TTS spoke the segment directly as fallback
              spokenDirectly = true
              if (activeFallbackNote != null) {
                updateSegmentStatus(
                  segment.id,
                  SegmentStatus.COMPLETED,
                  errorMessage = null,
                  fallbackMessage = activeFallbackNote,
                )
              }
            }
            is TtsSynthesisResult.Failure -> {
              if (result.errorType == TtsErrorType.CANCELLED) {
                return
              }
              updateSegmentStatus(segment.id, SegmentStatus.ERROR, errorMessage = result.message)
              _playbackState.value =
                PlaybackState(
                  isPlaying = false,
                  isPaused = false,
                  isGenerating = false,
                  currentSegmentIndex = index,
                  totalSegments = listSnapshot.size,
                  progressMessage = "Error on segment ${index + 1}",
                  lastError = result.message,
                )
              return
            }
          }
        } else {
          updateSegmentReady(segment.id, cachedFile.absolutePath, fallbackMessage = null)
        }

        waitWhilePaused()

        // 2. Optionally pre-synthesize at most 1 next segment if playback uses cached audio file
        // (keeps concurrency capped at <= 2 segments and avoids colliding with direct OS speak)
        if (!spokenDirectly && enableSingleLookaheadPrefetch && index + 1 < _segments.value.size) {
          val nextSeg = _segments.value[index + 1]
          val nextRouting = resolveRoutingForSegment(nextSeg)
          val nextVoice = nextRouting.voiceProfile
          if (!nextVoice.isBuiltIn && resolveCachedFileForSegment(nextSeg, nextVoice, nextRouting.characterCacheKey) == null) {
            prefetchJob?.cancel()
            prefetchJob =
              scope.async(Dispatchers.IO) {
                prefetchSingleSegment(nextSeg, nextRouting)
              }
          }
        }

        // 3. Play audio file if not already spoken directly
        if (!spokenDirectly && cachedFile != null) {
          updateSegmentStatus(
            segment.id,
            SegmentStatus.PLAYING,
            errorMessage = null,
            fallbackMessage = activeFallbackNote,
          )
          _playbackState.value =
            PlaybackState(
              isPlaying = true,
              isPaused = false,
              isGenerating = false,
              currentSegmentIndex = index,
              totalSegments = _segments.value.size,
              progressMessage =
                if (activeFallbackNote != null) {
                  "Fallback active • Playing ${index + 1}/${_segments.value.size}"
                } else {
                  "Playing ${index + 1}/${_segments.value.size}"
                },
            )

          when (val playResult = audioPlayer.playFile(cachedFile.absolutePath)) {
            AudioPlayResult.Completed -> Unit
            AudioPlayResult.Stopped -> return
            is AudioPlayResult.Error -> {
              updateSegmentStatus(segment.id, SegmentStatus.ERROR, errorMessage = playResult.message)
              _playbackState.value =
                PlaybackState(
                  isPlaying = false,
                  isPaused = false,
                  isGenerating = false,
                  currentSegmentIndex = index,
                  totalSegments = _segments.value.size,
                  progressMessage = "Playback failed",
                  lastError = playResult.message,
                )
              return
            }
          }
        }

        updateSegmentStatus(segment.id, SegmentStatus.COMPLETED, errorMessage = null)

        // Wait for any single lookahead prefetch to settle before advancing
        prefetchJob?.await()
        prefetchJob = null

        // 4. Respect silence gap between segments
        if (index + 1 < _segments.value.size && segment.pauseAfterMs > 0) {
          _playbackState.update {
            it.copy(
              isPlaying = !pausedFlag,
              progressMessage = "Pause (${segment.pauseAfterMs} ms)...",
            )
          }
          waitSilenceGap(segment.pauseAfterMs)
        }

        index++
      }

      // Finished full queue cleanly
      currentActiveIndex = -1
      _playbackState.value =
        PlaybackState(
          isPlaying = false,
          isPaused = false,
          isGenerating = false,
          currentSegmentIndex = -1,
          totalSegments = _segments.value.size,
          progressMessage = "Playback finished",
          lastError = null,
        )
    } catch (_: CancellationException) {
      // Expected on stop/skip
    }
  }

  private suspend fun prefetchSingleSegment(segment: TextSegment, routing: SegmentRouting) {
    val voice = routing.voiceProfile
    val key = cacheManager.computeCacheKey(segment, voice, routing.characterCacheKey)
    if (cacheManager.getCachedFile(key) != null) return
    val targetFile = cacheManager.resolveTargetFile(key)
    val outcome =
      ttsRouter.synthesizeWithFallback(
        text = segment.text,
        voiceProfile = voice,
        providerConfigs = providerConfigs,
        pitch = segment.pitchOverride ?: voice.pitch,
        rate = segment.rateOverride ?: voice.rate,
        outputFile = targetFile,
        allowFallbackToDevice = false,
        dedicatedProviderConfig = routing.dedicatedProviderConfig,
      )
    val res = outcome.result
    if (res is TtsSynthesisResult.AudioFile) {
      updateSegmentReady(segment.id, res.filePath, fallbackMessage = null)
      refreshCacheStats()
    }
  }

  private suspend fun resolveCachedFileForSegment(
    segment: TextSegment,
    voice: VoiceProfile,
    characterCacheKey: String = segment.appliedPresetId.orEmpty(),
  ): File? {
    val existingPath = segment.cachedAudioPath
    if (!existingPath.isNullOrBlank()) {
      val file = File(existingPath)
      if (file.exists() && file.length() > 0L) return file
    }
    val key = cacheManager.computeCacheKey(segment, voice, characterCacheKey)
    return cacheManager.getCachedFile(key)
  }

  private suspend fun waitWhilePaused() {
    while (pausedFlag) {
      delay(80L)
    }
  }

  private suspend fun waitSilenceGap(durationMs: Int) {
    var remaining = durationMs.toLong()
    val step = 50L
    while (remaining > 0L) {
      waitWhilePaused()
      val slice = remaining.coerceAtMost(step)
      delay(slice)
      remaining -= slice
    }
  }

  private data class SegmentRouting(
    val voiceProfile: VoiceProfile,
    val dedicatedProviderConfig: ApiProviderConfig?,
    val fallbackDeviceVoice: VoiceProfile,
    val characterCacheKey: String,
  )

  private fun resolveRoutingForSegment(segment: TextSegment): SegmentRouting {
    val linkedPreset =
      segment.appliedPresetId?.let { presetId ->
        characterPresets.firstOrNull { it.id == presetId }
      }
    val dedicatedConfig =
      linkedPreset?.dedicatedApiConfig
        ?.takeIf { it.baseUrl.isNotBlank() }
        ?.let(ModelDefaults::sanitize)

    val lockedDedicatedVoice =
      if (linkedPreset != null && linkedPreset.lockVoiceAndApi && dedicatedConfig != null) {
        ModelDefaults.buildDedicatedVoiceProfile(linkedPreset)
      } else {
        null
      }

    val voiceProfile =
      lockedDedicatedVoice
        ?: resolveLockedPresetVoice(linkedPreset)
        ?: resolveVoice(segment)

    val textHasBengali = VoiceMapper.containsSignificantBengali(segment.text)
    val fallbackLanguage =
      if (textHasBengali) "bn-BD" else linkedPreset?.preferredLanguageCode
    val fallbackDeviceVoice =
      ModelDefaults.resolveBanglaOrBestFallbackVoice(
        availableVoices = availableVoices,
        preferredLanguage = fallbackLanguage,
      )

    val characterCacheKey =
      if (linkedPreset != null) {
        listOf(
          linkedPreset.id,
          linkedPreset.lockVoiceAndApi.toString(),
          dedicatedConfig?.baseUrl.orEmpty(),
          dedicatedConfig?.endpointPath.orEmpty(),
          dedicatedConfig?.requestTemplateType?.name.orEmpty(),
          dedicatedConfig?.defaultModel.orEmpty(),
        ).joinToString(":")
      } else {
        segment.appliedPresetId.orEmpty()
      }

    return SegmentRouting(
      voiceProfile = voiceProfile,
      dedicatedProviderConfig = dedicatedConfig,
      fallbackDeviceVoice = fallbackDeviceVoice,
      characterCacheKey = characterCacheKey,
    )
  }

  private fun resolveLockedPresetVoice(preset: VoicePreset?): VoiceProfile? {
    if (preset == null || !preset.lockVoiceAndApi) return null
    val prefId = preset.preferredVoiceProfileId?.takeIf { it.isNotBlank() }
    if (prefId != null) {
      availableVoices.firstOrNull { it.id == prefId }?.let { return it }
    }
    val providerId = preset.preferredProviderId?.takeIf { it.isNotBlank() }
    val modelName = preset.preferredModelName?.takeIf { it.isNotBlank() }
    if (providerId != null) {
      val matchingProviderVoices = availableVoices.filter { it.providerId == providerId }
      if (modelName != null) {
        matchingProviderVoices
          .firstOrNull {
            it.remoteVoiceId.equals(modelName, ignoreCase = true) ||
              it.name.contains(modelName, ignoreCase = true)
          }
          ?.let { return it }
      }
      matchingProviderVoices.firstOrNull()?.let { return it }
      val knownProvider = providerConfigs.firstOrNull { it.id == providerId }
      if (knownProvider != null) {
        return VoiceProfile(
          id = prefId ?: "${providerId}_${modelName ?: "locked"}",
          name = "${knownProvider.name}: ${modelName ?: preset.name}",
          languageCode = preset.preferredLanguageCode?.ifBlank { null } ?: "bn-BD",
          providerId = providerId,
          remoteVoiceId = modelName ?: knownProvider.defaultModel.ifBlank { null },
          pitch = preset.pitch,
          rate = preset.rate,
          isBuiltIn = false,
        )
      }
    }
    return null
  }

  private fun buildFallbackNotice(
    outcome: RoutedSynthesisOutcome,
    fallbackDeviceVoice: VoiceProfile,
  ): String? {
    if (!outcome.usedFallback) return null
    val shortVoice = fallbackDeviceVoice.name.substringBefore(" •")
    val reason = outcome.fallbackReason?.take(72)?.takeIf { it.isNotBlank() }
    return if (reason != null) {
      "Fallback to $shortVoice (${fallbackDeviceVoice.languageCode}) • $reason"
    } else {
      "Fallback to $shortVoice (${fallbackDeviceVoice.languageCode})"
    }
  }

  private fun resolveVoice(segment: TextSegment): VoiceProfile {
    availableVoices.firstOrNull { it.id == segment.voiceProfileId }?.let { return it }
    val fallbackId =
      VoiceMapper.resolveVoiceForSegment(
        speakerLabel = segment.speakerLabel,
        text = segment.text,
        availableVoices = availableVoices,
      )
    return availableVoices.firstOrNull { it.id == fallbackId }
      ?: availableVoices.firstOrNull()
      ?: ModelDefaults.defaultEnglishVoice
  }

  private fun updateSegmentStatus(
    segmentId: String,
    status: SegmentStatus,
    errorMessage: String?,
    fallbackMessage: String? = null,
  ) {
    _segments.update { list ->
      list.map { seg ->
        if (seg.id == segmentId) {
          seg.copy(
            status = status,
            errorMessage = errorMessage,
            fallbackStatusMessage = fallbackMessage ?: seg.fallbackStatusMessage.takeIf { status == SegmentStatus.COMPLETED },
          )
        } else {
          seg
        }
      }
    }
  }

  private fun updateSegmentReady(
    segmentId: String,
    filePath: String,
    fallbackMessage: String? = null,
  ) {
    _segments.update { list ->
      list.map { seg ->
        if (seg.id == segmentId) {
          seg.copy(
            cachedAudioPath = filePath,
            status = SegmentStatus.READY,
            errorMessage = null,
            fallbackStatusMessage = fallbackMessage,
          )
        } else {
          seg
        }
      }
    }
  }

  private fun cancelActiveJobs() {
    prefetchJob?.cancel()
    prefetchJob = null
    queueJob?.cancel()
    queueJob = null
    audioPlayer.stop()
    ttsRouter.stopAll()
  }
}
