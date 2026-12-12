package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.models.ApiProviderConfig
import com.example.models.VoicePreset
import com.example.models.VoiceProfile
import com.example.services.audio.CacheStats
import com.example.services.tts.ProviderTestResult
import com.example.ui.components.ApiProviderEditorDialog
import com.example.ui.components.studioBackdrop
import com.example.ui.components.studioGlassCard

/**
 * API & Voice Sources Manager screen.
 * Allows inspecting & previewing built-in free device/neural TTS voices,
 * adding/editing/toggling/reordering/testing custom HTTP/OpenAI/Piper/Kokoro TTS APIs,
 * mapping any discovered voice to Character Presets or the active script segment,
 * and inspecting/clearing the local audio cache.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ApiSourcesScreen(
  viewModel: ApiSourcesViewModel,
  onNavigateBack: () -> Unit,
  onAssignVoiceToActiveSegment: (VoiceProfile) -> Unit = {},
  onOpenHelpManual: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val builtInVoices by viewModel.builtInVoices.collectAsStateWithLifecycle()
  val customVoicesByProvider by viewModel.customVoicesByProvider.collectAsStateWithLifecycle()
  val presets by viewModel.presets.collectAsStateWithLifecycle()
  val builtInTestResult by viewModel.builtInTestResult.collectAsStateWithLifecycle()
  val isTestingBuiltIn by viewModel.isTestingBuiltIn.collectAsStateWithLifecycle()
  val testingVoiceId by viewModel.testingVoiceId.collectAsStateWithLifecycle()
  val providerConfigs by viewModel.providerConfigs.collectAsStateWithLifecycle()
  val customTestResults by viewModel.customTestResults.collectAsStateWithLifecycle()
  val testingProviderIds by viewModel.testingProviderIds.collectAsStateWithLifecycle()
  val cacheStats by viewModel.cacheStats.collectAsStateWithLifecycle()
  val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  var showAddEditDialog by remember { mutableStateOf(false) }
  var editingConfig by remember { mutableStateOf<ApiProviderConfig?>(null) }
  var inspectedVoice by remember { mutableStateOf<VoiceProfile?>(null) }
  var localSnackMessage by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(statusMessage) {
    statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.consumeStatusMessage()
    }
  }

  LaunchedEffect(localSnackMessage) {
    localSnackMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      localSnackMessage = null
    }
  }

  Scaffold(
    modifier = modifier
      .fillMaxSize()
      .studioBackdrop(),
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.api_sources_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.testTag("back_to_editor_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
        actions = {
          IconButton(
            onClick = onOpenHelpManual,
            modifier = Modifier.testTag("api_open_help_manual_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
              contentDescription = stringResource(R.string.action_help_manual),
            )
          }
          TextButton(
            onClick = {
              editingConfig = null
              showAddEditDialog = true
            },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("add_api_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.action_add_api))
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
          ),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier
          .widthIn(max = 720.dp)
          .fillMaxSize()
          .testTag("api_sources_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Quick Guide Card for Neural & Custom Voice Setup
        item(key = "voice_setup_guide_card") {
          VoiceSetupGuideCard(
            mappedPresetCount = presets.count { !it.preferredVoiceProfileId.isNullOrBlank() },
            totalPresetCount = presets.size,
            onQuickAddApi = {
              editingConfig = null
              showAddEditDialog = true
            },
          )
        }

        // Section A: Built-In Free Device TTS
        item(key = "builtin_tts_card") {
          BuiltInDeviceTtsCard(
            voices = builtInVoices,
            testResult = builtInTestResult,
            isTesting = isTestingBuiltIn,
            onTestClick = viewModel::testBuiltInDeviceTts,
            onSelectVoice = { inspectedVoice = it },
          )
        }

        // Section B Header: Custom HTTP / TTS APIs
        item(key = "custom_apis_header") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.CloudQueue,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = stringResource(R.string.custom_apis_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Text(
              text = "${providerConfigs.size} source(s)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        if (providerConfigs.isEmpty()) {
          item(key = "custom_apis_empty") {
            EmptyCustomApisCard(
              onAddClick = {
                editingConfig = null
                showAddEditDialog = true
              },
            )
          }
        } else {
          itemsIndexed(
            items = providerConfigs,
            key = { _, cfg -> cfg.id },
          ) { index, config ->
            CustomApiProviderCard(
              config = config,
              voices = customVoicesByProvider[config.id].orEmpty(),
              canMoveUp = index > 0,
              canMoveDown = index < providerConfigs.lastIndex,
              isTesting = config.id in testingProviderIds,
              testResult = customTestResults[config.id],
              onToggleEnabled = { enabled ->
                viewModel.toggleProviderEnabled(config.id, enabled)
              },
              onMoveUp = { viewModel.moveProviderUp(config.id) },
              onMoveDown = { viewModel.moveProviderDown(config.id) },
              onTestClick = { viewModel.testCustomProvider(config) },
              onEditClick = {
                editingConfig = config
                showAddEditDialog = true
              },
              onDeleteClick = { viewModel.deleteProvider(config.id) },
              onSelectVoice = { inspectedVoice = it },
            )
          }
        }

        // Section C: Local Audio Cache Inspection & Clear
        item(key = "local_cache_card") {
          LocalCacheCard(
            cacheStats = cacheStats,
            onRefreshClick = viewModel::refreshCacheStats,
            onClearCacheClick = viewModel::clearLocalCache,
          )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
      }
    }
  }

  if (showAddEditDialog) {
    ApiProviderEditorDialog(
      initialConfig = editingConfig,
      onSave = { saved ->
        viewModel.saveProvider(saved)
        showAddEditDialog = false
        editingConfig = null
      },
      onDismiss = {
        showAddEditDialog = false
        editingConfig = null
      },
    )
  }

  inspectedVoice?.let { voice ->
    VoiceActionsDialog(
      voice = voice,
      presets = presets,
      isTestingVoice = testingVoiceId == voice.id,
      onPreviewVoice = { viewModel.testSingleVoice(voice) },
      onAssignToPreset = { presetId -> viewModel.assignVoiceToPreset(voice, presetId) },
      onUseOnActiveSegment = {
        onAssignVoiceToActiveSegment(voice)
        val shortName = voice.name.substringBefore(" •")
        localSnackMessage = "Applied '$shortName' to active segment"
        inspectedVoice = null
      },
      onDismiss = { inspectedVoice = null },
    )
  }
}

@Composable
private fun VoiceSetupGuideCard(
  mappedPresetCount: Int,
  totalPresetCount: Int,
  onQuickAddApi: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth().testTag("voice_setup_guide_card"),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.voice_setup_guide_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        ) {
          Text(
            text = "$mappedPresetCount/$totalPresetCount mapped",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
      Text(
        text = stringResource(R.string.voice_setup_guide_body),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedButton(
        onClick = onQuickAddApi,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("guide_add_api_button"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_add_api))
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuiltInDeviceTtsCard(
  voices: List<VoiceProfile>,
  testResult: ProviderTestResult?,
  isTesting: Boolean,
  onTestClick: () -> Unit,
  onSelectVoice: (VoiceProfile) -> Unit,
) {
  var showAllVoices by remember { mutableStateOf(false) }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .studioGlassCard(shape = RoundedCornerShape(18.dp))
      .testTag("builtin_tts_card"),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.RecordVoiceOver,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column {
            Text(
              text = stringResource(R.string.builtin_tts_section_title),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = stringResource(R.string.builtin_tts_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "${voices.size} system voice(s) detected",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        OutlinedButton(
          onClick = onTestClick,
          enabled = !isTesting,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("test_builtin_tts_button"),
        ) {
          if (isTesting) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          } else {
            Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_test_device_tts))
        }
      }

      testResult?.let { res ->
        TestResultBanner(result = res)
      }

      Text(
        text = stringResource(R.string.voice_chip_tap_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      val displayedVoices = if (showAllVoices) voices else voices.take(8)
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        displayedVoices.forEach { voice ->
          SelectableVoiceChip(
            voice = voice,
            testTag = "builtin_voice_chip_${voice.id}",
            onClick = { onSelectVoice(voice) },
          )
        }
      }

      if (voices.size > 8) {
        TextButton(
          onClick = { showAllVoices = !showAllVoices },
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Text(if (showAllVoices) "Show fewer voices" else "Show all ${voices.size} voices")
        }
      }
    }
  }
}

@Composable
private fun SelectableVoiceChip(
  voice: VoiceProfile,
  testTag: String,
  onClick: () -> Unit,
) {
  val isHq =
    !voice.isBuiltIn ||
      voice.name.contains("HQ", ignoreCase = true) ||
      voice.name.contains("Neural", ignoreCase = true)
  Surface(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clickable(onClick = onClick)
      .testTag(testTag),
    shape = RoundedCornerShape(10.dp),
    color =
      if (isHq) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
      } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
      },
    border =
      BorderStroke(
        1.dp,
        if (isHq) {
          MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
        } else {
          MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
        },
      ),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.GraphicEq,
        contentDescription = null,
        tint =
          if (isHq) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(14.dp),
      )
      Text(
        text = "${voice.name} (${voice.languageCode})",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (isHq) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun EmptyCustomApisCard(onAddClick: () -> Unit) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = stringResource(R.string.custom_apis_empty_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = stringResource(R.string.custom_apis_empty_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Button(
        onClick = onAddClick,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("empty_add_api_button"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.action_add_api))
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomApiProviderCard(
  config: ApiProviderConfig,
  voices: List<VoiceProfile>,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  isTesting: Boolean,
  testResult: ProviderTestResult?,
  onToggleEnabled: (Boolean) -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onTestClick: () -> Unit,
  onEditClick: () -> Unit,
  onDeleteClick: () -> Unit,
  onSelectVoice: (VoiceProfile) -> Unit,
) {
  var showAllCustomVoices by remember { mutableStateOf(false) }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("provider_card_${config.id}"),
    shape = RoundedCornerShape(16.dp),
    border =
      BorderStroke(
        1.dp,
        if (config.enabled) {
          MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
        } else {
          MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        },
      ),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
          ) {
            Text(
              text = "#${config.priority}",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = config.name,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${config.baseUrl}${config.endpointPath}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Switch(
          checked = config.enabled,
          onCheckedChange = onToggleEnabled,
          modifier = Modifier.testTag("toggle_provider_${config.id}"),
        )
      }

      val modelSummary = config.defaultModel.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
      val langSummary = config.defaultLanguageCode.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
      Text(
        text =
          "${config.requestTemplateType.name}$modelSummary$langSummary • ${config.timeoutMs}ms • " +
            if (config.apiKey.isBlank()) "No API Key" else "Auth Key Set",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      testResult?.let { res ->
        TestResultBanner(result = res)
      }

      if (voices.isNotEmpty()) {
        Text(
          text = "Available voices (${voices.size}) — tap to preview or assign",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Medium,
        )
        val displayed = if (showAllCustomVoices) voices else voices.take(6)
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          displayed.forEach { voice ->
            SelectableVoiceChip(
              voice = voice,
              testTag = "custom_voice_chip_${voice.id}",
              onClick = { onSelectVoice(voice) },
            )
          }
        }
        if (voices.size > 6) {
          TextButton(
            onClick = { showAllCustomVoices = !showAllCustomVoices },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Text(if (showAllCustomVoices) "Show fewer voices" else "Show all ${voices.size} voices")
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onMoveUp,
            enabled = canMoveUp,
            modifier = Modifier.testTag("move_up_${config.id}"),
          ) {
            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Increase priority")
          }
          IconButton(
            onClick = onMoveDown,
            enabled = canMoveDown,
            modifier = Modifier.testTag("move_down_${config.id}"),
          ) {
            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Decrease priority")
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          TextButton(
            onClick = onTestClick,
            enabled = !isTesting,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("test_provider_${config.id}"),
          ) {
            if (isTesting) {
              CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
              Spacer(modifier = Modifier.width(6.dp))
            }
            Text(stringResource(R.string.action_test))
          }
          IconButton(
            onClick = onEditClick,
            modifier = Modifier.testTag("edit_provider_${config.id}"),
          ) {
            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.action_edit))
          }
          IconButton(
            onClick = onDeleteClick,
            modifier = Modifier.testTag("delete_provider_${config.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = stringResource(R.string.action_delete),
              tint = MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceActionsDialog(
  voice: VoiceProfile,
  presets: List<VoicePreset>,
  isTestingVoice: Boolean,
  onPreviewVoice: () -> Unit,
  onAssignToPreset: (String) -> Unit,
  onUseOnActiveSegment: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = voice.name.substringBefore(" •"),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text =
            if (voice.isBuiltIn) {
              stringResource(R.string.voice_dialog_provider_builtin)
            } else {
              stringResource(R.string.voice_dialog_provider_custom)
            },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = "Language: ${voice.languageCode}",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = "Details: ${voice.name}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            voice.remoteVoiceId?.takeIf { it.isNotBlank() }?.let { remoteId ->
              Text(
                text = "Model / Voice ID: $remoteId",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        Button(
          onClick = onPreviewVoice,
          enabled = !isTestingVoice,
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("preview_voice_button"),
        ) {
          if (isTestingVoice) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.action_testing_voice))
          } else {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.action_test_voice))
          }
        }

        OutlinedButton(
          onClick = onUseOnActiveSegment,
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("use_voice_active_segment_button"),
        ) {
          Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(17.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_use_on_active_segment))
        }

        HorizontalDivider()

        Text(
          text = stringResource(R.string.action_assign_to_preset),
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )

        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          presets.forEach { preset ->
            val isMappedToThisVoice = preset.preferredVoiceProfileId == voice.id
            FilterChip(
              selected = isMappedToThisVoice,
              onClick = { onAssignToPreset(preset.id) },
              leadingIcon =
                if (isMappedToThisVoice) {
                  {
                    Icon(
                      imageVector = Icons.Rounded.Check,
                      contentDescription = null,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                } else {
                  null
                },
              label = { Text(preset.name, maxLines = 1) },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("assign_voice_preset_${preset.id}"),
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Text("Done")
      }
    },
  )
}

@Composable
private fun TestResultBanner(result: ProviderTestResult) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(10.dp),
    color =
      if (result.success) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
      } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
      },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = if (result.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
        contentDescription = null,
        tint =
          if (result.success) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.error
          },
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = result.message,
        style = MaterialTheme.typography.bodySmall,
        color =
          if (result.success) {
            MaterialTheme.colorScheme.onPrimaryContainer
          } else {
            MaterialTheme.colorScheme.error
          },
      )
    }
  }
}

@Composable
private fun LocalCacheCard(
  cacheStats: CacheStats,
  onRefreshClick: () -> Unit,
  onClearCacheClick: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("local_cache_card"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Storage,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = stringResource(R.string.cache_section_title),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
      }

      Text(
        text = "${cacheStats.fileCount} cached audio file(s) • ${cacheStats.formattedSize} used",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onRefreshClick,
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_refresh_cache))
        }
        Button(
          onClick = onClearCacheClick,
          enabled = cacheStats.fileCount > 0,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.error,
              contentColor = MaterialTheme.colorScheme.onError,
            ),
          modifier = Modifier
            .weight(1f)
            .minimumInteractiveComponentSize()
            .testTag("clear_cache_button"),
        ) {
          Icon(Icons.Rounded.FolderDelete, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_clear_cache))
        }
      }
    }
  }
}
