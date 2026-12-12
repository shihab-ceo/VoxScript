package com.example.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RecordVoiceOver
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.models.TextSegment
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.services.audio.AudioDownloadManager
import com.example.ui.components.CharacterPresetConfigDialog
import com.example.ui.components.SaveCustomPresetDialog
import com.example.ui.components.ScriptInputPanel
import com.example.ui.components.SegmentCard
import com.example.ui.components.StickyPlayerBar
import com.example.ui.components.VoicePickerDialog
import com.example.ui.components.VoicePresetBar
import com.example.ui.components.studioBackdrop
import com.example.ui.components.studioGlassCard
import com.example.utils.ModelDefaults

/**
 * Main Multi-Voice Studio Editor & Low-Resource Player screen.
 * Isolates state subscriptions into sub-composables so script typing, rotary dial scrubbing,
 * preset switching, and playback progress do not trigger unnecessary tree-wide recompositions.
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
  var showSavePresetDialog by remember { mutableStateOf(false) }
  var configuringPreset by remember { mutableStateOf<VoicePreset?>(null) }

  val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
  val segments by viewModel.segments.collectAsStateWithLifecycle()
  val selectedSegmentId by viewModel.selectedSegmentId.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val shareLabel = stringResource(R.string.action_share)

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

  Scaffold(
    modifier = modifier
      .fillMaxSize()
      .studioBackdrop(),
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
    bottomBar = {
      StickyPlayerSlot(
        viewModel = viewModel,
        onOpenApiManager = onOpenApiManager,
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

      if (isWideLayout) {
        Row(
          modifier = Modifier
            .widthIn(max = 1120.dp)
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          Column(
            modifier = Modifier
              .weight(0.42f)
              .fillMaxHeight()
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            ScriptInputSlot(viewModel = viewModel)
            VoicePresetSlot(
              viewModel = viewModel,
              onConfigurePreset = { configuringPreset = it },
              onOpenSaveDialog = { showSavePresetDialog = true },
            )
          }
          Box(
            modifier = Modifier
              .weight(0.58f)
              .fillMaxHeight(),
          ) {
            SegmentListSlot(
              viewModel = viewModel,
              availableVoices = availableVoices,
              includeScriptInputHeader = false,
              includePresetBarHeader = false,
              onConfigurePreset = { configuringPreset = it },
              onOpenSavePresetDialog = { showSavePresetDialog = true },
              onOpenVoicePicker = { segment -> voicePickerTargetSegment = segment },
            )
          }
        }
      } else {
        SegmentListSlot(
          viewModel = viewModel,
          availableVoices = availableVoices,
          includeScriptInputHeader = true,
          includePresetBarHeader = true,
          onConfigurePreset = { configuringPreset = it },
          onOpenSavePresetDialog = { showSavePresetDialog = true },
          onOpenVoicePicker = { segment -> voicePickerTargetSegment = segment },
          modifier = Modifier.widthIn(max = 620.dp),
        )
      }
    }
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
        ?: availableVoices.firstOrNull()
        ?: ModelDefaults.defaultEnglishVoice
    val previewPitch = activeSegment?.pitchOverride ?: voice.pitch
    val previewRate = activeSegment?.rateOverride ?: voice.rate
    val previewPauseMs = activeSegment?.pauseAfterMs ?: TextSegment.DEFAULT_PAUSE_MS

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
      onTestDedicatedApi = viewModel::testDedicatedPresetApi,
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
private fun ScriptInputSlot(
  viewModel: EditorViewModel,
  modifier: Modifier = Modifier,
) {
  val rawText by viewModel.rawScriptText.collectAsStateWithLifecycle()
  val parseMode by viewModel.parseMode.collectAsStateWithLifecycle()
  val isParsing by viewModel.isParsing.collectAsStateWithLifecycle()

  ScriptInputPanel(
    rawText = rawText,
    parseMode = parseMode,
    isParsing = isParsing,
    onTextChange = viewModel::onScriptTextChanged,
    onParseModeChange = viewModel::onParseModeSelected,
    onParseClick = viewModel::parseText,
    onLoadSampleClick = viewModel::loadSampleScript,
    onClearClick = viewModel::clearScript,
    modifier = modifier,
  )
}

@Composable
private fun VoicePresetSlot(
  viewModel: EditorViewModel,
  onConfigurePreset: (VoicePreset) -> Unit,
  onOpenSaveDialog: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val presets by viewModel.allPresets.collectAsStateWithLifecycle()
  val selectedPresetId by viewModel.selectedPresetId.collectAsStateWithLifecycle()
  val segments by viewModel.segments.collectAsStateWithLifecycle()
  val selectedSegmentId by viewModel.selectedSegmentId.collectAsStateWithLifecycle()

  val targetSeg =
    segments.firstOrNull { it.id == selectedSegmentId } ?: segments.firstOrNull()
  val targetLabel =
    targetSeg?.let { seg ->
      val speaker = seg.speakerLabel.ifBlank { "Segment ${seg.index + 1}" }
      stringResource(R.string.voice_presets_target_format, "#${seg.index + 1} $speaker")
    }

  VoicePresetBar(
    presets = presets,
    selectedPresetId = selectedPresetId,
    targetSegmentLabel = targetLabel,
    canSavePreset = targetSeg != null,
    onSelectPreset = viewModel::applyPresetToSelectedSegment,
    onConfigurePreset = onConfigurePreset,
    onOpenSavePresetDialog = onOpenSaveDialog,
    onDeleteCustomPreset = viewModel::deleteCustomPreset,
    modifier = modifier,
  )
}

@Composable
private fun SegmentListSlot(
  viewModel: EditorViewModel,
  availableVoices: List<VoiceProfile>,
  includeScriptInputHeader: Boolean,
  includePresetBarHeader: Boolean,
  onConfigurePreset: (VoicePreset) -> Unit,
  onOpenSavePresetDialog: () -> Unit,
  onOpenVoicePicker: (TextSegment) -> Unit,
  modifier: Modifier = Modifier,
) {
  val segments by viewModel.segments.collectAsStateWithLifecycle()
  val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
  val selectedSegmentId by viewModel.selectedSegmentId.collectAsStateWithLifecycle()
  val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()

  val voiceLookup =
    remember(availableVoices) {
      availableVoices.associateBy { it.id }
    }
  val fallbackVoice =
    remember(availableVoices) {
      availableVoices.firstOrNull() ?: ModelDefaults.defaultEnglishVoice
    }

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("segments_lazy_column"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (includeScriptInputHeader) {
      item(key = "script_input_header", contentType = "input_panel") {
        ScriptInputSlot(viewModel = viewModel)
      }
    }

    if (includePresetBarHeader) {
      item(key = "voice_preset_bar_header", contentType = "preset_bar") {
        VoicePresetSlot(
          viewModel = viewModel,
          onConfigurePreset = onConfigurePreset,
          onOpenSaveDialog = onOpenSavePresetDialog,
        )
      }
    }

    item(key = "segments_section_title", contentType = "section_header") {
      Text(
        text = stringResource(R.string.segments_header, segments.size),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 4.dp),
      )
    }

    if (segments.isEmpty()) {
      item(key = "empty_segments_state", contentType = "empty_state") {
        EmptySegmentsStateCard()
      }
    } else {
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
          onOpenVoicePicker = { onOpenVoicePicker(segment) },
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

@Composable
private fun StickyPlayerSlot(
  viewModel: EditorViewModel,
  onOpenApiManager: () -> Unit,
) {
  val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
  val cacheStats by viewModel.cacheStats.collectAsStateWithLifecycle()
  val segments by viewModel.segments.collectAsStateWithLifecycle()
  val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()

  StickyPlayerBar(
    playbackState = playbackState,
    cacheStats = cacheStats,
    hasSegments = segments.isNotEmpty(),
    isExporting = isExporting,
    onTogglePlayPause = viewModel::togglePlayPause,
    onStop = viewModel::stopPlayback,
    onSkipPrevious = viewModel::skipPrevious,
    onSkipNext = viewModel::skipNext,
    onExportFullScript = viewModel::exportFullScript,
    onOpenApiManager = onOpenApiManager,
  )
}

@Composable
private fun EmptySegmentsStateCard() {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .studioGlassCard(shape = RoundedCornerShape(18.dp))
      .testTag("empty_segments_card"),
  ) {
    Column(
      modifier = Modifier.padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.RecordVoiceOver,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(36.dp),
      )
      Text(
        text = stringResource(R.string.empty_segments_title),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = stringResource(R.string.empty_segments_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(2.dp))
    }
  }
}
