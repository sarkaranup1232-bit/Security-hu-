package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.assistant.AssistantVisualState
import com.example.core.edge.EdgeLightStateMapper
import com.example.core.image.ImageProcessor
import com.example.core.screen.CircleSelectionProcessor
import com.example.core.screen.CropCoordinateMapper
import com.example.core.screen.DetectedRegionShape
import com.example.core.screen.FreehandPathProcessor
import com.example.core.screen.RectangleSelectionProcessor
import com.example.core.screen.ScreenCaptureMetadata
import com.example.core.screen.SelectionGeometryEngine
import com.example.core.screen.SelectionGeometryResult
import com.example.core.screen.SelectionToolMode
import com.example.core.screen.SmartCropEngine
import com.example.core.security.SecurityValidator
import com.example.core.storage.TempMediaCacheManager
import com.example.core.voice.LiveVoiceSessionStatus
import com.example.core.voice.OrbReactiveFrame
import com.example.core.voice.SpeechToTextGateway
import com.example.core.voice.TextToSpeechGateway
import com.example.core.voice.VoiceController
import com.example.core.voice.VoiceState
import com.example.data.local.db.MousomiDatabase
import com.example.data.repository.ChatRepositoryImpl
import com.example.domain.model.AiResponseState
import com.example.domain.model.AppSettings
import com.example.domain.model.DomainConversation
import com.example.domain.model.DomainMessage
import com.example.domain.model.DomainMessageSearchHit
import com.example.domain.model.EdgeLightConfig
import com.example.domain.model.EdgeLightPreset
import com.example.domain.model.NormBoundingBox
import com.example.domain.model.NormPoint
import com.example.domain.model.ScreenShareStatus
import com.example.domain.model.VoicePreferences
import com.example.domain.orchestrator.AiOrchestrator
import com.example.domain.orchestrator.OrchestrationEvent
import com.example.domain.orchestrator.OrchestrationRequest
import com.example.domain.repository.SettingsRepository
import com.example.ui.components.AssistantSessionOverlayUi
import com.example.ui.components.FloatingChatPanelCard
import com.example.ui.components.InChatSearchBar
import com.example.ui.screens.MousomiDrawerContent
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MousomiTheme
import com.example.ui.viewmodel.MousomiViewModel
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OverlayAndChatSearchTest {

  @get:Rule(order = 0) val testTimeout = MainThreadTimeoutRule(30)
  @get:Rule val composeRule = createComposeRule()

  private val geometryEngine =
    SelectionGeometryEngine(
      freehandProcessor = FreehandPathProcessor(),
      circleProcessor = CircleSelectionProcessor(),
      rectangleProcessor = RectangleSelectionProcessor(),
    )

  private val sampleEdgeParams =
    EdgeLightStateMapper.resolve(
      config = EdgeLightConfig(enabled = true, assistantEdgeGlowEnabled = true, preset = EdgeLightPreset.GEMINI_FLOW),
      responseState = AiResponseState.Idle,
      voiceState = VoiceState.Idle,
      voiceRmsNormalized = 0f,
      screenShareStatus = ScreenShareStatus.STOPPED,
      notificationAlertActive = false,
      isSystemPowerSave = false,
      currentHour = 14,
    )

  private fun createInMemoryDb(context: Context): MousomiDatabase =
    Room.inMemoryDatabaseBuilder(context, MousomiDatabase::class.java)
      .allowMainThreadQueries()
      .build()

  private fun createTestViewModel(
    context: Context,
    chatRepository: ChatRepositoryImpl,
  ): MousomiViewModel {
    val settingsFlow = MutableStateFlow(AppSettings())
    val settingsRepo =
      object : SettingsRepository {
        override fun observeSettings(): Flow<AppSettings> = settingsFlow
        override suspend fun getSettingsSnapshot(): AppSettings = settingsFlow.value
        override suspend fun saveSettings(settings: AppSettings) {
          settingsFlow.value = settings
        }
      }
    val orchestrator =
      object : AiOrchestrator {
        override fun processMessage(request: OrchestrationRequest): Flow<OrchestrationEvent> = emptyFlow()
        override fun deriveConversationTitle(firstPrompt: String): String = firstPrompt.take(24)
      }
    val stt =
      object : SpeechToTextGateway {
        override fun startListening(
          languageTag: String,
          onPartial: (String) -> Unit,
          onFinal: (String) -> Unit,
          onError: (String) -> Unit,
        ) = Unit
        override fun stopListening() = Unit
        override fun release() = Unit
      }
    val tts =
      object : TextToSpeechGateway {
        override fun speak(
          messageId: String,
          text: String,
          preferences: VoicePreferences,
          onStart: (String) -> Unit,
          onDone: () -> Unit,
          onError: (String) -> Unit,
        ) = Unit
        override fun stop() = Unit
        override fun release() = Unit
      }
    return MousomiViewModel(
      aiOrchestrator = orchestrator,
      chatRepository = chatRepository,
      settingsRepository = settingsRepo,
      imageProcessor = ImageProcessor(context),
      voiceController = VoiceController(stt, tts),
      securityValidator = SecurityValidator(),
    )
  }

  @Test
  fun `Room ChatRepositoryImpl searches previous messages across conversations and generates context snippets`() =
    runTest {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val db = createInMemoryDb(context)
      try {
        val repo = ChatRepositoryImpl(db.chatDao(), Json { ignoreUnknownKeys = true })
        repo.ensureConversation("conv_physics", "Physics Notes")
        repo.ensureConversation("conv_recipe", "Dinner Ideas")
        repo.upsertMessage(
          DomainMessage(
            id = "m1",
            conversationId = "conv_physics",
            isUser = true,
            text = "Explain quantum entanglement in simple everyday analogies",
            timestampMs = 1000L,
          )
        )
        repo.upsertMessage(
          DomainMessage(
            id = "m2",
            conversationId = "conv_physics",
            isUser = false,
            text = "Think of Quantum Entanglement as two synchronized dice that always land matching.",
            timestampMs = 2000L,
          )
        )
        repo.upsertMessage(
          DomainMessage(
            id = "m3",
            conversationId = "conv_recipe",
            isUser = true,
            text = "How do I make crispy garlic noodles?",
            timestampMs = 3000L,
          )
        )

        val hits = repo.searchMessages("QUANTUM")
        assertEquals(2, hits.size)
        assertEquals("m2", hits[0].messageId)
        assertEquals("Physics Notes", hits[0].conversationTitle)
        assertFalse(hits[0].isUser)
        assertTrue(hits[0].snippet.contains("Quantum Entanglement"))

        assertEquals("m1", hits[1].messageId)
        assertTrue(hits[1].isUser)

        val noodleHits = repo.searchMessages("garlic noodles")
        assertEquals(1, noodleHits.size)
        assertEquals("conv_recipe", noodleHits.first().conversationId)
        assertEquals("Dinner Ideas", noodleHits.first().conversationTitle)
      } finally {
        db.close()
      }
    }

  @Test
  fun `MousomiViewModel history search selects hit conversation and cycles in-chat matches`() =
    runTest {
      val dispatcher = StandardTestDispatcher(testScheduler)
      Dispatchers.setMain(dispatcher)
      val context = ApplicationProvider.getApplicationContext<Context>()
      val db = createInMemoryDb(context)
      val vmStore = androidx.lifecycle.ViewModelStore()
      try {
        val repo = ChatRepositoryImpl(db.chatDao(), Json { ignoreUnknownKeys = true })
        repo.ensureConversation("conv_alpha", "Alpha Travel")
        repo.ensureConversation("conv_beta", "Beta Code")
        repo.upsertMessage(
          DomainMessage("ma1", "conv_alpha", true, "Book Tokyo flight tickets for spring", 100L)
        )
        repo.upsertMessage(
          DomainMessage("ma2", "conv_alpha", false, "Confirmed options for Tokyo cherry blossoms", 200L)
        )
        repo.upsertMessage(
          DomainMessage("mb1", "conv_beta", true, "Refactor Kotlin coroutines dispatcher", 300L)
        )

        val vm =
          androidx.lifecycle.ViewModelProvider(
            vmStore,
            object : androidx.lifecycle.ViewModelProvider.Factory {
              @Suppress("UNCHECKED_CAST")
              override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                createTestViewModel(context, repo) as T
            },
          )[MousomiViewModel::class.java]
        advanceUntilIdle()

        vm.onHistorySearchQueryChanged("Tokyo")
        var searchTicks = 0
        while (vm.uiState.value.isSearchingHistory && searchTicks < 200) {
          Thread.sleep(10)
          advanceUntilIdle()
          searchTicks++
        }
        assertEquals(2, vm.uiState.value.historySearchResults.size)

        val hit = vm.uiState.value.historySearchResults.first { it.messageId == "ma1" }
        vm.onSelectMessageSearchHit(hit)
        var jumpTicks = 0
        while (vm.uiState.value.activeChatSearchMatchIds.size < 2 && jumpTicks < 200) {
          Thread.sleep(10)
          advanceUntilIdle()
          jumpTicks++
        }

        val afterJump = vm.uiState.value
        assertEquals("conv_alpha", afterJump.activeConversationId)
        assertTrue(afterJump.isInChatSearchVisible)
        assertEquals("Tokyo", afterJump.inChatSearchQuery)
        assertEquals(listOf("ma1", "ma2"), afterJump.activeChatSearchMatchIds)
        assertEquals(0, afterJump.activeChatSearchMatchIndex)
        assertEquals("ma1", afterJump.scrollToMessageId)

        vm.onStepInChatSearchMatch(1)
        assertEquals(1, vm.uiState.value.activeChatSearchMatchIndex)
        assertEquals("ma2", vm.uiState.value.scrollToMessageId)

        vm.onStepInChatSearchMatch(1)
        assertEquals(0, vm.uiState.value.activeChatSearchMatchIndex)

        vm.onConsumeScrollToMessage()
        assertNull(vm.uiState.value.scrollToMessageId)

        vm.onToggleInChatSearch(false)
        assertFalse(vm.uiState.value.isInChatSearchVisible)
        assertTrue(vm.uiState.value.activeChatSearchMatchIds.isEmpty())
      } finally {
        vmStore.clear()
        advanceUntilIdle()
        db.close()
        Dispatchers.resetMain()
      }
    }

  @Test
  fun `SmartCropEngine crops only selected region for rectangle and freeform shapes`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cache = TempMediaCacheManager(context)
    val engine = SmartCropEngine(CropCoordinateMapper(), cache)

    val srcFile = File.createTempFile("test_frame_", ".jpg", context.cacheDir)
    val bitmap = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.rgb(20, 40, 80))
    }
    FileOutputStream(srcFile).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out) }
    bitmap.recycle()

    val meta = ScreenCaptureMetadata(bitmapWidth = 400, bitmapHeight = 800, overlayWidthPx = 400, overlayHeightPx = 800)
    val rectResult =
      SelectionGeometryResult(
        boundingBox = NormBoundingBox(0.25f, 0.25f, 0.75f, 0.75f),
        detectedShape = DetectedRegionShape.RECTANGLE,
      )
    val croppedRect = engine.cropSelectionToFile(srcFile.absolutePath, rectResult, meta).getOrThrow()
    assertTrue(croppedRect.file.exists())
    assertEquals(200, croppedRect.width)
    assertEquals(400, croppedRect.height)

    val freeformResult =
      SelectionGeometryResult(
        boundingBox = NormBoundingBox(0.2f, 0.2f, 0.7f, 0.6f),
        detectedShape = DetectedRegionShape.FREEHAND_LOOP,
        simplifiedContour =
          listOf(
            NormPoint(0.2f, 0.2f),
            NormPoint(0.7f, 0.25f),
            NormPoint(0.65f, 0.6f),
            NormPoint(0.25f, 0.55f),
          ),
      )
    val croppedFreeform =
      engine.cropSelectionToFile(srcFile.absolutePath, freeformResult, meta).getOrThrow()
    assertTrue(croppedFreeform.file.exists())
    assertTrue(croppedFreeform.hasTransparencyMask)
    assertEquals("image/png", croppedFreeform.mimeType)
  }

  @Test
  fun `AssistantSessionOverlayUi keeps Share screen with Live and Draw Select cleanly separated`() {
    var shareClicks = 0
    var drawClicks = 0
    var scrimDismissClicks = 0

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        AssistantSessionOverlayUi(
          visualState = AssistantVisualState.STANDARD_ASSISTANT,
          edgeLightParams = sampleEdgeParams,
          reactiveFrame = OrbReactiveFrame(),
          inputText = "",
          onInputChanged = {},
          onSendQuery = {},
          onMicClick = {},
          onLiveButtonClick = {},
          onDismissLiveToStandard = {},
          onShareScreenWithLive = { shareClicks += 1 },
          onCloseSession = { scrimDismissClicks += 1 },
          isDrawingMode = false,
          onToggleDrawingMode = { drawClicks += 1 },
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("assistant_outside_dismiss_scrim").assertIsDisplayed()
    composeRule.onNodeWithTag("assistant_share_screen_live_pill").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("assistant_draw_select_pill").assertIsDisplayed().performClick()
    assertEquals(1, shareClicks)
    assertEquals(1, drawClicks)
    assertEquals(0, scrimDismissClicks)
  }

  @Test
  fun `AssistantSessionOverlayUi drawing mode exposes Freeform Rectangle and Analyze controls`() {
    var selectedMode: SelectionToolMode? = null
    var analyzeClicks = 0

    val snapped =
      SelectionGeometryResult(
        boundingBox = NormBoundingBox(0.15f, 0.2f, 0.85f, 0.7f),
        detectedShape = DetectedRegionShape.RECTANGLE,
      )

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        AssistantSessionOverlayUi(
          visualState = AssistantVisualState.STANDARD_ASSISTANT,
          edgeLightParams = sampleEdgeParams,
          reactiveFrame = OrbReactiveFrame(),
          inputText = "",
          onInputChanged = {},
          onSendQuery = {},
          onMicClick = {},
          onLiveButtonClick = {},
          onDismissLiveToStandard = {},
          onShareScreenWithLive = {},
          onCloseSession = {},
          isDrawingMode = true,
          drawingToolMode = SelectionToolMode.RECTANGLE,
          snappedDrawingResult = snapped,
          selectionGeometryEngine = geometryEngine,
          onSelectDrawingTool = { selectedMode = it },
          onConfirmDrawingSelection = { analyzeClicks += 1 },
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("assistant_drawing_tool_freeform").assertIsDisplayed().performClick()
    assertEquals(SelectionToolMode.SMART_LOOP, selectedMode)
    composeRule.onNodeWithTag("assistant_drawing_tool_rectangle").assertIsDisplayed().performClick()
    assertEquals(SelectionToolMode.RECTANGLE, selectedMode)
    composeRule.onNodeWithTag("assistant_drawing_confirm_button").assertIsDisplayed().performClick()
    assertEquals(1, analyzeClicks)
  }

  @Test
  fun `FloatingChatPanelCard separates Share screen with Live and Draw Select actions`() {
    var screenShareClicks = 0
    var drawSelectClicks = 0

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        FloatingChatPanelCard(
          promptText = "",
          turns = emptyList(),
          pendingAttachments = emptyList(),
          previewingAttachment = null,
          liveUserTranscript = "",
          activeModelLabel = "Mousomi Auto",
          statusBanner = null,
          responseState = AiResponseState.Idle,
          voiceState = VoiceState.Idle,
          liveStatus = LiveVoiceSessionStatus.Disconnected,
          isPaused = false,
          maxCardHeightDp = 420,
          onPromptChanged = {},
          onSendPrompt = {},
          onAttachImage = {},
          onStartScreenSelection = { drawSelectClicks += 1 },
          onRemoveAttachment = {},
          onOpenAttachmentPreview = {},
          onToggleVoice = {},
          onTogglePause = {},
          onEndLive = {},
          onClearHistory = {},
          onExpandApp = {},
          onMinimizePanel = {},
          onShareScreenWithLive = { screenShareClicks += 1 },
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("share_screen_with_live_pill").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("floating_draw_select_pill").assertIsDisplayed().performClick()
    assertEquals(1, screenShareClicks)
    assertEquals(1, drawSelectClicks)
  }

  @Test
  fun `MousomiDrawerContent renders matching message hits and invokes selection callback`() {
    var selectedHit: DomainMessageSearchHit? = null

    val sampleHits =
      listOf(
        DomainMessageSearchHit(
          messageId = "msg_match_1",
          conversationId = "c1",
          conversationTitle = "Design Review",
          snippet = "Updated overlay to keep underlying screen visible",
          isUser = false,
          timestampMs = 5000L,
        )
      )

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        MousomiDrawerContent(
          conversations = listOf(DomainConversation("c1", "Design Review", 1000L, 5000L)),
          activeConversationId = "c1",
          onSelectConversation = {},
          onDeleteConversation = {},
          onNewChat = {},
          onPreviewChatBubbles = {},
          onOpenSettings = {},
          historySearchQuery = "overlay",
          onHistorySearchQueryChanged = {},
          messageSearchResults = sampleHits,
          onSelectMessageSearchHit = { selectedHit = it },
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("drawer_matching_messages_header").assertIsDisplayed()
    composeRule.onNodeWithTag("drawer_message_hit_msg_match_1").assertIsDisplayed().performClick()
    assertEquals("msg_match_1", selectedHit?.messageId)
  }

  @Test
  fun `InChatSearchBar renders counter and handles match navigation and closing`() {
    var prevClicks = 0
    var nextClicks = 0
    var closeClicks = 0
    var updatedInChatQuery = ""

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        InChatSearchBar(
          query = "overlay",
          onQueryChange = { updatedInChatQuery = it },
          matchCount = 3,
          activeMatchIndex = 1,
          onPreviousMatch = { prevClicks += 1 },
          onNextMatch = { nextClicks += 1 },
          onClose = { closeClicks += 1 },
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("in_chat_search_counter").assertTextContains("2/3")
    composeRule.onNodeWithTag("in_chat_search_prev").performClick()
    composeRule.onNodeWithTag("in_chat_search_next").performClick()
    composeRule.onNodeWithTag("in_chat_search_input").performTextInput(" test")
    composeRule.onNodeWithTag("in_chat_search_close").performClick()
    assertEquals(1, prevClicks)
    assertEquals(1, nextClicks)
    assertEquals(1, closeClicks)
    assertTrue(updatedInChatQuery.contains("test"))
  }
}
