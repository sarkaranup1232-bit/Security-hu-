package com.example.multimodal.video

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.example.core.storage.TempMediaCacheManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class ExtractedAudioOutput(
  val filePath: String,
  val displayName: String,
  val musicFolderPath: String?,
  val durationMs: Long,
  val byteSize: Long,
  val usedTranscodeFallback: Boolean,
)

/**
 * Extracts standalone .m4a audio tracks from video files using fast native MediaExtractor +
 * MediaMuxer first, seamlessly falling back to Media3 Transformer AAC transcoding when the source
 * container uses non-MP4 audio codecs (e.g. Opus/Vorbis).
 */
@Singleton
class AudioExtractorService @Inject constructor(
  @ApplicationContext private val context: Context,
  private val tempMediaCacheManager: TempMediaCacheManager,
) {

  companion object {
    private const val EXTRACTOR_BUFFER_BYTES = 256 * 1024
  }

  suspend fun extractAudioTrack(
    sourceUriString: String,
    startMs: Long = 0L,
    endMs: Long = 0L,
    sourceDurationMs: Long = 0L,
  ): Result<ExtractedAudioOutput> {
    if (sourceUriString.isBlank()) {
      return Result.failure(IllegalArgumentException("Select a video clip first."))
    }

    val mediaDir = File(context.filesDir, "mousomi_generated_media").apply { mkdirs() }
    val displayName = "mousomi_audio_${System.currentTimeMillis()}.m4a"
    val outFile = File(mediaDir, displayName)
    if (outFile.exists()) outFile.delete()

    val (trimStartMs, trimEndMs) =
      Media3VideoEditorService.sanitizeTrimRange(startMs, endMs, sourceDurationMs)

    val nativeMuxResult =
      extractViaMediaExtractor(
        sourceUriString = sourceUriString,
        outFile = outFile,
        trimStartMs = trimStartMs,
        trimEndMs = trimEndMs,
      )

    if (nativeMuxResult.isSuccess && outFile.exists() && outFile.length() > 0L) {
      val durationMs = nativeMuxResult.getOrDefault(0L)
      val musicPath = saveAudioToMusicFolder(outFile, displayName)
      return Result.success(
        ExtractedAudioOutput(
          filePath = outFile.absolutePath,
          displayName = displayName,
          musicFolderPath = musicPath,
          durationMs = durationMs.coerceAtLeast((trimEndMs - trimStartMs).coerceAtLeast(0L)),
          byteSize = outFile.length(),
          usedTranscodeFallback = false,
        )
      )
    }

    // Native container codec wasn't MP4-muxable (e.g., WebM Opus/MKV); transcode cleanly via Media3.
    runCatching { outFile.delete() }
    val transcodeRes =
      extractAudioViaMedia3Transformer(
        sourceUriString = sourceUriString,
        outFile = outFile,
        trimStartMs = trimStartMs,
        trimEndMs = trimEndMs,
      )

    val transcodedDurationMs = transcodeRes.getOrElse { err ->
      runCatching { outFile.delete() }
      return Result.failure(err)
    }

    if (!outFile.exists() || outFile.length() <= 0L) {
      return Result.failure(IllegalStateException("Extracted audio output file is empty."))
    }

    val musicPath = saveAudioToMusicFolder(outFile, displayName)
    return Result.success(
      ExtractedAudioOutput(
        filePath = outFile.absolutePath,
        displayName = displayName,
        musicFolderPath = musicPath,
        durationMs = transcodedDurationMs.coerceAtLeast((trimEndMs - trimStartMs).coerceAtLeast(0L)),
        byteSize = outFile.length(),
        usedTranscodeFallback = true,
      )
    )
  }

  private suspend fun extractViaMediaExtractor(
    sourceUriString: String,
    outFile: File,
    trimStartMs: Long,
    trimEndMs: Long,
  ): Result<Long> =
    withContext(Dispatchers.IO) {
      var tempFile: File? = null
      val extractor = MediaExtractor()
      var muxer: MediaMuxer? = null
      try {
        val copied =
          tempMediaCacheManager
            .copyUriToTempFile(
              uriString = sourceUriString,
              extensionHint = "mp4",
              maxAllowedBytes = VideoProcessor.MAX_VIDEO_BYTES,
            )
            .getOrThrow()
        tempFile = copied.file

        extractor.setDataSource(copied.file.absolutePath)
        var audioTrackIndex = -1
        var audioFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
          val format = extractor.getTrackFormat(i)
          val mime = format.getString(MediaFormat.KEY_MIME)
          if (mime?.startsWith("audio/") == true) {
            audioTrackIndex = i
            audioFormat = format
            break
          }
        }
        val selectedFormat = audioFormat
          ?: return@withContext Result.failure(
            IllegalStateException("Selected video does not contain an audio track.")
          )

        val mime = selectedFormat.getString(MediaFormat.KEY_MIME).orEmpty()
        if (!mime.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true) &&
          !mime.contains("mp4a", ignoreCase = true)
        ) {
          return@withContext Result.failure(
            IllegalStateException("Audio codec $mime requires transcoding to M4A.")
          )
        }

        extractor.selectTrack(audioTrackIndex)
        val startUs = trimStartMs.coerceAtLeast(0L) * 1000L
        val endUs = if (trimEndMs > trimStartMs) trimEndMs * 1000L else Long.MAX_VALUE
        if (startUs > 0L) {
          extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        }

        val maxInputSize =
          if (selectedFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            selectedFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(64 * 1024, 1024 * 1024)
          } else {
            EXTRACTOR_BUFFER_BYTES
          }
        val buffer = ByteBuffer.allocate(maxInputSize)
        val bufferInfo = MediaCodec.BufferInfo()

        muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val muxTrackIndex = muxer.addTrack(selectedFormat)
        muxer.start()

        var firstPtsUs: Long? = null
        var lastPtsUs = 0L

        while (true) {
          coroutineContext.ensureActive()
          val sampleSize = extractor.readSampleData(buffer, 0)
          if (sampleSize < 0) break

          val sampleTimeUs = extractor.sampleTime
          if (sampleTimeUs < 0L) break
          if (sampleTimeUs > endUs) break

          if (firstPtsUs == null) {
            firstPtsUs = sampleTimeUs
          }
          val normalizedPtsUs = (sampleTimeUs - firstPtsUs).coerceAtLeast(0L)
          lastPtsUs = maxOf(lastPtsUs, normalizedPtsUs)

          bufferInfo.offset = 0
          bufferInfo.size = sampleSize
          bufferInfo.presentationTimeUs = normalizedPtsUs
          bufferInfo.flags =
            if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
              MediaCodec.BUFFER_FLAG_KEY_FRAME
            } else {
              0
            }

          muxer.writeSampleData(muxTrackIndex, buffer, bufferInfo)
          extractor.advance()
        }

        runCatching { muxer.stop() }
        Result.success((lastPtsUs / 1000L).coerceAtLeast(0L))
      } catch (t: Throwable) {
        Result.failure(t)
      } finally {
        runCatching { muxer?.release() }
        runCatching { extractor.release() }
        tempMediaCacheManager.cleanupFile(tempFile)
      }
    }

  @OptIn(UnstableApi::class)
  private suspend fun extractAudioViaMedia3Transformer(
    sourceUriString: String,
    outFile: File,
    trimStartMs: Long,
    trimEndMs: Long,
  ): Result<Long> {
    val mediaItemBuilder = MediaItem.Builder().setUri(Uri.parse(sourceUriString))
    if (trimEndMs > trimStartMs + 250L) {
      mediaItemBuilder.setClippingConfiguration(
        MediaItem.ClippingConfiguration.Builder()
          .setStartPositionMs(trimStartMs)
          .setEndPositionMs(trimEndMs)
          .build()
      )
    }
    val editedItem =
      EditedMediaItem.Builder(mediaItemBuilder.build())
        .setRemoveVideo(true)
        .build()

    return withContext(Dispatchers.Main) {
      suspendCancellableCoroutine { cont ->
        val transformer =
          Transformer.Builder(context)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(
              object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                  if (cont.isActive) {
                    cont.resume(Result.success(exportResult.durationMs.coerceAtLeast(0L)))
                  }
                }

                override fun onError(
                  composition: Composition,
                  exportResult: ExportResult,
                  exportException: ExportException,
                ) {
                  if (cont.isActive) {
                    cont.resume(
                      Result.failure(
                        IllegalStateException(
                          exportException.message ?: "Media3 audio extraction failed."
                        )
                      )
                    )
                  }
                }
              }
            )
            .build()

        cont.invokeOnCancellation {
          runCatching { transformer.cancel() }
        }

        try {
          transformer.start(editedItem, outFile.absolutePath)
        } catch (t: Throwable) {
          if (cont.isActive) {
            cont.resume(Result.failure(t))
          }
        }
      }
    }
  }

  private suspend fun saveAudioToMusicFolder(
    sourceFile: File,
    displayName: String,
  ): String? =
    withContext(Dispatchers.IO) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching {
          val resolver = context.contentResolver
          val values =
            ContentValues().apply {
              put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
              put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
              put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/MousomiAI")
              put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
          val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@runCatching null
          resolver.openOutputStream(itemUri)?.use { out ->
            sourceFile.inputStream().use { input -> input.copyTo(out) }
          }
          values.clear()
          values.put(MediaStore.Audio.Media.IS_PENDING, 0)
          resolver.update(itemUri, values, null, null)
          "Music/MousomiAI/$displayName"
        }.getOrNull()
      } else {
        runCatching {
          val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "MousomiAI").apply { mkdirs() }
          val dest = File(dir, displayName)
          sourceFile.copyTo(dest, overwrite = true)
          dest.absolutePath
        }.getOrNull()
      }
    }
}
