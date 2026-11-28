package com.example.core.voice

import android.content.Context
import com.example.domain.model.ResponseLanguage
import com.example.domain.model.VerifiedModelCatalog
import com.example.domain.model.VoiceGender
import com.example.domain.model.VoicePreferences
import com.example.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

sealed interface LiveConnectionState {
  data object Disconnected : LiveConnectionState

  data object Connecting : LiveConnectionState

  data object Connected : LiveConnectionState

  data class Reconnecting(val attempt: Int) : LiveConnectionState

  data class FallbackContinuous(val reason: String) : LiveConnectionState

  data class Failed(val message: String) : LiveConnectionState
}

/**
 * Direct Firebase-free Gemini Multimodal Live API WebSocket connection manager (`BidiGenerateContent`).
 * Builds the `wss://generativelanguage.googleapis.com/...` endpoint and JSON setup frame
 * configured with natural Female (Aoede / Kore) or Male (Puck / Charon) voices and audio transcription.
 */
@Singleton
class LiveConnectionManager @Inject constructor(
  @ApplicationContext private val context: Context,
  private val okHttpClient: OkHttpClient,
  private val settingsRepository: SettingsRepository,
) {

  private val _connectionState = MutableStateFlow<LiveConnectionState>(LiveConnectionState.Disconnected)
  val connectionState: StateFlow<LiveConnectionState> = _connectionState.asStateFlow()

  suspend fun hasGeminiKeyConfigured(): Boolean =
    runCatching { settingsRepository.getSettingsSnapshot().geminiApiKey.trim().isNotBlank() }
      .getOrDefault(false)

  fun isLiveApiConfigured(geminiApiKey: String): Boolean = geminiApiKey.trim().isNotBlank()

  fun markConnecting() {
    _connectionState.value = LiveConnectionState.Connecting
  }

  fun markConnected() {
    _connectionState.value = LiveConnectionState.Connected
  }

  fun markReconnecting(attempt: Int) {
    _connectionState.value = LiveConnectionState.Reconnecting(attempt)
  }

  fun markFallbackContinuous(reason: String) {
    _connectionState.value = LiveConnectionState.FallbackContinuous(reason)
  }

  fun markFailed(message: String) {
    _connectionState.value = LiveConnectionState.Failed(message)
  }

  fun markDisconnected() {
    _connectionState.value = LiveConnectionState.Disconnected
  }

  fun openWebSocket(
    apiKey: String,
    listener: WebSocketListener,
  ): WebSocket {
    val cleanKey = apiKey.trim()
    require(cleanKey.isNotBlank()) { "Gemini API key is required for Gemini Live Voice." }
    _connectionState.value = LiveConnectionState.Connecting
    val encodedKey = URLEncoder.encode(cleanKey, StandardCharsets.UTF_8.name())
    val url = "$BIDI_WEBSOCKET_URL?key=$encodedKey"
    val request = Request.Builder().url(url).build()
    return okHttpClient.newWebSocket(request, listener)
  }

  fun buildSystemInstruction(custom: String?, language: ResponseLanguage): String {
    val langHint =
      when (language) {
        ResponseLanguage.BENGALI,
        ResponseLanguage.BENGALI_IN,
        ResponseLanguage.BENGALI_BD ->
          "Respond concisely and naturally in Bengali unless asked otherwise."
        ResponseLanguage.HINDI,
        ResponseLanguage.HINDI_IN ->
          "Respond concisely and naturally in Hindi unless asked otherwise."
        ResponseLanguage.ENGLISH,
        ResponseLanguage.ENGLISH_IN,
        ResponseLanguage.ENGLISH_US ->
          "Respond concisely and naturally in English."
        ResponseLanguage.AUTO ->
          "Match the user's spoken language naturally (including Bengali, Banglish, Hindi, or English) and respond concisely."
      }
    val voiceStyleRule =
      "Speak in plain, natural conversational sentences without Markdown asterisks, bullet symbols, or emojis."
    val base = custom?.takeIf { it.isNotBlank() } ?: DEFAULT_SYSTEM_INSTRUCTION
    return "$base $langHint $voiceStyleRule"
  }

  fun voiceNameFor(preferences: VoicePreferences): String =
    VoicePersonaCatalog.resolvePersona(preferences.ttsPersonaId, preferences.voiceGender).liveVoiceName

  fun voiceNameFor(gender: VoiceGender): String =
    when (gender) {
      VoiceGender.MALE -> "Puck"
      VoiceGender.FEMALE -> "Aoede"
    }

  companion object {
    const val BIDI_WEBSOCKET_URL =
      "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    const val FALLBACK_LIVE_MODEL_ID = "gemini-2.5-flash-native-audio-preview-12-2025"

    private const val DEFAULT_SYSTEM_INSTRUCTION =
      "You are Mousomi AI, a fast, helpful, conversational Android voice assistant."

    fun buildBidiSetupPayloadJson(
      modelId: String = VerifiedModelCatalog.DEFAULT_LIVE_AUDIO_MODEL_ID,
      preferences: VoicePreferences,
      systemInstruction: String,
    ): String {
      val cleanModel = modelId.trim().ifBlank { FALLBACK_LIVE_MODEL_ID }
      val fullModelName =
        if (cleanModel.startsWith("models/")) cleanModel else "models/$cleanModel"
      val voiceName =
        VoicePersonaCatalog.resolvePersona(preferences.ttsPersonaId, preferences.voiceGender).liveVoiceName

      val speechConfig =
        JSONObject().put(
          "voiceConfig",
          JSONObject().put(
            "prebuiltVoiceConfig",
            JSONObject().put("voiceName", voiceName),
          ),
        )

      val generationConfig =
        JSONObject().apply {
          put("responseModalities", JSONArray().put("AUDIO"))
          put("speechConfig", speechConfig)
        }

      val setup =
        JSONObject().apply {
          put("model", fullModelName)
          put("generationConfig", generationConfig)
          put("inputAudioTranscription", JSONObject())
          put("outputAudioTranscription", JSONObject())
          if (systemInstruction.isNotBlank()) {
            put(
              "systemInstruction",
              JSONObject().put(
                "parts",
                JSONArray().put(JSONObject().put("text", systemInstruction)),
              ),
            )
          }
        }

      return JSONObject().put("setup", setup).toString()
    }

    fun buildAudioChunkJson(base64Pcm16: String): String {
      val chunk =
        JSONObject().apply {
          put("mimeType", "audio/pcm;rate=16000")
          put("data", base64Pcm16)
        }
      return JSONObject()
        .put("realtimeInput", JSONObject().put("mediaChunks", JSONArray().put(chunk)))
        .toString()
    }

    fun buildVideoFrameChunkJson(base64Jpeg: String): String {
      val chunk =
        JSONObject().apply {
          put("mimeType", "image/jpeg")
          put("data", base64Jpeg)
        }
      return JSONObject()
        .put("realtimeInput", JSONObject().put("mediaChunks", JSONArray().put(chunk)))
        .toString()
    }

    fun buildClientContentTextJson(text: String): String {
      val part = JSONObject().put("text", text)
      val turn =
        JSONObject().apply {
          put("role", "user")
          put("parts", JSONArray().put(part))
        }
      return JSONObject()
        .put(
          "clientContent",
          JSONObject().apply {
            put("turns", JSONArray().put(turn))
            put("turnComplete", true)
          },
        )
        .toString()
    }
  }
}
