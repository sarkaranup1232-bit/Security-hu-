package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.ai.provider.api.CloudflareModelEntry
import com.example.ai.provider.api.CloudflareModelsResponse
import com.example.ai.provider.api.CloudflareWorkersAiService
import com.example.core.assistant.AssistantSessionStateManager
import com.example.core.assistant.AssistantSurfaceState
import com.example.core.assistant.AssistantVisualState
import com.example.core.image.ImageProcessor
import com.example.core.screen.MediaProjectionManager
import com.example.core.screen.ScreenShareSessionManager
import com.example.core.screen.ScreenshotCaptureManager
import com.example.core.screen.SelectionGeometryResult
import com.example.core.screen.DetectedRegionShape
import com.example.core.security.SecurityValidator
import com.example.core.storage.TempMediaCacheManager
import com.example.core.voice.SpeechToTextGateway
import com.example.core.voice.TextToSpeechGateway
import com.example.core.voice.VoiceController
import com.example.domain.model.AppSettings
import com.example.domain.model.DomainConversation
import com.example.domain.model.DomainMessage
import com.example.domain.model.NormBoundingBox
import com.example.domain.model.NormPoint
import com.example.domain.model.ProviderConnectionHealth
import com.example.domain.model.VoicePreferences
import com.example.domain.orchestrator.AiOrchestrator
import com.example.domain.orchestrator.OrchestrationEvent
import com.example.domain.orchestrator.OrchestrationRequest
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.SettingsRepository
import com.example.ui.viewmodel.MousomiViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditAndUpgradeUnitTest {

  @get:Rule(order = 0) val testTimeout = MainThreadTimeoutRule(30)

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun createFakeChatRepository(): ChatRepository =
    object : ChatRepository {
      private val convs = MutableStateFlow<List<DomainConversation>>(emptyList())
      private val msgs = MutableStateFlow<List<DomainMessage>>(emptyList())

      override fun observeConversations(): Flow<List<DomainConversation>> = convs

      override fun observeMessages(conversationId: String): Flow<List<DomainMessage>> =
        msgs.map { list -> list.filter { it.conversationId == conversationId } }

      override suspend fun getMessagesSnapshot(conversationId: String): List<DomainMessage> =
        msgs.value.filter { it.conversationId == conversationId }

      override suspend fun ensureConversation(
        conversationId: String,
        initialTitle: String,
      ): DomainConversation = DomainConversation(conversationId, initialTitle, 0L, 0L)

      override suspend fun updateConversationTitle(conversationId: String, title: String) = Unit

      override suspend fun deleteConversation(conversationId: String) = Unit

      override suspend fun upsertMessage(message: DomainMessage) = Unit

      override suspend fun deleteMessage(messageId: String) = Unit

      override suspend fun deleteMessagesFrom(conversationId: String, fromTimestampMs: Long) = Unit
    }

  private fun createViewModelWithCloudflare(
    context: Context,
    cloudflareResponse: Response<CloudflareModelsResponse>,
  ): Pair<MousomiViewModel, MutableStateFlow<AppSettings>> {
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
    val cfService =
      object : CloudflareWorkersAiService {
        override suspend fun listImageModels(
          accountId: String,
          authorization: String,
          task: String,
        ): Response<CloudflareModelsResponse> = cloudflareResponse

        override suspend fun runModelRaw(
          accountId: String,
          modelId: String,
          authorization: String,
          body: RequestBody,
        ): Response<ResponseBody> = Response.success("".toResponseBody("application/octet-stream".toMediaType()))
      }

    val vm =
      MousomiViewModel(
        aiOrchestrator = orchestrator,
        chatRepository = createFakeChatRepository(),
        settingsRepository = settingsRepo,
        imageProcessor = ImageProcessor(context),
        voiceController = VoiceController(stt, tts),
        securityValidator = SecurityValidator(),
        cloudflareWorkersAiService = cfService,
      )
    return vm to settingsFlow
  }

  @Test
  fun `ScreenshotCaptureManager stages pending selection once and uses OS assistant screenshot before ConsentRequired`() =
    runTest(testDispatcher) {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val cacheManager = TempMediaCacheManager(context)
      val mediaProjection = MediaProjectionManager(context)
      val screenShareManager = ScreenShareSessionManager(cacheManager)
      val captureManager = ScreenshotCaptureManager(mediaProjection, screenShareManager, cacheManager)

      // 1. Without MediaProjection or OS screenshot, capture asks for consent
      val initialOutcome = captureManager.captureAuthorizedScreenFrame(1080, 2400)
      assertTrue(initialOutcome is ScreenshotCaptureManager.CaptureOutcome.ConsentRequired)

      // 2. Stage pending selection and verify single-consumption
      val sampleSnapped =
        SelectionGeometryResult(
          boundingBox = NormBoundingBox(0.1f, 0.2f, 0.6f, 0.7f),
          detectedShape = DetectedRegionShape.RECTANGLE,
          simplifiedContour = listOf(NormPoint(0.1f, 0.2f), NormPoint(0.6f, 0.7f)),
        )
      captureManager.stagePendingSelection(
        snapped = sampleSnapped,
        overlayWidthPx = 1080,
        overlayHeightPx = 2400,
        fromVoiceSession = true,
      )
      val consumed = captureManager.consumePendingSelection()
      assertNotNull(consumed)
      assertTrue(consumed!!.fromVoiceSession)
      assertEquals(1080, consumed.overlayWidthPx)
      assertNull(captureManager.consumePendingSelection())

      // 3. Cache OS-delivered screenshot -> capture succeeds immediately without Screen Sharing active
      val bmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
      val cachedPath = captureManager.setAssistantSessionScreenshot(bmp)
      bmp.recycle()
      assertNotNull(cachedPath)
      assertTrue(File(cachedPath!!).exists())

      val assistOutcome = captureManager.captureAuthorizedScreenFrame(1080, 2400)
      assertTrue(assistOutcome is ScreenshotCaptureManager.CaptureOutcome.Success)
      val success = assistOutcome as ScreenshotCaptureManager.CaptureOutcome.Success
      assertEquals(cachedPath, success.filePath)
      assertEquals(200, success.metadata.bitmapWidth)
      assertEquals(300, success.metadata.bitmapHeight)

      // 4. Clearing removes cached screenshot and reverts to ConsentRequired
      captureManager.clearAssistantSessionScreenshot()
      assertNull(captureManager.getAssistantSessionScreenshotPath())
      assertTrue(
        captureManager.captureAuthorizedScreenFrame(1080, 2400) is ScreenshotCaptureManager.CaptureOutcome.ConsentRequired
      )
    }

  @Test
  fun `MousomiViewModel Cloudflare settings update mutuality and connection test handles missing, 200, and 401`() =
    runTest(testDispatcher) {
      val context = ApplicationProvider.getApplicationContext<Context>()

      // Success service
      val successResp =
        Response.success(
          CloudflareModelsResponse(
            success = true,
            result =
              listOf(
                CloudflareModelEntry(id = "cf-1", name = "@cf/black-forest-labs/flux-1-schnell"),
                CloudflareModelEntry(id = "cf-2", name = "@cf/stabilityai/stable-diffusion-xl-base-1.0"),
              ),
          )
        )
      val (vm, settingsFlow) = createViewModelWithCloudflare(context, successResp)
      advanceUntilIdle()

      // Missing credentials guard
      vm.onTestCloudflareConnection()
      val missingReport = vm.uiState.value.cloudflareTestReport
      assertNotNull(missingReport)
      assertEquals(ProviderConnectionHealth.DISCONNECTED, missingReport!!.health)

      // Update & toggle mutual flags
      vm.onUpdateCloudflareAccountId("  acc_12345  ")
      vm.onUpdateCloudflareApiToken("  cf_tok_secret  ")
      vm.onUpdateStrictFreeImageOnly(false)
      vm.onUpdateAllowPaidImageFallbackApproved(true)
      advanceUntilIdle()

      assertEquals("acc_12345", settingsFlow.value.cloudflareAccountId)
      assertEquals("cf_tok_secret", settingsFlow.value.cloudflareApiToken)
      assertFalse(settingsFlow.value.strictFreeImageOnly)
      assertTrue(settingsFlow.value.allowPaidImageFallbackApproved)

      // Test connection -> CONNECTED
      vm.onTestCloudflareConnection()
      advanceUntilIdle()
      val okReport = vm.uiState.value.cloudflareTestReport
      assertNotNull(okReport)
      assertEquals(ProviderConnectionHealth.CONNECTED, okReport!!.health)
      assertTrue(okReport.message.contains("2 Text-to-Image models"))

      // 401 Auth Failure mapping
      val authFailResp: Response<CloudflareModelsResponse> =
        Response.error(401, """{"success":false,"errors":[{"code":10000,"message":"Authentication error"}]}""".toResponseBody("application/json".toMediaType()))
      val (vm401, _) = createViewModelWithCloudflare(context, authFailResp)
      advanceUntilIdle()
      vm401.onUpdateCloudflareAccountId("acc_12345")
      vm401.onUpdateCloudflareApiToken("bad_token")
      vm401.onTestCloudflareConnection()
      advanceUntilIdle()
      val failReport = vm401.uiState.value.cloudflareTestReport
      assertNotNull(failReport)
      assertEquals(ProviderConnectionHealth.AUTHENTICATION_FAILED, failReport!!.health)
    }

  @Test
  fun `AssistantSessionStateManager handles drawing mode and orb collapse cleanly`() {
    val manager = AssistantSessionStateManager()
    manager.openStandardAssistant()
    assertEquals(AssistantSurfaceState.EXPANDED, manager.surfaceState.value)

    manager.enterDrawingMode()
    assertEquals(AssistantSurfaceState.DRAWING, manager.surfaceState.value)

    manager.cancelDrawingMode()
    assertEquals(AssistantSurfaceState.EXPANDED, manager.surfaceState.value)

    manager.enterLiveAssistant()
    assertEquals(AssistantVisualState.LIVE_ASSISTANT, manager.visualState.value)

    manager.collapseToOrb()
    assertEquals(AssistantSurfaceState.COLLAPSED_ORB, manager.surfaceState.value)

    manager.expandFromOrb()
    assertEquals(AssistantSurfaceState.EXPANDED, manager.surfaceState.value)
  }
}
