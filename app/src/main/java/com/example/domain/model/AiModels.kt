package com.example.domain.model

import kotlinx.serialization.Serializable

enum class ProviderType {
  GEMINI,
  GROQ,
  CLOUDFLARE,
  PROXY,
}

enum class OperatingMode(
  val label: String,
  val shortLabel: String,
  val description: String,
) {
  NORMAL_CHAT(
    label = "Normal Chat",
    shortLabel = "Normal",
    description = "Direct conversational AI using the active model or Mousomi Auto",
  ),
  ANALYSIS_THINK(
    label = "Analysis / Think",
    shortLabel = "Analysis",
    description = "Deeper structured reasoning budget without exposing raw internal thoughts",
  ),
  GOOGLE_AI_SEARCH(
    label = "Google AI Search",
    shortLabel = "AI Search",
    description = "Real-time grounded web search with inline clickable citations",
  ),
  DEEP_RESEARCH(
    label = "Deep Research",
    shortLabel = "Deep Research",
    description = "7-stage live multi-source research, verification, and structured report",
  ),
  LATEST_NEWS(
    label = "Latest News",
    shortLabel = "Latest News",
    description = "Date-verified breaking news & real-time updates via Gemini Google Search Grounding",
  ),
  TASK_MODE(
    label = "Task Mode",
    shortLabel = "Task Mode",
    description = "Structured multi-step planning, tool selection, approval gates & step execution",
  ),
}

enum class TaskCategory(val label: String) {
  CASUAL_CONVERSATION("Casual Conversation"),
  GENERAL_KNOWLEDGE("General Knowledge"),
  COMPLEX_REASONING("Complex Reasoning"),
  CODING("Coding"),
  IMAGE_ANALYSIS("Image Analysis"),
  DOCUMENT_ANALYSIS("Document Analysis"),
  RESEARCH_REQUESTS("Research"),
  DATA_ANALYSIS("Data Analysis"),
}

enum class LatencyTier {
  ULTRA_FAST,
  BALANCED,
  DEEP_REASONING,
}

enum class ResponseLanguage(val label: String, val localeTag: String) {
  AUTO("Auto (Match Prompt)", "en-US"),
  ENGLISH("English (Global)", "en-US"),
  ENGLISH_IN("English (India · en-IN)", "en-IN"),
  ENGLISH_US("English (US · en-US)", "en-US"),
  BENGALI("বাংলা (Bengali)", "bn-BD"),
  BENGALI_IN("বাংলা (India · bn-IN)", "bn-IN"),
  BENGALI_BD("বাংলা (Bangladesh · bn-BD)", "bn-BD"),
  HINDI("हिन्दी (Hindi)", "hi-IN"),
  HINDI_IN("हिन्दी (India · hi-IN)", "hi-IN");

  fun effectiveLocaleTag(): String =
    if (this == AUTO) {
      java.util.Locale.getDefault().toLanguageTag().takeIf { it.isNotBlank() && it != "und" } ?: "en-US"
    } else {
      localeTag
    }
}

data class AiCapabilities(
  val supportsStreaming: Boolean,
  val supportsVision: Boolean,
  val supportsMultiImage: Boolean,
  val supportsSystemInstruction: Boolean,
  val maxContextTokens: Int,
  val supportsGoogleSearchGrounding: Boolean = false,
  val supportsAudioInput: Boolean = false,
  val supportsVideoFrameAnalysis: Boolean = supportsVision,
  val supportsImageGeneration: Boolean = false,
  val supportsLiveAudio: Boolean = false,
  val supportsPromptGuard: Boolean = false,
)

data class AiModelSpec(
  val id: String,
  val displayName: String,
  val shortLabel: String,
  val provider: ProviderType,
  val latencyTier: LatencyTier,
  val capabilities: AiCapabilities,
  val description: String,
  val selectorSlotId: String = id,
  val fallbackModelIds: List<String> = emptyList(),
)

object VerifiedModelCatalog {
  const val HYDROGEN_SLOT_ID = "gemini_4_hydrogen"
  const val IMAGE_STUDIO_SLOT_ID = "gemini_image_studio"
  const val FLASH_LITE_SLOT_ID = "gemini_flash_lite"
  const val LIVE_AUDIO_SLOT_ID = "gemini_live_audio"
  const val GROQ_REASONING_SLOT_ID = "groq_high_speed_reasoning"
  const val GROQ_HELPER_GUARD_SLOT_ID = "groq_helper_guard"
  const val MOUSOMI_AUTO_SLOT_ID = "mousomi_auto"

  // Priority & Live Verified Gemini Models
  const val GEMINI_4_HYDROGEN_ID = "gemini-4-hydrogen"
  const val GEMINI_4_CARBON_ID = "gemini-4-carbon"
  const val GEMINI_4_NEON_ID = "gemini-4-neon"
  const val GEMINI_3_8_FLASH_ID = "gemini-3.8-flash"
  const val GEMINI_3_5_FLASH_LITE_ID = "gemini-3.5-flash-lite"
  const val GEMINI_3_1_FLASH_LITE_ID = "gemini-3.1-flash-lite"
  const val GEMINI_3_8_LIVE_ID = "gemini-3.8-live"
  const val GEMINI_3_8_FLASH_TTS_ID = "gemini-3.8-flash-tts"
  const val GEMINI_3_8_FLASH_LITE_TTS_ID = "gemini-3.8-flash-lite-tts"
  const val GEMINI_3_5_TRANSCRIBE_ID = "gemini-3.5-transcribe"
  const val GEMINI_NANO_BANANA_ID = "gemini-nano-banana-2.1"
  const val GEMINI_LIVE_NATIVE_AUDIO_ID = GEMINI_3_8_LIVE_ID
  const val GEMINI_IMAGE_GEN_ID = GEMINI_NANO_BANANA_ID
  const val POLLINATIONS_FLUX_ID = "pollinations:flux"

  // Priority & Live Verified Groq Models (base URL: https://api.groq.com/openai/v1/)
  const val GROQ_LLAMA_70B_ID = "llama-3.3-70b-versatile"
  const val GROQ_LLAMA_8B_ID = "llama-3.1-8b-instant"
  const val GROQ_QWEN_3_8_27B_ID = "qwen/qwen3.8-27b"
  const val GROQ_VISION_11B_ID = "llama-3.2-11b-vision-preview"
  const val GROQ_WHISPER_TURBO_ID = "whisper-large-v3-turbo"

  // Verified Cloudflare Workers AI image model
  const val CLOUDFLARE_FLUX_SCHNELL_ID = "@cf/black-forest-labs/flux-1-schnell"

  // Canonical defaults
  const val DEFAULT_HYDROGEN_BACKING_MODEL_ID = GEMINI_4_HYDROGEN_ID
  const val CARBON_REASONING_MODEL_ID = GEMINI_3_8_FLASH_ID
  const val NEON_INTERACTIVE_MODEL_ID = GEMINI_4_NEON_ID
  const val FAST_FLASH_LITE_31_MODEL_ID = GEMINI_3_1_FLASH_LITE_ID
  const val DEFAULT_AUDIO_TRANSCRIBE_MODEL_ID = GEMINI_3_5_TRANSCRIBE_ID
  const val LEGACY_HYDROGEN_FALLBACK_ID = GEMINI_3_8_FLASH_ID
  const val DEFAULT_IMAGE_MODEL_ID = GEMINI_IMAGE_GEN_ID
  const val DEFAULT_FLASH_LITE_MODEL_ID = GEMINI_3_8_FLASH_ID
  const val DEFAULT_LIVE_AUDIO_MODEL_ID = GEMINI_LIVE_NATIVE_AUDIO_ID
  const val DEFAULT_GROQ_REASONING_MODEL_ID = GROQ_LLAMA_70B_ID
  const val FALLBACK_GROQ_REASONING_MODEL_ID = GROQ_LLAMA_70B_ID
  const val FALLBACK_GROQ_MODEL_ID = GROQ_LLAMA_70B_ID
  const val DEFAULT_GROQ_HELPER_MODEL_ID = GROQ_LLAMA_8B_ID

  val priorityGeminiChatOrder: List<String> =
    listOf(
      GEMINI_4_HYDROGEN_ID,
      GEMINI_3_8_FLASH_ID,
      GEMINI_3_5_FLASH_LITE_ID,
      GEMINI_4_CARBON_ID,
      GEMINI_4_NEON_ID,
      GEMINI_3_1_FLASH_LITE_ID,
    )

  val priorityGroqChatOrder: List<String> =
    listOf(
      GROQ_LLAMA_70B_ID,
      GROQ_QWEN_3_8_27B_ID,
      GROQ_LLAMA_8B_ID,
      GROQ_VISION_11B_ID,
    )

  val allowedGeminiTextModels: Set<String> =
    setOf(
      GEMINI_4_HYDROGEN_ID,
      GEMINI_4_CARBON_ID,
      GEMINI_4_NEON_ID,
      GEMINI_3_8_FLASH_ID,
      GEMINI_3_5_FLASH_LITE_ID,
      GEMINI_3_1_FLASH_LITE_ID,
      GEMINI_3_5_TRANSCRIBE_ID,
    )

  val allowedGeminiModels: Set<String> =
    allowedGeminiTextModels +
      setOf(
        GEMINI_3_8_LIVE_ID,
        GEMINI_3_8_FLASH_TTS_ID,
        GEMINI_3_8_FLASH_LITE_TTS_ID,
        GEMINI_NANO_BANANA_ID,
      )

  val allowedGroqModels: Set<String> =
    setOf(
      GROQ_LLAMA_70B_ID,
      GROQ_LLAMA_8B_ID,
      GROQ_QWEN_3_8_27B_ID,
      GROQ_VISION_11B_ID,
      GROQ_WHISPER_TURBO_ID,
    )

  val allowedImageModels: Set<String> =
    setOf(POLLINATIONS_FLUX_ID, GEMINI_NANO_BANANA_ID, CLOUDFLARE_FLUX_SCHNELL_ID)

  fun isLegacyHiddenModelId(modelId: String): Boolean {
    val clean = modelId.trim().removePrefix("models/").lowercase()
    return clean.contains("2.5") || clean.contains("2.0")
  }

  fun sanitizeGeminiTextModelId(raw: String?): String {
    val clean = raw?.trim()?.removePrefix("models/").orEmpty()
    if (clean.isBlank()) return DEFAULT_HYDROGEN_BACKING_MODEL_ID
    if (clean in allowedGeminiTextModels) return clean
    if ((clean.startsWith("gemini-4", ignoreCase = true) ||
        clean.startsWith("gemini-3", ignoreCase = true)) &&
      !clean.contains("image", ignoreCase = true) &&
      !clean.contains("embedding", ignoreCase = true) &&
      !clean.contains("veo", ignoreCase = true) &&
      !clean.contains("lyria", ignoreCase = true) &&
      !clean.contains("tts", ignoreCase = true)
    ) {
      return clean
    }
    return DEFAULT_HYDROGEN_BACKING_MODEL_ID
  }

  fun sanitizeGroqChatModelId(raw: String?): String {
    val clean = raw?.trim().orEmpty()
    if (clean.isBlank()) return GROQ_LLAMA_70B_ID
    if (clean in allowedGroqModels && clean != GROQ_WHISPER_TURBO_ID) return clean
    if (!clean.contains("whisper", ignoreCase = true) &&
      !clean.contains("tts", ignoreCase = true) &&
      clean.matches(Regex("[A-Za-z0-9._/-]{3,80}"))
    ) {
      return clean
    }
    return GROQ_LLAMA_70B_ID
  }

  fun sanitizeImageModelId(raw: String?): String {
    val clean = raw?.trim().orEmpty()
    return if (clean in allowedImageModels) clean else GEMINI_IMAGE_GEN_ID
  }

  fun displayNameForModelId(modelId: String): String =
    when (modelId) {
      GEMINI_4_HYDROGEN_ID -> "Gemini 4 Hydrogen"
      GEMINI_4_CARBON_ID -> "Gemini 4 Carbon"
      GEMINI_4_NEON_ID -> "Gemini 4 Neon"
      GEMINI_3_8_FLASH_ID -> "Gemini 3.8 Flash"
      GEMINI_3_5_FLASH_LITE_ID -> "Gemini 3.5 Flash Lite"
      GEMINI_3_1_FLASH_LITE_ID -> "Gemini 3.1 Flash Lite"
      GEMINI_3_8_LIVE_ID -> "Gemini Live Audio"
      GEMINI_3_8_FLASH_TTS_ID -> "Gemini 3.8 Flash TTS"
      GEMINI_3_8_FLASH_LITE_TTS_ID -> "Gemini 3.8 Flash Lite TTS"
      GEMINI_3_5_TRANSCRIBE_ID -> "Gemini 3.5 Transcribe"
      GEMINI_NANO_BANANA_ID -> "Gemini Nano Banana 2.1"
      POLLINATIONS_FLUX_ID -> "Pollinations Flux (Free)"
      GROQ_LLAMA_70B_ID -> "Groq Llama 3.3 70B Versatile"
      GROQ_LLAMA_8B_ID -> "Groq Llama 3.1 8B Instant"
      GROQ_QWEN_3_8_27B_ID -> "Groq Qwen 3.8 27B"
      GROQ_VISION_11B_ID -> "Groq Llama 3.2 11B Vision"
      CLOUDFLARE_FLUX_SCHNELL_ID -> "Flux 1 Schnell (Cloudflare)"
      else -> if (isLegacyHiddenModelId(modelId)) "Gemini Engine" else modelId
    }

  fun createGeminiDynamicSpec(
    modelId: String,
    slotId: String = HYDROGEN_SLOT_ID,
  ): AiModelSpec {
    val cleanId = sanitizeGeminiTextModelId(modelId)
    val isPro = cleanId.contains("pro", ignoreCase = true) || cleanId == GEMINI_4_CARBON_ID
    val isHydrogen = cleanId == GEMINI_4_HYDROGEN_ID
    val isFlash38 = cleanId == GEMINI_3_8_FLASH_ID
    val isLite = cleanId == GEMINI_3_5_FLASH_LITE_ID || cleanId == GEMINI_3_1_FLASH_LITE_ID
    val label = displayNameForModelId(cleanId)
    val short =
      when {
        isHydrogen -> "4 Hydrogen"
        isFlash38 -> "3.8 Flash"
        isLite -> "Flash Lite"
        isPro -> "4 Carbon"
        cleanId == GEMINI_4_NEON_ID -> "4 Neon"
        else -> cleanId.removePrefix("gemini-").take(14)
      }
    return AiModelSpec(
      id = cleanId,
      selectorSlotId = slotId,
      displayName = label,
      shortLabel = short,
      provider = ProviderType.GEMINI,
      latencyTier =
        when {
          isLite -> LatencyTier.ULTRA_FAST
          isPro || isFlash38 -> LatencyTier.DEEP_REASONING
          else -> LatencyTier.BALANCED
        },
      capabilities =
        AiCapabilities(
          supportsStreaming = true,
          supportsVision = true,
          supportsMultiImage = true,
          supportsSystemInstruction = true,
          maxContextTokens = 1_048_576,
          supportsGoogleSearchGrounding = true,
          supportsAudioInput = true,
          supportsVideoFrameAnalysis = true,
        ),
      description = "Gemini Verified Engine · Vision, Audio, Search & Maps Grounding",
      fallbackModelIds =
        listOf(
          GEMINI_3_8_FLASH_ID,
          GEMINI_3_5_FLASH_LITE_ID,
          GEMINI_4_CARBON_ID,
          GROQ_LLAMA_70B_ID,
        ).distinct(),
    )
  }

  fun createHydrogenSpec(backingModelId: String = DEFAULT_HYDROGEN_BACKING_MODEL_ID): AiModelSpec {
    val cleanId = sanitizeGeminiTextModelId(backingModelId)
    return if (cleanId == GEMINI_3_8_FLASH_ID) {
      createCarbonSpec().copy(selectorSlotId = HYDROGEN_SLOT_ID)
    } else {
      createGeminiDynamicSpec(cleanId, HYDROGEN_SLOT_ID)
    }
  }

  fun createImageStudioSpec(imageModelId: String = DEFAULT_IMAGE_MODEL_ID): AiModelSpec {
    val cleanId = sanitizeImageModelId(imageModelId)
    val isCf = cleanId == CLOUDFLARE_FLUX_SCHNELL_ID
    val isPollinations = cleanId == POLLINATIONS_FLUX_ID
    return AiModelSpec(
      id = cleanId,
      selectorSlotId = IMAGE_STUDIO_SLOT_ID,
      displayName =
        when {
          isPollinations -> "Pollinations Flux (Free)"
          isCf -> "Flux 1 Schnell (Cloudflare)"
          else -> "Gemini Flash Image"
        },
      shortLabel =
        when {
          isPollinations -> "Pollinations"
          isCf -> "Flux Schnell"
          else -> "Flash Image"
        },
      provider = if (isCf) ProviderType.CLOUDFLARE else ProviderType.GEMINI,
      latencyTier = LatencyTier.BALANCED,
      capabilities =
        AiCapabilities(
          supportsStreaming = false,
          supportsVision = true,
          supportsMultiImage = !isCf && !isPollinations,
          supportsSystemInstruction = true,
          maxContextTokens = 128_000,
          supportsImageGeneration = true,
        ),
      description = "Pollinations Free Primary, Cloudflare Flux & Gemini Image Studio",
      fallbackModelIds = listOf(POLLINATIONS_FLUX_ID, CLOUDFLARE_FLUX_SCHNELL_ID, GEMINI_IMAGE_GEN_ID),
    )
  }

  fun createCarbonSpec(): AiModelSpec =
    AiModelSpec(
      id = CARBON_REASONING_MODEL_ID,
      selectorSlotId = FLASH_LITE_SLOT_ID,
      displayName = "Gemini 3.8 Flash",
      shortLabel = "3.8 Flash",
      provider = ProviderType.GEMINI,
      latencyTier = LatencyTier.DEEP_REASONING,
      capabilities =
        AiCapabilities(
          supportsStreaming = true,
          supportsVision = true,
          supportsMultiImage = true,
          supportsSystemInstruction = true,
          maxContextTokens = 1_048_576,
          supportsGoogleSearchGrounding = true,
          supportsAudioInput = true,
          supportsVideoFrameAnalysis = true,
        ),
      description = "Deep Reasoning, Engineering & Complex Analysis",
      fallbackModelIds =
        listOf(GEMINI_4_HYDROGEN_ID, GEMINI_4_CARBON_ID, GEMINI_3_5_FLASH_LITE_ID, GROQ_LLAMA_70B_ID),
    )

  fun createNeonSpec(): AiModelSpec = createGeminiDynamicSpec(GEMINI_4_NEON_ID, HYDROGEN_SLOT_ID)

  val geminiFlashLite: AiModelSpec = createCarbonSpec()

  val geminiLiveAudio =
    AiModelSpec(
      id = GEMINI_LIVE_NATIVE_AUDIO_ID,
      selectorSlotId = LIVE_AUDIO_SLOT_ID,
      displayName = "Gemini Live Audio",
      shortLabel = "Live Audio",
      provider = ProviderType.GEMINI,
      latencyTier = LatencyTier.ULTRA_FAST,
      capabilities =
        AiCapabilities(
          supportsStreaming = true,
          supportsVision = true,
          supportsMultiImage = false,
          supportsSystemInstruction = true,
          maxContextTokens = 128_000,
          supportsAudioInput = true,
          supportsLiveAudio = true,
        ),
      description = "Real-Time Duplex Natural Voice & Live Vision",
      fallbackModelIds = listOf(GEMINI_3_8_FLASH_ID, GEMINI_4_HYDROGEN_ID),
    )

  fun createGroqReasoningSpec(modelId: String = GROQ_LLAMA_70B_ID): AiModelSpec {
    val cleanId = sanitizeGroqChatModelId(modelId)
    val hasVision = cleanId == GROQ_VISION_11B_ID
    return AiModelSpec(
      id = cleanId,
      selectorSlotId = GROQ_REASONING_SLOT_ID,
      displayName = displayNameForModelId(cleanId),
      shortLabel =
        when (cleanId) {
          GROQ_VISION_11B_ID -> "Groq Vision"
          GROQ_LLAMA_8B_ID -> "Groq 8B"
          GROQ_QWEN_3_8_27B_ID -> "Qwen 27B"
          else -> "Groq 70B"
        },
      provider = ProviderType.GROQ,
      latencyTier =
        if (cleanId == GROQ_LLAMA_8B_ID) LatencyTier.ULTRA_FAST else LatencyTier.DEEP_REASONING,
      capabilities =
        AiCapabilities(
          supportsStreaming = true,
          supportsVision = hasVision,
          supportsMultiImage = hasVision,
          supportsSystemInstruction = true,
          maxContextTokens = 128_000,
          supportsGoogleSearchGrounding = false,
          supportsAudioInput = false,
          supportsVideoFrameAnalysis = hasVision,
        ),
      description = "High-Speed Groq Reasoning & Backup ($cleanId)",
      fallbackModelIds = listOf(GROQ_LLAMA_70B_ID, GROQ_LLAMA_8B_ID, GEMINI_4_HYDROGEN_ID).distinct(),
    )
  }

  fun createGroqHelperGuardSpec(modelId: String = GROQ_LLAMA_8B_ID): AiModelSpec {
    val cleanId = sanitizeGroqChatModelId(modelId)
    return AiModelSpec(
      id = cleanId,
      selectorSlotId = GROQ_HELPER_GUARD_SLOT_ID,
      displayName = displayNameForModelId(cleanId),
      shortLabel = "Groq 8B",
      provider = ProviderType.GROQ,
      latencyTier = LatencyTier.ULTRA_FAST,
      capabilities =
        AiCapabilities(
          supportsStreaming = true,
          supportsVision = cleanId == GROQ_VISION_11B_ID,
          supportsMultiImage = false,
          supportsSystemInstruction = true,
          maxContextTokens = 128_000,
          supportsPromptGuard = true,
        ),
      description = "Ultra-Low-Latency Instant Chat ($cleanId)",
      fallbackModelIds = listOf(GROQ_LLAMA_8B_ID, GROQ_LLAMA_70B_ID),
    )
  }

  val groqVision11b = createGroqReasoningSpec(GROQ_VISION_11B_ID)

  val groqWhisperTurbo =
    AiModelSpec(
      id = GROQ_WHISPER_TURBO_ID,
      selectorSlotId = GROQ_HELPER_GUARD_SLOT_ID,
      displayName = "Groq Whisper Large v3 Turbo",
      shortLabel = "Whisper Turbo",
      provider = ProviderType.GROQ,
      latencyTier = LatencyTier.ULTRA_FAST,
      capabilities =
        AiCapabilities(
          supportsStreaming = false,
          supportsVision = false,
          supportsMultiImage = false,
          supportsSystemInstruction = false,
          maxContextTokens = 32_000,
          supportsAudioInput = true,
        ),
      description = "Streaming & Multilingual Audio Transcription ($GROQ_WHISPER_TURBO_ID)",
    )

  val mousomiAuto =
    AiModelSpec(
      id = "auto",
      selectorSlotId = MOUSOMI_AUTO_SLOT_ID,
      displayName = "Mousomi Auto",
      shortLabel = "Auto",
      provider = ProviderType.GEMINI,
      latencyTier = LatencyTier.BALANCED,
      capabilities =
        AiCapabilities(
          supportsStreaming = true,
          supportsVision = true,
          supportsMultiImage = true,
          supportsSystemInstruction = true,
          maxContextTokens = 1_048_576,
          supportsGoogleSearchGrounding = true,
          supportsAudioInput = true,
          supportsVideoFrameAnalysis = true,
          supportsImageGeneration = true,
          supportsLiveAudio = true,
        ),
      description = "Smart auto-routing across verified Gemini and Groq models",
    )

  // Preserved aliases mapped to verified specs
  val geminiImageStudio: AiModelSpec = createImageStudioSpec(GEMINI_IMAGE_GEN_ID)
  val geminiPro: AiModelSpec = createCarbonSpec()
  val geminiFlash: AiModelSpec = createHydrogenSpec(GEMINI_4_HYDROGEN_ID)
  val groqReasoning: AiModelSpec = createGroqReasoningSpec(GROQ_LLAMA_70B_ID)
  val groqHelperGuard: AiModelSpec = createGroqHelperGuardSpec(GROQ_LLAMA_8B_ID)
  val groqLlama70b: AiModelSpec = createGroqReasoningSpec(GROQ_LLAMA_70B_ID)
  val groqLlama8bInstant: AiModelSpec = createGroqHelperGuardSpec(GROQ_LLAMA_8B_ID)

  fun buildSevenSelectableModels(settings: AppSettings = AppSettings()): List<AiModelSpec> =
    listOf(
      createHydrogenSpec(settings.hydrogenBackingModelId),
      createImageStudioSpec(settings.imageModelId),
      geminiFlashLite,
      geminiLiveAudio,
      createGroqReasoningSpec(settings.groqReasoningModelId),
      createGroqHelperGuardSpec(settings.groqHelperGuardModelId),
      mousomiAuto,
    )

  val sevenSelectableModels: List<AiModelSpec> = buildSevenSelectableModels()

  val allModels: List<AiModelSpec> =
    listOf(
      createGeminiDynamicSpec(GEMINI_4_HYDROGEN_ID),
      createGeminiDynamicSpec(GEMINI_3_8_FLASH_ID, FLASH_LITE_SLOT_ID),
      createGeminiDynamicSpec(GEMINI_3_5_FLASH_LITE_ID, FLASH_LITE_SLOT_ID),
      geminiLiveAudio,
      geminiImageStudio,
      createImageStudioSpec(POLLINATIONS_FLUX_ID),
      createImageStudioSpec(CLOUDFLARE_FLUX_SCHNELL_ID),
      groqLlama70b,
      groqLlama8bInstant,
      createGroqReasoningSpec(GROQ_QWEN_3_8_27B_ID),
      groqVision11b,
      groqWhisperTurbo,
    )

  fun buildFallbackSpecsFor(
    primarySpec: AiModelSpec,
    hasImages: Boolean,
    settings: AppSettings,
    sameProviderOnly: Boolean = false,
  ): List<AiModelSpec> {
    val hasGemini = settings.connectionMode == ConnectionMode.BACKEND_PROXY || settings.geminiApiKey.isNotBlank()
    val hasGroq = settings.connectionMode == ConnectionMode.BACKEND_PROXY || settings.groqApiKey.isNotBlank()
    val ordered = mutableListOf<AiModelSpec>()

    if (primarySpec.provider == ProviderType.GEMINI) {
      if (hasGemini) {
        listOf(
          GEMINI_3_8_FLASH_ID,
          GEMINI_3_5_FLASH_LITE_ID,
          GEMINI_4_CARBON_ID,
          GEMINI_3_1_FLASH_LITE_ID,
        )
          .filterNot { it.equals(primarySpec.id, ignoreCase = true) }
          .take(3)
          .forEach { id ->
            ordered += createGeminiDynamicSpec(id, primarySpec.selectorSlotId)
          }
      }
      if (!sameProviderOnly && hasGroq) {
        if (hasImages) {
          ordered += groqVision11b
        } else {
          ordered += createGroqReasoningSpec(settings.groqReasoningModelId)
          ordered += groqLlama70b
          ordered += groqLlama8bInstant
        }
      }
    } else if (primarySpec.provider == ProviderType.GROQ) {
      if (hasGroq) {
        if (hasImages) {
          if (primarySpec.id != GROQ_VISION_11B_ID) ordered += groqVision11b
        } else {
          listOf(
            GROQ_LLAMA_70B_ID,
            GROQ_LLAMA_8B_ID,
            GROQ_QWEN_3_8_27B_ID,
          ).forEach { id ->
            if (!id.equals(primarySpec.id, ignoreCase = true)) {
              ordered += createGroqReasoningSpec(id)
            }
          }
        }
      }
      if (!sameProviderOnly && hasGemini) {
        ordered += createHydrogenSpec(settings.hydrogenBackingModelId)
        ordered += geminiPro
        ordered += createGeminiDynamicSpec(GEMINI_3_5_FLASH_LITE_ID, FLASH_LITE_SLOT_ID)
      }
    }

    return ordered
      .filter { !hasImages || it.capabilities.supportsVision }
      .distinctBy { "${it.provider.name}:${it.id}" }
      .filterNot { it.provider == primarySpec.provider && it.id.equals(primarySpec.id, ignoreCase = true) }
  }

  fun resolveModelBySlot(slotId: String, settings: AppSettings = AppSettings()): AiModelSpec =
    when (slotId) {
      HYDROGEN_SLOT_ID, GEMINI_4_HYDROGEN_ID -> createHydrogenSpec(settings.hydrogenBackingModelId)
      GEMINI_4_CARBON_ID -> createGeminiDynamicSpec(GEMINI_4_CARBON_ID, HYDROGEN_SLOT_ID)
      GEMINI_4_NEON_ID -> createNeonSpec()
      GEMINI_3_8_FLASH_ID -> createGeminiDynamicSpec(GEMINI_3_8_FLASH_ID, FLASH_LITE_SLOT_ID)
      GEMINI_3_5_FLASH_LITE_ID -> createGeminiDynamicSpec(GEMINI_3_5_FLASH_LITE_ID, FLASH_LITE_SLOT_ID)
      GEMINI_3_1_FLASH_LITE_ID -> createGeminiDynamicSpec(GEMINI_3_1_FLASH_LITE_ID, FLASH_LITE_SLOT_ID)
      IMAGE_STUDIO_SLOT_ID, GEMINI_IMAGE_GEN_ID, POLLINATIONS_FLUX_ID ->
        createImageStudioSpec(settings.imageModelId)
      FLASH_LITE_SLOT_ID, "gemini_flash" -> createCarbonSpec()
      LIVE_AUDIO_SLOT_ID, GEMINI_LIVE_NATIVE_AUDIO_ID -> geminiLiveAudio
      GROQ_REASONING_SLOT_ID, "groq_reasoning" ->
        createGroqReasoningSpec(settings.groqReasoningModelId)
      GROQ_LLAMA_70B_ID -> groqLlama70b
      GROQ_QWEN_3_8_27B_ID -> createGroqReasoningSpec(GROQ_QWEN_3_8_27B_ID)
      GROQ_HELPER_GUARD_SLOT_ID ->
        createGroqHelperGuardSpec(settings.groqHelperGuardModelId)
      GROQ_LLAMA_8B_ID -> groqLlama8bInstant
      GROQ_VISION_11B_ID -> groqVision11b
      MOUSOMI_AUTO_SLOT_ID, "auto" -> mousomiAuto
      else -> createHydrogenSpec(settings.hydrogenBackingModelId)
    }
}

data class RoutingDecision(
  val selectedModel: AiModelSpec,
  val category: TaskCategory,
  val reason: String,
  val useProxy: Boolean,
  val intelligenceIntent: IntelligenceIntent = IntelligenceIntent.NORMAL_AI,
  val resolvedFromAuto: Boolean = false,
  val operatingMode: OperatingMode = OperatingMode.NORMAL_CHAT,
)

@Serializable
data class TokenUsage(
  val promptTokens: Int = 0,
  val completionTokens: Int = 0,
  val totalTokens: Int = 0,
)

@Serializable
data class ProcessedImagePayload(
  val uriString: String,
  val mimeType: String,
  val base64Data: String,
  val width: Int,
  val height: Int,
  val byteSize: Int,
  val exifSummary: String? = null,
)

sealed interface AiResponseState {
  data object Idle : AiResponseState

  data object Loading : AiResponseState

  data class Thinking(val detail: String = "Classifying intent & routing model…") : AiResponseState

  data class Searching(val detail: String = "Gathering context & running tools…") : AiResponseState

  data class Generating(val modelName: String) : AiResponseState

  data class Streaming(
    val partialText: String,
    val modelName: String,
    val tokenUsage: TokenUsage? = null,
  ) : AiResponseState

  data class Completed(
    val fullText: String,
    val modelName: String,
    val tokenUsage: TokenUsage? = null,
  ) : AiResponseState

  data class Error(
    val message: String,
    val recoverable: Boolean = true,
  ) : AiResponseState

  data object Cancelled : AiResponseState
}

data class DomainConversation(
  val id: String,
  val title: String,
  val createdAtMs: Long,
  val updatedAtMs: Long,
)

data class DomainMessage(
  val id: String,
  val conversationId: String,
  val isUser: Boolean,
  val text: String,
  val timestampMs: Long,
  val imageUris: List<String> = emptyList(),
  val isSampleArtwork: Boolean = false,
  val modelUsed: String? = null,
  val categoryLabel: String? = null,
  val tokenUsage: TokenUsage? = null,
  val isError: Boolean = false,
  val blocks: List<ResponseBlock> = emptyList(),
  val attachedMediaSummaries: List<PendingMediaItem> = emptyList(),
)

data class DomainMessageSearchHit(
  val messageId: String,
  val conversationId: String,
  val conversationTitle: String,
  val snippet: String,
  val isUser: Boolean,
  val timestampMs: Long,
)

enum class ConnectionMode(val label: String) {
  DIRECT_DEV_KEYS("Direct Dev Keys"),
  BACKEND_PROXY("HTTPS Backend Proxy"),
}

data class VoicePreferences(
  val preferredLanguage: ResponseLanguage = ResponseLanguage.AUTO,
  val autoSpeakResponses: Boolean = false,
  val speechRate: Float = 1.0f,
  val pitch: Float = 1.0f,
  val voiceGender: VoiceGender = VoiceGender.FEMALE,
  val activationSoundEnabled: Boolean = true,
  val preferredVoiceName: String = "",
  val volume: Float = 1.0f,
  val autoLanguageDetection: Boolean = true,
  val ttsPersonaId: String = "",
  val cloudTtsEnabled: Boolean = true,
)

data class LiveDiscoveredModel(
  val id: String,
  val displayName: String,
  val provider: ProviderType,
  val supportsStreaming: Boolean = true,
  val supportsVision: Boolean = false,
  val supportsAudioInput: Boolean = false,
  val supportsGoogleSearchGrounding: Boolean = false,
  val supportsReasoning: Boolean = false,
  val supportsNativeBrowserSearch: Boolean = false,
  val supportsLiveAudio: Boolean = false,
  val ownedBy: String = "",
)

data class ProviderTestReport(
  val provider: ProviderType,
  val health: ProviderConnectionHealth,
  val message: String,
  val maskedKey: String = "",
  val discoveredModels: List<LiveDiscoveredModel> = emptyList(),
  val checkedAtMs: Long = System.currentTimeMillis(),
)

data class AppSettings(
  val connectionMode: ConnectionMode = ConnectionMode.DIRECT_DEV_KEYS,
  val proxyBaseUrl: String = "",
  val geminiApiKey: String = "",
  val googleCloudTtsApiKey: String = "",
  val googleWebClientId: String = "",
  val groqApiKey: String = "",
  val cloudflareAccountId: String = "",
  val cloudflareApiToken: String = "",
  val strictFreeImageOnly: Boolean = false,
  val allowPaidImageFallbackApproved: Boolean = true,
  val themeModeName: String = "DARK",
  val voicePreferences: VoicePreferences = VoicePreferences(),
  val selectedModelOptionName: String = "MOUSOMI_AUTO",
  val operatingModeName: String = OperatingMode.NORMAL_CHAT.name,
  val hydrogenBackingModelId: String = VerifiedModelCatalog.DEFAULT_HYDROGEN_BACKING_MODEL_ID,
  val groqReasoningModelId: String = VerifiedModelCatalog.DEFAULT_GROQ_REASONING_MODEL_ID,
  val groqHelperGuardModelId: String = VerifiedModelCatalog.DEFAULT_GROQ_HELPER_MODEL_ID,
  val imageModelId: String = VerifiedModelCatalog.DEFAULT_IMAGE_MODEL_ID,
  val externalSearchUrl: String = "",
  val externalSearchApiKey: String = "",
  val analyticsSandboxEnabled: Boolean = false,
  val composerGlowIntensity: Float = 0.85f,
  val edgeLightConfig: EdgeLightConfig = EdgeLightConfig(),
  val floatingOrbConfig: FloatingOrbConfig = FloatingOrbConfig(),
  val screenIntelligenceConfig: ScreenIntelligenceConfig = ScreenIntelligenceConfig(),
  val agentBudgetConfig: AgentBudgetConfig = AgentBudgetConfig(),
  val notificationConfig: NotificationIntelligenceConfig = NotificationIntelligenceConfig(),
  val privacyPerformanceConfig: PrivacyAndPerformanceConfig = PrivacyAndPerformanceConfig(),
)
