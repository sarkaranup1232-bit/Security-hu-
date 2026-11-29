package com.example.multimodal.video

import android.util.Base64
import com.example.ai.provider.AiChatRequest
import com.example.ai.provider.AiProvider
import com.example.ai.provider.AiStreamEvent
import com.example.ai.provider.AiTurn
import com.example.ai.provider.api.GeminiApiService
import com.example.ai.provider.dto.GeminiContent
import com.example.ai.provider.dto.GeminiGenerateRequest
import com.example.ai.provider.dto.GeminiGenerationConfig
import com.example.ai.provider.dto.GeminiInlineData
import com.example.ai.provider.dto.GeminiPart
import com.example.core.network.RetryPolicy
import com.example.domain.model.AiModelSpec
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionMode
import com.example.domain.model.ProviderType
import com.example.domain.model.VideoAnalysisResult
import com.example.domain.model.VideoTimelineSegment
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class LlmVideoAnalysisPayload(
  val topic: String = "",
  val summary: String = "",
  val timeline: List<VideoTimelineSegment> = emptyList(),
  val transcriptSummary: String = "",
  val keyObservations: List<String> = emptyList(),
)

@Serializable
private data class LlmVideoLyricsPayload(
  val lrcText: String = "",
  val plainText: String = "",
  val socialCaptionDraft: String = "",
  val detectedLanguage: String = "",
)

data class VideoLyricsResult(
  val lrcText: String,
  val plainText: String,
  val socialCaptionDraft: String,
  val detectedLanguage: String,
  val disclosureNote: String,
)

@Singleton
class VideoIntelligenceEngine @Inject constructor(
  private val videoProcessor: VideoProcessor,
  private val providers: Map<ProviderType, @JvmSuppressWildcards AiProvider>,
  private val json: Json,
  private val audioExtractorService: AudioExtractorService,
  private val geminiApiService: GeminiApiService,
) {

  companion object {
    private const val MAX_INLINE_AUDIO_BYTES = 12L * 1024L * 1024L

    fun formatLrcTimestamp(ms: Long): String {
      val clamped = ms.coerceAtLeast(0L)
      val totalSec = clamped / 1000L
      val mins = totalSec / 60L
      val secs = totalSec % 60L
      val centis = (clamped % 1000L) / 10L
      return "[%02d:%02d.%02d]".format(mins, secs, centis)
    }

    fun normalizeLyricsOutput(
      rawLrc: String,
      rawPlain: String,
      socialCaptionDraft: String,
      detectedLanguage: String,
      disclosureNote: String,
      fallbackTimestampsMs: List<Long> = emptyList(),
    ): VideoLyricsResult {
      val lrcLineRegex = Regex("^\\[\\d{2}:\\d{2}\\.\\d{2}]")
      val cleanPlain = rawPlain.trim()
      val cleanLrcLines =
        rawLrc
          .lineSequence()
          .map { it.trim() }
          .filter { it.isNotBlank() }
          .toList()

      val finalLrc =
        if (cleanLrcLines.any { lrcLineRegex.containsMatchIn(it) }) {
          cleanLrcLines.joinToString("\n")
        } else {
          val sourceLines =
            (if (cleanLrcLines.isNotEmpty()) cleanLrcLines else cleanPlain.lines())
              .map { it.trim() }
              .filter { it.isNotBlank() }
          if (sourceLines.isEmpty()) {
            "[00:00.00] No spoken words or visible lyrics detected."
          } else {
            sourceLines.mapIndexed { idx, line ->
              val tsMs = fallbackTimestampsMs.getOrElse(idx) { idx * 4_000L }
              "${formatLrcTimestamp(tsMs)} $line"
            }.joinToString("\n")
          }
        }

      val finalPlain =
        if (cleanPlain.isNotBlank()) cleanPlain
        else {
          finalLrc
            .lineSequence()
            .map { it.replace(Regex("^\\[\\d{2}:\\d{2}\\.\\d{2}]\\s*"), "").trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n")
        }

      return VideoLyricsResult(
        lrcText = finalLrc,
        plainText = finalPlain,
        socialCaptionDraft = socialCaptionDraft.trim(),
        detectedLanguage = detectedLanguage.ifBlank { "Auto" },
        disclosureNote = disclosureNote,
      )
    }
  }

  suspend fun analyzeVideo(
    uriString: String,
    userPrompt: String,
    model: AiModelSpec,
    settings: AppSettings,
    onProgress: suspend (String) -> Unit,
  ): Result<VideoAnalysisResult> {
    val requestedTimestamps = videoProcessor.parseRequestedTimestampsMs(userPrompt)
    val prepared =
      videoProcessor
        .processVideoUri(
          uriString = uriString,
          requestedTimestampsMs = requestedTimestamps,
          onProgress = onProgress,
        )
        .getOrElse { return Result.failure(it) }

    if (!model.capabilities.supportsVision) {
      return Result.failure(
        IllegalStateException(
          "${model.displayName} does not support multimodal video frame analysis. Route to Gemini 4 Hydrogen, Pro, or Flash."
        )
      )
    }

    val targetProviderKey =
      if (settings.connectionMode == ConnectionMode.BACKEND_PROXY) ProviderType.PROXY
      else model.provider
    val provider =
      providers[targetProviderKey]
        ?: return Result.failure(IllegalStateException("Provider $targetProviderKey unavailable."))

    onProgress("Analyzing ${prepared.sampledFrames.size} sampled frames with ${model.displayName}…")

    val frameTimestamps = prepared.sampledFrames.map { it.formattedTimestamp }
    val systemPrompt =
      """
      You are Mousomi AI's Video Content Analytics Engine.
      IMPORTANT TRANSPARENCY RULE: You are receiving ${prepared.sampledFrames.size} representative keyframes sampled at timestamps [${frameTimestamps.joinToString(", ")}] (total video duration ${videoProcessor.formatTimestamp(prepared.metadata.durationMs)}).
      Never pretend you saw frames outside these sampled timestamps. Base timeline and observations strictly on the visible frames and metadata.
      Metadata: ${prepared.metadata.displayName}, ${prepared.metadata.width}x${prepared.metadata.height}, AudioTrack=${prepared.metadata.hasAudioTrack} (${prepared.metadata.audioMimeType ?: "none"}).
      Chunks: ${prepared.chunkSummaries.joinToString("; ")}
      Respond ONLY with valid JSON:
      {
        "topic": "...",
        "summary": "...",
        "timeline": [
          {
            "startTimeFormatted": "00:00",
            "endTimeFormatted": "00:15",
            "sceneDescription": "...",
            "visualEvents": "...",
            "transcriptExcerpt": "Not available from silent keyframes unless captions/text are visible"
          }
        ],
        "transcriptSummary": "...",
        "keyObservations": ["..."]
      }
      """.trimIndent()

    val frameDescriptions =
      prepared.sampledFrames.mapIndexed { idx, frame ->
        "Frame ${idx + 1} captured at ${frame.formattedTimestamp}"
      }.joinToString("; ")

    val userTurnText =
      "User request: \"$userPrompt\"\nSampled frames in chronological order: $frameDescriptions. Analyze topic, scenes, transitions, visible text/captions, and timeline."

    val rawOut = StringBuilder()
    runCatching {
      provider
        .streamChat(
          AiChatRequest(
            model = model,
            systemPrompt = systemPrompt,
            turns =
              listOf(
                AiTurn(
                  isUser = true,
                  text = userTurnText,
                  images = prepared.sampledFrames.map { it.imagePayload },
                )
              ),
            settings = settings,
            temperature = 0.3,
          )
        )
        .collect { evt ->
          if (evt is AiStreamEvent.Delta) rawOut.append(evt.text)
        }
    }.onFailure { err ->
      return Result.failure(err)
    }

    val rawStr = rawOut.toString().trim()
    val jsonCandidate = extractJsonObject(rawStr)
    val parsed =
      runCatching { json.decodeFromString<LlmVideoAnalysisPayload>(jsonCandidate) }
        .getOrElse {
          LlmVideoAnalysisPayload(
            topic = "Video Frame Analysis",
            summary = rawStr.ifBlank { "Analyzed ${prepared.sampledFrames.size} sampled frames." },
            timeline =
              prepared.sampledFrames.map { frame ->
                VideoTimelineSegment(
                  startTimeFormatted = frame.formattedTimestamp,
                  endTimeFormatted = frame.formattedTimestamp,
                  sceneDescription = "Sampled frame inspected",
                  visualEvents = "Keyframe captured from ${prepared.metadata.displayName}",
                )
              },
            transcriptSummary =
              if (prepared.metadata.hasAudioTrack) {
                "Audio track (${prepared.metadata.audioMimeType ?: "audio"}) detected; no spoken words fabricated without audio transcription."
              } else {
                "No audio track detected in video container."
              },
            keyObservations = listOf(prepared.analysisMethodDisclosure),
          )
        }

    return Result.success(
      VideoAnalysisResult(
        metadata = prepared.metadata,
        analysisMethodNote = prepared.analysisMethodDisclosure,
        sampledFrameCount = prepared.sampledFrames.size,
        sampledTimestamps = frameTimestamps,
        summary = parsed.summary,
        topic = parsed.topic.ifBlank { prepared.metadata.displayName },
        timeline = parsed.timeline,
        transcriptSummary = parsed.transcriptSummary,
        keyObservations = parsed.keyObservations,
      )
    )
  }

  suspend fun extractLyricsAndCaptions(
    uriString: String,
    startMs: Long = 0L,
    endMs: Long = 0L,
    model: AiModelSpec,
    settings: AppSettings,
    onProgress: suspend (String) -> Unit = {},
  ): Result<VideoLyricsResult> {
    if (settings.geminiApiKey.isBlank() && settings.connectionMode == ConnectionMode.DIRECT_DEV_KEYS) {
      return Result.failure(
        IllegalStateException("Configure your Gemini API key in Settings to extract synced .lrc lyrics and captions.")
      )
    }

    onProgress("Inspecting video & extracting audio for lyrics…")
    val prepared =
      videoProcessor
        .processVideoUri(uriString = uriString, maxFrames = 6, onProgress = onProgress)
        .getOrElse { return Result.failure(it) }

    val extractedAudio =
      if (prepared.metadata.hasAudioTrack) {
        audioExtractorService
          .extractAudioTrack(
            sourceUriString = uriString,
            startMs = startMs,
            endMs = endMs,
            sourceDurationMs = prepared.metadata.durationMs,
          )
          .getOrNull()
      } else {
        null
      }

    val lyricsPrompt =
      """
      You are Mousomi Media Studio's Lyrics & Caption Extractor.
      Extract accurate song lyrics or spoken lines AND generate a concise Reels/Shorts caption with hashtags.
      STRICT HONESTY RULE: Only transcribe words you actually hear in the attached audio or clearly read from visible subtitles/lyrics on screen. Mark instrumental breaks as `[mm:ss.xx] [Instrumental]` and never invent lyrics.
      Preferred user language: ${settings.voicePreferences.preferredLanguage.label} (preserve original Bengali/English/Banglish/Hindi script as heard/seen).
      Return ONLY valid JSON:
      {
        "lrcText": "[00:00.00] First line\n[00:04.20] Second line",
        "plainText": "First line\nSecond line",
        "socialCaptionDraft": "Catchy caption + 3-5 hashtags for Reels/Shorts",
        "detectedLanguage": "Bengali / English / Mixed"
      }
      """.trimIndent()

    // Prefer direct Gemini Multimodal Audio + keyframes when Gemini API key is configured and audio fits payload limit.
    val audioFile = extractedAudio?.filePath?.let(::File)?.takeIf { it.exists() && it.length() in 1L..MAX_INLINE_AUDIO_BYTES }
    if (settings.geminiApiKey.isNotBlank() && audioFile != null) {
      onProgress("Transcribing song audio into synced .lrc lyrics…")
      val base64Audio =
        withContext(Dispatchers.IO) {
          Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)
        }
      val geminiModelId =
        if (model.provider == ProviderType.GEMINI) model.id else settings.hydrogenBackingModelId

      val parts = mutableListOf<GeminiPart>()
      parts += GeminiPart(inlineData = GeminiInlineData(mimeType = "audio/mp4", data = base64Audio))
      prepared.sampledFrames.take(3).forEach { frame ->
        parts +=
          GeminiPart(
            inlineData =
              GeminiInlineData(
                mimeType = frame.imagePayload.mimeType,
                data = frame.imagePayload.base64Data,
              )
          )
      }
      parts += GeminiPart(text = lyricsPrompt)

      val resp =
        runCatching {
          RetryPolicy.withExponentialBackoff {
            geminiApiService.generateContent(
              model = geminiModelId,
              apiKey = settings.geminiApiKey.trim(),
              request =
                GeminiGenerateRequest(
                  contents = listOf(GeminiContent(role = "user", parts = parts)),
                  generationConfig = GeminiGenerationConfig(temperature = 0.2),
                ),
            )
          }
        }.getOrElse { return Result.failure(it) }

      if (!resp.isSuccessful) {
        val errBody = resp.errorBody()?.string()
        resp.errorBody()?.close()
        return Result.failure(
          RetryPolicy.mapHttpError(resp.code(), errBody, resp.headers()["Retry-After"])
        )
      }

      val rawText =
        resp.body()
          ?.candidates
          ?.firstOrNull()
          ?.content
          ?.parts
          ?.mapNotNull { it.text }
          ?.joinToString("")
          .orEmpty()
      val parsed =
        runCatching { json.decodeFromString<LlmVideoLyricsPayload>(extractJsonObject(rawText)) }
          .getOrNull()

      return Result.success(
        normalizeLyricsOutput(
          rawLrc = parsed?.lrcText ?: rawText,
          rawPlain = parsed?.plainText ?: "",
          socialCaptionDraft = parsed?.socialCaptionDraft ?: "",
          detectedLanguage = parsed?.detectedLanguage ?: "",
          disclosureNote = "Extracted from video audio track + sampled keyframes ($geminiModelId).",
          fallbackTimestampsMs = prepared.sampledFrames.map { it.timestampMs },
        )
      )
    }

    // Fallback: inspect sampled video keyframes for visible lyrics/captions + scene captioning
    val targetProviderKey =
      if (settings.connectionMode == ConnectionMode.BACKEND_PROXY) ProviderType.PROXY
      else if (settings.geminiApiKey.isNotBlank()) ProviderType.GEMINI
      else model.provider
    val provider =
      providers[targetProviderKey]
        ?: return Result.failure(IllegalStateException("Provider $targetProviderKey unavailable."))
    val activeModel =
      if (targetProviderKey == ProviderType.GEMINI && model.provider != ProviderType.GEMINI) {
        com.example.domain.model.VerifiedModelCatalog.createHydrogenSpec(settings.hydrogenBackingModelId)
      } else {
        model
      }

    onProgress("Reading visible captions/lyrics from video keyframes…")
    val rawOut = StringBuilder()
    runCatching {
      provider
        .streamChat(
          AiChatRequest(
            model = activeModel,
            systemPrompt = lyricsPrompt,
            turns =
              listOf(
                AiTurn(
                  isUser = true,
                  text =
                    "Sampled keyframes at ${prepared.sampledFrames.joinToString { it.formattedTimestamp }}. " +
                      "Extract any visible lyrics/subtitles into .lrc + .txt and draft a Reels/Shorts caption.",
                  images = prepared.sampledFrames.map { it.imagePayload },
                )
              ),
            settings = settings,
            temperature = 0.25,
          )
        )
        .collect { evt ->
          if (evt is AiStreamEvent.Delta) rawOut.append(evt.text)
        }
    }.onFailure { return Result.failure(it) }

    val rawStr = rawOut.toString().trim()
    val parsed =
      runCatching { json.decodeFromString<LlmVideoLyricsPayload>(extractJsonObject(rawStr)) }
        .getOrNull()

    return Result.success(
      normalizeLyricsOutput(
        rawLrc = parsed?.lrcText ?: rawStr,
        rawPlain = parsed?.plainText ?: "",
        socialCaptionDraft = parsed?.socialCaptionDraft ?: "",
        detectedLanguage = parsed?.detectedLanguage ?: "",
        disclosureNote =
          if (prepared.metadata.hasAudioTrack) {
            "Audio exceeded inline limit or failed extraction; lyrics/captions derived from visible keyframes."
          } else {
            "Silent video; captions derived from visible keyframes."
          },
        fallbackTimestampsMs = prepared.sampledFrames.map { it.timestampMs },
      )
    )
  }

  private fun extractJsonObject(raw: String): String {
    val cleaned =
      raw
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val start = cleaned.indexOf('{')
    val end = cleaned.lastIndexOf('}')
    return if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
  }
}
