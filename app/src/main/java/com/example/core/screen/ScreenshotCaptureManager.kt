package com.example.core.screen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.core.storage.TempMediaCacheManager
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Coordinates authorized screenshot capture for Live Screen Selection:
 * - Captures from an active MediaProjection session without any silent/unconsented capture.
 * - Also accepts the OS-provided [VoiceInteractionSession.onHandleScreenshot] bitmap when invoked via system assistant.
 * - Preserves full-resolution frame cleanly in temp storage so "Edit images" can re-crop without quality loss.
 */
@Singleton
class ScreenshotCaptureManager @Inject constructor(
  private val mediaProjectionManager: MediaProjectionManager,
  private val screenShareSessionManager: ScreenShareSessionManager,
  private val tempMediaCacheManager: TempMediaCacheManager,
) {

  sealed interface CaptureOutcome {
    data class Success(
      val filePath: String,
      val metadata: ScreenCaptureMetadata,
    ) : CaptureOutcome

    data object ConsentRequired : CaptureOutcome

    data class BlockedOrFailed(val reason: String) : CaptureOutcome
  }

  data class PendingSelectionRequest(
    val snapped: SelectionGeometryResult,
    val overlayWidthPx: Int,
    val overlayHeightPx: Int,
    val fromVoiceSession: Boolean,
    val fromAssistActivity: Boolean = false,
  )

  @Volatile private var assistantScreenshotFilePath: String? = null
  @Volatile private var assistantScreenshotMetadata: ScreenCaptureMetadata? = null
  @Volatile private var pendingSelectionRequest: PendingSelectionRequest? = null

  fun setAssistantSessionScreenshot(bitmap: Bitmap): String? {
    if (bitmap.isRecycled || bitmap.width < 2 || bitmap.height < 2) return null
    return runCatching {
      val baos = ByteArrayOutputStream()
      bitmap.compress(Bitmap.CompressFormat.JPEG, 92, baos)
      val saved = tempMediaCacheManager.saveTempJpeg(baos.toByteArray(), prefix = "sel_assist_")
      assistantScreenshotFilePath = saved.absolutePath
      assistantScreenshotMetadata =
        ScreenCaptureMetadata(
          bitmapWidth = bitmap.width,
          bitmapHeight = bitmap.height,
          overlayWidthPx = bitmap.width,
          overlayHeightPx = bitmap.height,
        )
      saved.absolutePath
    }.getOrNull()
  }

  fun getAssistantSessionScreenshotPath(): String? =
    assistantScreenshotFilePath?.takeIf { File(it).exists() }

  fun clearAssistantSessionScreenshot() {
    val path = assistantScreenshotFilePath
    assistantScreenshotFilePath = null
    assistantScreenshotMetadata = null
    if (!path.isNullOrBlank()) {
      runCatching { tempMediaCacheManager.cleanupFile(File(path)) }
    }
  }

  fun hasActiveMediaProjection(): Boolean = mediaProjectionManager.hasActiveProjection()

  fun stagePendingSelection(
    snapped: SelectionGeometryResult,
    overlayWidthPx: Int,
    overlayHeightPx: Int,
    fromVoiceSession: Boolean,
    fromAssistActivity: Boolean = false,
  ) {
    pendingSelectionRequest =
      PendingSelectionRequest(
        snapped = snapped,
        overlayWidthPx = overlayWidthPx,
        overlayHeightPx = overlayHeightPx,
        fromVoiceSession = fromVoiceSession,
        fromAssistActivity = fromAssistActivity,
      )
  }

  fun consumePendingSelection(): PendingSelectionRequest? {
    val current = pendingSelectionRequest
    pendingSelectionRequest = null
    return current
  }

  fun clearPendingSelection() {
    pendingSelectionRequest = null
  }

  suspend fun captureAuthorizedScreenFrame(
    overlayWidthPx: Int = 0,
    overlayHeightPx: Int = 0,
  ): CaptureOutcome {
    if (overlayWidthPx > 16 && overlayHeightPx > 16) {
      mediaProjectionManager.updateOverlayMetrics(overlayWidthPx, overlayHeightPx)
    }

    if (mediaProjectionManager.hasActiveProjection()) {
      val result = mediaProjectionManager.captureFreshFrame()
      if (result.isSuccess) {
        val captured = result.getOrThrow()
        val saved = persistTempSourceFrame(captured.bitmap)
        captured.bitmap.recycle()
        return if (saved != null) {
          CaptureOutcome.Success(
            filePath = saved.absolutePath,
            metadata =
              captured.metadata.copy(
                overlayWidthPx =
                  overlayWidthPx.takeIf { it > 16 } ?: captured.metadata.overlayWidthPx,
                overlayHeightPx =
                  overlayHeightPx.takeIf { it > 16 } ?: captured.metadata.overlayHeightPx,
              ),
          )
        } else {
          CaptureOutcome.BlockedOrFailed("Unable to store temporary captured frame.")
        }
      } else {
        val err = result.exceptionOrNull()
        val existingFrame = screenShareSessionManager.getLatestFrame()
        if (existingFrame != null && File(existingFrame.filePath).exists()) {
          return buildOutcomeFromExistingFile(existingFrame.filePath, overlayWidthPx, overlayHeightPx)
        }
        val assistPath = getAssistantSessionScreenshotPath()
        if (assistPath != null) {
          return buildOutcomeFromExistingFile(assistPath, overlayWidthPx, overlayHeightPx)
        }
        return CaptureOutcome.BlockedOrFailed(
          err?.message ?: "Unable to capture screen frame."
        )
      }
    }

    // Fallback if user already authorized periodic ScreenShareSessionManager for this session
    val latestShareFrame = screenShareSessionManager.getLatestFrame()
    if (latestShareFrame != null && File(latestShareFrame.filePath).exists()) {
      return buildOutcomeFromExistingFile(latestShareFrame.filePath, overlayWidthPx, overlayHeightPx)
    }

    // Fallback to OS-delivered VoiceInteractionSession screenshot if available
    val assistPath = getAssistantSessionScreenshotPath()
    if (assistPath != null) {
      return buildOutcomeFromExistingFile(assistPath, overlayWidthPx, overlayHeightPx)
    }

    return CaptureOutcome.ConsentRequired
  }

  private suspend fun persistTempSourceFrame(bitmap: Bitmap): File? =
    withContext(Dispatchers.IO) {
      runCatching {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, baos)
        tempMediaCacheManager.saveTempJpeg(baos.toByteArray(), prefix = "sel_full_")
      }.getOrNull()
    }

  private suspend fun buildOutcomeFromExistingFile(
    filePath: String,
    overlayWidthPx: Int,
    overlayHeightPx: Int,
  ): CaptureOutcome =
    withContext(Dispatchers.IO) {
      val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(filePath, opts)
      if (opts.outWidth < 2 || opts.outHeight < 2) {
        return@withContext CaptureOutcome.BlockedOrFailed("Captured screen frame is invalid.")
      }
      CaptureOutcome.Success(
        filePath = filePath,
        metadata =
          ScreenCaptureMetadata(
            bitmapWidth = opts.outWidth,
            bitmapHeight = opts.outHeight,
            overlayWidthPx = overlayWidthPx.takeIf { it > 16 } ?: opts.outWidth,
            overlayHeightPx = overlayHeightPx.takeIf { it > 16 } ?: opts.outHeight,
          ),
      )
    }
}
