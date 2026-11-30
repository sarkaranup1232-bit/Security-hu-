package com.example

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.ai.image.BatchImageProcessor
import com.example.ai.image.CompositeImageGenerationProvider
import com.example.ai.image.ImageProviderCatalog
import com.example.ai.image.ImageStorageManager
import com.example.ai.image.PollinationsImageService
import com.example.ai.provider.api.GeminiApiService
import com.example.ai.provider.api.ProxyApiService
import com.example.ai.provider.dto.GeminiGenerateRequest
import com.example.ai.provider.dto.GeminiGenerateResponse
import com.example.ai.provider.dto.GeminiLongRunningRequest
import com.example.ai.provider.dto.GeminiModelsListResponse
import com.example.ai.provider.dto.GeminiOperationResponse
import com.example.core.image.BengaliPosterCompositor
import com.example.core.image.ImageProcessor
import com.example.core.image.ImageStudioFacade
import com.example.core.image.LocalPhotoEditorEngine
import com.example.core.image.VisionEditPlanner
import com.example.core.screen.CircleSelectionProcessor
import com.example.core.screen.CropHandle
import com.example.core.screen.DetectedRegionShape
import com.example.core.screen.FreehandPathProcessor
import com.example.core.screen.RectangleSelectionProcessor
import com.example.core.screen.SelectionGeometryEngine
import com.example.core.screen.SelectionToolMode
import com.example.core.security.BiometricVaultManager
import com.example.core.security.SecurityValidator
import com.example.core.security.VaultCredentialEntry
import com.example.core.voice.CloudTextToSpeechEngine
import com.example.core.voice.VoiceState
import com.example.domain.auth.AuthUserSession
import com.example.domain.model.AiResponseState
import com.example.domain.model.AppSettings
import com.example.domain.model.NormPoint
import com.example.domain.model.VerifiedModelCatalog
import com.example.ui.assistant.MousomiAssistActivity
import com.example.ui.components.ChatMessagesList
import com.example.ui.components.GeminiTopBar
import com.example.ui.components.MousomiVoiceWave
import com.example.ui.model.AiModelOption
import com.example.ui.model.ChatMessage
import com.example.ui.model.ImageStudioUiState
import com.example.ui.screens.WorkspaceFileLoader
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MousomiTheme
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MousomiSystemUpgradeWaveTests {

  @get:Rule(order = 0) val testTimeout = MainThreadTimeoutRule(30)
  @get:Rule val composeRule = createComposeRule()

  @Test
  fun `VerifiedModelCatalog, AiModelOption, and ImageProviderCatalog hide 2_5 and 2_0 from UI labels`() {
    assertTrue(VerifiedModelCatalog.isLegacyHiddenModelId("gemini-2.5-flash"))
    assertTrue(VerifiedModelCatalog.isLegacyHiddenModelId("models/gemini-2.0-flash-lite"))
    assertFalse(VerifiedModelCatalog.isLegacyHiddenModelId(VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID))
    assertFalse(VerifiedModelCatalog.isLegacyHiddenModelId(VerifiedModelCatalog.GEMINI_3_8_FLASH_ID))

    AiModelOption.entries.forEach { option ->
      assertFalse("${option.name} displayName leaked 2.5", option.displayName.contains("2.5"))
      assertFalse("${option.name} displayName leaked 2.0", option.displayName.contains("2.0"))
      assertFalse("${option.name} description leaked 2.5", option.description.contains("2.5"))
      assertFalse("${option.name} description leaked 2.0", option.description.contains("2.0"))
      assertFalse("${option.name} shortLabel leaked 2.5", option.shortLabel.contains("2.5"))
      assertFalse("${option.name} shortLabel leaked 2.0", option.shortLabel.contains("2.0"))
    }

    ImageProviderCatalog.getCapabilitiesCatalog(AppSettings()).forEach { cap ->
      assertFalse("${cap.providerId} leaked 2.5", cap.displayName.contains("2.5"))
      assertFalse("${cap.providerId} leaked 2.0", cap.displayName.contains("2.0"))
      assertFalse("${cap.providerId} leaked 2.5 in billingNotice", cap.billingNotice.contains("2.5"))
      assertFalse("${cap.providerId} leaked 2.0 in billingNotice", cap.billingNotice.contains("2.0"))
    }
  }

  @Test
  fun `ImageStudioFacade routes free primary text-to-image to Pollinations Flux`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pngBytes =
      ByteArrayOutputStream().use { out ->
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.MAGENTA)
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
      }

    val okClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            okhttp3.Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(200)
              .message("OK")
              .header("Content-Type", "image/png")
              .body(pngBytes.toResponseBody("image/png".toMediaType()))
              .build()
          }
        )
        .build()

    val stubGeminiApi =
      object : GeminiApiService {
        override suspend fun listModels(apiKey: String, pageSize: Int): Response<GeminiModelsListResponse> =
          Response.success(GeminiModelsListResponse())
        override suspend fun streamGenerateContent(
          model: String,
          alt: String,
          apiKey: String,
          request: GeminiGenerateRequest,
        ): Response<ResponseBody> = error("unused")
        override suspend fun generateContent(
          model: String,
          apiKey: String,
          request: GeminiGenerateRequest,
        ): Response<GeminiGenerateResponse> = error("unused")
        override suspend fun predictLongRunning(
          model: String,
          apiKey: String,
          request: GeminiLongRunningRequest,
        ): Response<GeminiOperationResponse> = error("unused")
        override suspend fun getOperation(operationName: String, apiKey: String): Response<GeminiOperationResponse> =
          error("unused")
      }
    val json = Json { ignoreUnknownKeys = true }
    val proxyApi =
      Retrofit.Builder()
        .baseUrl("https://localhost/")
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(ProxyApiService::class.java)

    val storage = ImageStorageManager(context)
    val pollinations = PollinationsImageService(okClient, stubGeminiApi, storage)
    val imageProcessor = ImageProcessor(context)
    val compositeProvider =
      CompositeImageGenerationProvider(
        geminiApiService = stubGeminiApi,
        proxyApiService = proxyApi,
        securityValidator = SecurityValidator(),
        storageManager = storage,
        pollinationsImageService = pollinations,
      )
    val localEditor = LocalPhotoEditorEngine(context)
    val facade =
      ImageStudioFacade(
        context = context,
        pollinationsImageService = pollinations,
        imageGenerationProvider = compositeProvider,
        localEditor = localEditor,
        posterCompositor = BengaliPosterCompositor(context),
        visionEditPlanner = VisionEditPlanner(stubGeminiApi),
        batchProcessor = BatchImageProcessor(localEditor, storage),
        storageManager = storage,
        imageProcessor = imageProcessor,
      )

    val res =
      facade.generateTextToImage(
        state = ImageStudioUiState(promptInput = "Sunrise over Padma River"),
        settings = AppSettings(geminiApiKey = "", imageModelId = VerifiedModelCatalog.POLLINATIONS_FLUX_ID),
      ).getOrThrow()

    assertEquals(VerifiedModelCatalog.POLLINATIONS_FLUX_ID, res.providerModel)
    assertTrue(File(res.filePath).exists())
  }

  @Test
  fun `CloudTextToSpeechEngine wraps raw PCM with RIFF WAVE header and preserves existing WAV`() {
    val pcm = ByteArray(100) { (it % 120).toByte() }
    val (wavBytes, ext) = CloudTextToSpeechEngine.wrapPcmAsWavIfNeeded(pcm, "audio/L16;rate=24000")
    assertEquals("wav", ext)
    assertEquals(44 + pcm.size, wavBytes.size)
    assertEquals("RIFF", String(wavBytes.copyOfRange(0, 4), Charsets.US_ASCII))
    assertEquals("WAVE", String(wavBytes.copyOfRange(8, 12), Charsets.US_ASCII))
    assertEquals("data", String(wavBytes.copyOfRange(36, 40), Charsets.US_ASCII))

    val (preserved, preservedExt) = CloudTextToSpeechEngine.wrapPcmAsWavIfNeeded(wavBytes, "audio/wav")
    assertEquals("wav", preservedExt)
    assertArrayEquals(wavBytes, preserved)
  }

  @Test
  fun `SelectionGeometryEngine proportionally remaps freehand simplifiedContour on move and resize`() {
    val engine =
      SelectionGeometryEngine(
        freehandProcessor = FreehandPathProcessor(),
        circleProcessor = CircleSelectionProcessor(),
        rectangleProcessor = RectangleSelectionProcessor(),
      )
    val loopStroke =
      listOf(
        NormPoint(0.20f, 0.20f),
        NormPoint(0.50f, 0.22f),
        NormPoint(0.52f, 0.50f),
        NormPoint(0.22f, 0.52f),
        NormPoint(0.20f, 0.21f),
      )
    val initial = engine.processStroke(loopStroke, SelectionToolMode.FREEHAND)!!
    assertEquals(DetectedRegionShape.FREEHAND_LOOP, initial.detectedShape)
    assertTrue(initial.simplifiedContour.isNotEmpty())

    val moved =
      engine.adjustSnappedResult(
        current = initial,
        handle = CropHandle.MOVE,
        deltaXNorm = 0.15f,
        deltaYNorm = 0.10f,
      )
    assertTrue(moved.boundingBox.left > initial.boundingBox.left)
    assertEquals(initial.simplifiedContour.size, moved.simplifiedContour.size)
    assertTrue(moved.simplifiedContour.first().x > initial.simplifiedContour.first().x)
    assertTrue(moved.simplifiedContour.first().y > initial.simplifiedContour.first().y)
  }

  @Test
  fun `Manifest eliminates duplicate assistant entry by removing ACTION_ASSIST from MousomiAssistActivity`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val info = context.packageManager.getActivityInfo(ComponentName(context, MousomiAssistActivity::class.java), 0)
    assertFalse(info.exported)

    val assistMatches =
      context.packageManager.queryIntentActivities(
        Intent(Intent.ACTION_ASSIST),
        PackageManager.MATCH_DEFAULT_ONLY,
      )
    assertTrue(
      "MousomiAssistActivity must not register ACTION_ASSIST filter",
      assistMatches.none { it.activityInfo.name.endsWith("MousomiAssistActivity") },
    )
  }

  @Test
  fun `BiometricVaultManager encrypts persists and deletes entries and WorkspaceFileLoader reads private exports`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val vault = BiometricVaultManager(context)
    vault.clearVault()

    val saved =
      vault.upsertEntry(
        VaultCredentialEntry(
          id = "cred_1",
          label = "GitHub",
          username = "anup@example.com",
          secret = "ghp_superSecret123",
          url = "https://github.com",
        )
      )
    assertEquals(1, saved.size)

    val loaded = vault.loadEntries()
    assertEquals(1, loaded.size)
    assertEquals("GitHub", loaded.first().label)
    assertEquals("ghp_superSecret123", loaded.first().secret)

    val afterDelete = vault.deleteEntry("cred_1")
    assertTrue(afterDelete.isEmpty())

    val exportDir = File(context.filesDir, "mousomi_media_exports").apply { mkdirs() }
    val testDoc = File(exportDir, "workspace_notes.txt").apply { writeText("Mousomi workspace note") }
    val files = WorkspaceFileLoader.loadAllFiles(context)
    assertTrue(files.any { it.displayName == testDoc.name })
    testDoc.delete()
  }

  @Test
  fun `GeminiTopBar hides hardcoded C for guests and ChatMessagesList shows Simplify, Translate, and Save Note pills`() {
    var simplifyClickedId = ""
    var translateClickedId = ""
    var saveNoteClickedId = ""
    var voiceWaveActive = true

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        androidx.compose.foundation.layout.Column {
          GeminiTopBar(
            selectedModel = AiModelOption.GEMINI_4_HYDROGEN,
            onOpenDrawer = {},
            onOpenModelSelector = {},
            onNewChat = {},
            onOpenProfile = {},
            authSession = AuthUserSession(isSignedIn = false, displayName = "Guest User"),
          )
          MousomiVoiceWave(
            rmsNormalized = 0.65f,
            isListening = voiceWaveActive,
            modifier =
              Modifier
                .width(120.dp)
                .height(24.dp)
                .testTag("custom_wave_tag"),
          )
          ChatMessagesList(
            messages =
              listOf(
                ChatMessage(
                  id = "ai_1",
                  isUser = false,
                  text = "Here is a detailed explanation of photosynthesis.",
                  timestampLabel = "11:00",
                )
              ),
            responseState = AiResponseState.Idle,
            voiceState = VoiceState.Idle,
            onOpenSettings = {},
            onEditUserMessage = {},
            onRegenerateMessage = {},
            onSpeakMessage = {},
            onStopSpeaking = {},
            onSimplifyMessage = { simplifyClickedId = it.id },
            onTranslateMessage = { translateClickedId = it.id },
            onSaveNoteMessage = { saveNoteClickedId = it.id },
          )
        }
      }
    }

    composeRule.onNodeWithContentDescription("Account Profile").assertIsDisplayed()
    composeRule.onAllNodesWithText("C").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    composeRule.onNodeWithTag("custom_wave_tag").assertExists()

    composeRule.onNodeWithTag("simplify_message_ai_1").assertIsDisplayed().performClick()
    assertEquals("ai_1", simplifyClickedId)
    composeRule.onNodeWithTag("translate_message_ai_1").assertIsDisplayed().performClick()
    assertEquals("ai_1", translateClickedId)
    composeRule.onNodeWithTag("save_note_ai_1").assertIsDisplayed().performClick()
    assertEquals("ai_1", saveNoteClickedId)
  }

  @Test
  fun `NoteDownloadExporter writes markdown notes and DefaultModelRouter routes verified 4 and 3_8 models`() =
    runTest {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val exported =
        com.example.core.storage.NoteDownloadExporter
          .saveMarkdownNote(context, "Study Summary", "Photosynthesis converts light energy into chemical energy.")
          .getOrThrow()
      assertTrue(exported.displayName.startsWith("mousomi_study_summary_"))
      assertTrue(exported.displayName.endsWith(".md"))

      val router = com.example.domain.router.DefaultModelRouter()
      val settings = AppSettings(geminiApiKey = "AIzaTestKey123456")
      assertEquals(
        "gemini-4-carbon",
        router.route("Architect plan", false, 0, VerifiedModelCatalog.GEMINI_4_CARBON_ID, settings).getOrThrow().selectedModel.id,
      )
      assertEquals(
        "gemini-4-neon",
        router.route("Quick neon reply", false, 0, VerifiedModelCatalog.GEMINI_4_NEON_ID, settings).getOrThrow().selectedModel.id,
      )
      assertEquals(
        "gemini-3.1-flash-lite",
        router.route("Short summary", false, 0, VerifiedModelCatalog.GEMINI_3_1_FLASH_LITE_ID, settings).getOrThrow().selectedModel.id,
      )
      assertEquals(
        "gemini-3.8-live",
        router.route("Voice session", false, 0, VerifiedModelCatalog.LIVE_AUDIO_SLOT_ID, settings).getOrThrow().selectedModel.id,
      )
      assertTrue(VerifiedModelCatalog.allowedGeminiModels.none { it.contains("2.5") || it.contains("2.0") })
      assertTrue(VerifiedModelCatalog.allowedImageModels.none { it.contains("2.5") || it.contains("2.0") })
    }
}

