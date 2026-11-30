package com.example.ui.screens

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.ui.components.geminiBackgroundGlow
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalMousomiColors
import com.example.ui.theme.NeonCyan
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class WorkspaceMediaCategory(val label: String) {
  ALL("All"),
  IMAGES("Images"),
  AUDIO("Audio"),
  VIDEO("Videos"),
  DOCS("Docs"),
}

data class WorkspaceFileItem(
  val id: String,
  val displayName: String,
  val mimeType: String,
  val sizeBytes: Long,
  val modifiedMs: Long,
  val category: WorkspaceMediaCategory,
  val contentUri: Uri,
  val localFilePath: String? = null,
)

object WorkspaceFileLoader {
  fun loadAllFiles(context: Context): List<WorkspaceFileItem> {
    val items = mutableListOf<WorkspaceFileItem>()
    val seenNames = HashSet<String>()

    // 1. App-private generated artwork & workspace exports
    val privateDirs =
      listOf(
        File(context.filesDir, "mousomi_generated_images"),
        File(context.filesDir, "mousomi_media_exports"),
        File(context.filesDir, "exports"),
      )
    privateDirs.forEach { dir ->
      if (dir.exists() && dir.isDirectory) {
        dir.listFiles()?.forEach { file ->
          if (file.isFile && file.length() > 0L) {
            val uri =
              runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
              }.getOrElse { Uri.fromFile(file) }
            val ext = file.extension.lowercase()
            val (cat, mime) = classifyExtension(ext)
            if (seenNames.add("${file.name}_${file.length()}")) {
              items +=
                WorkspaceFileItem(
                  id = "priv_${file.absolutePath}",
                  displayName = file.name,
                  mimeType = mime,
                  sizeBytes = file.length(),
                  modifiedMs = file.lastModified(),
                  category = cat,
                  contentUri = uri,
                  localFilePath = file.absolutePath,
                )
            }
          }
        }
      }
    }

    // 2. Scoped MediaStore collections owned/saved by Mousomi AI (zero broad storage permissions)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      queryScopedMediaStore(
        context = context,
        collectionUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        category = WorkspaceMediaCategory.IMAGES,
        fallbackMime = "image/png",
      ).forEach {
        if (seenNames.add("${it.displayName}_${it.sizeBytes}")) items += it
      }
      queryScopedMediaStore(
        context = context,
        collectionUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        category = WorkspaceMediaCategory.AUDIO,
        fallbackMime = "audio/wav",
      ).forEach {
        if (seenNames.add("${it.displayName}_${it.sizeBytes}")) items += it
      }
      queryScopedMediaStore(
        context = context,
        collectionUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        category = WorkspaceMediaCategory.VIDEO,
        fallbackMime = "video/mp4",
      ).forEach {
        if (seenNames.add("${it.displayName}_${it.sizeBytes}")) items += it
      }
      queryScopedMediaStore(
        context = context,
        collectionUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        category = WorkspaceMediaCategory.DOCS,
        fallbackMime = "application/octet-stream",
      ).forEach {
        if (seenNames.add("${it.displayName}_${it.sizeBytes}")) items += it
      }
    }

    return items.sortedByDescending { it.modifiedMs }
  }

  private fun queryScopedMediaStore(
    context: Context,
    collectionUri: Uri,
    category: WorkspaceMediaCategory,
    fallbackMime: String,
  ): List<WorkspaceFileItem> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
    val result = mutableListOf<WorkspaceFileItem>()
    val projection =
      arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.DATE_MODIFIED,
        MediaStore.MediaColumns.RELATIVE_PATH,
      )
    val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
    val selectionArgs = arrayOf("%Mousomi%")
    runCatching {
      context.contentResolver.query(
        collectionUri,
        projection,
        selection,
        selectionArgs,
        "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
      )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val modCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
        while (cursor.moveToNext() && result.size < 60) {
          val id = cursor.getLong(idCol)
          val name = cursor.getString(nameCol) ?: "mousomi_file"
          val mime = cursor.getString(mimeCol) ?: fallbackMime
          val size = cursor.getLong(sizeCol)
          val modMs = cursor.getLong(modCol) * 1000L
          val uri = ContentUris.withAppendedId(collectionUri, id)
          result +=
            WorkspaceFileItem(
              id = "ms_${category.name}_$id",
              displayName = name,
              mimeType = mime,
              sizeBytes = size,
              modifiedMs = modMs,
              category = category,
              contentUri = uri,
            )
        }
      }
    }
    return result
  }

  private fun classifyExtension(ext: String): Pair<WorkspaceMediaCategory, String> =
    when (ext) {
      "png" -> WorkspaceMediaCategory.IMAGES to "image/png"
      "jpg", "jpeg" -> WorkspaceMediaCategory.IMAGES to "image/jpeg"
      "webp" -> WorkspaceMediaCategory.IMAGES to "image/webp"
      "mp3" -> WorkspaceMediaCategory.AUDIO to "audio/mpeg"
      "wav" -> WorkspaceMediaCategory.AUDIO to "audio/wav"
      "m4a", "aac" -> WorkspaceMediaCategory.AUDIO to "audio/mp4"
      "mp4", "mkv", "webm" -> WorkspaceMediaCategory.VIDEO to "video/mp4"
      "pdf" -> WorkspaceMediaCategory.DOCS to "application/pdf"
      else -> WorkspaceMediaCategory.DOCS to "text/plain"
    }

  fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    return String.format("%.2f MB", kb / 1024.0)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileWorkspaceScreen(
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  val colors = LocalMousomiColors.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  var selectedCategory by remember { mutableStateOf(WorkspaceMediaCategory.ALL) }
  var searchQuery by remember { mutableStateOf("") }
  var allFiles by remember { mutableStateOf<List<WorkspaceFileItem>>(emptyList()) }
  var isLoading by remember { mutableStateOf(true) }

  val reloadFiles: () -> Unit = {
    isLoading = true
    scope.launch {
      allFiles = withContext(Dispatchers.IO) { WorkspaceFileLoader.loadAllFiles(context.applicationContext) }
      isLoading = false
    }
  }

  LaunchedEffect(Unit) { reloadFiles() }

  val visibleFiles =
    remember(allFiles, selectedCategory, searchQuery) {
      val q = searchQuery.trim()
      allFiles.filter { item ->
        val matchesCategory =
          selectedCategory == WorkspaceMediaCategory.ALL || item.category == selectedCategory
        val matchesQuery = q.isEmpty() || item.displayName.contains(q, ignoreCase = true)
        matchesCategory && matchesQuery
      }
    }

  Box(modifier = Modifier.fillMaxSize().geminiBackgroundGlow()) {
    Scaffold(
      containerColor = Color.Transparent,
      contentWindowInsets = WindowInsets.navigationBars,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        TopAppBar(
          modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
          colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
          navigationIcon = {
            IconButton(
              onClick = onBack,
              modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("workspace_back_button"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
          },
          title = {
            Column {
              Text(
                text = "File & Media Workspace",
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "Generated Images, Audio, Video & Exports",
                style = MaterialTheme.typography.labelSmall,
                color = NeonCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          actions = {
            IconButton(
              onClick = reloadFiles,
              modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("workspace_refresh_button"),
            ) {
              Icon(Icons.Outlined.Refresh, contentDescription = "Refresh workspace", tint = NeonCyan)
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
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Search workspace files…") },
          leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().testTag("workspace_search_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          WorkspaceMediaCategory.entries.forEach { cat ->
            FilterChip(
              selected = selectedCategory == cat,
              onClick = { selectedCategory = cat },
              label = { Text(cat.label) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = ElectricBlue.copy(alpha = 0.25f),
                  selectedLabelColor = NeonCyan,
                ),
              modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("workspace_tab_${cat.name}"),
            )
          }
        }

        if (visibleFiles.isEmpty() && !isLoading) {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
          ) {
            Column(
              modifier = Modifier.padding(22.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Outlined.Folder, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(36.dp))
              Text(
                text = "No Mousomi files in this tab yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
              )
              Text(
                text = "Images, screen captures, videos, and saved exports created with Mousomi AI appear here automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedText,
              )
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            items(visibleFiles, key = { it.id }) { item ->
              val icon =
                when (item.category) {
                  WorkspaceMediaCategory.IMAGES -> Icons.Outlined.Image
                  WorkspaceMediaCategory.AUDIO -> Icons.Outlined.AudioFile
                  WorkspaceMediaCategory.VIDEO -> Icons.Outlined.VideoLibrary
                  else -> Icons.Outlined.Description
                }
              val dateText =
                remember(item.modifiedMs) {
                  DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(Date(item.modifiedMs))
                }

              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
                modifier = Modifier.fillMaxWidth().testTag("workspace_file_${item.id}"),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  if (item.category == WorkspaceMediaCategory.IMAGES) {
                    AsyncImage(
                      model = item.localFilePath?.let(::File) ?: item.contentUri,
                      contentDescription = item.displayName,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)),
                    )
                  } else {
                    Surface(
                      shape = RoundedCornerShape(10.dp),
                      color = ElectricBlue.copy(alpha = 0.16f),
                      modifier = Modifier.size(52.dp),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = item.displayName, tint = NeonCyan)
                      }
                    }
                  }

                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = item.displayName,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.Medium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "${WorkspaceFileLoader.formatSize(item.sizeBytes)} • $dateText",
                      style = MaterialTheme.typography.labelSmall,
                      color = colors.mutedText,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }

                  IconButton(
                    onClick = {
                      runCatching {
                        val openIntent =
                          Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(item.contentUri, item.mimeType)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                          }
                        context.startActivity(openIntent)
                      }.onFailure {
                        scope.launch { snackbarHostState.showSnackbar("No viewer installed for this file type.") }
                      }
                    },
                    modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("workspace_open_${item.id}"),
                  ) {
                    Icon(Icons.Outlined.OpenInNew, contentDescription = "Open file", tint = NeonCyan)
                  }

                  IconButton(
                    onClick = {
                      runCatching {
                        val shareIntent =
                          Intent(Intent.ACTION_SEND).apply {
                            type = item.mimeType
                            putExtra(Intent.EXTRA_STREAM, item.contentUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                          }
                        context.startActivity(
                          Intent.createChooser(shareIntent, "Share ${item.displayName}")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                      }
                    },
                    modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("workspace_share_${item.id}"),
                  ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share file")
                  }

                  IconButton(
                    onClick = {
                      scope.launch {
                        val deleted =
                          withContext(Dispatchers.IO) {
                            item.localFilePath?.let { File(it).delete() }
                              ?: (context.contentResolver.delete(item.contentUri, null, null) > 0)
                          }
                        if (deleted) {
                          allFiles = allFiles.filterNot { it.id == item.id }
                          snackbarHostState.showSnackbar("Removed ${item.displayName}")
                        }
                      }
                    },
                    modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("workspace_delete_${item.id}"),
                  ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete file", tint = Color(0xFFFCA5A5))
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
