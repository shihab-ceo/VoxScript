package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.models.TextSegment
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.services.audio.AudioDownloadManager
import com.example.ui.components.CharacterPresetConfigDialog
import com.example.ui.components.SaveCustomPresetDialog
import com.example.ui.components.SegmentCard
import com.example.ui.components.Step1ScriptCard
import com.example.ui.components.Step2CharacterModelCard
import com.example.ui.components.Step3RenderPreviewCard
import com.example.ui.components.VoicePickerDialog
import com.example.ui.components.studioBackdrop
import com.example.ui.components.studioGlassCard
import com.example.utils.ModelDefaults
import kotlinx.coroutines.launch

/**
 * Clean, step-by-step dark audio studio workspace for VoxScript Studio:
 * Step 1: Text & Bangla Script Input
 * Step 2: Character Preset, Model & Language (`bn`) + Expandable Fine-Tuning
 * Step 3: Render CTA -> Embedded Play/Pause/Scrub Preview Player -> Modify / Re-render -> Download
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiVoiceEditorScreen(
  viewModel: EditorViewModel,
  audioDownloadManager: AudioDownloadManager? = null,
  onOpenApiManager: () -> Unit,
  onOpenHelpManual: () -> Unit = {},
  snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
  modifier: Modifier = Modifier,
) {
  var voicePickerTargetSegment by remember { mutableStateOf<TextSegment?>(null) }
  var showStep2VoicePicker by remember { mutableStateOf(false) }
  var showSavePresetDialog by remember { mutableStateOf(false) }
  var configuringPreset by remember { mutableStateOf<VoicePreset?>(null) }
  var showTimeline by rememberSaveable { mutableStateOf(false) }

  val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
  val configuredProviders by viewModel.configuredProviders.collectAsStateWithLifecycle()
  val presets by viewModel.allPresets.collectAsStateWithLifecycle()
  val activePreset by viewModel.activePreset.collectAsStateWithLifecycle()
  val rawText by viewModel.rawScriptText.collectAsStateWithLifecycle()
  val detectedTagCount by viewModel.detectedTagCount.collectAsStateWithLifecycle()
  val segments by viewModel.segments.collectAsStateWithLifecycle()
  val selectedSegmentId by viewModel.selectedSegmentId.collectAsStateWithLifecycle()
  val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
  val previewState by viewModel.previewState.collectAsStateWithLifecycle()
  val isModifiedSinceRender by viewModel.isModifiedSinceRender.collectAsStateWithLifecycle()
  val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val shareLabel = stringResource(R.string.action_share)
  val listState = rememberLazyListState()
  val scriptFocusRequester = remember { FocusRequester() }
  val coroutineScope = rememberCoroutineScope()

  LaunchedEffect(viewModel) {
    viewModel.exportEvents.collect { event ->
      when (event) {
        is ExportUiEvent.Success -> {
          val saved = event.saved
          val res =
            snackbarHostState.showSnackbar(
              message = event.message,
              actionLabel = if (saved != null && audioDownloadManager != null) shareLabel else null,
              duration = SnackbarDuration.Long,
            )
          if (res == SnackbarResult.ActionPerformed && saved != null && audioDownloadManager != null) {
            runCatching {
              context.startActivity(audioDownloadManager.buildShareIntent(saved))
            }
          }
        }
        is ExportUiEvent.Error -> {
          snackbarHostState.showSnackbar(
            message = event.message,
            duration = SnackbarDuration.Short,
          )
        }
      }
    }
  }

  val onModifyAndFocus: () -> Unit = {
    coroutineScope.launch {
      runCatching { listState.animateScrollToItem(0) }
      runCatching { scriptFocusRequester.requestFocus() }
    }
  }

  Scaffold(
    modifier = modifier
      .fillMaxSize()
      .studioBackdrop(),
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = {
      SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier.navigationBarsPadding(),
      )
    },
    topBar = {
      TopAppBar(
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            ) {
              Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(6.dp).size(18.dp),
              )
            }
            Text(
              text = stringResource(R.string.editor_title),
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
          }
        },
        actions = {
          IconButton(
            onClick = onOpenHelpManual,
            modifier = Modifier.testTag("open_help_manual_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
              contentDescription = stringResource(R.string.action_help_manual),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(
            onClick = onOpenApiManager,
            modifier = Modifier.testTag("top_api_manager_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Tune,
              contentDescription = stringResource(R.string.api_sources_action),
              tint = MaterialTheme.colorScheme.tertiary,
            )
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
          ),
      )
    },
  ) { innerPadding ->
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      val isWideLayout = maxWidth >= 720.dp
      val showMultiVoiceToggle = detectedTagCount > 0 || segments.size > 1

      if (isWideLayout) {
        Row(
          modifier = Modifier
            .widthIn(max = 1120.dp)
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          Column(
            modifier = Modifier
              .weight(0.52f)
              .fillMaxHeight()
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Step1ScriptCard(
              rawText = rawText,
              detectedTagCount = detectedTagCount,
              focusRequester = scriptFocusRequester,
              onTextChange = viewModel::onScriptTextChanged,
              onLoadSampleClick = viewModel::loadSampleScript,
              onClearClick = viewModel::clearScript,
            )
            Step2CharacterModelCard(
              presets = presets,
              activePreset = activePreset,
              availableVoices = availableVoices,
              configuredProviders = configuredProviders,
              canSaveCustomPreset = true,
              onSelectCharacter = viewModel::selectStudioCharacter,
              onConfigureCharacter = { configuringPreset = it },
              onOpenVoicePicker = { showStep2VoicePicker = true },
              onOpenSavePresetDialog = { showSavePresetDialog = true },
              onDeleteCustomPreset = viewModel::deleteCustomPreset,
              onLanguageChange = viewModel::updateActiveCharacterLanguage,
              onModelChange = viewModel::updateActiveCharacterModel,
              onTuningChange = { pitch, rate, pauseMs, stability, similarity, style, boost ->
                viewModel.updateActiveStudioTuning(
                  pitch = pitch,
                  rate = rate,
                  pauseMs = pauseMs,
                  stability = stability,
                  similarityBoost = similarity,
                  style = style,
                  useSpeakerBoost = boost,
                )
              },
            )
          }

          LazyColumn(
            modifier = Modifier
              .weight(0.48f)
              .fillMaxHeight()
              .testTag("studio_output_column"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
          ) {
            item(key = "step_3_render_preview") {
              Step3RenderPreviewCard(
                previewState = previewState,
                canRender = rawText.isNotBlank(),
                isModifiedSinceRender = isModifiedSinceRender,
                isExporting = isExporting,
                onRenderClick = viewModel::renderStudioAudio,
                onTogglePlayPause = viewModel::togglePreviewPlayPause,
                onSeekTo = viewModel::seekPreview,
                onModifyClick = onModifyAndFocus,
                onDownloadClick = viewModel::downloadRenderedPreview,
                onOpenApiManager = onOpenApiManager,
                onOpenCharacterConfig = { configuringPreset = activePreset },
              )
            }

            if (showMultiVoiceToggle) {
              item(key = "timeline_toggle_header") {
                MultiVoiceTimelineToggleCard(
                  segmentCount = segments.size,
                  expanded = showTimeline,
                  onToggle = {
                    if (!showTimeline && rawText.isNotBlank()) {
                      viewModel.parseText()
                    }
                    showTimeline = !showTimeline
                  },
                )
              }
            }

            if (showMultiVoiceToggle && showTimeline) {
              itemsIndexed(
                items = segments,
                key = { _, seg -> seg.id },
              ) { index, segment ->
                val voiceLookup = remember(availableVoices) { availableVoices.associateBy { it.id } }
                val fallbackVoice = availableVoices.firstOrNull() ?: ModelDefaults.defaultBengaliVoice
                val assignedVoice = voiceLookup[segment.voiceProfileId] ?: fallbackVoice
                SegmentCard(
                  segment = segment,
                  assignedVoice = assignedVoice,
                  isCurrentSegment =
                    playbackState.hasActiveSession && playbackState.currentSegmentIndex == index,
                  isSelectedSegment =
                    segment.id == selectedSegmentId || (selectedSegmentId == null && index == 0),
                  isExporting = isExporting,
                  canMergeNext = index < segments.lastIndex,
                  onSelectSegment = { viewModel.selectSegment(segment.id) },
                  onPlayClick = { viewModel.playFromSegment(index) },
                  onDownloadClick = { viewModel.downloadSegment(segment.id) },
                  onTextCommit = { newText -> viewModel.updateSegmentText(segment.id, newText) },
                  onOpenVoicePicker = { voicePickerTargetSegment = segment },
                  onPitchChange = { newPitch -> viewModel.updateSegmentPitch(segment.id, newPitch) },
                  onRateChange = { newRate -> viewModel.updateSegmentRate(segment.id, newRate) },
                  onPauseChange = { newPause -> viewModel.updateSegmentPause(segment.id, newPause) },
                  onSplitClick = { viewModel.splitSegment(index) },
                  onMergeNextClick = { viewModel.mergeSegmentWithNext(index) },
                  onDeleteClick = { viewModel.removeSegment(index) },
                )
              }
            }
          }
        }
      } else {
        val voiceLookup = remember(availableVoices) { availableVoices.associateBy { it.id } }
        val fallbackVoice =
          remember(availableVoices) {
            availableVoices.firstOrNull() ?: ModelDefaults.defaultBengaliVoice
          }

        LazyColumn(
          state = listState,
          modifier = Modifier
            .widthIn(max = 620.dp)
            .fillMaxSize()
            .navigationBarsPadding()
            .testTag("studio_flow_list"),
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          item(key = "step_1_script") {
            Step1ScriptCard(
              rawText = rawText,
              detectedTagCount = detectedTagCount,
              focusRequester = scriptFocusRequester,
              onTextChange = viewModel::onScriptTextChanged,
              onLoadSampleClick = viewModel::loadSampleScript,
              onClearClick = viewModel::clearScript,
            )
          }

          item(key = "step_2_character_model") {
            Step2CharacterModelCard(
              presets = presets,
              activePreset = activePreset,
              availableVoices = availableVoices,
              configuredProviders = configuredProviders,
              canSaveCustomPreset = true,
              onSelectCharacter = viewModel::selectStudioCharacter,
              onConfigureCharacter = { configuringPreset = it },
              onOpenVoicePicker = { showStep2VoicePicker = true },
              onOpenSavePresetDialog = { showSavePresetDialog = true },
              onDeleteCustomPreset = viewModel::deleteCustomPreset,
              onLanguageChange = viewModel::updateActiveCharacterLanguage,
              onModelChange = viewModel::updateActiveCharacterModel,
              onTuningChange = { pitch, rate, pauseMs, stability, similarity, style, boost ->
                viewModel.updateActiveStudioTuning(
                  pitch = pitch,
                  rate = rate,
                  pauseMs = pauseMs,
                  stability = stability,
                  similarityBoost = similarity,
                  style = style,
                  useSpeakerBoost = boost,
                )
              },
            )
          }

          item(key = "step_3_render_preview") {
            Step3RenderPreviewCard(
              previewState = previewState,
              canRender = rawText.isNotBlank(),
              isModifiedSinceRender = isModifiedSinceRender,
              isExporting = isExporting,
              onRenderClick = viewModel::renderStudioAudio,
              onTogglePlayPause = viewModel::togglePreviewPlayPause,
              onSeekTo = viewModel::seekPreview,
              onModifyClick = onModifyAndFocus,
              onDownloadClick = viewModel::downloadRenderedPreview,
              onOpenApiManager = onOpenApiManager,
              onOpenCharacterConfig = { configuringPreset = activePreset },
            )
          }

          if (showMultiVoiceToggle) {
            item(key = "timeline_toggle_header") {
              MultiVoiceTimelineToggleCard(
                segmentCount = segments.size,
                expanded = showTimeline,
                onToggle = {
                  if (!showTimeline && rawText.isNotBlank()) {
                    viewModel.parseText()
                  }
                  showTimeline = !showTimeline
                },
              )
            }
          }

          if (showMultiVoiceToggle && showTimeline) {
            itemsIndexed(
              items = segments,
              key = { _, seg -> seg.id },
              contentType = { _, _ -> "segment_card" },
            ) { index, segment ->
              val assignedVoice = voiceLookup[segment.voiceProfileId] ?: fallbackVoice
              val isCurrent =
                playbackState.hasActiveSession && playbackState.currentSegmentIndex == index
              val isSelected =
                segment.id == selectedSegmentId || (selectedSegmentId == null && index == 0)

              SegmentCard(
                segment = segment,
                assignedVoice = assignedVoice,
                isCurrentSegment = isCurrent,
                isSelectedSegment = isSelected,
                isExporting = isExporting,
                canMergeNext = index < segments.lastIndex,
                onSelectSegment = { viewModel.selectSegment(segment.id) },
                onPlayClick = { viewModel.playFromSegment(index) },
                onDownloadClick = { viewModel.downloadSegment(segment.id) },
                onTextCommit = { newText -> viewModel.updateSegmentText(segment.id, newText) },
                onOpenVoicePicker = { voicePickerTargetSegment = segment },
                onPitchChange = { newPitch -> viewModel.updateSegmentPitch(segment.id, newPitch) },
                onRateChange = { newRate -> viewModel.updateSegmentRate(segment.id, newRate) },
                onPauseChange = { newPause -> viewModel.updateSegmentPause(segment.id, newPause) },
                onSplitClick = { viewModel.splitSegment(index) },
                onMergeNextClick = { viewModel.mergeSegmentWithNext(index) },
                onDeleteClick = { viewModel.removeSegment(index) },
              )
            }
          }

          item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
          }
        }
      }
    }
  }

  if (showStep2VoicePicker) {
    val currentVoiceId =
      activePreset.preferredVoiceProfileId
        ?: availableVoices.firstOrNull()?.id
        ?: ModelDefaults.defaultBengaliVoice.id
    VoicePickerDialog(
      voices = availableVoices,
      selectedVoiceId = currentVoiceId,
      onSelectVoice = { selected ->
        viewModel.updateActiveCharacterVoice(selected)
        showStep2VoicePicker = false
      },
      onDismiss = { showStep2VoicePicker = false },
    )
  }

  voicePickerTargetSegment?.let { target ->
    VoicePickerDialog(
      voices = availableVoices,
      selectedVoiceId = target.voiceProfileId,
      onSelectVoice = { selected ->
        viewModel.updateSegmentVoice(target.id, selected.id)
        voicePickerTargetSegment = null
      },
      onDismiss = { voicePickerTargetSegment = null },
    )
  }

  if (showSavePresetDialog) {
    val activeSegment =
      segments.firstOrNull { it.id == selectedSegmentId } ?: segments.firstOrNull()
    val voice =
      activeSegment?.let { seg -> availableVoices.firstOrNull { it.id == seg.voiceProfileId } }
        ?: availableVoices.firstOrNull { it.id == activePreset.preferredVoiceProfileId }
        ?: availableVoices.firstOrNull()
        ?: ModelDefaults.defaultBengaliVoice
    val previewPitch = activePreset.pitch
    val previewRate = activePreset.rate
    val previewPauseMs = activePreset.pauseMs ?: TextSegment.DEFAULT_PAUSE_MS

    SaveCustomPresetDialog(
      previewPitch = previewPitch,
      previewRate = previewRate,
      previewPauseMs = previewPauseMs,
      previewVoiceName = voice.name,
      onConfirmSave = { name ->
        viewModel.saveCustomPreset(name)
        showSavePresetDialog = false
      },
      onDismiss = { showSavePresetDialog = false },
    )
  }

  configuringPreset?.let { presetToEdit ->
    CharacterPresetConfigDialog(
      preset = presetToEdit,
      availableVoices = availableVoices,
      configuredProviders = configuredProviders,
      onTestDedicatedApi = viewModel::testDedicatedPresetApi,
      onPreviewPreset = viewModel::previewPresetConfiguration,
      onSavePreset = { updatedPreset ->
        viewModel.savePresetConfiguration(
          updatedPreset = updatedPreset,
          applyToActiveSegment = viewModel.selectedPresetId.value == updatedPreset.id,
        )
        configuringPreset = null
      },
      onResetBuiltIn =
        if (presetToEdit.isBuiltIn) {
          {
            viewModel.resetBuiltInPreset(presetToEdit.id)
            configuringPreset = null
          }
        } else {
          null
        },
      onDismiss = { configuringPreset = null },
    )
  }
}

@Composable
private fun MultiVoiceTimelineToggleCard(
  segmentCount: Int,
  expanded: Boolean,
  onToggle: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .studioGlassCard(shape = RoundedCornerShape(16.dp))
      .minimumInteractiveComponentSize()
      .clickable(onClick = onToggle)
      .testTag("toggle_multi_voice_timeline"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = stringResource(R.string.timeline_expand_title, segmentCount),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Icon(
        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
