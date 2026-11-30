package com.example.core.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExportedNoteResult(
  val displayName: String,
  val relativeDisplayPath: String,
  val uri: Uri,
)

/**
 * Exports chat answers and research notes cleanly to `Download/MousomiAI/` via zero-permission
 * Scoped Storage (`MediaStore.Downloads`) on Android 10+ and app-private exports fallback on API < 29.
 */
object NoteDownloadExporter {
  const val DOWNLOAD_SUBFOLDER = "MousomiAI"

  suspend fun saveMarkdownNote(
    context: Context,
    title: String,
    markdownBody: String,
  ): Result<ExportedNoteResult> = withContext(Dispatchers.IO) {
    runCatching {
      val cleanBody = markdownBody.trim()
      require(cleanBody.isNotEmpty()) { "Note content is empty." }

      val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
      val slug =
        title
          .lowercase(Locale.US)
          .replace(Regex("[^a-z0-9]+"), "_")
          .trim('_')
          .take(28)
          .ifBlank { "note" }
      val fileName = "mousomi_${slug}_$stamp.md"
      val content =
        buildString {
          val heading = title.trim().ifBlank { "Mousomi AI Note" }
          appendLine("# $heading")
          appendLine()
          appendLine(cleanBody)
        }
      val bytes = content.toByteArray(Charsets.UTF_8)

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values =
          ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "text/markdown")
            put(
              MediaStore.Downloads.RELATIVE_PATH,
              "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOAD_SUBFOLDER",
            )
            put(MediaStore.Downloads.IS_PENDING, 1)
          }
        val uri = runCatching { resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) }.getOrNull()
        if (uri != null) {
          val wroteMediaStore =
            runCatching {
              resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
              } ?: error("Unable to open MediaStore stream.")
              values.clear()
              values.put(MediaStore.Downloads.IS_PENDING, 0)
              resolver.update(uri, values, null, null)
            }
          if (wroteMediaStore.isSuccess) {
            return@runCatching ExportedNoteResult(
              displayName = fileName,
              relativeDisplayPath = "Download/$DOWNLOAD_SUBFOLDER/$fileName",
              uri = uri,
            )
          } else {
            runCatching { resolver.delete(uri, null, null) }
          }
        }
      }

      val fallbackDir = File(context.filesDir, "exports").apply { mkdirs() }
      val target = File(fallbackDir, fileName)
      target.writeBytes(bytes)
      val uri =
        runCatching {
          FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        }.getOrElse { Uri.fromFile(target) }
      ExportedNoteResult(
        displayName = fileName,
        relativeDisplayPath = "exports/$fileName",
        uri = uri,
      )
    }
  }
}
