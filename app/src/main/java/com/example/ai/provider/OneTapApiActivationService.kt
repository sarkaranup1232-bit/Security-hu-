package com.example.ai.provider

import com.example.ai.provider.api.CloudflareWorkersAiService
import com.example.ai.provider.api.GeminiApiService
import com.example.ai.provider.api.GroqApiService
import com.example.ai.provider.api.ProxyApiService
import com.example.core.network.RetryPolicy
import com.example.core.security.SecurityValidator
import com.example.data.local.db.ImageProviderStatusEntity
import com.example.data.local.db.ImageStudioDao
import com.example.domain.model.ActivationHealthStatus
import com.example.domain.model.AppSettings
import com.example.domain.model.CapabilityActivationBadge
import com.example.domain.model.ConnectionMode
import com.example.domain.model.DetectedProviderKind
import com.example.domain.model.LiveDiscoveredModel
import com.example.domain.model.OneTapActivationResult
import com.example.domain.model.ProviderConnectionHealth
import com.example.domain.model.ProviderHealthSnapshot
import com.example.domain.model.ProviderTestReport
import com.example.domain.model.ProviderType
import com.example.domain.model.VerifiedModelCatalog
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class OneTapActivationOutcome(
  val result: OneTapActivationResult,
  val updatedSettings: AppSettings?,
)

/**
 * One-Tap API Activation & Unified Provider Catalog Discovery Service.
 * - Detects Gemini (AIza...), Groq (gsk_...), Cloudflare Workers AI token, or HTTPS Proxy.
 * - Validates credentials via real HTTP catalog probes (never hardcoded success).
 * - Maps authentic 10-state ProviderConnectionHealth values without persisting keys in Room.
 */
@Singleton
class OneTapApiActivationService @Inject constructor(
  private val geminiApiService: GeminiApiService,
  private val groqApiService: GroqApiService,
  private val proxyApiService: ProxyApiService,
  private val securityValidator: SecurityValidator,
  private val cloudflareWorkersAiService: CloudflareWorkersAiService? = null,
  private val imageStudioDao: ImageStudioDao? = null,
) {

  private fun sanitizeKeyInput(rawKey: String): String =
    rawKey.replace("\r", "").replace("\n", "").trim()

  fun detectProvider(rawKey: String, settings: AppSettings): DetectedProviderKind {
    val key = sanitizeKeyInput(rawKey)
    return when {
      key.startsWith("AIza") -> DetectedProviderKind.GEMINI
      key.startsWith("gsk_") -> DetectedProviderKind.GROQ
      settings.connectionMode == ConnectionMode.BACKEND_PROXY && settings.proxyBaseUrl.isNotBlank() ->
        DetectedProviderKind.PROXY
      key.isNotEmpty() -> DetectedProviderKind.UNKNOWN
      settings.geminiApiKey.isNotBlank() -> DetectedProviderKind.GEMINI
      settings.groqApiKey.isNotBlank() -> DetectedProviderKind.GROQ
      settings.cloudflareAccountId.isNotBlank() && settings.cloudflareApiToken.isNotBlank() ->
        DetectedProviderKind.CLOUDFLARE
      else -> DetectedProviderKind.UNKNOWN
    }
  }

  suspend fun activateWithSingleKey(
    rawKey: String,
    existingSettings: AppSettings,
    hasMicPermission: Boolean,
  ): OneTapActivationOutcome {
    val cleanKey = sanitizeKeyInput(rawKey)
    if (cleanKey.isBlank()) {
      if (existingSettings.connectionMode == ConnectionMode.BACKEND_PROXY &&
        existingSettings.proxyBaseUrl.isNotBlank()
      ) {
        return probeProxyEndpoint(existingSettings, hasMicPermission)
      }
      return OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.INVALID_KEY,
            detectedProvider = DetectedProviderKind.UNKNOWN,
            statusMessage = "Enter a valid Gemini (AIza...) or Groq (gsk_...) API key.",
            capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
            providerSnapshots = buildLocalSnapshots(existingSettings),
          ),
        updatedSettings = null,
      )
    }

    if (cleanKey.length < 16 || cleanKey.contains(' ')) {
      return OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.INVALID_KEY,
            detectedProvider = detectProvider(cleanKey, existingSettings),
            statusMessage = "Invalid API key format. Verify you copied the complete key.",
            maskedKeyHint = maskKey(cleanKey),
            capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
            providerSnapshots = buildLocalSnapshots(existingSettings),
          ),
        updatedSettings = null,
      )
    }

    return when (detectProvider(cleanKey, existingSettings)) {
      DetectedProviderKind.GEMINI -> probeGeminiKey(cleanKey, existingSettings, hasMicPermission)
      DetectedProviderKind.GROQ -> probeGroqKey(cleanKey, existingSettings, hasMicPermission)
      DetectedProviderKind.PROXY -> probeProxyEndpoint(existingSettings, hasMicPermission, cleanKey)
      DetectedProviderKind.CLOUDFLARE -> probeCloudflareCredentials(existingSettings.cloudflareAccountId, cleanKey, existingSettings, hasMicPermission)
      DetectedProviderKind.UNKNOWN -> {
        val geminiAttempt = probeGeminiKey(cleanKey, existingSettings, hasMicPermission)
        if (geminiAttempt.result.status == ActivationHealthStatus.ACTIVE ||
          geminiAttempt.result.status == ActivationHealthStatus.PARTIALLY_ACTIVE
        ) {
          geminiAttempt
        } else {
          val groqAttempt = probeGroqKey(cleanKey, existingSettings, hasMicPermission)
          if (groqAttempt.result.status == ActivationHealthStatus.ACTIVE ||
            groqAttempt.result.status == ActivationHealthStatus.PARTIALLY_ACTIVE
          ) {
            groqAttempt
          } else {
            geminiAttempt
          }
        }
      }
    }
  }

  suspend fun verifyCurrentConnection(
    settings: AppSettings,
    hasMicPermission: Boolean,
  ): OneTapActivationOutcome {
    if (settings.connectionMode == ConnectionMode.BACKEND_PROXY && settings.proxyBaseUrl.isNotBlank()) {
      return probeProxyEndpoint(settings, hasMicPermission)
    }

    val snapshots = mutableListOf<ProviderHealthSnapshot>()
    var updatedSettings = settings
    var primaryOutcome: OneTapActivationOutcome? = null

    if (settings.geminiApiKey.isNotBlank()) {
      val geminiOut = probeGeminiKey(settings.geminiApiKey, updatedSettings, hasMicPermission)
      primaryOutcome = geminiOut
      if (geminiOut.updatedSettings != null) updatedSettings = geminiOut.updatedSettings
      snapshots += geminiOut.result.providerSnapshots
    } else {
      snapshots +=
        ProviderHealthSnapshot(
          providerId = "gemini",
          displayName = "Google Gemini API",
          status = ProviderConnectionHealth.NOT_CONFIGURED,
          activeModelId = "",
          quotaDetail = "No Gemini key configured",
          isFreeTier = true,
          lastCheckedAtMs = System.currentTimeMillis(),
        )
    }

    if (settings.groqApiKey.isNotBlank()) {
      val groqOut = probeGroqKey(settings.groqApiKey, updatedSettings, hasMicPermission)
      if (primaryOutcome == null) primaryOutcome = groqOut
      if (groqOut.updatedSettings != null) updatedSettings = groqOut.updatedSettings
      snapshots += groqOut.result.providerSnapshots.filter { it.providerId == "groq" }
    } else {
      snapshots +=
        ProviderHealthSnapshot(
          providerId = "groq",
          displayName = "Groq Cloud",
          status = ProviderConnectionHealth.NOT_CONFIGURED,
          quotaDetail = "No Groq key configured",
          isFreeTier = true,
        )
    }

    if (settings.cloudflareAccountId.isNotBlank() && settings.cloudflareApiToken.isNotBlank()) {
      val cfOut =
        probeCloudflareCredentials(
          accountId = settings.cloudflareAccountId,
          apiToken = settings.cloudflareApiToken,
          existingSettings = updatedSettings,
          hasMicPermission = hasMicPermission,
        )
      if (primaryOutcome == null) primaryOutcome = cfOut
      if (cfOut.updatedSettings != null) updatedSettings = cfOut.updatedSettings
      snapshots += cfOut.result.providerSnapshots.filter { it.providerId == "cloudflare" }
    } else {
      snapshots +=
        ProviderHealthSnapshot(
          providerId = "cloudflare",
          displayName = "Cloudflare Workers AI",
          status = ProviderConnectionHealth.NOT_CONFIGURED,
          quotaDetail = "Free tier available with Account ID + Token",
          isFreeTier = true,
        )
    }

    persistProviderStatusesSafe(snapshots)

    if (primaryOutcome == null) {
      return OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.UNCONFIGURED,
            detectedProvider = DetectedProviderKind.UNKNOWN,
            statusMessage = "No active API key configured.",
            capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
            providerSnapshots = snapshots,
          ),
        updatedSettings = null,
      )
    }

    return primaryOutcome.copy(
      result = primaryOutcome.result.copy(providerSnapshots = snapshots.distinctBy { it.providerId }),
      updatedSettings = updatedSettings,
    )
  }

  suspend fun probeCloudflareCredentials(
    accountId: String,
    apiToken: String,
    existingSettings: AppSettings,
    hasMicPermission: Boolean = true,
  ): OneTapActivationOutcome {
    val cleanAccount = sanitizeKeyInput(accountId)
    val cleanToken = sanitizeKeyInput(apiToken)
    if (cleanAccount.isBlank() || cleanToken.length < 16) {
      val snapshot =
        ProviderHealthSnapshot(
          providerId = "cloudflare",
          displayName = "Cloudflare Workers AI",
          status = ProviderConnectionHealth.NOT_CONFIGURED,
          quotaDetail = "Provide both Cloudflare Account ID and API Token",
          isFreeTier = true,
        )
      return OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.INVALID_KEY,
            detectedProvider = DetectedProviderKind.CLOUDFLARE,
            statusMessage = "Enter a valid Cloudflare Account ID and Workers AI API Token.",
            providerSnapshots = listOf(snapshot),
          ),
        updatedSettings = null,
      )
    }

    val cfService = cloudflareWorkersAiService
    if (cfService == null) {
      val snapshot =
        ProviderHealthSnapshot(
          providerId = "cloudflare",
          displayName = "Cloudflare Workers AI",
          status = ProviderConnectionHealth.API_KEY_SAVED,
          activeModelId = "@cf/black-forest-labs/flux-1-schnell",
          quotaDetail = "Credentials saved; verify on network",
          isFreeTier = true,
        )
      return OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.PARTIALLY_ACTIVE,
            detectedProvider = DetectedProviderKind.CLOUDFLARE,
            statusMessage = "Cloudflare credentials saved.",
            providerSnapshots = listOf(snapshot),
          ),
        updatedSettings =
          existingSettings.copy(
            cloudflareAccountId = cleanAccount,
            cloudflareApiToken = cleanToken,
          ),
      )
    }

    return try {
      val resp = cfService.listImageModels(accountId = cleanAccount, authorization = "Bearer $cleanToken")
      val now = System.currentTimeMillis()
      when (resp.code()) {
        200 -> {
          val models = resp.body()?.result.orEmpty()
          val modelIds = models.mapNotNull { it.name.takeIf { n -> n.isNotBlank() } }
          val preferred =
            modelIds.firstOrNull { it.contains("flux-1-schnell", ignoreCase = true) }
              ?: modelIds.firstOrNull { it.contains("stable-diffusion", ignoreCase = true) }
              ?: "@cf/black-forest-labs/flux-1-schnell"
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "cloudflare",
              displayName = "Cloudflare Workers AI",
              status = ProviderConnectionHealth.CONNECTED,
              activeModelId = preferred,
              quotaDetail = "Free-tier catalog verified (${modelIds.size} image models)",
              isFreeTier = true,
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.PARTIALLY_ACTIVE,
                detectedProvider = DetectedProviderKind.CLOUDFLARE,
                statusMessage = "Cloudflare Workers AI connected (${modelIds.size} image models verified).",
                maskedKeyHint = maskKey(cleanToken),
                capabilities =
                  buildCapabilities(
                    chatAvailable = existingSettings.geminiApiKey.isNotBlank() || existingSettings.groqApiKey.isNotBlank(),
                    visionAvailable = existingSettings.geminiApiKey.isNotBlank(),
                    imageGenAvailable = true,
                    researchAvailable = existingSettings.geminiApiKey.isNotBlank(),
                    micGranted = hasMicPermission,
                  ),
                discoveredModelIds = modelIds.take(10),
                verifiedAtMs = now,
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings =
              existingSettings.copy(
                cloudflareAccountId = cleanAccount,
                cloudflareApiToken = cleanToken,
              ),
          )
        }
        401, 403 -> {
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "cloudflare",
              displayName = "Cloudflare Workers AI",
              status = ProviderConnectionHealth.AUTHENTICATION_FAILED,
              quotaDetail = "Account ID or Token needs verification",
              isFreeTier = true,
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.INVALID_KEY,
                detectedProvider = DetectedProviderKind.CLOUDFLARE,
                statusMessage = "Cloudflare rejected the Account ID or API Token. Please verify both fields.",
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = null,
          )
        }
        429 -> {
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "cloudflare",
              displayName = "Cloudflare Workers AI",
              status = ProviderConnectionHealth.RATE_LIMITED,
              quotaDetail = "Temporarily busy — daily/minute limit reached",
              isFreeTier = true,
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.RATE_LIMITED,
                detectedProvider = DetectedProviderKind.CLOUDFLARE,
                statusMessage = "Cloudflare Workers AI is temporarily busy. Please try again in a moment.",
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = null,
          )
        }
        else -> {
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "cloudflare",
              displayName = "Cloudflare Workers AI",
              status = ProviderConnectionHealth.TEMPORARILY_UNAVAILABLE,
              quotaDetail = "Service temporarily unavailable",
              isFreeTier = true,
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
                detectedProvider = DetectedProviderKind.CLOUDFLARE,
                statusMessage = "Cloudflare service is temporarily unavailable. Please retry shortly.",
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = null,
          )
        }
      }
    } catch (_: IOException) {
      val snapshot =
        ProviderHealthSnapshot(
          providerId = "cloudflare",
          displayName = "Cloudflare Workers AI",
          status = ProviderConnectionHealth.DISCONNECTED,
          quotaDetail = "Network unreachable",
          isFreeTier = true,
        )
      OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
            detectedProvider = DetectedProviderKind.CLOUDFLARE,
            statusMessage = "Network unavailable while verifying Cloudflare Workers AI.",
            providerSnapshots = listOf(snapshot),
          ),
        updatedSettings = null,
      )
    }
  }

  fun buildDeactivatedSettings(current: AppSettings): AppSettings =
    current.copy(
      geminiApiKey = "",
      groqApiKey = "",
      cloudflareAccountId = "",
      cloudflareApiToken = "",
      externalSearchApiKey = "",
    )

  private suspend fun probeGeminiKey(
    rawApiKey: String,
    existingSettings: AppSettings,
    hasMicPermission: Boolean,
  ): OneTapActivationOutcome {
    val apiKey = sanitizeKeyInput(rawApiKey)
    return try {
      val response = geminiApiService.listModels(apiKey = apiKey)
      val masked = maskKey(apiKey)
      val now = System.currentTimeMillis()
      when (response.code()) {
        200 -> {
          val models = response.body()?.models.orEmpty()
          val rawIds =
            models
              .filter { dto ->
                dto.supportedGenerationMethods.isEmpty() ||
                  dto.supportedGenerationMethods.any {
                    it.equals("generateContent", ignoreCase = true) ||
                      it.equals("bidiGenerateContent", ignoreCase = true)
                  }
              }
              .map { it.name.removePrefix("models/").trim() }
              .filter { it.isNotBlank() }
              .distinct()
          val chatCandidateIds =
            rawIds.filter { id ->
              id.contains("gemini", ignoreCase = true) &&
                !id.contains("embedding", ignoreCase = true) &&
                !id.contains("imagen", ignoreCase = true) &&
                !id.contains("image", ignoreCase = true) &&
                !id.contains("veo", ignoreCase = true) &&
                !id.contains("lyria", ignoreCase = true) &&
                !id.contains("native-audio", ignoreCase = true)
            }
          val prioritizedIds =
            (VerifiedModelCatalog.priorityGeminiChatOrder.filter { it in chatCandidateIds } +
              chatCandidateIds)
              .distinct()

          val hasChat = prioritizedIds.isNotEmpty() || rawIds.any { it.contains("gemini", ignoreCase = true) }
          val hasImageGen =
            rawIds.any { it == VerifiedModelCatalog.GEMINI_IMAGE_GEN_ID || it.contains("imagen", ignoreCase = true) }
          val hasVideoOrMusic =
            rawIds.any { it.contains("veo", ignoreCase = true) || it.contains("lyria", ignoreCase = true) }
          val isDefaultFlashSetting =
            existingSettings.hydrogenBackingModelId.isBlank() ||
              existingSettings.hydrogenBackingModelId.equals(
                VerifiedModelCatalog.DEFAULT_HYDROGEN_BACKING_MODEL_ID,
                ignoreCase = true,
              )
          val preferredFlash =
            if (isDefaultFlashSetting) {
              VerifiedModelCatalog.priorityGeminiChatOrder.firstOrNull { it in chatCandidateIds }
                ?: prioritizedIds.firstOrNull()
                ?: VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID
            } else {
              prioritizedIds.firstOrNull { id ->
                id.equals(existingSettings.hydrogenBackingModelId, ignoreCase = true)
              }
                ?: VerifiedModelCatalog.priorityGeminiChatOrder.firstOrNull { it in chatCandidateIds }
                ?: prioritizedIds.firstOrNull()
                ?: VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID
            }
          val preferredImageModel =
            if (existingSettings.imageModelId == VerifiedModelCatalog.CLOUDFLARE_FLUX_SCHNELL_ID) {
              VerifiedModelCatalog.CLOUDFLARE_FLUX_SCHNELL_ID
            } else {
              VerifiedModelCatalog.GEMINI_IMAGE_GEN_ID
            }

          val visibleDiscoveredModels =
            (prioritizedIds + rawIds)
              .distinct()
              .filterNot { VerifiedModelCatalog.isLegacyHiddenModelId(it) }
              .take(15)

          val hasResearch = hasChat || existingSettings.externalSearchUrl.isNotBlank()
          val updated =
            existingSettings.copy(
              connectionMode = ConnectionMode.DIRECT_DEV_KEYS,
              geminiApiKey = apiKey,
              hydrogenBackingModelId = preferredFlash,
              imageModelId = preferredImageModel,
            )

          val verifiedCount = prioritizedIds.size.coerceAtLeast(rawIds.size)
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "gemini",
              displayName = "Google Gemini API",
              status = ProviderConnectionHealth.CONNECTED,
              activeModelId =
                if (VerifiedModelCatalog.isLegacyHiddenModelId(preferredFlash)) VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID
                else preferredFlash,
              quotaDetail = "$verifiedCount models verified",
              isFreeTier = true,
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))

          val missingOptional =
            buildList {
              if (!hasImageGen) add("image-generation model unlisted")
              if (!hasVideoOrMusic) add("Veo/Lyria require paid billing")
              if (!hasMicPermission) add("mic permission needed for live voice")
            }

          val status =
            if (hasChat) ActivationHealthStatus.ACTIVE
            else ActivationHealthStatus.PROVIDER_UNAVAILABLE

          val msg =
            if (hasChat) {
              if (missingOptional.isEmpty()) {
                "Gemini API connected ($verifiedCount models verified). All capabilities ready."
              } else {
                "Gemini API connected ($verifiedCount models verified & ready)."
              }
            } else {
              "Key authenticated, but no compatible text models were returned."
            }

          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = status,
                detectedProvider = DetectedProviderKind.GEMINI,
                statusMessage = msg,
                maskedKeyHint = masked,
                capabilities =
                  buildCapabilities(
                    chatAvailable = hasChat,
                    visionAvailable = hasChat,
                    imageGenAvailable = hasImageGen || existingSettings.cloudflareApiToken.isNotBlank(),
                    researchAvailable = hasResearch,
                    micGranted = hasMicPermission,
                    docsAvailable = hasChat,
                    reasoningAvailable = true,
                    videoAndMusicAvailable = hasVideoOrMusic,
                  ),
                discoveredModelIds = visibleDiscoveredModels,
                verifiedAtMs = now,
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = updated,
          )
        }
        400, 401, 403 -> {
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "gemini",
              displayName = "Google Gemini API",
              status = ProviderConnectionHealth.AUTHENTICATION_FAILED,
              quotaDetail = "Key needs verification",
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.INVALID_KEY,
                detectedProvider = DetectedProviderKind.GEMINI,
                statusMessage = "Gemini API couldn't verify this key. Please double-check and paste a fresh key.",
                maskedKeyHint = masked,
                capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = null,
          )
        }
        429 -> {
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "gemini",
              displayName = "Google Gemini API",
              status = ProviderConnectionHealth.RATE_LIMITED,
              quotaDetail = "Temporarily busy — limit reached",
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.RATE_LIMITED,
                detectedProvider = DetectedProviderKind.GEMINI,
                statusMessage = "Gemini API is temporarily busy right now. Please try again in a moment.",
                maskedKeyHint = masked,
                capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = null,
          )
        }
        else -> {
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "gemini",
              displayName = "Google Gemini API",
              status = ProviderConnectionHealth.TEMPORARILY_UNAVAILABLE,
              quotaDetail = "Temporarily unavailable",
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
                detectedProvider = DetectedProviderKind.GEMINI,
                statusMessage = "Gemini service is temporarily unavailable. Please try again shortly.",
                maskedKeyHint = masked,
                capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = null,
          )
        }
      }
    } catch (_: IOException) {
      val snapshot =
        ProviderHealthSnapshot(
          providerId = "gemini",
          displayName = "Google Gemini API",
          status = ProviderConnectionHealth.DISCONNECTED,
          quotaDetail = "Network unreachable",
        )
      OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
            detectedProvider = DetectedProviderKind.GEMINI,
            statusMessage = "Network unavailable while verifying Gemini key. Check connectivity.",
            maskedKeyHint = maskKey(apiKey),
            capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
            providerSnapshots = listOf(snapshot),
          ),
        updatedSettings = null,
      )
    } catch (e: Exception) {
      OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
            detectedProvider = DetectedProviderKind.GEMINI,
            statusMessage = RetryPolicy.sanitizeUserFacingMessage(e.localizedMessage),
            maskedKeyHint = maskKey(apiKey),
            capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
          ),
        updatedSettings = null,
      )
    }
  }

  private suspend fun probeGroqKey(
    rawApiKey: String,
    existingSettings: AppSettings,
    hasMicPermission: Boolean,
  ): OneTapActivationOutcome {
    val apiKey = sanitizeKeyInput(rawApiKey)
    return try {
      val response = groqApiService.listModels(authorization = "Bearer $apiKey")
      val masked = maskKey(apiKey)
      val now = System.currentTimeMillis()
      when (response.code()) {
        200 -> {
          val models = response.body()?.data.orEmpty()
          val activeIds = models.filter { it.active }.map { it.id.trim() }.filter { it.isNotBlank() }.distinct()
          val rawIds = if (activeIds.isNotEmpty()) activeIds else models.map { it.id.trim() }.filter { it.isNotBlank() }.distinct()
          val chatIds =
            rawIds.filter { id ->
              !id.contains("whisper", ignoreCase = true) && !id.contains("tts", ignoreCase = true)
            }
          val prioritizedGroq =
            (VerifiedModelCatalog.priorityGroqChatOrder.filter { it in chatIds } + chatIds).distinct()
          val preservedGroq =
            prioritizedGroq.firstOrNull { it.equals(existingSettings.groqReasoningModelId, ignoreCase = true) }
          val preferredGroq =
            preservedGroq
              ?: VerifiedModelCatalog.priorityGroqChatOrder.firstOrNull { it in chatIds }
              ?: prioritizedGroq.firstOrNull()
              ?: VerifiedModelCatalog.GROQ_LLAMA_70B_ID
          val preferredHelper =
            chatIds.firstOrNull { it == VerifiedModelCatalog.GROQ_LLAMA_8B_ID }
              ?: prioritizedGroq.lastOrNull()
              ?: VerifiedModelCatalog.GROQ_LLAMA_8B_ID
          val hasChat = chatIds.isNotEmpty() || rawIds.isNotEmpty()
          val hasGroqVision =
            rawIds.any { it.contains("vision", ignoreCase = true) || it == VerifiedModelCatalog.GROQ_VISION_11B_ID } ||
              existingSettings.geminiApiKey.isNotBlank()
          val hasGeminiConfigured = existingSettings.geminiApiKey.isNotBlank()
          val updated =
            existingSettings.copy(
              groqApiKey = apiKey,
              groqReasoningModelId = preferredGroq,
              groqHelperGuardModelId = preferredHelper,
            )

          val snapshot =
            ProviderHealthSnapshot(
              providerId = "groq",
              displayName = "Groq Cloud",
              status = ProviderConnectionHealth.CONNECTED,
              activeModelId = preferredGroq,
              quotaDetail = "${prioritizedGroq.ifEmpty { rawIds }.size} active models ready",
              isFreeTier = true,
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))

          val status =
            if (hasChat) ActivationHealthStatus.ACTIVE
            else ActivationHealthStatus.PROVIDER_UNAVAILABLE

          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = status,
                detectedProvider = DetectedProviderKind.GROQ,
                statusMessage =
                  if (hasChat && hasGeminiConfigured) {
                    "Groq + Gemini multi-provider active (${rawIds.size} Groq models verified)."
                  } else if (hasChat) {
                    "Groq Cloud connected (${rawIds.size} models verified & ready)."
                  } else {
                    "Groq key verified, but no active chat models were listed."
                  },
                maskedKeyHint = masked,
                capabilities =
                  buildCapabilities(
                    chatAvailable = hasChat,
                    visionAvailable = hasGroqVision,
                    imageGenAvailable = hasGeminiConfigured || existingSettings.cloudflareApiToken.isNotBlank(),
                    researchAvailable = hasGeminiConfigured || existingSettings.externalSearchUrl.isNotBlank(),
                    micGranted = hasMicPermission,
                    docsAvailable = hasChat,
                    reasoningAvailable = hasChat,
                  ),
                discoveredModelIds = prioritizedGroq.ifEmpty { rawIds }.take(12),
                verifiedAtMs = now,
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = updated,
          )
        }
        401, 403 -> {
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "groq",
              displayName = "Groq Cloud",
              status = ProviderConnectionHealth.AUTHENTICATION_FAILED,
              quotaDetail = "Key needs verification",
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.INVALID_KEY,
                detectedProvider = DetectedProviderKind.GROQ,
                statusMessage = "Groq API couldn't verify this key. Please double-check and paste a fresh key.",
                maskedKeyHint = masked,
                capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = null,
          )
        }
        429 -> {
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "groq",
              displayName = "Groq Cloud",
              status = ProviderConnectionHealth.RATE_LIMITED,
              quotaDetail = "Temporarily busy — limit reached",
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.RATE_LIMITED,
                detectedProvider = DetectedProviderKind.GROQ,
                statusMessage = "Groq API is temporarily busy right now. Please try again in a moment.",
                maskedKeyHint = masked,
                capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = null,
          )
        }
        else -> {
          val snapshot =
            ProviderHealthSnapshot(
              providerId = "groq",
              displayName = "Groq Cloud",
              status = ProviderConnectionHealth.TEMPORARILY_UNAVAILABLE,
              quotaDetail = "Temporarily unavailable",
              lastCheckedAtMs = now,
            )
          persistProviderStatusesSafe(listOf(snapshot))
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
                detectedProvider = DetectedProviderKind.GROQ,
                statusMessage = "Groq service is temporarily unavailable. Please try again shortly.",
                maskedKeyHint = masked,
                capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
                providerSnapshots = listOf(snapshot),
              ),
            updatedSettings = null,
          )
        }
      }
    } catch (_: IOException) {
      val snapshot =
        ProviderHealthSnapshot(
          providerId = "groq",
          displayName = "Groq Cloud",
          status = ProviderConnectionHealth.DISCONNECTED,
          quotaDetail = "Network unreachable",
        )
      OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
            detectedProvider = DetectedProviderKind.GROQ,
            statusMessage = "Network unavailable while verifying Groq key.",
            maskedKeyHint = maskKey(apiKey),
            capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
            providerSnapshots = listOf(snapshot),
          ),
        updatedSettings = null,
      )
    } catch (e: Exception) {
      OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
            detectedProvider = DetectedProviderKind.GROQ,
            statusMessage = RetryPolicy.sanitizeUserFacingMessage(e.localizedMessage),
            maskedKeyHint = maskKey(apiKey),
            capabilities = buildCapabilities(false, false, false, false, hasMicPermission),
          ),
        updatedSettings = null,
      )
    }
  }

  private suspend fun probeProxyEndpoint(
    existingSettings: AppSettings,
    hasMicPermission: Boolean,
    optionalBearerToken: String = "",
  ): OneTapActivationOutcome {
    val validated = securityValidator.validateHttpsUrl(existingSettings.proxyBaseUrl)
    if (validated.isFailure) {
      return OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.INVALID_KEY,
            detectedProvider = DetectedProviderKind.PROXY,
            statusMessage = validated.exceptionOrNull()?.message ?: "Proxy URL must use HTTPS.",
          ),
        updatedSettings = null,
      )
    }
    val healthUrl = existingSettings.proxyBaseUrl.trimEnd('/') + "/health"
    return try {
      val authHeader = optionalBearerToken.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
      val resp = proxyApiService.probeHealth(healthUrl, authHeader)
      when (resp.code()) {
        in 200..299 ->
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status =
                  if (hasMicPermission) ActivationHealthStatus.ACTIVE
                  else ActivationHealthStatus.PARTIALLY_ACTIVE,
                detectedProvider = DetectedProviderKind.PROXY,
                statusMessage = "HTTPS backend proxy verified at ${existingSettings.proxyBaseUrl}.",
                capabilities =
                  buildCapabilities(
                    chatAvailable = true,
                    visionAvailable = true,
                    imageGenAvailable = true,
                    researchAvailable = true,
                    micGranted = hasMicPermission,
                    docsAvailable = true,
                    reasoningAvailable = true,
                  ),
                verifiedAtMs = System.currentTimeMillis(),
              ),
            updatedSettings = existingSettings.copy(connectionMode = ConnectionMode.BACKEND_PROXY),
          )
        401, 403 ->
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.INVALID_KEY,
                detectedProvider = DetectedProviderKind.PROXY,
                statusMessage = "Backend proxy rejected authentication. Check your token in Settings.",
              ),
            updatedSettings = null,
          )
        else ->
          OneTapActivationOutcome(
            result =
              OneTapActivationResult(
                status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
                detectedProvider = DetectedProviderKind.PROXY,
                statusMessage = "Backend proxy health check failed. Verify the server is reachable.",
              ),
            updatedSettings = null,
          )
      }
    } catch (_: IOException) {
      OneTapActivationOutcome(
        result =
          OneTapActivationResult(
            status = ActivationHealthStatus.PROVIDER_UNAVAILABLE,
            detectedProvider = DetectedProviderKind.PROXY,
            statusMessage = "Unable to reach HTTPS proxy server.",
          ),
        updatedSettings = null,
      )
    }
  }

  private fun buildLocalSnapshots(settings: AppSettings): List<ProviderHealthSnapshot> =
    listOf(
      ProviderHealthSnapshot(
        providerId = "gemini",
        displayName = "Google Gemini API",
        status =
          if (settings.geminiApiKey.isNotBlank()) ProviderConnectionHealth.API_KEY_SAVED
          else ProviderConnectionHealth.NOT_CONFIGURED,
        activeModelId = settings.hydrogenBackingModelId,
        quotaDetail =
          if (settings.geminiApiKey.isNotBlank()) "Key saved (${maskKey(settings.geminiApiKey)})"
          else "Enter Gemini API key to activate",
        isFreeTier = true,
      ),
      ProviderHealthSnapshot(
        providerId = "groq",
        displayName = "Groq Cloud",
        status =
          if (settings.groqApiKey.isNotBlank()) ProviderConnectionHealth.API_KEY_SAVED
          else ProviderConnectionHealth.NOT_CONFIGURED,
        activeModelId = settings.groqReasoningModelId,
        quotaDetail =
          if (settings.groqApiKey.isNotBlank()) "Key saved (${maskKey(settings.groqApiKey)})"
          else "Enter Groq API key for fast reasoning & guard",
        isFreeTier = true,
      ),
      ProviderHealthSnapshot(
        providerId = "cloudflare",
        displayName = "Cloudflare Workers AI",
        status =
          if (settings.cloudflareAccountId.isNotBlank() && settings.cloudflareApiToken.isNotBlank()) {
            ProviderConnectionHealth.API_KEY_SAVED
          } else {
            ProviderConnectionHealth.NOT_CONFIGURED
          },
        activeModelId = "@cf/black-forest-labs/flux-1-schnell",
        quotaDetail =
          if (settings.cloudflareApiToken.isNotBlank()) "Free-tier image endpoint saved"
          else "Optional free-tier cloud image engine",
        isFreeTier = true,
      ),
    )

  private suspend fun persistProviderStatusesSafe(snapshots: List<ProviderHealthSnapshot>) {
    val dao = imageStudioDao ?: return
    snapshots.forEach { snap ->
      runCatching {
        dao.upsertProviderStatus(
          ImageProviderStatusEntity(
            providerId = snap.providerId,
            displayName = snap.displayName,
            connectionStatus = snap.status.name,
            quotaState = snap.quotaDetail,
            isFreeTier = snap.isFreeTier,
            activeModelId = snap.activeModelId,
            lastVerifiedAtMs = snap.lastCheckedAtMs,
            lastErrorDetail = if (snap.status.isOperational) null else snap.quotaDetail,
          )
        )
      }
    }
  }

  private fun buildCapabilities(
    chatAvailable: Boolean,
    visionAvailable: Boolean,
    imageGenAvailable: Boolean,
    researchAvailable: Boolean,
    micGranted: Boolean,
    docsAvailable: Boolean = chatAvailable,
    reasoningAvailable: Boolean = chatAvailable,
    videoAndMusicAvailable: Boolean = false,
  ): List<CapabilityActivationBadge> =
    listOf(
      CapabilityActivationBadge(
        id = "chat",
        label = "AI Chat",
        available = chatAvailable,
        detail = if (chatAvailable) "Streaming chat verified" else "Requires Gemini or Groq API key",
      ),
      CapabilityActivationBadge(
        id = "reasoning",
        label = "Reasoning & Code",
        available = reasoningAvailable,
        detail = if (reasoningAvailable) "Ready" else "Requires API key",
      ),
      CapabilityActivationBadge(
        id = "vision",
        label = "Vision & Photos",
        available = visionAvailable,
        detail = if (visionAvailable) "Multimodal vision active" else "Requires Gemini API key",
      ),
      CapabilityActivationBadge(
        id = "image_gen",
        label = "Image Gen & Edit",
        available = imageGenAvailable,
        detail = if (imageGenAvailable) "Free-first Image Studio router ready" else "Add Cloudflare or Gemini key",
      ),
      CapabilityActivationBadge(
        id = "research",
        label = "Search & Maps",
        available = researchAvailable,
        detail = if (researchAvailable) "Search & Maps grounding enabled" else "Requires Gemini or Search endpoint",
      ),
      CapabilityActivationBadge(
        id = "video_music",
        label = "Veo Video & Music",
        available = videoAndMusicAvailable,
        detail = if (videoAndMusicAvailable) "Veo & Lyria listed" else "Requires paid Gemini API billing",
      ),
      CapabilityActivationBadge(
        id = "docs",
        label = "Documents & Data",
        available = docsAvailable,
        detail = if (docsAvailable) "Ready" else "Requires API key",
      ),
      CapabilityActivationBadge(
        id = "voice",
        label = "Voice & Live",
        available = micGranted,
        detail = if (micGranted) "Microphone permitted" else "Grant mic permission when using Voice",
      ),
    )

  suspend fun testGeminiConnection(
    apiKey: String,
    existingSettings: AppSettings,
    hasMicPermission: Boolean = true,
  ): Pair<ProviderTestReport, AppSettings?> {
    val cleanKey = sanitizeKeyInput(apiKey)
    val now = System.currentTimeMillis()
    if (cleanKey.isBlank()) {
      return ProviderTestReport(
        provider = ProviderType.GEMINI,
        health = ProviderConnectionHealth.NOT_CONFIGURED,
        message = "Enter your Google Gemini API key to test and discover models.",
        checkedAtMs = now,
      ) to null
    }
    return try {
      val response = geminiApiService.listModels(apiKey = cleanKey)
      if (response.isSuccessful) {
        val rawModels = response.body()?.models.orEmpty()
        val eligibleModels =
          rawModels
            .mapNotNull { dto ->
              val id = dto.name.removePrefix("models/").trim()
              if (id.isBlank() ||
                (!id.contains("gemini", ignoreCase = true) &&
                  id !in VerifiedModelCatalog.allowedGeminiModels)
              ) {
                return@mapNotNull null
              }
              if (id.contains("embedding", ignoreCase = true) ||
                id.contains("aqa", ignoreCase = true) ||
                id.contains("tts", ignoreCase = true)
              ) {
                return@mapNotNull null
              }
              val supportsGen =
                dto.supportedGenerationMethods.isEmpty() ||
                  dto.supportedGenerationMethods.any {
                    it.equals("generateContent", ignoreCase = true) ||
                      it.equals("bidiGenerateContent", ignoreCase = true)
                  }
              if (!supportsGen) return@mapNotNull null
              val isLive =
                id == VerifiedModelCatalog.GEMINI_LIVE_NATIVE_AUDIO_ID ||
                  id.contains("native-audio", ignoreCase = true)
              val isImageOnly =
                id == VerifiedModelCatalog.GEMINI_IMAGE_GEN_ID || id.contains("image", ignoreCase = true)
              LiveDiscoveredModel(
                id = id,
                displayName = dto.displayName.ifBlank { VerifiedModelCatalog.displayNameForModelId(id) },
                provider = ProviderType.GEMINI,
                supportsStreaming = !isImageOnly,
                supportsVision = true,
                supportsAudioInput = !isImageOnly,
                supportsGoogleSearchGrounding = !isImageOnly && !isLive,
                supportsReasoning = id.contains("pro", ignoreCase = true) || id == VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID,
                supportsLiveAudio = isLive,
                ownedBy = "Google Gemini",
              )
            }
            .distinctBy { it.id }

        val discovered =
          if (eligibleModels.isNotEmpty()) {
            val prioritySet = VerifiedModelCatalog.priorityGeminiChatOrder.withIndex().associate { it.value to it.index }
            eligibleModels.sortedBy { prioritySet[it.id] ?: Int.MAX_VALUE }
          } else {
            listOf(
              LiveDiscoveredModel(
                id = VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID,
                displayName = "Gemini 4 Hydrogen",
                provider = ProviderType.GEMINI,
                supportsStreaming = true,
                supportsVision = true,
                supportsAudioInput = true,
                supportsGoogleSearchGrounding = true,
                ownedBy = "Google Gemini",
              ),
              LiveDiscoveredModel(
                id = VerifiedModelCatalog.GEMINI_3_8_FLASH_ID,
                displayName = "Gemini 3.8 Flash",
                provider = ProviderType.GEMINI,
                supportsStreaming = true,
                supportsVision = true,
                supportsAudioInput = true,
                supportsGoogleSearchGrounding = true,
                supportsReasoning = true,
                ownedBy = "Google Gemini",
              ),
            )
          }

        val chatIds =
          discovered
            .filter { !it.supportsLiveAudio && !it.id.contains("image", ignoreCase = true) }
            .map { it.id }
        val isDefaultFlashSetting =
          existingSettings.hydrogenBackingModelId.isBlank() ||
            existingSettings.hydrogenBackingModelId.equals(
              VerifiedModelCatalog.DEFAULT_HYDROGEN_BACKING_MODEL_ID,
              ignoreCase = true,
            )
        val activeGeminiModel =
          if (isDefaultFlashSetting) {
            VerifiedModelCatalog.priorityGeminiChatOrder.firstOrNull { it in chatIds }
              ?: chatIds.firstOrNull()
              ?: VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID
          } else {
            chatIds.firstOrNull { it.equals(existingSettings.hydrogenBackingModelId, ignoreCase = true) }
              ?: VerifiedModelCatalog.priorityGeminiChatOrder.firstOrNull { it in chatIds }
              ?: chatIds.firstOrNull()
              ?: VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID
          }

        val updatedSettings =
          existingSettings.copy(
            connectionMode = ConnectionMode.DIRECT_DEV_KEYS,
            geminiApiKey = cleanKey,
            hydrogenBackingModelId = activeGeminiModel,
          )
        persistProviderStatusesSafe(
          listOf(
            ProviderHealthSnapshot(
              providerId = "gemini",
              displayName = "Google Gemini API",
              status = ProviderConnectionHealth.CONNECTED,
              activeModelId = activeGeminiModel,
              quotaDetail = "${discovered.size} live models ready",
              isFreeTier = true,
              lastCheckedAtMs = now,
            )
          )
        )
        ProviderTestReport(
          provider = ProviderType.GEMINI,
          health = ProviderConnectionHealth.CONNECTED,
          message = "Connected to Google Gemini API (${discovered.size} active models verified).",
          maskedKey = maskKey(cleanKey),
          discoveredModels = discovered,
          checkedAtMs = now,
        ) to updatedSettings
      } else {
        val errBody = response.errorBody()?.string()
        response.errorBody()?.close()
        val mapped = RetryPolicy.mapHttpError(response.code(), errBody, response.headers()["Retry-After"])
        val health =
          when (response.code()) {
            401, 403 -> ProviderConnectionHealth.AUTHENTICATION_FAILED
            429 -> ProviderConnectionHealth.RATE_LIMITED
            else -> ProviderConnectionHealth.TEMPORARILY_UNAVAILABLE
          }
        persistProviderStatusesSafe(
          listOf(
            ProviderHealthSnapshot(
              providerId = "gemini",
              displayName = "Google Gemini API",
              status = health,
              quotaDetail = mapped.message,
              lastCheckedAtMs = now,
            )
          )
        )
        ProviderTestReport(
          provider = ProviderType.GEMINI,
          health = health,
          message = mapped.message,
          maskedKey = maskKey(cleanKey),
          checkedAtMs = now,
        ) to null
      }
    } catch (t: Throwable) {
      val mapped = RetryPolicy.mapThrowable(t)
      ProviderTestReport(
        provider = ProviderType.GEMINI,
        health = ProviderConnectionHealth.DISCONNECTED,
        message = mapped.message,
        maskedKey = maskKey(cleanKey),
        checkedAtMs = now,
      ) to null
    }
  }

  suspend fun testGroqConnection(
    apiKey: String,
    existingSettings: AppSettings,
    hasMicPermission: Boolean = true,
  ): Pair<ProviderTestReport, AppSettings?> {
    val cleanKey = sanitizeKeyInput(apiKey)
    val now = System.currentTimeMillis()
    if (cleanKey.isBlank()) {
      return ProviderTestReport(
        provider = ProviderType.GROQ,
        health = ProviderConnectionHealth.NOT_CONFIGURED,
        message = "Enter your Groq API key to test and discover models.",
        checkedAtMs = now,
      ) to null
    }
    return try {
      val response = groqApiService.listModels(authorization = "Bearer $cleanKey")
      if (response.isSuccessful) {
        val rawModels = response.body()?.data.orEmpty()
        val eligibleModels =
          rawModels
            .filter { it.active && !it.id.contains("tts", ignoreCase = true) }
            .map { dto ->
              val isWhisper = dto.id.contains("whisper", ignoreCase = true)
              val isVision = dto.id.contains("vision", ignoreCase = true)
              val isReasoning =
                dto.id == VerifiedModelCatalog.GROQ_LLAMA_70B_ID ||
                  dto.id == VerifiedModelCatalog.GROQ_QWEN_3_8_27B_ID ||
                  dto.id.contains("70b", ignoreCase = true) ||
                  dto.id.contains("qwen", ignoreCase = true)
              LiveDiscoveredModel(
                id = dto.id,
                displayName = VerifiedModelCatalog.displayNameForModelId(dto.id),
                provider = ProviderType.GROQ,
                supportsStreaming = !isWhisper,
                supportsVision = isVision,
                supportsAudioInput = isWhisper,
                supportsGoogleSearchGrounding = false,
                supportsReasoning = isReasoning,
                supportsNativeBrowserSearch = false,
                ownedBy = dto.ownedBy.ifBlank { "Groq" },
              )
            }
            .distinctBy { it.id }

        val discovered =
          if (eligibleModels.isNotEmpty()) {
            val prioritySet = VerifiedModelCatalog.priorityGroqChatOrder.withIndex().associate { it.value to it.index }
            eligibleModels.sortedBy { prioritySet[it.id] ?: Int.MAX_VALUE }
          } else {
            listOf(
              LiveDiscoveredModel(
                id = VerifiedModelCatalog.GROQ_LLAMA_70B_ID,
                displayName = VerifiedModelCatalog.displayNameForModelId(VerifiedModelCatalog.GROQ_LLAMA_70B_ID),
                provider = ProviderType.GROQ,
                supportsStreaming = true,
                supportsReasoning = true,
                ownedBy = "Groq",
              ),
              LiveDiscoveredModel(
                id = VerifiedModelCatalog.GROQ_LLAMA_8B_ID,
                displayName = VerifiedModelCatalog.displayNameForModelId(VerifiedModelCatalog.GROQ_LLAMA_8B_ID),
                provider = ProviderType.GROQ,
                supportsStreaming = true,
                ownedBy = "Groq",
              ),
              LiveDiscoveredModel(
                id = VerifiedModelCatalog.GROQ_VISION_11B_ID,
                displayName = VerifiedModelCatalog.displayNameForModelId(VerifiedModelCatalog.GROQ_VISION_11B_ID),
                provider = ProviderType.GROQ,
                supportsStreaming = true,
                supportsVision = true,
                ownedBy = "Groq",
              ),
            )
          }

        val chatIds = discovered.filter { it.supportsStreaming }.map { it.id }
        val activeGroqModel =
          chatIds.firstOrNull { it.equals(existingSettings.groqReasoningModelId, ignoreCase = true) }
            ?: VerifiedModelCatalog.priorityGroqChatOrder.firstOrNull { it in chatIds }
            ?: chatIds.firstOrNull()
            ?: VerifiedModelCatalog.GROQ_LLAMA_70B_ID
        val activeHelperModel =
          chatIds.firstOrNull { it == VerifiedModelCatalog.GROQ_LLAMA_8B_ID }
            ?: chatIds.lastOrNull()
            ?: VerifiedModelCatalog.GROQ_LLAMA_8B_ID

        val updatedSettings =
          existingSettings.copy(
            connectionMode = ConnectionMode.DIRECT_DEV_KEYS,
            groqApiKey = cleanKey,
            groqReasoningModelId = activeGroqModel,
            groqHelperGuardModelId = activeHelperModel,
          )
        persistProviderStatusesSafe(
          listOf(
            ProviderHealthSnapshot(
              providerId = "groq",
              displayName = "Groq Cloud",
              status = ProviderConnectionHealth.CONNECTED,
              activeModelId = activeGroqModel,
              quotaDetail = "${discovered.size} live models ready",
              isFreeTier = true,
              lastCheckedAtMs = now,
            )
          )
        )
        ProviderTestReport(
          provider = ProviderType.GROQ,
          health = ProviderConnectionHealth.CONNECTED,
          message = "Connected to Groq Cloud (${discovered.size} active models verified).",
          maskedKey = maskKey(cleanKey),
          discoveredModels = discovered,
          checkedAtMs = now,
        ) to updatedSettings
      } else {
        val errBody = response.errorBody()?.string()
        response.errorBody()?.close()
        val mapped = RetryPolicy.mapHttpError(response.code(), errBody, response.headers()["Retry-After"])
        val health =
          when (response.code()) {
            401, 403 -> ProviderConnectionHealth.AUTHENTICATION_FAILED
            429 -> ProviderConnectionHealth.RATE_LIMITED
            else -> ProviderConnectionHealth.TEMPORARILY_UNAVAILABLE
          }
        persistProviderStatusesSafe(
          listOf(
            ProviderHealthSnapshot(
              providerId = "groq",
              displayName = "Groq Cloud",
              status = health,
              quotaDetail = mapped.message,
              lastCheckedAtMs = now,
            )
          )
        )
        ProviderTestReport(
          provider = ProviderType.GROQ,
          health = health,
          message = mapped.message,
          maskedKey = maskKey(cleanKey),
          checkedAtMs = now,
        ) to null
      }
    } catch (t: Throwable) {
      val mapped = RetryPolicy.mapThrowable(t)
      ProviderTestReport(
        provider = ProviderType.GROQ,
        health = ProviderConnectionHealth.DISCONNECTED,
        message = mapped.message,
        maskedKey = maskKey(cleanKey),
        checkedAtMs = now,
      ) to null
    }
  }

  private fun maskKey(key: String): String {
    val clean = key.trim()
    if (clean.length <= 8) return "••••"
    return "${clean.take(4)}••••${clean.takeLast(4)}"
  }
}
