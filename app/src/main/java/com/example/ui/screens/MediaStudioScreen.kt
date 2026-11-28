package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.core.device.SocialPlatform
import com.example.multimodal.video.VideoAspectPreset
import com.example.ui.components.geminiBackgroundGlow
import com.example.ui.model.MousomiUiState
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalMousomiColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.viewmodel.MousomiViewModel
import java.io.File

private enum class StudioPreviewTarget(val label: String) {
  SOURCE("Source Clip"),
  EXPORTED_VIDEO("Edited Clip"),
  EXTRACTED_AUDIO("Extracted M4A"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MediaStudioScreen(
  uiState: MousomiUiState,
  viewModel: MousomiViewModel,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  val colors = LocalMousomiColors.current
  val studio = uiState.mediaStudioState
  var previewTarget by remember { mutableStateOf(StudioPreviewTarget.SOURCE) }

  val videoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        previewTarget = StudioPreviewTarget.SOURCE
        viewModel.onMediaStudioSelectVideo(uri.toString())
      }
    }

  val activePreviewUri: Uri? =
    remember(
      previewTarget,
      studio.sourceUriString,
      studio.exportedVideoPath,
      studio.extractedAudioPath,
    ) {
      when (previewTarget) {
        StudioPreviewTarget.EXPORTED_VIDEO ->
          studio.exportedVideoPath?.takeIf { File(it).exists() }?.let { Uri.fromFile(File(it)) }
            ?: studio.sourceUriString?.let { Uri.parse(it) }
        StudioPreviewTarget.EXTRACTED_AUDIO ->
          studio.extractedAudioPath?.takeIf { File(it).exists() }?.let { Uri.fromFile(File(it)) }
            ?: studio.sourceUriString?.let { Uri.parse(it) }
        StudioPreviewTarget.SOURCE ->
          studio.sourceUriString?.let { Uri.parse(it) }
      }
    }

  Box(modifier = Modifier.fillMaxSize().geminiBackgroundGlow()) {
    Scaffold(
      containerColor = Color.Transparent,
      contentWindowInsets = WindowInsets.navigationBars,
      topBar = {
        TopAppBar(
          modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
          colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
          navigationIcon = {
            IconButton(
              onClick = onBack,
              modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("media_studio_back_button"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
          },
          title = {
            Column {
              Text(
                text = "Media & Video Studio",
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "Media3 Trim · Audio Extractor · Synced .LRC Lyrics",
                style = MaterialTheme.typography.labelSmall,
                color = NeonCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          actions = {
            IconButton(
              onClick = {
                videoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
              },
              modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("media_studio_pick_video_button"),
            ) {
              Icon(Icons.Outlined.VideoLibrary, contentDescription = "Pick video from gallery")
            }
          },
        )
      },
    ) { innerPadding ->
      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .widthIn(max = 720.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Source Selector Card
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
              Text(
                text =
                  if (studio.sourceUriString != null) studio.sourceDisplayName.ifBlank { "Video Selected" }
                  else "Select a Video to Edit",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text =
                  if (studio.sourceDurationMs > 0L) {
                    "${formatStudioMs(studio.sourceDurationMs)} • ${studio.sourceWidth}x${studio.sourceHeight}"
                  } else {
                    "Uses zero-permission Android Photo Picker (MP4, MOV, WEBM)"
                  },
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedText,
              )
            }
            OutlinedButton(
              onClick = {
                videoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
              },
              modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("media_studio_select_source_button"),
            ) {
              Icon(Icons.Outlined.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text(if (studio.sourceUriString != null) "Change" else "Pick Video")
            }
          }
        }

        // Player Preview Stage
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = Color(0xFF0A1020),
          border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(listOf(NeonCyan.copy(alpha = 0.55f), NeonPurple.copy(alpha = 0.55f))),
          ),
          modifier = Modifier.fillMaxWidth().testTag("media_studio_preview_stage"),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (studio.exportedVideoPath != null || studio.extractedAudioPath != null) {
              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                FilterChip(
                  selected = previewTarget == StudioPreviewTarget.SOURCE,
                  onClick = { previewTarget = StudioPreviewTarget.SOURCE },
                  label = { Text(StudioPreviewTarget.SOURCE.label) },
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                )
                if (studio.exportedVideoPath != null) {
                  FilterChip(
                    selected = previewTarget == StudioPreviewTarget.EXPORTED_VIDEO,
                    onClick = { previewTarget = StudioPreviewTarget.EXPORTED_VIDEO },
                    label = { Text(StudioPreviewTarget.EXPORTED_VIDEO.label) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                  )
                }
                if (studio.extractedAudioPath != null) {
                  FilterChip(
                    selected = previewTarget == StudioPreviewTarget.EXTRACTED_AUDIO,
                    onClick = { previewTarget = StudioPreviewTarget.EXTRACTED_AUDIO },
                    label = { Text(StudioPreviewTarget.EXTRACTED_AUDIO.label) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                  )
                }
              }
            }

            if (activePreviewUri != null) {
              Media3PreviewPlayer(
                uri = activePreviewUri,
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black),
              )
            } else {
              Box(
                modifier = Modifier.fillMaxWidth().height(170.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = "Pick a video to trim clips, extract .m4a audio, or generate synced .lrc lyrics",
                  style = MaterialTheme.typography.bodyMedium,
                  color = colors.mutedText,
                  modifier = Modifier.padding(horizontal = 16.dp),
                )
              }
            }

            if (studio.isBusy) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  CircularProgressIndicator(modifier = Modifier.size(18.dp), color = NeonCyan, strokeWidth = 2.dp)
                  Text(
                    text = studio.statusMessage ?: "Processing media…",
                    style = MaterialTheme.typography.labelLarge,
                    color = NeonCyan,
                  )
                }
                if (studio.exportProgressPercent > 0) {
                  LinearProgressIndicator(
                    progress = { (studio.exportProgressPercent.coerceIn(0, 100)) / 100f },
                    color = NeonCyan,
                    modifier = Modifier.fillMaxWidth(),
                  )
                }
              }
            } else if (!studio.statusMessage.isNullOrBlank()) {
              Text(
                text = studio.statusMessage,
                style = MaterialTheme.typography.labelMedium,
                color = NeonGreen,
              )
            }
          }
        }

        studio.errorMessage?.let { err ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth().testTag("media_studio_error_banner"),
          ) {
            Text(
              text = err,
              color = MaterialTheme.colorScheme.onErrorContainer,
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        // Trim, Crop & Export Controls
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
              text = "Trim, Aspect Ratio & Overlay Caption",
              fontFamily = DisplayFontFamily,
              fontWeight = FontWeight.Medium,
              style = MaterialTheme.typography.titleMedium,
            )

            val maxDuration = studio.sourceDurationMs.coerceAtLeast(1_000L).toFloat()
            val startFloat = studio.trimStartMs.coerceIn(0L, studio.sourceDurationMs.coerceAtLeast(1_000L)).toFloat()
            val endFloat =
              if (studio.trimEndMs > 0L) {
                studio.trimEndMs.coerceIn(studio.trimStartMs, studio.sourceDurationMs.coerceAtLeast(1_000L)).toFloat()
              } else maxDuration

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "Start: ${formatStudioMs(startFloat.toLong())}",
                style = MaterialTheme.typography.labelMedium,
                color = NeonCyan,
              )
              Text(
                text = "End: ${formatStudioMs(endFloat.toLong())}",
                style = MaterialTheme.typography.labelMedium,
                color = NeonCyan,
              )
            }

            RangeSlider(
              value = startFloat..endFloat.coerceAtLeast(startFloat),
              onValueChange = { range ->
                viewModel.onMediaStudioUpdateTrim(range.start.toLong(), range.endInclusive.toLong())
              },
              valueRange = 0f..maxDuration,
              enabled = studio.sourceUriString != null && studio.sourceDurationMs > 500L && !studio.isBusy,
              modifier = Modifier.fillMaxWidth().testTag("media_studio_trim_slider"),
            )

            Text("Aspect Ratio Preset", style = MaterialTheme.typography.labelLarge)
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              VideoAspectPreset.entries.forEach { preset ->
                FilterChip(
                  selected = studio.aspectPreset == preset,
                  onClick = { viewModel.onMediaStudioUpdateAspectPreset(preset) },
                  label = { Text(preset.label) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ElectricBlue.copy(alpha = 0.25f),
                    selectedLabelColor = NeonCyan,
                  ),
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("media_studio_aspect_${preset.name}"),
                )
              }
            }

            OutlinedTextField(
              value = studio.overlayCaption,
              onValueChange = viewModel::onMediaStudioUpdateOverlayCaption,
              label = { Text("Burn-in Video Caption (optional)") },
              placeholder = { Text("e.g., Late Night Vibe ✨") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("media_studio_caption_input"),
            )

            Button(
              onClick = {
                viewModel.onMediaStudioExportVideo {
                  previewTarget = StudioPreviewTarget.EXPORTED_VIDEO
                }
              },
              enabled = studio.sourceUriString != null && !studio.isBusy,
              colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("media_studio_export_video_button"),
            ) {
              Icon(Icons.Outlined.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text("Export Edited MP4 Clip")
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = {
                  viewModel.onMediaStudioExtractAudio {
                    previewTarget = StudioPreviewTarget.EXTRACTED_AUDIO
                  }
                },
                enabled = studio.sourceUriString != null && !studio.isBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("media_studio_extract_audio_button"),
              ) {
                Icon(Icons.Outlined.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Extract .M4A")
              }
              OutlinedButton(
                onClick = viewModel::onMediaStudioExtractLyrics,
                enabled = studio.sourceUriString != null && !studio.isBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("media_studio_extract_lyrics_button"),
              ) {
                Icon(Icons.Outlined.Lyrics, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Extract .LRC")
              }
            }
          }
        }

        // Exported Video & Audio Outputs + Confirmation-Gated Social Share
        if (studio.exportedVideoPath != null || studio.extractedAudioPath != null) {
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text(
                text = "Exports & Confirmation-Gated Sharing",
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.titleMedium,
              )

              studio.exportedVideoDisplayPath?.let { path ->
                Text(
                  text = "Video saved: $path",
                  style = MaterialTheme.typography.bodySmall,
                  color = NeonGreen,
                )
              }
              studio.extractedAudioDisplayPath?.let { path ->
                Text(
                  text = "Audio saved: $path",
                  style = MaterialTheme.typography.bodySmall,
                  color = NeonCyan,
                )
              }

              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                val activeShareVideoPath = studio.exportedVideoPath
                if (activeShareVideoPath != null) {
                  OutlinedButton(
                    onClick = {
                      viewModel.onMediaStudioPrepareSocialShare(
                        platform = SocialPlatform.YOUTUBE,
                        filePath = activeShareVideoPath,
                        captionDraft = studio.socialCaptionDraft.ifBlank { studio.overlayCaption },
                      )
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("media_studio_share_youtube_button"),
                  ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("YouTube Shorts")
                  }
                  OutlinedButton(
                    onClick = {
                      viewModel.onMediaStudioPrepareSocialShare(
                        platform = SocialPlatform.INSTAGRAM,
                        filePath = activeShareVideoPath,
                        captionDraft = studio.socialCaptionDraft.ifBlank { studio.overlayCaption },
                      )
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("media_studio_share_instagram_button"),
                  ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Instagram Reels")
                  }
                }
                studio.extractedAudioPath?.let { audioPath ->
                  OutlinedButton(
                    onClick = { viewModel.onMediaStudioShareAudio(context, audioPath) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("media_studio_share_audio_button"),
                  ) {
                    Icon(Icons.Outlined.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share .M4A")
                  }
                }
              }
            }
          }
        }

        // Lyrics & Caption Card
        if (studio.lyricsLrcText.isNotBlank() || studio.lyricsPlainText.isNotBlank()) {
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth().testTag("media_studio_lyrics_card"),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Extracted Lyrics & Captions",
                  fontFamily = DisplayFontFamily,
                  fontWeight = FontWeight.Medium,
                  style = MaterialTheme.typography.titleMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  FilterChip(
                    selected = studio.showLrcTimestamps,
                    onClick = { viewModel.onMediaStudioToggleLrcMode(true) },
                    label = { Text(".LRC") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("media_studio_mode_lrc"),
                  )
                  FilterChip(
                    selected = !studio.showLrcTimestamps,
                    onClick = { viewModel.onMediaStudioToggleLrcMode(false) },
                    label = { Text(".TXT") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("media_studio_mode_txt"),
                  )
                }
              }

              val displayedLyrics =
                if (studio.showLrcTimestamps) studio.lyricsLrcText else studio.lyricsPlainText

              Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0A1020),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = displayedLyrics,
                  fontFamily = if (studio.showLrcTimestamps) FontFamily.Monospace else FontFamily.Default,
                  style = MaterialTheme.typography.bodySmall,
                  color = Color.White,
                  modifier = Modifier.padding(12.dp),
                )
              }

              if (studio.socialCaptionDraft.isNotBlank()) {
                Text(
                  text = "Reels/Shorts Caption Draft:\n${studio.socialCaptionDraft}",
                  style = MaterialTheme.typography.bodySmall,
                  color = NeonCyan,
                )
              }

              if (studio.lyricsDisclosure.isNotBlank()) {
                Text(
                  text = studio.lyricsDisclosure,
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.mutedText,
                )
              }

              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Mousomi Lyrics", displayedLyrics))
                    Toast.makeText(context, "Copied ${if (studio.showLrcTimestamps) ".LRC" else ".TXT"} lyrics", Toast.LENGTH_SHORT).show()
                  },
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("media_studio_copy_lyrics_button"),
                ) {
                  Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Copy Lyrics")
                }
                if (studio.socialCaptionDraft.isNotBlank()) {
                  OutlinedButton(
                    onClick = {
                      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                      cm?.setPrimaryClip(ClipData.newPlainText("Social Caption", studio.socialCaptionDraft))
                      Toast.makeText(context, "Copied caption draft", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("media_studio_copy_caption_button"),
                  ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy Caption")
                  }
                }
              }
            }
          }
        }

        Spacer(Modifier.height(18.dp))
      }
    }
  }
}

@Composable
private fun Media3PreviewPlayer(
  uri: Uri,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val exoPlayer = remember(uri) {
    ExoPlayer.Builder(context).build().apply {
      setMediaItem(MediaItem.fromUri(uri))
      prepare()
      playWhenReady = false
    }
  }

  DisposableEffect(exoPlayer) {
    onDispose {
      runCatching { exoPlayer.release() }
    }
  }

  AndroidView(
    factory = { ctx ->
      PlayerView(ctx).apply {
        useController = true
        player = exoPlayer
      }
    },
    update = { playerView ->
      if (playerView.player !== exoPlayer) {
        playerView.player = exoPlayer
      }
    },
    modifier = modifier,
  )
}

private fun formatStudioMs(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  val mins = totalSec / 60L
  val secs = totalSec % 60L
  return "%02d:%02d".format(mins, secs)
}
