package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.ai.image.CompositeImageGenerationProvider
import com.example.ai.image.ImageGenerationEvent
import com.example.ai.image.ImageGenerationRequest
import com.example.ai.image.ImageStorageManager
import com.example.ai.image.PollinationsImageService
import com.example.ai.provider.AiProvider
import com.example.ai.provider.api.GeminiApiService
import com.example.ai.provider.api.ProxyApiService
import com.example.ai.provider.dto.ExternalSearchRequest
import com.example.ai.provider.dto.ExternalSearchResponse
import com.example.ai.provider.dto.GeminiCandidate
import com.example.ai.provider.dto.GeminiContent
import com.example.ai.provider.dto.GeminiGenerateRequest
import com.example.ai.provider.dto.GeminiGenerateResponse
import com.example.ai.provider.dto.GeminiInlineData
import com.example.ai.provider.dto.GeminiLongRunningRequest
import com.example.ai.provider.dto.GeminiModelsListResponse
import com.example.ai.provider.dto.GeminiOperationResponse
import com.example.ai.provider.dto.GeminiPart
import com.example.ai.provider.dto.ProxyAnalyticsRequest
import com.example.ai.provider.dto.ProxyAnalyticsResponse
import com.example.ai.provider.dto.ProxyAudioRequest
import com.example.ai.provider.dto.ProxyAudioResponse
import com.example.ai.provider.dto.ProxyChatRequest
import com.example.ai.provider.dto.ProxyImageGenerationRequest
import com.example.ai.provider.dto.ProxyImageGenerationResponse
import com.example.ai.provider.dto.ProxySearchRequest
import com.example.ai.provider.dto.ProxySearchResponse
import com.example.analytics.parser.TabularDataParser
import com.example.core.image.LocalPhotoEditorEngine
import com.example.core.network.AiProviderException
import com.example.core.security.ClientRateLimiter
import com.example.core.security.SecurityValidator
import com.example.domain.model.AppSettings
import com.example.domain.model.ImageEditFeatureType
import com.example.domain.model.ImageGenerationStatus
import com.example.domain.model.IntelligenceIntent
import com.example.domain.model.ProcessedImagePayload
import com.example.domain.model.ProviderType
import com.example.domain.model.VerifiedModelCatalog
import com.example.domain.orchestrator.DefaultAiOrchestrator
import com.example.domain.orchestrator.OrchestrationEvent
import com.example.domain.orchestrator.OrchestrationRequest
import com.example.domain.repository.SettingsRepository
import com.example.domain.router.DefaultModelRouter
import com.example.domain.router.RealtimeIntelligenceRouter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImageRoutingAndBitmapSafetyTest {

  @get:Rule(order = 0) val testTimeout = MainThreadTimeoutRule(30)

  private fun createValidPngBase64(width: Int = 24, height: Int = 24): String {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.rgb(34, 211, 238))
    }
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
    bmp.recycle()
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
  }

  private fun unusedProxyApi(): ProxyApiService =
    object : ProxyApiService {
      override suspend fun probeHealth(fullHttpsUrl: String, authorization: String?): Response<ResponseBody> =
        error("Proxy should not be called")

      override suspend fun streamProxyChat(fullHttpsUrl: String, request: ProxyChatRequest): Response<ResponseBody> =
        error("Proxy should not be called")

      override suspend fun searchViaProxy(fullHttpsUrl: String, request: ProxySearchRequest): Response<ProxySearchResponse> =
        error("Proxy should not be called")

      override suspend fun searchExternalApi(
        fullHttpsUrl: String,
        apiKey: String,
        request: ExternalSearchRequest,
      ): Response<ExternalSearchResponse> = error("Proxy should not be called")

      override suspend fun transcribeAudioViaProxy(
        fullHttpsUrl: String,
        request: ProxyAudioRequest,
      ): Response<ProxyAudioResponse> = error("Proxy should not be called")

      override suspend fun executeAnalyticsViaProxy(
        fullHttpsUrl: String,
        request: ProxyAnalyticsRequest,
      ): Response<ProxyAnalyticsResponse> = error("Proxy should not be called")

      override suspend fun generateImageViaProxy(
        fullHttpsUrl: String,
        request: ProxyImageGenerationRequest,
      ): Response<ProxyImageGenerationResponse> = error("Proxy should not be called")

      override suspend fun editImageViaProxy(
        fullHttpsUrl: String,
        request: ProxyImageGenerationRequest,
      ): Response<ProxyImageGenerationResponse> = error("Proxy should not be called")
    }

  private fun buildStrictNoFallbackPollinations(
    context: Context,
    geminiApiService: GeminiApiService,
    storageManager: ImageStorageManager,
  ): PollinationsImageService {
    val blockingHttp =
      OkHttpClient.Builder()
        .addInterceptor {
          throw AssertionError("Silent fallback to Pollinations/Flux is prohibited when Gemini image model is configured.")
        }
        .build()
    return PollinationsImageService(
      okHttpClient = blockingHttp,
      geminiApiService = geminiApiService,
      storageManager = storageManager,
    )
  }

  @Test
  fun `AppSettings defaults allow direct Gemini image routing without artificial caps`() {
    val defaults = AppSettings()
    assertFalse(defaults.strictFreeImageOnly)
    assertTrue(defaults.allowPaidImageFallbackApproved)
    assertEquals(VerifiedModelCatalog.DEFAULT_IMAGE_MODEL_ID, defaults.imageModelId)
  }

  @Test
  fun `CompositeImageGenerationProvider routes generation and editing directly to configured Gemini image model`() =
    runTest {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val storageManager = ImageStorageManager(context)
      val capturedModels = mutableListOf<String>()
      val capturedRequests = mutableListOf<GeminiGenerateRequest>()
      val validPngB64 = createValidPngBase64(32, 32)

      val fakeGemini =
        object : GeminiApiService {
          override suspend fun listModels(apiKey: String, pageSize: Int): Response<GeminiModelsListResponse> =
            Response.success(GeminiModelsListResponse())

          override suspend fun streamGenerateContent(
            model: String,
            alt: String,
            apiKey: String,
            request: GeminiGenerateRequest,
          ): Response<ResponseBody> = error("Not used")

          override suspend fun generateContent(
            model: String,
            apiKey: String,
            request: GeminiGenerateRequest,
          ): Response<GeminiGenerateResponse> {
            capturedModels += model
            capturedRequests += request
            return Response.success(
              GeminiGenerateResponse(
                candidates =
                  listOf(
                    GeminiCandidate(
                      content =
                        GeminiContent(
                          role = "model",
                          parts =
                            listOf(
                              GeminiPart(text = "Rendered via $model"),
                              GeminiPart(inlineData = GeminiInlineData(mimeType = "image/png", data = validPngB64)),
                            ),
                        )
                    )
                  )
              )
            )
          }

          override suspend fun predictLongRunning(
            model: String,
            apiKey: String,
            request: GeminiLongRunningRequest,
          ): Response<GeminiOperationResponse> = error("Not used")

          override suspend fun getOperation(operationName: String, apiKey: String): Response<GeminiOperationResponse> =
            error("Not used")
        }

      val provider =
        CompositeImageGenerationProvider(
          geminiApiService = fakeGemini,
          proxyApiService = unusedProxyApi(),
          securityValidator = SecurityValidator(),
          storageManager = storageManager,
          pollinationsImageService = buildStrictNoFallbackPollinations(context, fakeGemini, storageManager),
        )

      val settings = AppSettings(geminiApiKey = "AIzaTestGeminiKey1234567890", imageModelId = "gemini-custom-image-model")

      // Run 3 text-to-image requests sequentially to ensure no artificial daily cap exists
      repeat(3) { index ->
        val events =
          provider
            .generateOrEdit(
              ImageGenerationRequest(
                prompt = "Cyberpunk skyline #$index",
                settings = settings,
                featureType = ImageEditFeatureType.TEXT_TO_IMAGE,
              )
            )
            .toList()
        val success = events.filterIsInstance<ImageGenerationEvent.Success>().singleOrNull()
        assertNotNull("Expected Success on request #$index", success)
        assertEquals("gemini-2.5-flash-image", success?.result?.providerModel)
        assertTrue(File(success!!.result.filePath).exists())
        assertEquals(32, success.result.width)
        assertEquals(32, success.result.height)
      }

      // Now test image-to-image editing with identity preservation & inlineData forwarding
      val sourcePayload =
        ProcessedImagePayload(
          uriString = "file:///tmp/portrait.png",
          mimeType = "image/png",
          base64Data = validPngB64,
          width = 32,
          height = 32,
          byteSize = 512,
        )
      val editEvents =
        provider
          .generateOrEdit(
            ImageGenerationRequest(
              prompt = "Give the jacket a warm golden sunset rim light",
              settings = settings,
              sourceImage = sourcePayload,
              featureType = ImageEditFeatureType.CREATIVE_AI_EDIT,
            )
          )
          .toList()
      val editSuccess = editEvents.filterIsInstance<ImageGenerationEvent.Success>().singleOrNull()
      assertNotNull(editSuccess)
      assertEquals(listOf("gemini-2.5-flash-image", "gemini-2.5-flash-image", "gemini-2.5-flash-image", "gemini-2.5-flash-image"), capturedModels)
      val editReqParts = capturedRequests.last().contents.first().parts
      assertTrue(editReqParts.any { it.inlineData?.data == validPngB64 })
      assertTrue(editReqParts.first().text.orEmpty().contains("identity", ignoreCase = true))
    }

  @Test
  fun `CompositeImageGenerationProvider surfaces 429 401 and IOException cleanly without Pollinations fallback`() =
    runTest {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val storageManager = ImageStorageManager(context)
      var mode = 429

      val failingGemini =
        object : GeminiApiService {
          override suspend fun listModels(apiKey: String, pageSize: Int): Response<GeminiModelsListResponse> =
            error("Not used")

          override suspend fun streamGenerateContent(
            model: String,
            alt: String,
            apiKey: String,
            request: GeminiGenerateRequest,
          ): Response<ResponseBody> = error("Not used")

          override suspend fun generateContent(
            model: String,
            apiKey: String,
            request: GeminiGenerateRequest,
          ): Response<GeminiGenerateResponse> {
            return when (mode) {
              429 ->
                Response.error(
                  429,
                  """{"error":{"message":"Quota exceeded for model"}}"""
                    .toResponseBody("application/json".toMediaType()),
                )
              401 ->
                Response.error(
                  401,
                  """{"error":{"message":"API key invalid"}}"""
                    .toResponseBody("application/json".toMediaType()),
                )
              else -> throw IOException("Simulated network drop")
            }
          }

          override suspend fun predictLongRunning(
            model: String,
            apiKey: String,
            request: GeminiLongRunningRequest,
          ): Response<GeminiOperationResponse> = error("Not used")

          override suspend fun getOperation(operationName: String, apiKey: String): Response<GeminiOperationResponse> =
            error("Not used")
        }

      val provider =
        CompositeImageGenerationProvider(
          geminiApiService = failingGemini,
          proxyApiService = unusedProxyApi(),
          securityValidator = SecurityValidator(),
          storageManager = storageManager,
          pollinationsImageService = buildStrictNoFallbackPollinations(context, failingGemini, storageManager),
        )
      val settings = AppSettings(geminiApiKey = "AIzaTestGeminiKey1234567890")

      mode = 429
      val fail429 =
        provider.generateOrEdit(ImageGenerationRequest("Draw a cat", settings)).toList()
          .filterIsInstance<ImageGenerationEvent.Failure>()
          .single()
      assertEquals(ImageGenerationStatus.QUOTA_EXHAUSTED, fail429.terminalStatus)
      assertFalse(fail429.message.contains("HTTP 429"))
      assertTrue(
        fail429.message.contains("quota", ignoreCase = true) ||
          fail429.message.contains("busy", ignoreCase = true)
      )

      mode = 401
      val fail401 =
        provider.generateOrEdit(ImageGenerationRequest("Draw a cat", settings)).toList()
          .filterIsInstance<ImageGenerationEvent.Failure>()
          .single()
      assertEquals(ImageGenerationStatus.FAILED, fail401.terminalStatus)
      assertFalse(fail401.message.contains("HTTP 401"))
      assertTrue(
        fail401.message.contains("key", ignoreCase = true) ||
          fail401.message.contains("Settings", ignoreCase = true)
      )

      mode = 0
      val failNetwork =
        provider.generateOrEdit(ImageGenerationRequest("Draw a cat", settings)).toList()
          .filterIsInstance<ImageGenerationEvent.Failure>()
          .single()
      assertEquals(ImageGenerationStatus.FAILED, failNetwork.terminalStatus)
      assertTrue(failNetwork.message.isNotBlank())
    }

  @Test
  fun `DefaultAiOrchestrator routes explicit Edit images toggle with attachment to IMAGE_EDITING`() =
    runTest {
      val settingsRepo =
        object : SettingsRepository {
          private val flow = MutableStateFlow(AppSettings(geminiApiKey = "AIzaTestKey1234567890"))
          override fun observeSettings(): Flow<AppSettings> = flow
          override suspend fun getSettingsSnapshot(): AppSettings = flow.value
          override suspend fun saveSettings(settings: AppSettings) {
            flow.value = settings
          }
        }
      val router = RealtimeIntelligenceRouter(TabularDataParser(Json { ignoreUnknownKeys = true }))
      val orchestrator =
        DefaultAiOrchestrator(
          modelRouter = DefaultModelRouter(),
          settingsRepository = settingsRepo,
          securityValidator = SecurityValidator(),
          rateLimiter = ClientRateLimiter(),
          providers = emptyMap<ProviderType, AiProvider>(),
          tools = emptySet(),
          realtimeRouter = router,
        )

      val payload =
        ProcessedImagePayload(
          uriString = "file:///tmp/cropped_region.png",
          mimeType = "image/png",
          base64Data = createValidPngBase64(16, 16),
          width = 16,
          height = 16,
          byteSize = 256,
        )

      val events =
        orchestrator
          .processMessage(
            OrchestrationRequest(
              conversationId = "c_edit",
              userPrompt = "Make the background look like sunset neon",
              historyMessages = emptyList(),
              currentTurnImages = listOf(payload),
              explicitImageEditRequested = true,
            )
          )
          .toList()

      val routed = events.filterIsInstance<OrchestrationEvent.Routed>().singleOrNull()
      assertNotNull(routed)
      assertEquals(IntelligenceIntent.IMAGE_EDITING, routed?.decision?.intelligenceIntent)
    }

  @Test
  fun `ImageStorageManager and LocalPhotoEditorEngine handle corrupt payloads cleanly and downsample bitmaps`() =
    runTest {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val storage = ImageStorageManager(context)
      val editor = LocalPhotoEditorEngine(context)

      // 1. Corrupt non-image bytes must fail cleanly with IOException rather than crashing
      val corruptResult = runCatching {
        storage.saveGeneratedBase64(
          mediaId = "corrupt_test",
          base64Data = Base64.encodeToString("not a valid png file".toByteArray(), Base64.NO_WRAP),
          mimeType = "image/png",
        )
      }
      assertTrue(corruptResult.isFailure)
      assertTrue(corruptResult.exceptionOrNull() is IOException)

      // 2. Malformed Base64 must fail cleanly with IOException
      val malformedResult = runCatching {
        storage.saveGeneratedBase64(
          mediaId = "malformed_test",
          base64Data = "%%%not-base64%%%",
          mimeType = "image/png",
        )
      }
      assertTrue(malformedResult.isFailure)
      assertTrue(malformedResult.exceptionOrNull() is IOException)

      // 3. decodeSafeBitmap cleanly downsamples oversized bitmaps & returns null for invalid files
      val invalidFile = File.createTempFile("bad_img_", ".png", context.cacheDir).apply {
        writeText("corrupted header bytes")
      }
      assertNull(editor.decodeSafeBitmap(invalidFile.absolutePath, maxDimensionPx = 256))

      val largeFile = File.createTempFile("large_img_", ".png", context.cacheDir)
      val largeBmp = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.MAGENTA)
      }
      FileOutputStream(largeFile).use { largeBmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
      largeBmp.recycle()

      val safeBmp = editor.decodeSafeBitmap(largeFile.absolutePath, maxDimensionPx = 300)
      assertNotNull(safeBmp)
      assertTrue((safeBmp?.width ?: 0) <= 300)
      assertTrue((safeBmp?.height ?: 0) <= 300)
      safeBmp?.recycle()
    }
}
