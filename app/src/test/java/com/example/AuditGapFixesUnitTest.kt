package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ai.image.CompositeImageGenerationProvider
import com.example.ai.image.ImageGenerationEvent
import com.example.ai.image.ImageGenerationRequest
import com.example.ai.image.ImageStorageManager
import com.example.ai.image.PollinationsImageService
import com.example.ai.provider.api.CloudflareModelsResponse
import com.example.ai.provider.api.CloudflareWorkersAiService
import com.example.ai.provider.api.GeminiApiService
import com.example.ai.provider.api.ProxyApiService
import com.example.ai.provider.dto.ExternalSearchRequest
import com.example.ai.provider.dto.ExternalSearchResponse
import com.example.ai.provider.dto.GeminiGenerateRequest
import com.example.ai.provider.dto.GeminiGenerateResponse
import com.example.ai.provider.dto.GeminiLongRunningRequest
import com.example.ai.provider.dto.GeminiModelsListResponse
import com.example.ai.provider.dto.GeminiOperationResponse
import com.example.ai.provider.dto.ProxyAnalyticsRequest
import com.example.ai.provider.dto.ProxyAnalyticsResponse
import com.example.ai.provider.dto.ProxyAudioRequest
import com.example.ai.provider.dto.ProxyAudioResponse
import com.example.ai.provider.dto.ProxyChatRequest
import com.example.ai.provider.dto.ProxyImageGenerationRequest
import com.example.ai.provider.dto.ProxyImageGenerationResponse
import com.example.ai.provider.dto.ProxySearchRequest
import com.example.ai.provider.dto.ProxySearchResponse
import com.example.core.screen.SelectionGeometryEngine
import com.example.core.security.BiometricVaultManager
import com.example.core.security.SecurityValidator
import com.example.core.security.VaultCredentialEntry
import com.example.data.local.prefs.SettingsDataStore
import com.example.domain.auth.AuthUserSession
import com.example.domain.model.AppSettings
import com.example.domain.model.NormPoint
import com.example.domain.model.VerifiedModelCatalog
import com.example.ui.components.GeminiWelcomeCanvas
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MousomiTheme
import java.io.IOException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditGapFixesUnitTest {

  @get:Rule(order = 0) val testTimeout = MainThreadTimeoutRule(30)
  @get:Rule(order = 1) val composeRule = createComposeRule()

  @Test
  fun `SettingsDataStore persists API keys and BiometricVaultManager persists entries securely`() =
    runTest {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val store = SettingsDataStore(context)
      val initial =
        AppSettings(
          geminiApiKey = "AIzaTestKey1234567890",
          groqApiKey = "gsk_test_key_1234567890",
          cloudflareAccountId = "cf_acct_001",
          cloudflareApiToken = "cf_token_001",
          googleCloudTtsApiKey = "tts_key_001",
          externalSearchApiKey = "ext_search_001",
        )
      store.save(initial)
      val loaded = store.getSnapshot()
      assertEquals("AIzaTestKey1234567890", loaded.geminiApiKey)
      assertEquals("gsk_test_key_1234567890", loaded.groqApiKey)
      assertEquals("cf_acct_001", loaded.cloudflareAccountId)
      assertEquals("cf_token_001", loaded.cloudflareApiToken)
      assertEquals("tts_key_001", loaded.googleCloudTtsApiKey)
      assertEquals("ext_search_001", loaded.externalSearchApiKey)

      val vault = BiometricVaultManager(context)
      vault.clearVault()
      vault.upsertEntry(
        VaultCredentialEntry(
          id = "cred_1",
          label = "GitHub",
          username = "sarkaranup",
          secret = "s3cr3t!",
        )
      )
      val entries = vault.loadEntries()
      assertEquals(1, entries.size)
      assertEquals("GitHub", entries.first().label)
      assertEquals("s3cr3t!", entries.first().secret)
      vault.clearVault()
    }

  @Test
  fun `ImageGenerationProvider tries Pollinations first then falls back to Cloudflare on failure`() =
    runTest {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val tinyValidPng =
        byteArrayOf(
          0x89.toByte(),
          0x50,
          0x4E,
          0x47,
          0x0D,
          0x0A,
          0x1A,
          0x0A,
          0x00,
          0x00,
          0x00,
          0x0D,
          0x49,
          0x48,
          0x44,
          0x52,
          0x00,
          0x00,
          0x00,
          0x01,
          0x00,
          0x00,
          0x00,
          0x01,
          0x08,
          0x06,
          0x00,
          0x00,
          0x00,
          0x1F,
          0x15,
          0xC4.toByte(),
          0x89.toByte(),
          0x00,
          0x00,
          0x00,
          0x0A,
          0x49,
          0x44,
          0x41,
          0x54,
          0x78,
          0x9C.toByte(),
          0x63,
          0x00,
          0x01,
          0x00,
          0x00,
          0x05,
          0x00,
          0x01,
          0x0D,
          0x0A,
          0x2D,
          0xB4.toByte(),
          0x00,
          0x00,
          0x00,
          0x00,
          0x49,
          0x45,
          0x4E,
          0x44,
          0xAE.toByte(),
          0x42,
          0x60,
          0x82.toByte(),
        )

      val callOrder = mutableListOf<String>()

      val failingOkHttp =
        object : OkHttpClient() {
          override fun newCall(request: Request): Call =
            object : Call {
              override fun request(): Request = request
              override fun execute(): okhttp3.Response {
                callOrder += "pollinations"
                throw IOException("Pollinations unreachable")
              }

              override fun enqueue(responseCallback: Callback) {
                callOrder += "pollinations"
                responseCallback.onFailure(this, IOException("Pollinations unreachable"))
              }

              override fun cancel() = Unit
              override fun isExecuted(): Boolean = true
              override fun isCanceled(): Boolean = false
              override fun timeout(): Timeout = Timeout.NONE
              override fun clone(): Call = this
            }
        }

      val fakeGemini =
        object : GeminiApiService {
          override suspend fun listModels(apiKey: String, pageSize: Int): Response<GeminiModelsListResponse> =
            Response.success(GeminiModelsListResponse())

          override suspend fun streamGenerateContent(
            model: String,
            alt: String,
            apiKey: String,
            request: GeminiGenerateRequest,
          ): Response<ResponseBody> = Response.success("".toResponseBody("text/plain".toMediaType()))

          override suspend fun generateContent(
            model: String,
            apiKey: String,
            request: GeminiGenerateRequest,
          ): Response<GeminiGenerateResponse> {
            callOrder += "gemini"
            return Response.success(GeminiGenerateResponse())
          }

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

      val fakeProxy =
        object : ProxyApiService {
          override suspend fun probeHealth(fullHttpsUrl: String, authorization: String?): Response<ResponseBody> =
            Response.success("{}".toResponseBody("application/json".toMediaType()))

          override suspend fun streamProxyChat(fullHttpsUrl: String, request: ProxyChatRequest): Response<ResponseBody> =
            Response.success("".toResponseBody("text/plain".toMediaType()))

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

      val fakeCloudflare =
        object : CloudflareWorkersAiService {
          override suspend fun listImageModels(accountId: String, authorization: String, task: String): Response<CloudflareModelsResponse> =
            Response.success(CloudflareModelsResponse(success = true))

          override suspend fun runModelRaw(
            accountId: String,
            modelId: String,
            authorization: String,
            body: RequestBody,
          ): Response<ResponseBody> {
            callOrder += "cloudflare:$modelId"
            return Response.success(tinyValidPng.toResponseBody("image/png".toMediaType()))
          }
        }

      val storageManager = ImageStorageManager(context)
      val pollinations = PollinationsImageService(failingOkHttp, fakeGemini, storageManager)
      val provider =
        CompositeImageGenerationProvider(
          geminiApiService = fakeGemini,
          proxyApiService = fakeProxy,
          securityValidator = SecurityValidator(),
          storageManager = storageManager,
          cloudflareWorkersAiService = fakeCloudflare,
          imageStudioDao = null,
          pollinationsImageService = pollinations,
        )

      val events =
        provider.generateOrEdit(
          ImageGenerationRequest(
            prompt = "Neon futuristic Bengali temple in rain",
            settings =
              AppSettings(
                geminiApiKey = "AIzaPresentButSecondary",
                cloudflareAccountId = "acct_123",
                cloudflareApiToken = "tok_123",
                strictFreeImageOnly = true,
                imageModelId = VerifiedModelCatalog.POLLINATIONS_FLUX_ID,
              ),
          )
        ).toList()

      assertEquals(
        listOf("pollinations", "cloudflare:@cf/black-forest-labs/flux-1-schnell"),
        callOrder,
      )
      assertTrue(events.any { it is ImageGenerationEvent.Success })
    }

  @Test
  fun `SelectionGeometryEngine resampleStrokePoints preserves start, end, and full loop bounds`() {
    val longStroke =
      (0..500).map { i ->
        val angle = (i.toDouble() / 500.0) * Math.PI * 2.0
        NormPoint(
          x = (0.5 + 0.3 * kotlin.math.cos(angle)).toFloat(),
          y = (0.5 + 0.3 * kotlin.math.sin(angle)).toFloat(),
        )
      }
    val resampled = SelectionGeometryEngine.resampleStrokePoints(longStroke, maxPoints = 240)
    assertEquals(240, resampled.size)
    assertEquals(longStroke.first(), resampled.first())
    assertEquals(longStroke.last(), resampled.last())
    assertTrue(resampled.minOf { it.x } < 0.25f)
    assertTrue(resampled.maxOf { it.x } > 0.75f)
  }

  @Test
  fun `Guest Mode welcome displays Hello without HACKER placeholder`() {
    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        GeminiWelcomeCanvas(
          suggestions = emptyList(),
          onSuggestionClick = {},
          authSession = AuthUserSession(isSignedIn = false, isGuest = true),
        )
      }
    }
    composeRule.onNodeWithTag("welcome_greeting_target").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Hello").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("The mic is yours").performScrollTo().assertIsDisplayed()
    composeRule.onAllNodesWithText("HACKER").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
  }
}
