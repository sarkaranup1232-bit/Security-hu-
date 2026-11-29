package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ai.provider.AiChatRequest
import com.example.ai.provider.AiProvider
import com.example.ai.provider.AiStreamEvent
import com.example.ai.provider.OneTapApiActivationService
import com.example.ai.provider.api.GeminiApiService
import com.example.ai.provider.api.GroqApiService
import com.example.ai.provider.api.ProxyApiService
import com.example.ai.provider.dto.ExternalSearchRequest
import com.example.ai.provider.dto.ExternalSearchResponse
import com.example.ai.provider.dto.GeminiGenerateRequest
import com.example.ai.provider.dto.GeminiGenerateResponse
import com.example.ai.provider.dto.GeminiLongRunningRequest
import com.example.ai.provider.dto.GeminiModelInfoDto
import com.example.ai.provider.dto.GeminiModelsListResponse
import com.example.ai.provider.dto.GeminiOperationResponse
import com.example.ai.provider.dto.GroqChatRequest
import com.example.ai.provider.dto.GroqModelInfoDto
import com.example.ai.provider.dto.GroqModelsListResponse
import com.example.ai.provider.dto.GroqTranscriptionResponse
import com.example.ai.provider.dto.ProxyAnalyticsRequest
import com.example.ai.provider.dto.ProxyAnalyticsResponse
import com.example.ai.provider.dto.ProxyAudioRequest
import com.example.ai.provider.dto.ProxyAudioResponse
import com.example.ai.provider.dto.ProxyChatRequest
import com.example.ai.provider.dto.ProxyImageGenerationRequest
import com.example.ai.provider.dto.ProxyImageGenerationResponse
import com.example.ai.provider.dto.ProxySearchRequest
import com.example.ai.provider.dto.ProxySearchResponse
import com.example.core.apps.RichLinkResolver
import com.example.core.network.AiProviderException
import com.example.core.network.RetryPolicy
import com.example.core.security.ClientRateLimiter
import com.example.core.security.SecurityValidator
import com.example.domain.model.ActivationHealthStatus
import com.example.domain.model.AiResponseState
import com.example.domain.model.AppSettings
import com.example.domain.model.OperatingMode
import com.example.domain.model.ProviderType
import com.example.domain.model.RichLinkKind
import com.example.domain.model.SearchResultItem
import com.example.domain.model.SourceVerificationStatus
import com.example.domain.model.VerifiedModelCatalog
import com.example.domain.orchestrator.DefaultAiOrchestrator
import com.example.domain.orchestrator.OrchestrationEvent
import com.example.domain.orchestrator.OrchestrationRequest
import com.example.domain.professions.ProfessionCategory
import com.example.domain.professions.SilentProfessionRouter
import com.example.domain.repository.SettingsRepository
import com.example.domain.router.DefaultModelRouter
import com.example.ui.components.RichAppCardsGroup
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MousomiTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SilentProfessionAndConnectorsTest {

  @get:Rule(order = 0)
  val testTimeout = MainThreadTimeoutRule(30)

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `SilentProfessionRouter silently routes diverse professions and preserves anti-hallucination guardrail`() {
    val coding = SilentProfessionRouter.resolveForPrompt("Fix Kotlin coroutine deadlock in ViewModel")
    assertNotNull(coding)
    assertEquals(ProfessionCategory.SOFTWARE_AI_SECURITY, coding?.profession?.category)

    val finance = SilentProfessionRouter.resolveForPrompt("Calculate GST input tax credit and income tax slab")
    assertNotNull(finance)
    assertEquals(ProfessionCategory.FINANCE_ECONOMICS, finance?.profession?.category)

    val agri = SilentProfessionRouter.resolveForPrompt("ধান চাষে পাতা পোড়া রোগের প্রতিকার কী?")
    assertNotNull(agri)
    assertEquals(ProfessionCategory.AGRICULTURE_SCIENCE, agri?.profession?.category)

    val hindiMed = SilentProfessionRouter.resolveForPrompt("तेज बुखार और सिरदर्द के लिए प्राथमिक जांच बताएं")
    assertNotNull(hindiMed)
    assertEquals(ProfessionCategory.MEDICAL_HEALTHCARE, hindiMed?.profession?.category)

    val genericPrompt =
      SilentProfessionRouter.buildSilentPromptForRequest(
        prompt = "Say hello",
        operatingMode = OperatingMode.NORMAL_CHAT,
      )
    assertTrue(genericPrompt.contains("ANTI-HALLUCINATION"))
  }

  @Test
  fun `DefaultAiOrchestrator auto-switches unavailable model and hides raw HTTP error strings`() =
    runTest {
      val settings =
        AppSettings(
          geminiApiKey = "AIzaTestValidKey123456",
          groqApiKey = "",
          hydrogenBackingModelId = VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID,
        )
      val settingsRepo =
        object : SettingsRepository {
          private val state = MutableStateFlow(settings)
          override fun observeSettings(): Flow<AppSettings> = state
          override suspend fun getSettingsSnapshot(): AppSettings = state.value
          override suspend fun saveSettings(settings: AppSettings) {
            state.value = settings
          }
        }

      val attemptedModels = mutableListOf<String>()
      val provider =
        object : AiProvider {
          override val providerType: ProviderType = ProviderType.GEMINI
          override fun streamChat(request: AiChatRequest): Flow<AiStreamEvent> = flow {
            attemptedModels += request.model.id
            if (request.model.id == VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID) {
              throw AiProviderException(
                message = "Requested model not found",
                httpStatusCode = 404,
                isRetryable = false,
              )
            }
            emit(AiStreamEvent.Delta("Recovered cleanly on fallback model."))
            emit(AiStreamEvent.Completed)
          }
        }

      val orchestrator =
        DefaultAiOrchestrator(
          modelRouter = DefaultModelRouter(),
          settingsRepository = settingsRepo,
          securityValidator = SecurityValidator(),
          rateLimiter = ClientRateLimiter(),
          providers = mapOf(ProviderType.GEMINI to provider),
          tools = emptySet(),
        )

      val events =
        orchestrator.processMessage(
          OrchestrationRequest(
            conversationId = "conv_auto_switch",
            userPrompt = "Explain Kotlin Flow cleanly",
            historyMessages = emptyList(),
            requestedModelId = VerifiedModelCatalog.HYDROGEN_SLOT_ID,
            operatingMode = OperatingMode.NORMAL_CHAT,
          )
        ).toList()

      assertTrue(attemptedModels.size >= 2)
      assertEquals(VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID, attemptedModels.first())

      val statusTexts =
        events.mapNotNull { event ->
          when (event) {
            is OrchestrationEvent.Routed -> event.decision.reason
            is OrchestrationEvent.StateChanged ->
              when (val state = event.state) {
                is AiResponseState.Thinking -> state.detail
                is AiResponseState.Generating -> state.modelName
                is AiResponseState.Streaming -> state.modelName
                is AiResponseState.Error -> state.message
                else -> null
              }
            else -> null
          }
        }
      assertTrue(statusTexts.any { it.contains("Switched to", ignoreCase = true) })
      assertFalse(statusTexts.any { it.contains("HTTP ", ignoreCase = false) })

      val completed =
        events.filterIsInstance<OrchestrationEvent.StateChanged>()
          .map { it.state }
          .filterIsInstance<AiResponseState.Completed>()
          .lastOrNull()
      assertNotNull(completed)
      assertTrue(completed!!.fullText.contains("Recovered cleanly"))
      assertFalse(completed.fullText.contains("HTTP 404"))
    }

  @Test
  fun `OneTapApiActivationService auto-trims keys, discovers priority models, and formats friendly non-HTTP errors`() =
    runTest {
      val fakeGemini =
        object : GeminiApiService {
          override suspend fun listModels(apiKey: String, pageSize: Int): Response<GeminiModelsListResponse> {
            return if (apiKey == "AIzaTrimmedKey12345678") {
              Response.success(
                GeminiModelsListResponse(
                  models = listOf(
                    GeminiModelInfoDto(
                      name = "models/gemini-2.5-flash",
                      displayName = "Gemini 2.5 Flash",
                      supportedGenerationMethods = listOf("generateContent"),
                    ),
                    GeminiModelInfoDto(
                      name = "models/gemini-4-hydrogen",
                      displayName = "Gemini 4 Hydrogen",
                      supportedGenerationMethods = listOf("generateContent"),
                    ),
                  )
                )
              )
            } else {
              Response.error(
                401,
                """{"error":{"message":"API key not valid","status":"UNAUTHENTICATED"}}"""
                  .toResponseBody("application/json".toMediaType()),
              )
            }
          }

          override suspend fun streamGenerateContent(
            model: String,
            alt: String,
            apiKey: String,
            request: GeminiGenerateRequest,
          ): Response<ResponseBody> = Response.success("".toResponseBody())

          override suspend fun generateContent(
            model: String,
            apiKey: String,
            request: GeminiGenerateRequest,
          ): Response<GeminiGenerateResponse> = Response.success(GeminiGenerateResponse())

          override suspend fun predictLongRunning(
            model: String,
            apiKey: String,
            request: GeminiLongRunningRequest,
          ): Response<GeminiOperationResponse> = Response.success(GeminiOperationResponse())

          override suspend fun getOperation(
            operationName: String,
            apiKey: String,
          ): Response<GeminiOperationResponse> = Response.success(GeminiOperationResponse())
        }

      val fakeGroq =
        object : GroqApiService {
          override suspend fun listModels(authorization: String): Response<GroqModelsListResponse> {
            return if (authorization == "Bearer gsk_TrimmedGroqKey12345") {
              Response.success(
                GroqModelsListResponse(
                  data = listOf(
                    GroqModelInfoDto(id = "llama-3.1-8b-instant", ownedBy = "Meta", active = true),
                    GroqModelInfoDto(id = "llama-3.3-70b-versatile", ownedBy = "Meta", active = true),
                    GroqModelInfoDto(id = "qwen/qwen3.8-27b", ownedBy = "Alibaba", active = true),
                  )
                )
              )
            } else {
              Response.error(
                429,
                """{"error":{"message":"Rate limit reached"}}"""
                  .toResponseBody("application/json".toMediaType()),
              )
            }
          }

          override suspend fun streamChatCompletion(
            authorization: String,
            request: GroqChatRequest,
          ): Response<ResponseBody> = Response.success("".toResponseBody())

          override suspend fun transcribeAudio(
            authorization: String,
            file: MultipartBody.Part,
            model: RequestBody,
            responseFormat: RequestBody,
            language: RequestBody?,
          ): Response<GroqTranscriptionResponse> = Response.success(GroqTranscriptionResponse())
        }

      val fakeProxy =
        object : ProxyApiService {
          override suspend fun probeHealth(fullHttpsUrl: String, authorization: String?): Response<ResponseBody> =
            Response.success("ok".toResponseBody())
          override suspend fun streamProxyChat(fullHttpsUrl: String, request: ProxyChatRequest): Response<ResponseBody> =
            Response.success("".toResponseBody())
          override suspend fun searchViaProxy(fullHttpsUrl: String, request: ProxySearchRequest): Response<ProxySearchResponse> =
            Response.success(ProxySearchResponse())
          override suspend fun searchExternalApi(fullHttpsUrl: String, apiKey: String, request: ExternalSearchRequest): Response<ExternalSearchResponse> =
            Response.success(ExternalSearchResponse())
          override suspend fun transcribeAudioViaProxy(fullHttpsUrl: String, request: ProxyAudioRequest): Response<ProxyAudioResponse> =
            Response.success(ProxyAudioResponse())
          override suspend fun executeAnalyticsViaProxy(fullHttpsUrl: String, request: ProxyAnalyticsRequest): Response<ProxyAnalyticsResponse> =
            Response.success(ProxyAnalyticsResponse())
          override suspend fun generateImageViaProxy(fullHttpsUrl: String, request: ProxyImageGenerationRequest): Response<ProxyImageGenerationResponse> =
            Response.success(ProxyImageGenerationResponse())
          override suspend fun editImageViaProxy(fullHttpsUrl: String, request: ProxyImageGenerationRequest): Response<ProxyImageGenerationResponse> =
            Response.success(ProxyImageGenerationResponse())
        }

      val service = OneTapApiActivationService(fakeGemini, fakeGroq, fakeProxy, SecurityValidator())

      val geminiOutcome =
        service.activateWithSingleKey(
          rawKey = "\n  AIzaTrimmedKey12345678  \r\n",
          existingSettings = AppSettings(),
          hasMicPermission = true,
        )
      assertEquals(ActivationHealthStatus.ACTIVE, geminiOutcome.result.status)
      assertEquals("AIzaTrimmedKey12345678", geminiOutcome.updatedSettings?.geminiApiKey)
      assertEquals(
        VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID,
        geminiOutcome.updatedSettings?.hydrogenBackingModelId,
      )
      assertFalse(geminiOutcome.result.statusMessage.contains("HTTP "))

      val groqOutcome =
        service.activateWithSingleKey(
          rawKey = "  gsk_TrimmedGroqKey12345 \n",
          existingSettings = AppSettings(),
          hasMicPermission = true,
        )
      assertEquals(ActivationHealthStatus.ACTIVE, groqOutcome.result.status)
      assertEquals("gsk_TrimmedGroqKey12345", groqOutcome.updatedSettings?.groqApiKey)
      assertFalse(groqOutcome.result.statusMessage.contains("HTTP "))

      val (badGeminiReport, _) =
        service.testGeminiConnection(
          apiKey = "AIzaInvalidKey12345678",
          existingSettings = AppSettings(),
        )
      assertFalse(badGeminiReport.message.contains("HTTP 401"))
      assertFalse(badGeminiReport.message.contains("UNAUTHENTICATED"))

      val (busyGroqReport, _) =
        service.testGroqConnection(
          apiKey = "gsk_RateLimitedKey12345",
          existingSettings = AppSettings(),
        )
      assertFalse(busyGroqReport.message.contains("HTTP 429"))
      assertTrue(RetryPolicy.sanitizeUserFacingMessage("HTTP 503 { \"error\": \"down\" }").none { it == '{' })
    }

  @Test
  fun `RichLinkResolver detects connected services and RichAppCardsGroup displays cards`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val resolver = RichLinkResolver(context)

    val multiIntentCards =
      resolver.extractRichCards(
        prompt = "Show coffee shops on Google Maps, watch tutorial on YouTube, download Spotify on Play Store, check Facebook and Instagram",
        replyText = "Here are quick links including https://kotlinlang.org/docs/coroutines-overview.html",
        groundedSources = listOf(
          SearchResultItem(
            id = "src1",
            sourceNumber = 1,
            title = "Kotlin Coroutines Official Docs",
            url = "https://kotlinlang.org/docs/coroutines-overview.html",
            publisher = "Kotlin",
            publishedTimestamp = null,
            snippet = "Official guide",
            retrievedTimestampMs = 1L,
            verificationStatus = SourceVerificationStatus.VERIFIED_HTTPS,
            sourceDomain = "kotlinlang.org",
          )
        ),
      )

    val kinds = multiIntentCards.map { it.kind }.toSet()
    assertTrue(RichLinkKind.GOOGLE_MAPS in kinds)
    assertTrue(RichLinkKind.YOUTUBE in kinds)
    assertTrue(RichLinkKind.PLAY_STORE in kinds)
    assertTrue(RichLinkKind.FACEBOOK in kinds)
    assertTrue(RichLinkKind.INSTAGRAM in kinds)
    assertTrue(RichLinkKind.WEBSITE in kinds)

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        RichAppCardsGroup(cards = multiIntentCards.take(3))
      }
    }
    composeRule.onNodeWithTag("rich_app_cards_group").assertIsDisplayed()
  }

  @Test
  fun `SettingsScreen exposes clickable portal links and hides 250+ Expert Modes`() {
    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        SettingsScreen(
          geminiApiKey = "",
          groqApiKey = "",
          themeMode = AppThemeMode.DARK,
          onGeminiApiKeyChange = {},
          onGroqApiKeyChange = {},
          onThemeModeChange = {},
          onBack = {},
        )
      }
    }

    composeRule.onNodeWithTag("get_gemini_key_link").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Get Gemini API Key").assertIsDisplayed()
    composeRule.onNodeWithTag("get_groq_key_link").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Get Groq API Key").assertIsDisplayed()
    composeRule.onNodeWithTag("get_cloudflare_token_link").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Get Cloudflare Token").assertIsDisplayed()
    composeRule.onAllNodesWithText("250+ Expert Modes").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
  }
}
