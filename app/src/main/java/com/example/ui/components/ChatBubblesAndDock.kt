package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VideoLibrary
import com.example.domain.auth.AuthUserSession
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.voice.VoiceState
import com.example.domain.model.AiResponseState
import com.example.domain.model.DomainConversation
import com.example.domain.model.GeneratedImageResult
import com.example.domain.model.GeneratedMusicResult
import com.example.domain.model.GeneratedVideoResult
import com.example.domain.model.ImageVersionRecord
import com.example.domain.model.ManagedTaskItem
import com.example.domain.model.MediaAttachmentKind
import com.example.ui.model.AiModelOption
import com.example.ui.model.AttachmentPreview
import com.example.ui.model.ChatMessage
import com.example.ui.model.SuggestionIconType
import com.example.ui.model.SuggestionItem
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalMousomiColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.WarmAmber

@Composable
fun GeminiTopBar(
  selectedModel: AiModelOption,
  onOpenDrawer: () -> Unit,
  onOpenModelSelector: () -> Unit,
  onNewChat: () -> Unit,
  onOpenProfile: () -> Unit,
  isEmergencyActive: Boolean = false,
  onEmergencyStop: () -> Unit = {},
  onOpenPermissions: () -> Unit = {},
  onOpenLens: () -> Unit = {},
  resolvedAutoModelName: String? = null,
  isSearchActive: Boolean = false,
  onToggleSearch: (() -> Unit)? = null,
  authSession: AuthUserSession = AuthUserSession(),
  modifier: Modifier = Modifier,
) {
  val colors = LocalMousomiColors.current
  val onBg = MaterialTheme.colorScheme.onBackground

  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(
      onClick = onOpenDrawer,
      modifier = Modifier.minimumInteractiveComponentSize().testTag("hamburger_menu_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Menu,
        contentDescription = stringResource(R.string.cd_open_drawer),
        tint = onBg,
        modifier = Modifier.size(25.dp),
      )
    }

    Spacer(modifier = Modifier.width(2.dp))

    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
      Row(
        modifier =
          Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenModelSelector)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag("model_selector_button"),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.top_bar_gemini),
          color = onBg,
          fontFamily = DisplayFontFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 18.sp,
          maxLines = 1,
        )
        Spacer(modifier = Modifier.width(5.dp))
        val topLabel =
          if (selectedModel == AiModelOption.MOUSOMI_AUTO && !resolvedAutoModelName.isNullOrBlank()) {
            "Auto • ${resolvedAutoModelName.removePrefix("Gemini ").removePrefix("Groq ")}"
          } else {
            selectedModel.shortLabel
          }
        Text(
          text = topLabel,
          color = colors.mutedText,
          fontFamily = DisplayFontFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 15.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.width(2.dp))
        Icon(
          imageVector = Icons.Rounded.KeyboardArrowDown,
          contentDescription = stringResource(R.string.cd_model_selector),
          tint = colors.mutedText,
          modifier = Modifier.size(18.dp),
        )
      }
    }

    if (isEmergencyActive) {
      Surface(
        onClick = onEmergencyStop,
        shape = CircleShape,
        color = Color(0xFFDC2626),
        modifier = Modifier.height(34.dp).padding(end = 4.dp).testTag("emergency_stop_topbar_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(Icons.Rounded.Stop, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
          Text("Stop", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
      }
    }

    IconButton(
      onClick = onOpenLens,
      modifier = Modifier.minimumInteractiveComponentSize().testTag("topbar_lens_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.CenterFocusWeak,
        contentDescription = "Open Mousomi Lens Visual AI",
        tint = NeonCyan,
        modifier = Modifier.size(21.dp),
      )
    }

    if (onToggleSearch != null) {
      IconButton(
        onClick = onToggleSearch,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("topbar_search_chat_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Search,
          contentDescription = "Search messages in chat",
          tint = if (isSearchActive) NeonCyan else onBg.copy(alpha = 0.85f),
          modifier = Modifier.size(21.dp),
        )
      }
    }

    IconButton(
      onClick = onOpenPermissions,
      modifier = Modifier.minimumInteractiveComponentSize().testTag("topbar_permissions_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.Shield,
        contentDescription = "Permissions & Privacy",
        tint = onBg.copy(alpha = 0.85f),
        modifier = Modifier.size(21.dp),
      )
    }

    IconButton(
      onClick = onNewChat,
      modifier = Modifier.minimumInteractiveComponentSize().testTag("new_chat_button"),
    ) {
      GeminiNewChatPencilIcon(tint = onBg, size = 22.dp)
    }

    Spacer(modifier = Modifier.width(2.dp))

    Box(
      modifier =
        Modifier
          .size(48.dp)
          .clip(CircleShape)
          .clickable(onClick = onOpenProfile)
          .testTag("profile_avatar_button"),
      contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier = Modifier.size(34.dp).clip(CircleShape).background(colors.avatarOrange),
        contentAlignment = Alignment.Center,
      ) {
        val avatarInitial = authSession.displayName.trim().firstOrNull()?.uppercaseChar()?.toString()
        if (authSession.isSignedIn && avatarInitial != null) {
          Text(
            text = avatarInitial,
            color = Color.White,
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
          )
        } else {
          Icon(
            imageVector = Icons.Outlined.Person,
            contentDescription = "Account Profile",
            tint = Color.White,
            modifier = Modifier.size(19.dp),
          )
        }
      }
    }
  }
}

@Composable
fun InChatSearchBar(
  query: String,
  onQueryChange: (String) -> Unit,
  matchCount: Int,
  activeMatchIndex: Int,
  onPreviousMatch: () -> Unit,
  onNextMatch: () -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LocalMousomiColors.current
  val onBg = MaterialTheme.colorScheme.onBackground

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = colors.activeChipContainer.copy(alpha = 0.92f),
    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f)),
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp)
        .testTag("in_chat_search_bar"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Outlined.Search,
        contentDescription = null,
        tint = NeonCyan,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Box(modifier = Modifier.weight(1f)) {
        if (query.isEmpty()) {
          Text(
            text = "Find in this conversation…",
            color = colors.mutedText,
            style = MaterialTheme.typography.bodyMedium,
          )
        }
        BasicTextField(
          value = query,
          onValueChange = onQueryChange,
          singleLine = true,
          textStyle = MaterialTheme.typography.bodyMedium.copy(color = onBg),
          cursorBrush = SolidColor(NeonCyan),
          modifier = Modifier.fillMaxWidth().testTag("in_chat_search_input"),
        )
      }
      if (query.isNotBlank()) {
        val counterText =
          if (matchCount > 0) "${activeMatchIndex + 1}/$matchCount" else "0/0"
        Text(
          text = counterText,
          color = if (matchCount > 0) NeonCyan else colors.mutedText,
          style = MaterialTheme.typography.labelMedium,
          modifier = Modifier.padding(horizontal = 6.dp).testTag("in_chat_search_counter"),
        )
      }
      IconButton(
        onClick = onPreviousMatch,
        enabled = matchCount > 0,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("in_chat_search_prev"),
      ) {
        Icon(
          imageVector = Icons.Rounded.KeyboardArrowUp,
          contentDescription = "Previous match",
          tint = if (matchCount > 0) onBg else colors.mutedText.copy(alpha = 0.4f),
        )
      }
      IconButton(
        onClick = onNextMatch,
        enabled = matchCount > 0,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("in_chat_search_next"),
      ) {
        Icon(
          imageVector = Icons.Rounded.KeyboardArrowDown,
          contentDescription = "Next match",
          tint = if (matchCount > 0) onBg else colors.mutedText.copy(alpha = 0.4f),
        )
      }
      IconButton(
        onClick = onClose,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("in_chat_search_close"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = "Close chat search",
          tint = colors.mutedText,
        )
      }
    }
  }
}

@Composable
fun GeminiWelcomeCanvas(
  suggestions: List<SuggestionItem>,
  onSuggestionClick: (SuggestionItem) -> Unit,
  modifier: Modifier = Modifier,
  recentConversations: List<DomainConversation> = emptyList(),
  onSelectConversation: (String) -> Unit = {},
  onQuickActionClick: (String) -> Unit = {},
  authSession: com.example.domain.auth.AuthUserSession = com.example.domain.auth.AuthUserSession(),
) {
  val colors = LocalMousomiColors.current
  val onBg = MaterialTheme.colorScheme.onBackground
  val surname = remember(authSession) { authSession.extractSurname() }

  BoxWithConstraints(
    modifier = modifier.fillMaxSize().padding(horizontal = 24.dp),
  ) {
    val isCompactHeight = maxHeight < 420.dp
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(min = maxHeight)
          .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(modifier = Modifier.weight(1f))

      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(vertical = if (isCompactHeight) 8.dp else 18.dp),
      ) {
        GeminiFourPointSparkle(size = if (isCompactHeight) 36.dp else 46.dp)

        Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 18.dp))

        if (!surname.isNullOrBlank()) {
          Text(
            text = stringResource(R.string.greeting_line_one),
            color = onBg,
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = if (isCompactHeight) 24.sp else 28.sp,
            lineHeight = if (isCompactHeight) 30.sp else 34.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("welcome_greeting_line_one"),
          )

          Spacer(modifier = Modifier.height(2.dp))

          Text(
            text = surname,
            style =
              TextStyle(
                brush = Brush.linearGradient(colors = colors.hackerGradient),
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = if (isCompactHeight) 26.sp else 30.sp,
                lineHeight = if (isCompactHeight) 32.sp else 36.sp,
                letterSpacing = 0.8.sp,
                textAlign = TextAlign.Center,
              ),
            modifier = Modifier.testTag("welcome_greeting_target"),
          )
        } else {
          Text(
            text = stringResource(R.string.greeting_guest_hello),
            style =
              TextStyle(
                brush = Brush.linearGradient(colors = colors.hackerGradient),
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = if (isCompactHeight) 26.sp else 30.sp,
                lineHeight = if (isCompactHeight) 32.sp else 36.sp,
                letterSpacing = 0.6.sp,
                textAlign = TextAlign.Center,
              ),
            modifier = Modifier.testTag("welcome_greeting_target"),
          )

          Spacer(modifier = Modifier.height(4.dp))

          Text(
            text = stringResource(R.string.greeting_line_two),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = if (isCompactHeight) 16.sp else 18.sp,
            lineHeight = if (isCompactHeight) 22.sp else 24.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("welcome_greeting_subtitle"),
          )
        }
      }

      if (recentConversations.isNotEmpty() && !isCompactHeight) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("welcome_recent_chats"),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = "Recent conversations",
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedText,
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            recentConversations.take(4).forEach { conv ->
              Surface(
                onClick = { onSelectConversation(conv.id) },
                shape = CircleShape,
                color = colors.activeChipContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
              ) {
                Text(
                  text = conv.title.take(26),
                  style = MaterialTheme.typography.labelMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                )
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.weight(1f))

      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(bottom = if (isCompactHeight) 8.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 2.dp else 6.dp),
      ) {
        suggestions.forEach { item ->
          SuggestionRow(
            item = item,
            onClick = { onSuggestionClick(item) },
          )
        }
      }
    }
  }
}

@Composable
private fun SuggestionRow(
  item: SuggestionItem,
  onClick: () -> Unit,
) {
  val onBg = MaterialTheme.colorScheme.onBackground
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 10.dp)
        .testTag("suggestion_row_${item.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    when (item.iconType) {
      SuggestionIconType.PENCIL ->
        Icon(
          imageVector = Icons.Outlined.Edit,
          contentDescription = null,
          tint = onBg.copy(alpha = 0.9f),
          modifier = Modifier.size(20.dp),
        )
      SuggestionIconType.VIDEO_CAPTIONS ->
        GeminiCaptionsSparkleIcon(
          tint = onBg.copy(alpha = 0.9f),
          size = 20.dp,
        )
      SuggestionIconType.WALLPAPER_SPARKLES ->
        GeminiMultiSparkleIcon(
          tint = onBg.copy(alpha = 0.9f),
          size = 20.dp,
        )
    }

    Spacer(modifier = Modifier.width(18.dp))

    Text(
      text = item.promptText,
      color = onBg.copy(alpha = 0.94f),
      style = MaterialTheme.typography.bodyLarge,
      fontSize = 15.5.sp,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun ChatMessagesList(
  messages: List<ChatMessage>,
  responseState: AiResponseState,
  voiceState: VoiceState,
  onOpenSettings: () -> Unit,
  onEditUserMessage: (ChatMessage) -> Unit,
  onRegenerateMessage: (ChatMessage) -> Unit,
  onSpeakMessage: (ChatMessage) -> Unit,
  onStopSpeaking: () -> Unit,
  modifier: Modifier = Modifier,
  imageVersionsMap: Map<String, List<ImageVersionRecord>> = emptyMap(),
  onSaveImage: (GeneratedImageResult) -> Unit = {},
  onShareImage: (GeneratedImageResult) -> Unit = {},
  onEditImage: (GeneratedImageResult) -> Unit = {},
  onSelectRegion: (GeneratedImageResult) -> Unit = {},
  onAskAboutImage: (GeneratedImageResult) -> Unit = {},
  onRegenerateImage: (GeneratedImageResult) -> Unit = {},
  onApproveOrResumeTask: (ManagedTaskItem) -> Unit = {},
  onPauseTask: (ManagedTaskItem) -> Unit = {},
  onRetryTask: (ManagedTaskItem) -> Unit = {},
  onCancelTask: (ManagedTaskItem) -> Unit = {},
  onOpenAssistantHub: () -> Unit = {},
  onSaveVideo: (GeneratedVideoResult) -> Unit = {},
  onShareVideo: (GeneratedVideoResult) -> Unit = {},
  onSaveMusic: (GeneratedMusicResult) -> Unit = {},
  onShareMusic: (GeneratedMusicResult) -> Unit = {},
  onFollowUpSuggestionClick: (String) -> Unit = {},
  onSimplifyMessage: (ChatMessage) -> Unit = {},
  onTranslateMessage: (ChatMessage) -> Unit = {},
  onSaveNoteMessage: (ChatMessage) -> Unit = {},
  searchQuery: String = "",
  focusedMessageId: String? = null,
  scrollToMessageId: String? = null,
  onScrollToMessageConsumed: () -> Unit = {},
) {
  val listState = rememberLazyListState()
  val lastTextLen = messages.lastOrNull()?.text?.length ?: 0
  val isUserTurnAdded = messages.lastOrNull()?.isUser == true
  var previousMessageCount by remember { mutableIntStateOf(messages.size) }
  val isNearBottom by remember(listState) {
    derivedStateOf {
      val info = listState.layoutInfo
      val total = info.totalItemsCount
      if (total <= 1) true
      else {
        val lastVisibleIndex = info.visibleItemsInfo.lastOrNull()?.index ?: 0
        lastVisibleIndex >= total - 2
      }
    }
  }

  LaunchedEffect(scrollToMessageId, messages.size) {
    val targetId = scrollToMessageId ?: return@LaunchedEffect
    val idx = messages.indexOfFirst { it.id == targetId }
    if (idx >= 0) {
      listState.animateScrollToItem(idx)
      onScrollToMessageConsumed()
    }
  }

  LaunchedEffect(messages.size, lastTextLen) {
    if (scrollToMessageId != null) return@LaunchedEffect
    if (messages.isNotEmpty()) {
      val countIncreased = messages.size > previousMessageCount
      previousMessageCount = messages.size
      if ((countIncreased && isUserTurnAdded) || isNearBottom) {
        listState.animateScrollToItem(messages.lastIndex)
      }
    } else {
      previousMessageCount = 0
    }
  }

  val cleanQuery = searchQuery.trim()
  LazyColumn(
    state = listState,
    modifier = modifier.fillMaxSize().testTag("chat_messages_list"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    items(items = messages, key = { it.id }) { message ->
      val isSearchMatch = cleanQuery.isNotBlank() && message.text.contains(cleanQuery, ignoreCase = true)
      val isFocusedMatch = isSearchMatch && message.id == focusedMessageId
      if (message.isUser) {
        UserChatBubble(
          message = message,
          onEdit = { onEditUserMessage(message) },
          searchQuery = cleanQuery,
          isSearchMatch = isSearchMatch,
          isFocusedMatch = isFocusedMatch,
        )
      } else {
        val isLast = message.id == messages.lastOrNull()?.id
        AssistantChatBubble(
          message = message,
          responseState = if (isLast) responseState else AiResponseState.Idle,
          isSpeakingThis = voiceState is VoiceState.Speaking && voiceState.messageId == message.id,
          onOpenSettings = onOpenSettings,
          onRegenerate = { onRegenerateMessage(message) },
          onSpeakToggle = {
            if (voiceState is VoiceState.Speaking && voiceState.messageId == message.id) {
              onStopSpeaking()
            } else {
              onSpeakMessage(message)
            }
          },
          imageVersionsMap = imageVersionsMap,
          onSaveImage = onSaveImage,
          onShareImage = onShareImage,
          onEditImage = onEditImage,
          onSelectRegion = onSelectRegion,
          onAskAboutImage = onAskAboutImage,
          onRegenerateImage = onRegenerateImage,
          onApproveOrResumeTask = onApproveOrResumeTask,
          onPauseTask = onPauseTask,
          onRetryTask = onRetryTask,
          onCancelTask = onCancelTask,
          onOpenAssistantHub = onOpenAssistantHub,
          onSaveVideo = onSaveVideo,
          onShareVideo = onShareVideo,
          onSaveMusic = onSaveMusic,
          onShareMusic = onShareMusic,
          onFollowUpSuggestionClick = onFollowUpSuggestionClick,
          onSimplifyClick = { onSimplifyMessage(message) },
          onTranslateClick = { onTranslateMessage(message) },
          onSaveNoteClick = { onSaveNoteMessage(message) },
          isSearchMatch = isSearchMatch,
          isFocusedMatch = isFocusedMatch,
        )
      }
    }
  }
}

@Composable
private fun UserChatBubble(
  message: ChatMessage,
  onEdit: () -> Unit,
  searchQuery: String = "",
  isSearchMatch: Boolean = false,
  isFocusedMatch: Boolean = false,
) {
  val colors = LocalMousomiColors.current
  val onBg = MaterialTheme.colorScheme.onBackground
  val displayText =
    remember(message.text, searchQuery) {
      if (searchQuery.isBlank()) AnnotatedString(message.text)
      else {
        buildAnnotatedString {
          var cursor = 0
          val lowerText = message.text.lowercase()
          val lowerQuery = searchQuery.lowercase()
          while (cursor < message.text.length) {
            val idx = lowerText.indexOf(lowerQuery, startIndex = cursor)
            if (idx < 0) {
              append(message.text.substring(cursor))
              break
            }
            if (idx > cursor) append(message.text.substring(cursor, idx))
            withStyle(
              SpanStyle(
                color = NeonCyan,
                fontWeight = FontWeight.SemiBold,
                background = NeonCyan.copy(alpha = 0.22f),
              )
            ) {
              append(message.text.substring(idx, idx + searchQuery.length))
            }
            cursor = idx + searchQuery.length
          }
        }
      }
    }

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.End,
  ) {
    Surface(
      shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp),
      color = colors.userBubbleContainer,
      border =
        when {
          isFocusedMatch -> BorderStroke(1.6.dp, NeonCyan)
          isSearchMatch -> BorderStroke(1.dp, NeonCyan.copy(alpha = 0.45f))
          else -> null
        },
      modifier = Modifier.widthIn(max = 316.dp).testTag("user_chat_bubble_${message.id}"),
    ) {
      Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (message.attachments.isNotEmpty()) {
          Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 10.dp),
          ) {
            message.attachments.forEach { attachment ->
              when (attachment) {
                is AttachmentPreview.MediaFile -> MediaAttachmentBubbleChip(attachment = attachment)
                else ->
                  InlineImagePreviewCard(
                    attachment = attachment,
                    badgeLabel = "Attached Image",
                  )
              }
            }
          }
        }
        Text(
          text = displayText,
          color = onBg,
          style = MaterialTheme.typography.bodyLarge,
        )
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = message.timestampLabel,
            color = colors.mutedText,
            style = MaterialTheme.typography.labelSmall,
          )
          Spacer(modifier = Modifier.width(8.dp))
          Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = "Edit message",
            tint = colors.mutedText,
            modifier =
              Modifier
                .size(16.dp)
                .clip(CircleShape)
                .clickable(onClick = onEdit),
          )
        }
      }
    }
  }
}

@Composable
private fun AssistantChatBubble(
  message: ChatMessage,
  responseState: AiResponseState,
  isSpeakingThis: Boolean,
  onOpenSettings: () -> Unit,
  onRegenerate: () -> Unit,
  onSpeakToggle: () -> Unit,
  imageVersionsMap: Map<String, List<ImageVersionRecord>> = emptyMap(),
  onSaveImage: (GeneratedImageResult) -> Unit = {},
  onShareImage: (GeneratedImageResult) -> Unit = {},
  onEditImage: (GeneratedImageResult) -> Unit = {},
  onSelectRegion: (GeneratedImageResult) -> Unit = {},
  onAskAboutImage: (GeneratedImageResult) -> Unit = {},
  onRegenerateImage: (GeneratedImageResult) -> Unit = {},
  onApproveOrResumeTask: (ManagedTaskItem) -> Unit = {},
  onPauseTask: (ManagedTaskItem) -> Unit = {},
  onRetryTask: (ManagedTaskItem) -> Unit = {},
  onCancelTask: (ManagedTaskItem) -> Unit = {},
  onOpenAssistantHub: () -> Unit = {},
  onSaveVideo: (GeneratedVideoResult) -> Unit = {},
  onShareVideo: (GeneratedVideoResult) -> Unit = {},
  onSaveMusic: (GeneratedMusicResult) -> Unit = {},
  onShareMusic: (GeneratedMusicResult) -> Unit = {},
  onFollowUpSuggestionClick: (String) -> Unit = {},
  onSimplifyClick: () -> Unit = {},
  onTranslateClick: () -> Unit = {},
  onSaveNoteClick: () -> Unit = {},
  isSearchMatch: Boolean = false,
  isFocusedMatch: Boolean = false,
) {
  val colors = LocalMousomiColors.current
  val onBg = MaterialTheme.colorScheme.onBackground
  val context = LocalContext.current
  @Suppress("DEPRECATION")
  val clipboard = LocalClipboardManager.current

  Row(
    modifier = Modifier.fillMaxWidth().testTag("assistant_chat_bubble_${message.id}"),
    verticalAlignment = Alignment.Top,
  ) {
    Box(
      modifier = Modifier.padding(top = 4.dp),
      contentAlignment = Alignment.Center,
    ) {
      GeminiFourPointSparkle(size = 24.dp, animated = message.isStreaming)
    }

    Spacer(modifier = Modifier.width(12.dp))

    Surface(
      shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 22.dp),
      color = colors.assistantBubbleContainer.copy(alpha = if (colors.isDark) 0.82f else 0.95f),
      border =
        BorderStroke(
          if (isFocusedMatch) 1.6.dp else 1.dp,
          when {
            message.isError -> Color(0xFFEF4444).copy(alpha = 0.55f)
            isFocusedMatch -> NeonCyan
            isSearchMatch -> NeonCyan.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
          },
        ),
      modifier = Modifier.weight(1f),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        if (isSearchMatch) {
          Surface(
            shape = CircleShape,
            color = NeonCyan.copy(alpha = if (isFocusedMatch) 0.22f else 0.12f),
            modifier = Modifier.padding(bottom = 8.dp).testTag("search_match_badge_${message.id}"),
          ) {
            Text(
              text = if (isFocusedMatch) "Current search match" else "Search match",
              color = NeonCyan,
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
          }
        }
        if (message.isStreaming && message.text.isBlank()) {
          val statusLabel =
            when (responseState) {
              is AiResponseState.Thinking -> responseState.detail
              is AiResponseState.Searching -> responseState.detail
              is AiResponseState.Generating -> "Generating with ${responseState.modelName}…"
              AiResponseState.Loading -> "Preparing request…"
              else -> "Thinking…"
            }
          StreamingResponseIndicator(statusText = statusLabel)
        } else if (message.text.isNotBlank()) {
          MarkdownMessageContent(
            markdown = message.text,
            textColor = if (message.isError) Color(0xFFFCA5A5) else onBg,
          )
        }

        if (message.blocks.isNotEmpty()) {
          Spacer(modifier = Modifier.height(10.dp))
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            message.blocks.forEach { block ->
              ResponseBlockRenderer(
                block = block,
                imageVersionsMap = imageVersionsMap,
                onSaveImage = onSaveImage,
                onShareImage = onShareImage,
                onEditImage = onEditImage,
                onSelectRegion = onSelectRegion,
                onAskAboutImage = onAskAboutImage,
                onRegenerateImage = onRegenerateImage,
                onOpenSettings = onOpenSettings,
                onApproveOrResumeTask = onApproveOrResumeTask,
                onPauseTask = onPauseTask,
                onRetryTask = onRetryTask,
                onCancelTask = onCancelTask,
                onOpenAssistantHub = onOpenAssistantHub,
                onSaveVideo = onSaveVideo,
                onShareVideo = onShareVideo,
                onSaveMusic = onSaveMusic,
                onShareMusic = onShareMusic,
              )
            }
          }
        }

        if (message.attachments.isNotEmpty()) {
          Spacer(modifier = Modifier.height(12.dp))
          message.attachments.forEach { attachment ->
            InlineImagePreviewCard(
              attachment = attachment,
              badgeLabel = "Inline Image Preview",
            )
          }
        }

        if (!message.isStreaming) {
          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              if (message.text.isNotBlank()) {
                IconButton(
                  onClick = { clipboard.setText(AnnotatedString(message.text)) },
                  modifier = Modifier.size(34.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy response",
                    tint = colors.mutedText,
                    modifier = Modifier.size(16.dp),
                  )
                }
                IconButton(
                  onClick = {
                    val shareIntent =
                      Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, message.text)
                      }
                    runCatching {
                      context.startActivity(Intent.createChooser(shareIntent, "Share response"))
                    }
                  },
                  modifier = Modifier.size(34.dp).testTag("share_response_${message.id}"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = "Share response",
                    tint = colors.mutedText,
                    modifier = Modifier.size(16.dp),
                  )
                }
                IconButton(
                  onClick = onSpeakToggle,
                  modifier = Modifier.size(34.dp),
                ) {
                  Icon(
                    imageVector =
                      if (isSpeakingThis) Icons.Outlined.StopCircle
                      else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (isSpeakingThis) "Stop speaking" else "Read aloud",
                    tint = if (isSpeakingThis) MaterialTheme.colorScheme.primary else colors.mutedText,
                    modifier = Modifier.size(17.dp),
                  )
                }
              }
              IconButton(
                onClick = onRegenerate,
                modifier = Modifier.size(34.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Refresh,
                  contentDescription = if (message.isError) "Retry" else "Regenerate response",
                  tint = colors.mutedText,
                  modifier = Modifier.size(17.dp),
                )
              }
              if (message.isError) {
                Surface(
                  onClick = onOpenSettings,
                  shape = RoundedCornerShape(10.dp),
                  color = colors.activeChipContainer,
                ) {
                  Text(
                    text = "Settings",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                  )
                }
              }
            }

            val metaLabel =
              buildString {
                message.modelUsed?.let { append(it) }
                message.tokenUsage?.takeIf { it.totalTokens > 0 }?.let {
                  if (isNotEmpty()) append(" • ")
                  append("${it.totalTokens} tok")
                }
              }
            if (metaLabel.isNotBlank()) {
              Text(
                text = metaLabel,
                color = colors.mutedText,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          if (!message.isError && message.text.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                onClick = onSimplifyClick,
                shape = CircleShape,
                color = colors.activeChipContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("simplify_message_${message.id}"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = "Simplify answer",
                    tint = NeonCyan,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = "Simplify",
                    color = onBg,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
              }
              Surface(
                onClick = onTranslateClick,
                shape = CircleShape,
                color = colors.activeChipContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("translate_message_${message.id}"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Translate,
                    contentDescription = "Translate answer",
                    tint = ElectricBlue,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = "Translate",
                    color = onBg,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
              }
              Surface(
                onClick = onSaveNoteClick,
                shape = CircleShape,
                color = colors.activeChipContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("save_note_${message.id}"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = "Save note to Downloads",
                    tint = NeonGreen,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = "Save Note",
                    color = onBg,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
              }
            }
          }

          if (!message.isError && message.followUpSuggestions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              message.followUpSuggestions.take(3).forEachIndexed { idx, suggestion ->
                Surface(
                  onClick = { onFollowUpSuggestionClick(suggestion) },
                  shape = CircleShape,
                  color = colors.activeChipContainer.copy(alpha = 0.72f),
                  border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.35f)),
                  modifier = Modifier.testTag("follow_up_chip_$idx"),
                ) {
                  Text(
                    text = suggestion,
                    color = onBg,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun MediaAttachmentBubbleChip(
  attachment: AttachmentPreview.MediaFile,
  modifier: Modifier = Modifier,
) {
  val colors = LocalMousomiColors.current
  val icon =
    when (attachment.item.kind) {
      MediaAttachmentKind.VIDEO -> Icons.Outlined.VideoLibrary
      MediaAttachmentKind.AUDIO -> Icons.Outlined.AudioFile
      MediaAttachmentKind.DOCUMENT -> Icons.Outlined.Description
      MediaAttachmentKind.PHOTO -> Icons.Outlined.Image
    }
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = colors.activeChipContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    modifier = modifier.fillMaxWidth().testTag("media_attachment_bubble"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = attachment.item.displayName,
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val sizeKb = (attachment.item.byteSize / 1024L).coerceAtLeast(1L)
        Text(
          text = "${attachment.item.kind.name} • ${sizeKb} KB",
          color = colors.mutedText,
          style = MaterialTheme.typography.labelSmall,
        )
      }
    }
  }
}

@Composable
fun InlineImagePreviewCard(
  attachment: AttachmentPreview,
  badgeLabel: String,
  modifier: Modifier = Modifier,
) {
  val colors = LocalMousomiColors.current
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
    modifier = modifier.fillMaxWidth().testTag("inline_image_preview_bubble"),
  ) {
    Box(modifier = Modifier.fillMaxWidth().height(176.dp)) {
      when (attachment) {
        AttachmentPreview.SampleInlineArtwork ->
          Image(
            painter = painterResource(id = R.drawable.img_inline_preview_art_1795023054486),
            contentDescription = stringResource(R.string.cd_inline_image_preview),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        is AttachmentPreview.PickedPhotoUri ->
          AsyncImage(
            model = attachment.uri,
            contentDescription = stringResource(R.string.cd_inline_image_preview),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        is AttachmentPreview.MediaFile -> Unit
      }

      Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.62f),
        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Image,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = badgeLabel,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
          )
        }
      }

      if (colors.isDark) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .height(28.dp)
              .align(Alignment.TopCenter)
              .background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent))
              )
        )
      }
    }
  }
}
