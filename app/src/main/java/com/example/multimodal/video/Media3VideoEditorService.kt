package com.example.multimodal.video

import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

enum class VideoAspectPreset(val label: String, val ratio: Float?) {
  ORIGINAL("Original", null),
  SHORTS_REELS_9_16("9:16 Shorts·Reels", 9f / 16f),
  SQUARE_1_1("1:1 Square", 1f),
}

data class VideoEditRequest(
  val sourceUriString: String,
  val startMs: Long = 0L,
  val endMs: Long = 0L,
  val aspectPreset: VideoAspectPreset = VideoAspectPreset.ORIGINAL,
  val overlayCaption: String = "",
  val removeAudio: Boolean = false,
)

data class VideoEditOutput(
  val filePath: String,
  val displayName: String,
  val gallerySavedPath: String?,
  val byteSize: Long,
  val durationMs: Long,
)

/**
 * On-device Media3 Transformer video editor supporting trimming, 9:16/1:1 aspect ratio cropping,
 * burned-in caption overlays, and clean Movies/MousomiAI + FileProvider exports.
 */
@Singleton
class Media3VideoEditorService @Inject constructor(
  @ApplicationContext private val context: Context,
) {

  companion object {
    const val MAX_OVERLAY_CAPTION_LENGTH = 90

    fun sanitizeTrimRange(
      startMs: Long,
      endMs: Long,
      durationMs: Long,
    ): Pair<Long, Long> {
      val safeDuration = durationMs.coerceAtLeast(0L)
      val clampedStart = startMs.coerceIn(0L, safeDuration)
      val clampedEnd =
        when {
          endMs <= 0L -> safeDuration
          safeDuration > 0L -> endMs.coerceIn(clampedStart, safeDuration)
          else -> endMs.coerceAtLeast(clampedStart)
        }
      return if (clampedEnd > clampedStart + 250L) {
        clampedStart to clampedEnd
      } else {
        0L to safeDuration
      }
    }
  }

  @OptIn(UnstableApi::class)
  suspend fun exportEditedVideo(
    request: VideoEditRequest,
    sourceDurationMs: Long = 0L,
    onProgress: (Int) -> Unit = {},
  ): Result<VideoEditOutput> {
    if (request.sourceUriString.isBlank()) {
      return Result.failure(IllegalArgumentException("Select a video clip first."))
    }

    val mediaDir = File(context.filesDir, "mousomi_generated_media").apply { mkdirs() }
    val displayName = "mousomi_clip_${System.currentTimeMillis()}.mp4"
    val outFile = File(mediaDir, displayName)
    if (outFile.exists()) outFile.delete()

    val (trimStartMs, trimEndMs) =
      sanitizeTrimRange(request.startMs, request.endMs, sourceDurationMs)

    val mediaItemBuilder =
      MediaItem.Builder()
        .setUri(Uri.parse(request.sourceUriString))
    if (trimEndMs > trimStartMs + 250L) {
      mediaItemBuilder.setClippingConfiguration(
        MediaItem.ClippingConfiguration.Builder()
          .setStartPositionMs(trimStartMs)
          .setEndPositionMs(trimEndMs)
          .build()
      )
    }
    val mediaItem = mediaItemBuilder.build()

    val videoEffects = mutableListOf<Effect>()
    request.aspectPreset.ratio?.let { targetRatio ->
      videoEffects +=
        Presentation.createForAspectRatio(
          targetRatio,
          Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
        )
    }

    val cleanCaption = request.overlayCaption.trim().take(MAX_OVERLAY_CAPTION_LENGTH)
    if (cleanCaption.isNotEmpty()) {
      val styled = SpannableString(cleanCaption).apply {
        setSpan(
          ForegroundColorSpan(Color.WHITE),
          0,
          length,
          Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        setSpan(
          AbsoluteSizeSpan(42, true),
          0,
          length,
          Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
      }
      val overlaySettings =
        StaticOverlaySettings.Builder()
          .setOverlayFrameAnchor(0f, -0.72f)
          .setAlphaScale(0.95f)
          .build()
      val textOverlay = TextOverlay.createStaticTextOverlay(styled, overlaySettings)
      videoEffects += OverlayEffect(listOf(textOverlay))
    }

    val editedItem =
      EditedMediaItem.Builder(mediaItem)
        .setRemoveAudio(request.removeAudio)
        .setEffects(Effects(emptyList(), videoEffects))
        .build()

    val exportOutcome =
      withContext(Dispatchers.Main) {
        suspendCancellableCoroutine<Result<Long>> { cont ->
          val handler = Handler(Looper.getMainLooper())
          val progressHolder = ProgressHolder()
          var pollingActive = true

          val transformer =
            Transformer.Builder(context)
              .setVideoMimeType(MimeTypes.VIDEO_H264)
              .setAudioMimeType(MimeTypes.AUDIO_AAC)
              .addListener(
                object : Transformer.Listener {
                  override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    pollingActive = false
                    onProgress(100)
                    if (cont.isActive) {
                      cont.resume(Result.success(exportResult.durationMs.coerceAtLeast(0L)))
                    }
                  }

                  override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                  ) {
                    pollingActive = false
                    if (cont.isActive) {
                      cont.resume(
                        Result.failure(
                          IllegalStateException(
                            exportException.message ?: "Media3 video export failed."
                          )
                        )
                      )
                    }
                  }
                }
              )
              .build()

          val pollRunnable = object : Runnable {
            override fun run() {
              if (!pollingActive || !cont.isActive) return
              val state = transformer.getProgress(progressHolder)
              if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                onProgress(progressHolder.progress.coerceIn(0, 99))
              }
              handler.postDelayed(this, 250L)
            }
          }

          cont.invokeOnCancellation {
            pollingActive = false
            handler.removeCallbacks(pollRunnable)
            runCatching { transformer.cancel() }
          }

          try {
            transformer.start(editedItem, outFile.absolutePath)
            handler.postDelayed(pollRunnable, 250L)
          } catch (t: Throwable) {
            pollingActive = false
            handler.removeCallbacks(pollRunnable)
            if (cont.isActive) {
              cont.resume(Result.failure(t))
            }
          }
        }
      }

    val exportedDurationMs = exportOutcome.getOrElse { err ->
      runCatching { outFile.delete() }
      return Result.failure(err)
    }

    if (!outFile.exists() || outFile.length() <= 0L) {
      return Result.failure(IllegalStateException("Edited MP4 output file was empty."))
    }

    val galleryPath = saveVideoToMoviesGallery(outFile, displayName)
    return Result.success(
      VideoEditOutput(
        filePath = outFile.absolutePath,
        displayName = displayName,
        gallerySavedPath = galleryPath,
        byteSize = outFile.length(),
        durationMs =
          if (exportedDurationMs > 0L) exportedDurationMs
          else (trimEndMs - trimStartMs).coerceAtLeast(sourceDurationMs),
      )
    )
  }

  private suspend fun saveVideoToMoviesGallery(
    sourceFile: File,
    displayName: String,
  ): String? =
    withContext(Dispatchers.IO) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching {
          val resolver = context.contentResolver
          val values =
            ContentValues().apply {
              put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
              put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
              put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/MousomiAI")
              put(MediaStore.Video.Media.IS_PENDING, 1)
            }
          val itemUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@runCatching null
          resolver.openOutputStream(itemUri)?.use { out ->
            sourceFile.inputStream().use { input -> input.copyTo(out) }
          }
          values.clear()
          values.put(MediaStore.Video.Media.IS_PENDING, 0)
          resolver.update(itemUri, values, null, null)
          "Movies/MousomiAI/$displayName"
        }.getOrNull()
      } else {
        runCatching {
          val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "MousomiAI").apply { mkdirs() }
          val dest = File(dir, displayName)
          sourceFile.copyTo(dest, overwrite = true)
          dest.absolutePath
        }.getOrNull()
      }
    }
}
