package com.example

import android.app.Application
import com.example.services.audio.AndroidMediaPlayerAdapter
import com.example.services.audio.AudioDownloadManager
import com.example.services.audio.CacheManager
import com.example.services.audio.RealAudioStitcherExporter
import com.example.services.audio.SequentialPlaybackController
import com.example.services.tts.BuiltInDeviceTtsProvider
import com.example.services.tts.DataStoreProviderConfigRepository
import com.example.services.tts.DataStoreVoicePresetRepository
import com.example.services.tts.DataStoreWorkspaceAutoSaveRepository
import com.example.services.tts.ProviderConfigRepository
import com.example.services.tts.TtsRouter
import com.example.services.tts.VoicePresetRepository
import com.example.services.tts.WorkspaceAutoSaveRepository

/**
 * Lightweight application container retaining shared TTS, cache, audio playback,
 * export/download, voice preset, and workspace persistence instances across configuration changes.
 */
class VoxScriptApplication : Application() {
  lateinit var builtInTtsProvider: BuiltInDeviceTtsProvider
    private set

  lateinit var ttsRouter: TtsRouter
    private set

  lateinit var cacheManager: CacheManager
    private set

  lateinit var playbackController: SequentialPlaybackController
    private set

  lateinit var providerConfigRepository: ProviderConfigRepository
    private set

  lateinit var audioDownloadManager: AudioDownloadManager
    private set

  lateinit var voicePresetRepository: VoicePresetRepository
    private set

  lateinit var workspaceAutoSaveRepository: WorkspaceAutoSaveRepository
    private set

  override fun onCreate() {
    super.onCreate()
    builtInTtsProvider = BuiltInDeviceTtsProvider(this)
    ttsRouter = TtsRouter(builtInProvider = builtInTtsProvider)
    cacheManager = CacheManager(cacheDir)
    playbackController =
      SequentialPlaybackController(
        ttsRouter = ttsRouter,
        cacheManager = cacheManager,
        audioPlayer = AndroidMediaPlayerAdapter(),
        exportHook = RealAudioStitcherExporter(),
      )
    providerConfigRepository = DataStoreProviderConfigRepository(this)
    audioDownloadManager = AudioDownloadManager(this)
    voicePresetRepository = DataStoreVoicePresetRepository(this)
    workspaceAutoSaveRepository = DataStoreWorkspaceAutoSaveRepository(this)
  }

  override fun onTerminate() {
    super.onTerminate()
    playbackController.dispose()
  }
}
