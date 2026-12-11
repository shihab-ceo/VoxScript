package com.example.services.audio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class SavedExportResult(
  val displayName: String,
  val locationLabel: String,
  val shareUri: Uri,
  val mimeType: String,
  val sizeBytes: Long,
)

/**
 * Zero-permission MediaStore / FileProvider saver for exporting synthesized audio files
 * directly to Android's Downloads/VoxScript folder (API 29+) or app-scoped exports + Share/SAF
 * on older devices without requesting WRITE_EXTERNAL_STORAGE.
 */
class AudioDownloadManager(
  context: Context,
) {
  private val appContext = context.applicationContext

  suspend fun saveToPublicDownloads(
    sourceFile: File,
    baseFileName: String,
    mimeType: String,
  ): Result<SavedExportResult> =
    withContext(Dispatchers.IO) {
      runCatching {
        val ext =
          when {
            mimeType.contains("mpeg") || sourceFile.extension.equals("mp3", ignoreCase = true) -> "mp3"
            mimeType.contains("ogg") -> "ogg"
            else -> "wav"
          }
        val cleanBase =
          baseFileName
            .replace(Regex("[^A-Za-z0-9_\\-]+"), "_")
            .trim('_')
            .ifBlank { "voxscript_audio" }
        val finalName = "$cleanBase.$ext"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val values =
            ContentValues().apply {
              put(MediaStore.Downloads.DISPLAY_NAME, finalName)
              put(MediaStore.Downloads.MIME_TYPE, mimeType)
              put(
                MediaStore.Downloads.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOWNLOADS}/VoxScript",
              )
              put(MediaStore.Downloads.IS_PENDING, 1)
            }
          val resolver = appContext.contentResolver
          val uri =
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
              ?: error("Unable to create entry in Downloads/VoxScript")

          try {
            resolver.openOutputStream(uri)?.use { out ->
              sourceFile.inputStream().use { input ->
                input.copyTo(out)
              }
            } ?: error("Unable to open MediaStore output stream")

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)

            SavedExportResult(
              displayName = finalName,
              locationLabel = "Downloads/VoxScript/$finalName",
              shareUri = uri,
              mimeType = mimeType,
              sizeBytes = sourceFile.length(),
            )
          } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
          }
        } else {
          val exportDir = File(appContext.filesDir, "exports").apply { mkdirs() }
          val targetFile = File(exportDir, finalName)
          sourceFile.copyTo(targetFile, overwrite = true)
          val uri =
            FileProvider.getUriForFile(
              appContext,
              "${appContext.packageName}.fileprovider",
              targetFile,
            )
          SavedExportResult(
            displayName = finalName,
            locationLabel = "Saved ($finalName) — tap Share to save externally",
            shareUri = uri,
            mimeType = mimeType,
            sizeBytes = targetFile.length(),
          )
        }
      }
    }

  fun buildShareIntent(saved: SavedExportResult): Intent {
    val shareIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = saved.mimeType
        putExtra(Intent.EXTRA_STREAM, saved.shareUri)
        putExtra(Intent.EXTRA_SUBJECT, saved.displayName)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    return Intent.createChooser(shareIntent, "Share ${saved.displayName}").apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }
}
