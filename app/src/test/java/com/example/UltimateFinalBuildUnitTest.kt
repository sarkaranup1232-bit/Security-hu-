package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.ai.provider.AiChatRequest
import com.example.ai.provider.AiProvider
import com.example.ai.provider.AiStreamEvent
import com.example.core.network.AiProviderException
import com.example.core.security.ClientRateLimiter
import com.example.core.security.SecurityValidator
import com.example.domain.auth.AuthUserSession
import com.example.domain.model.AiResponseState
import com.example.domain.model.AppSettings
import com.example.domain.model.ProviderType
import com.example.domain.model.VerifiedModelCatalog
import com.example.domain.orchestrator.DefaultAiOrchestrator
import com.example.domain.orchestrator.OrchestrationEvent
import com.example.domain.orchestrator.OrchestrationRequest
import com.example.domain.professions.DomainToolsEngine
import com.example.domain.professions.ProfessionCatalog
import com.example.domain.professions.ProfessionCategory
import com.example.domain.professions.SafetyDisclaimerType
import com.example.domain.repository.SettingsRepository
import com.example.domain.router.DefaultModelRouter
import com.example.ui.components.DomainToolsBottomSheet
import com.example.ui.components.GeminiWelcomeCanvas
import com.example.ui.screens.ProfessionsHubScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MousomiTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UltimateFinalBuildUnitTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `profession catalog contains 250 plus unique professions with all 25 core professions and safety disclaimers`() {
    val all = ProfessionCatalog.allProfessions
    assertTrue("Expected at least 250 professions, found ${all.size}", all.size >= 250)
    assertEquals("Expected zero duplicate profession IDs", all.size, all.map { it.id }.distinct().size)

    val core = all.filter { it.isFeaturedCore25 }
    assertEquals(25, core.size)
    assertTrue(core.all { it.englishTitle.isNotBlank() && it.bengaliTitle.isNotBlank() })

    // Bilingual search works for both English and Bengali queries
    val civilSearch = ProfessionCatalog.search("সিভিল")
    assertTrue(civilSearch.any { it.id == "core_civil_engineer" })

    val astroSearch = ProfessionCatalog.search("জ্যোতিষ")
    assertTrue(astroSearch.any { it.category == ProfessionCategory.ASTROLOGY_DIVINATION })
    assertTrue(astroSearch.all { it.disclaimer == SafetyDisclaimerType.PREDICTIVE_ASTROLOGY })

    val docSearch = ProfessionCatalog.search("General Physician")
    val doc = docSearch.firstOrNull { it.id == "core_general_physician" }
    assertNotNull(doc)
    assertEquals(SafetyDisclaimerType.MEDICAL, doc?.disclaimer)

    // Interactive offline tools: Civil estimator & EMI/SIP math
    val civilEst = DomainToolsEngine.calculateCivilEstimate(lengthFt = 20.0, widthFt = 15.0, thicknessInches = 6.0)
    assertEquals(300.0, civilEst.areaSqFt, 0.01)
    assertEquals(150.0, civilEst.wetVolumeCuFt, 0.01)
    assertTrue(civilEst.cementBags > 30.0)

    val finEst = DomainToolsEngine.calculateEmiAndSip(
      loanPrincipal = 1_000_000.0,
      annualRatePercent = 9.0,
      tenureYears = 10,
      monthlySipAmount = 5_000.0,
      sipAnnualReturnPercent = 12.0,
    )
    assertTrue(finEst.monthlyEmi in 12_000.0..13_500.0)
    assertTrue(finEst.sipFutureValue > finEst.sipTotalInvested)

    val brief = DomainToolsEngine.buildPrefillPrompt(
      profession = doc!!,
      toolSummary = "Checked vitals",
      checkedItems = listOf("Check urgent red-flags"),
      customNotes = "Mild fever since yesterday",
    )
    assertTrue(brief.contains("General Physician"))
    assertTrue(brief.contains("Mild fever since yesterday"))
  }

  @Test
  fun `ProfessionsHubScreen filters by search and category and opens DomainToolsBottomSheet`() {
    var pickedId: String? = null
    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        ProfessionsHubScreen(
          activeProfessionId = null,
          onSelectProfessionAndOpenTools = { pickedId = it.id },
          onClearActiveProfession = {},
          onBack = {},
        )
      }
    }

    composeRule.onNodeWithTag("professions_search_input").performTextInput("Civil Engineer")
    composeRule.onNodeWithTag("profession_card_core_civil_engineer").performScrollTo().assertIsDisplayed().performClick()
    assertEquals("core_civil_engineer", pickedId)

    var prefilled = ""
    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        val civil = ProfessionCatalog.findById("core_civil_engineer")!!
        DomainToolsBottomSheet(
          profession = civil,
          isActivePersona = true,
          onSetActivePersona = {},
          onClearActivePersona = {},
          onPrefillChatPrompt = { prefilled = it },
          onDismiss = {},
        )
      }
    }

    composeRule.onNodeWithTag("civil_estimate_result").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("prefill_domain_chat_button").performScrollTo().performClick()
    assertTrue(prefilled.contains("Civil Engineer"))
  }

  @Test
  fun `AuthUserSession extracts Surname for Google users and uses Hello without HACKER in Guest mode`() {
    val googleWithFamily =
      AuthUserSession(
        isSignedIn = true,
        displayName = "Anup Sarkar",
        familyName = "Sarkar",
        email = "anup@example.com",
      )
    assertEquals("Sarkar", googleWithFamily.extractSurname())
    assertEquals("Hello, Sarkar", googleWithFamily.spokenActivationGreeting())

    val googleNameOnly =
      AuthUserSession(
        isSignedIn = true,
        displayName = "Mousomi Roy Chowdhury",
        familyName = null,
      )
    assertEquals("Chowdhury", googleNameOnly.extractSurname())
    assertEquals("Hello, Chowdhury", googleNameOnly.spokenActivationGreeting())

    val guest = AuthUserSession(isSignedIn = false, displayName = "Guest User")
    assertNull(guest.extractSurname())
    assertEquals("Hello", guest.spokenActivationGreeting())

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        GeminiWelcomeCanvas(
          suggestions = emptyList(),
          onSuggestionClick = {},
          authSession = googleWithFamily,
        )
      }
    }
    composeRule.onNodeWithText("Hello,").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Sarkar").performScrollTo().assertIsDisplayed()
    composeRule.onAllNodesWithText("HACKER").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
  }

  @Test
  fun `VerifiedModelCatalog and DefaultAiOrchestrator enforce strict whitelist and automatic 429 failover`() =
    runTest {
      assertEquals(
        setOf(
          "gemini-2.5-flash",
          "gemini-2.5-pro",
          "gemini-2.5-flash-native-audio-preview-12-2025",
          "gemini-2.5-flash-image",
        ),
        VerifiedModelCatalog.allowedGeminiModels,
      )
      assertEquals(
        setOf(
          "llama-3.3-70b-versatile",
          "llama-3.1-8b-instant",
          "llama-3.2-11b-vision-preview",
          "whisper-large-v3-turbo",
        ),
        VerifiedModelCatalog.allowedGroqModels,
      )
      assertEquals(
        setOf("@cf/black-forest-labs/flux-1-schnell", "gemini-2.5-flash-image"),
        VerifiedModelCatalog.allowedImageModels,
      )

      val router = DefaultModelRouter()
      val dualSettings =
        AppSettings(
          geminiApiKey = "AIzaTestKey123456",
          groqApiKey = "gsk_TestKey123456",
        )
      val autoDecision = router.route("Summarize Kotlin coroutines", false, 0, VerifiedModelCatalog.MOUSOMI_AUTO_SLOT_ID, dualSettings).getOrThrow()
      assertEquals("gemini-2.5-flash", autoDecision.selectedModel.id)

      val groqVision = router.route("What is in this photo?", true, 1, VerifiedModelCatalog.MOUSOMI_AUTO_SLOT_ID, AppSettings(groqApiKey = "gsk_TestKey123456")).getOrThrow()
      assertEquals("llama-3.2-11b-vision-preview", groqVision.selectedModel.id)

      val settingsRepo =
        object : SettingsRepository {
          private val flow = MutableStateFlow(dualSettings)
          override fun observeSettings(): Flow<AppSettings> = flow
          override suspend fun getSettingsSnapshot(): AppSettings = flow.value
          override suspend fun saveSettings(settings: AppSettings) {
            flow.value = settings
          }
        }

      val failingGemini =
        object : AiProvider {
          override val providerType: ProviderType = ProviderType.GEMINI
          override fun streamChat(request: AiChatRequest): Flow<AiStreamEvent> = flow {
            throw AiProviderException("Quota 429 exceeded", httpStatusCode = 429, isRetryable = true)
          }
        }
      val backupGroq =
        object : AiProvider {
          override val providerType: ProviderType = ProviderType.GROQ
          override fun streamChat(request: AiChatRequest): Flow<AiStreamEvent> = flow {
            emit(AiStreamEvent.Delta("Recovered via Groq 70B backup."))
            emit(AiStreamEvent.Completed)
          }
        }

      val orchestrator =
        DefaultAiOrchestrator(
          modelRouter = router,
          settingsRepository = settingsRepo,
          securityValidator = SecurityValidator(),
          rateLimiter = ClientRateLimiter(),
          providers = mapOf(ProviderType.GEMINI to failingGemini, ProviderType.GROQ to backupGroq),
          tools = emptySet(),
        )

      val events =
        orchestrator.processMessage(
          OrchestrationRequest(
            conversationId = "conv_failover",
            userPrompt = "Explain clean architecture",
            historyMessages = emptyList(),
            requestedModelId = VerifiedModelCatalog.MOUSOMI_AUTO_SLOT_ID,
          )
        ).toList()

      val thinkingDetails =
        events.filterIsInstance<OrchestrationEvent.StateChanged>()
          .map { it.state }
          .filterIsInstance<AiResponseState.Thinking>()
          .map { it.detail }
      assertTrue(thinkingDetails.any { it.contains("Switched to Groq Backup") })

      val completed =
        events.filterIsInstance<OrchestrationEvent.StateChanged>()
          .map { it.state }
          .filterIsInstance<AiResponseState.Completed>()
          .lastOrNull()
      assertNotNull(completed)
      assertEquals("Recovered via Groq 70B backup.", completed?.fullText)
      assertFalse(completed?.modelName.isNullOrBlank())
    }
}
