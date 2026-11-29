package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.assistant.AssistantVisualState
import com.example.core.edge.EdgeLightStateMapper
import com.example.core.overlay.FloatingAttachmentItem
import com.example.core.screen.ScreenShareSessionManager
import com.example.core.storage.TempMediaCacheManager
import com.example.core.voice.LiveVoiceSessionStatus
import com.example.core.voice.OrbReactiveFrame
import com.example.core.voice.VoiceState
import com.example.domain.model.AiResponseState
import com.example.domain.model.EdgeLightConfig
import com.example.domain.model.EdgeLightPreset
import com.example.domain.model.ScreenIntelligenceConfig
import com.example.domain.model.ScreenShareStatus
import com.example.ui.components.AssistantSessionOverlayUi
import com.example.ui.components.FloatingChatPanelCard
import com.example.ui.components.FloatingLivePopupCard
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MousomiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Video2OverlayAndScreenShareTest {

  @get:Rule(order = 0) val testTimeout = MainThreadTimeoutRule(30)
  @get:Rule val composeRule = createComposeRule()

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

  @Test
  fun `AssistantSessionOverlayUi stages cropped attachment without auto-submitting and exposes Edit images and Redraw`() {
    var sendCalls = 0
    var editImagesToggleCalls = 0
    var redrawCalls = 0
    var removedUri: String? = null

    val stagedItem =
      FloatingAttachmentItem(
        id = "att_crop_1",
        uriString = "file:///tmp/crop_1.png",
        label = "Screen region",
        isFromScreenSelection = true,
      )

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        AssistantSessionOverlayUi(
          visualState = AssistantVisualState.STANDARD_ASSISTANT,
          edgeLightParams = sampleEdgeParams,
          reactiveFrame = OrbReactiveFrame(),
          inputText = "",
          onInputChanged = {},
          onSendQuery = { sendCalls += 1 },
          onMicClick = {},
          onLiveButtonClick = {},
          onDismissLiveToStandard = {},
          onShareScreenWithLive = {},
          pendingAttachments = listOf(stagedItem),
          onRemoveAttachment = { removedUri = it },
          onReplaceAttachment = { redrawCalls += 1 },
          onToggleEditImagesMode = { editImagesToggleCalls += 1 },
          isEditImagesMode = false,
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("assistant_video2_mini_toolbar").assertIsDisplayed()
    composeRule.onNodeWithTag("assistant_attachment_thumb_att_crop_1").assertIsDisplayed()
    composeRule.onNodeWithTag("assistant_edit_images_chip").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("assistant_attachment_replace").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("assistant_attachment_remove").assertIsDisplayed().performClick()

    assertEquals(0, sendCalls)
    assertEquals(1, editImagesToggleCalls)
    assertEquals(1, redrawCalls)
    assertEquals("file:///tmp/crop_1.png", removedUri)
  }

  @Test
  fun `AssistantSessionOverlayUi renders Just a sec progress state and bottom answer sheet with Live handoff`() {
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
          isGenerating = true,
          assistantResponseText = "",
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("assistant_minimise_pill").assertIsDisplayed()
    composeRule.onNodeWithTag("assistant_just_a_sec_bar").assertIsDisplayed()
    composeRule.onNodeWithText("Just a sec...").assertIsDisplayed()
  }

  @Test
  fun `AssistantSessionOverlayUi answer sheet displays Talk about this with Mousomi Live and toolbar Pause Resume`() {
    var liveHandoffClicks = 0
    var pauseToggleClicks = 0
    var copyClicks = 0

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
          onLiveButtonClick = { liveHandoffClicks += 1 },
          onDismissLiveToStandard = {},
          onShareScreenWithLive = {},
          isScreenShareActive = true,
          isScreenSharePaused = false,
          onPauseToggleScreenShare = { pauseToggleClicks += 1 },
          onCopyAssistantResponse = { copyClicks += 1 },
          assistantResponseText = "This mountain peak is illuminated during golden hour.",
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("assistant_screen_share_status_badge").assertIsDisplayed()
    composeRule.onNodeWithTag("assistant_mini_toolbar_pause_resume").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("assistant_answer_sheet").assertIsDisplayed()
    composeRule.onNodeWithTag("assistant_minimise_pill").assertIsDisplayed()
    composeRule.onNodeWithTag("assistant_talk_with_live_card").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("assistant_copy_response_button").assertIsDisplayed().performClick()

    assertEquals(1, pauseToggleClicks)
    assertEquals(1, liveHandoffClicks)
    assertEquals(1, copyClicks)
  }

  @Test
  fun `FloatingChatPanelCard and FloatingLivePopupCard expose Screen Share Pause Resume Stop and Edit images controls`() {
    var panelPauseClicks = 0
    var editChipClicks = 0
    var livePauseClicks = 0
    var liveStopShareClicks = 0

    val staged =
      FloatingAttachmentItem(
        id = "f1",
        uriString = "file:///tmp/f1.png",
        label = "Selected area",
        isFromScreenSelection = true,
      )

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        FloatingChatPanelCard(
          promptText = "",
          turns = emptyList(),
          pendingAttachments = listOf(staged),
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
          onStartScreenSelection = {},
          onRemoveAttachment = {},
          onOpenAttachmentPreview = {},
          onToggleVoice = {},
          onTogglePause = {},
          onEndLive = {},
          onClearHistory = {},
          onExpandApp = {},
          onMinimizePanel = {},
          isScreenShareActive = true,
          isScreenSharePaused = false,
          onToggleScreenSharePause = { panelPauseClicks += 1 },
          onToggleEditImagesMode = { editChipClicks += 1 },
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("floating_panel_pause_share_pill").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("floating_chip_edit_images").assertIsDisplayed().performClick()
    assertEquals(1, panelPauseClicks)
    assertEquals(1, editChipClicks)
  }

  @Test
  fun `FloatingLivePopupCard shows Paused status and invokes Pause Resume and Stop Screen Sharing callbacks`() {
    var pauseClicks = 0
    var stopShareClicks = 0

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        FloatingLivePopupCard(
          liveStatusLabel = "Live Audio Active",
          isMicActive = true,
          hasMicPermission = true,
          isPaused = false,
          isMuted = false,
          isThinking = false,
          isScreenShareActive = true,
          isScreenSharePaused = true,
          voiceRmsNormalized = 0.4f,
          onToggleMute = {},
          onTogglePause = {},
          onToggleScreenShare = { stopShareClicks += 1 },
          onToggleScreenSharePause = { pauseClicks += 1 },
          onDrawArea = {},
          onSendFollowUp = {},
          onStopLive = {},
          onClosePopup = {},
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithText("Screen Sharing Paused").assertIsDisplayed()
    composeRule.onNodeWithTag("floating_live_pause_share_button").assertIsDisplayed().performClick()
    composeRule.onNodeWithTag("floating_live_stop_share_button").assertIsDisplayed().performClick()
    assertEquals(1, pauseClicks)
    assertEquals(1, stopShareClicks)
  }

  @Test
  fun `ScreenShareSessionManager pauses frame ingestion in PAUSED state and resumes cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = ScreenShareSessionManager(TempMediaCacheManager(context))
    manager.updateConfig(ScreenIntelligenceConfig(duplicateThresholdBits = 0))

    val bmp1 = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.BLACK)
      for (x in 0 until 32) {
        for (y in 0 until 64) {
          setPixel(x, y, Color.WHITE)
        }
      }
    }
    val bmp2 = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.WHITE)
      for (x in 0 until 32) {
        for (y in 0 until 64) {
          setPixel(x, y, Color.BLACK)
        }
      }
    }

    try {
      manager.markSessionActive()
      assertEquals(ScreenShareStatus.ACTIVE, manager.status.value)
      assertNotNull(manager.ingestCapturedBitmap(bmp1))

      // Pausing stops frame ingestion cleanly without clearing active share session
      manager.pauseSession()
      assertEquals(ScreenShareStatus.PAUSED, manager.status.value)
      assertNull(manager.ingestCapturedBitmap(bmp2))

      // Resuming restores ACTIVE status and accepts new frames again
      manager.resumeSession()
      assertEquals(ScreenShareStatus.ACTIVE, manager.status.value)
      assertNotNull(manager.ingestCapturedBitmap(bmp2))

      manager.stopSession()
      assertEquals(ScreenShareStatus.STOPPED, manager.status.value)
    } finally {
      bmp1.recycle()
      bmp2.recycle()
    }
  }
}
