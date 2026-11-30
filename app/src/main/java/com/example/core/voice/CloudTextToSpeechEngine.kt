package com.example.core.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.example.domain.model.ResponseLanguage
import com.example.domain.model.VerifiedModelCatalog
import com.example.domain.model.VoiceGender
import com.example.domain.model.VoicePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class VoicePersonaSpec(
  val id: String,
  val displayName: String,
  val gender: VoiceGender,
  val liveVoiceName: String,
  val description: String,
)

object VoicePersonaCatalog {
  val personas: List<VoicePersonaSpec> =
    listOf(
      VoicePersonaSpec(
        id = "aoede",
        displayName = "Aoede · Warm Natural Female",
        gender = VoiceGender.FEMALE,
        liveVoiceName = "Aoede",
        description = "Expressive natural female voice (WaveNet / Neural2 + Gemini Live Aoede)",
      ),
      VoicePersonaSpec(
        id = "kore",
        displayName = "Kore · Crisp Studio Female",
        gender = VoiceGender.FEMALE,
        liveVoiceName = "Kore",
        description = "Clear studio female voice (WaveNet / Neural2 + Gemini Live Kore)",
      ),
      VoicePersonaSpec(
        id = "puck",
        displayName = "Puck · Bright Natural Male",
        gender = VoiceGender.MALE,
        liveVoiceName = "Puck",
        description = "Conversational natural male voice (WaveNet / Neural2 + Gemini Live Puck)",
      ),
      VoicePersonaSpec(
        id = "charon",
        displayName = "Charon · Deep Warm Male",
        gender = VoiceGender.MALE,
        liveVoiceName = "Charon",
        description = "Balanced deep male voice (WaveNet / Neural2 + Gemini Live Charon)",
      ),
    )

  fun resolvePersona(personaId: String, gender: VoiceGender): VoicePersonaSpec {
    val exact = personas.firstOrNull { it.id.equals(personaId.trim(), ignoreCase = true) }
    if (exact != null) return exact
    return if (gender == VoiceGender.MALE) {
      personas.first { it.id == "puck" }
    } else {
      personas.first { it.id == "aoede" }
    }
  }
}

/**
 * Primary Google Cloud Text-to-Speech (WaveNet / Neural2) engine supporting Bengali (bn-IN),
 * English (en-IN / en-US), and Hindi (hi-IN) Female & Male natural voices over HTTPS.
 * Calls [onFallbackRequired] transparently if no API key is configured or Cloud TTS fails.
 */
@Singleton
class CloudTextToSpeechEngine @Inject constructor(
  @ApplicationContext private val context: Context,
  private val okHttpClient: OkHttpClient,
) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val mainHandler = Handler(Looper.getMainLooper())
  private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

  private val playbackToken = AtomicLong(0L)
  private var activeJob: Job? = null
  private var pulseJob: Job? = null
  private var mediaPlayer: MediaPlayer? = null
  private var tempAudioFile: File? = null
  private var focusRequest: AudioFocusRequest? = null
  private var progressListener: ((Float) -> Unit)? = null

  private val focusListener =
    AudioManager.OnAudioFocusChangeListener { change ->
      if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
        stop()
      }
    }

  fun setSpeechProgressListener(listener: (Float) -> Unit) {
    progressListener = listener
  }

  fun speakIfAvailable(
    messageId: String,
    cleanText: String,
    apiKey: String,
    preferences: VoicePreferences,
    onStart: (String) -> Unit,
    onDone: () -> Unit,
    onFallbackRequired: (String) -> Unit,
  ) {
    speakIfAvailable(
      messageId = messageId,
      cleanText = cleanText,
      geminiApiKey = apiKey,
      cloudTtsApiKey = apiKey,
      preferences = preferences,
      onStart = onStart,
      onDone = onDone,
      onFallbackRequired = onFallbackRequired,
    )
  }

  fun speakIfAvailable(
    messageId: String,
    cleanText: String,
    geminiApiKey: String,
    cloudTtsApiKey: String,
    preferences: VoicePreferences,
    onStart: (String) -> Unit,
    onDone: () -> Unit,
    onFallbackRequired: (String) -> Unit,
  ) {
    val cleanGeminiKey = geminiApiKey.trim()
    val cleanCloudKey = cloudTtsApiKey.trim().ifBlank { cleanGeminiKey }
    if (
      !preferences.cloudTtsEnabled ||
      (cleanGeminiKey.isBlank() && cleanCloudKey.isBlank()) ||
      cleanText.length > MAX_CLOUD_TTS_CHARS
    ) {
      onFallbackRequired("Cloud TTS unconfigured or skipped.")
      return
    }

    stop()
    val token = playbackToken.incrementAndGet()
    activeJob =
      scope.launch {
        try {
          val synthesized =
            synthesizeBestAvailable(
              cleanText = cleanText,
              geminiApiKey = cleanGeminiKey,
              cloudTtsApiKey = cleanCloudKey,
              preferences = preferences,
            )
          if (token != playbackToken.get()) return@launch
          if (synthesized == null || synthesized.first.isEmpty()) {
            mainHandler.post {
              if (token == playbackToken.get()) {
                onFallbackRequired("Cloud TTS synthesis returned empty audio.")
              }
            }
            return@launch
          }

          val (audioBytes, extension) = synthesized
          val audioFile = File(context.cacheDir, "mousomi_tts_${token}.$extension")
          audioFile.writeBytes(audioBytes)
          tempAudioFile = audioFile

          withContext(Dispatchers.Main) {
            if (token != playbackToken.get()) {
              runCatching { audioFile.delete() }
              return@withContext
            }
            playAudioFile(
              token = token,
              file = audioFile,
              messageId = messageId,
              preferences = preferences,
              onStart = onStart,
              onDone = onDone,
              onError = { reason -> onFallbackRequired(reason) },
            )
          }
        } catch (t: Throwable) {
          if (token == playbackToken.get()) {
            mainHandler.post {
              if (token == playbackToken.get()) {
                onFallbackRequired(t.localizedMessage ?: "Cloud TTS request failed.")
              }
            }
          }
        }
      }
  }

  private fun synthesizeBestAvailable(
    cleanText: String,
    geminiApiKey: String,
    cloudTtsApiKey: String,
    preferences: VoicePreferences,
  ): Pair<ByteArray, String>? {
    if (geminiApiKey.isNotBlank()) {
      for (ttsModel in listOf(
        VerifiedModelCatalog.GEMINI_3_8_FLASH_TTS_ID,
        VerifiedModelCatalog.GEMINI_3_8_FLASH_LITE_TTS_ID,
      )) {
        val geminiAudio = synthesizeGeminiNaturalVoice(cleanText, geminiApiKey, ttsModel, preferences)
        if (geminiAudio != null && geminiAudio.first.isNotEmpty()) {
          return geminiAudio
        }
      }
    }
    if (cloudTtsApiKey.isNotBlank()) {
      val mp3 = synthesizeMp3(cleanText, cloudTtsApiKey, preferences)
      if (mp3 != null && mp3.isNotEmpty()) {
        return mp3 to "mp3"
      }
    }
    return null
  }

  private fun synthesizeGeminiNaturalVoice(
    cleanText: String,
    apiKey: String,
    modelId: String,
    preferences: VoicePreferences,
  ): Pair<ByteArray, String>? {
    val persona = VoicePersonaCatalog.resolvePersona(preferences.ttsPersonaId, preferences.voiceGender)
    val baseTag = preferences.preferredLanguage.effectiveLocaleTag()
    val detectedTag =
      if (preferences.autoLanguageDetection || preferences.preferredLanguage == ResponseLanguage.AUTO) {
        SpeechTextSanitizer.detectDominantLanguageTag(cleanText, baseTag)
      } else {
        baseTag
      }
    val styleCue =
      when {
        detectedTag.startsWith("bn", ignoreCase = true) -> "Speak naturally in Bengali/Bangla exactly as written:"
        detectedTag.startsWith("hi", ignoreCase = true) -> "Speak naturally in Hindi exactly as written:"
        else -> "Read the following text aloud naturally and warmly:"
      }

    val bodyJson =
      JSONObject().apply {
        put(
          "contents",
          org.json.JSONArray().put(
            JSONObject().apply {
              put("role", "user")
              put(
                "parts",
                org.json.JSONArray().put(JSONObject().put("text", "$styleCue\n$cleanText")),
              )
            }
          ),
        )
        put(
          "generationConfig",
          JSONObject().apply {
            put("responseModalities", org.json.JSONArray().put("AUDIO"))
            put(
              "speechConfig",
              JSONObject().put(
                "voiceConfig",
                JSONObject().put(
                  "prebuiltVoiceConfig",
                  JSONObject().put("voiceName", persona.liveVoiceName),
                ),
              ),
            )
          },
        )
      }

    val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
    val request =
      Request.Builder()
        .url(endpoint)
        .addHeader("x-goog-api-key", apiKey)
        .addHeader("Content-Type", "application/json; charset=utf-8")
        .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()

    return runCatching {
      okHttpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@use null
        val raw = response.body?.string().orEmpty()
        if (raw.isBlank()) return@use null
        val root = JSONObject(raw)
        val parts =
          root.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return@use null
        for (i in 0 until parts.length()) {
          val inlineData = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
          val b64 = inlineData.optString("data", "")
          val mime = inlineData.optString("mimeType", "audio/wav")
          if (b64.isNotBlank()) {
            val rawAudio = Base64.decode(b64, Base64.DEFAULT)
            if (rawAudio.isNotEmpty()) {
              return@use wrapPcmAsWavIfNeeded(rawAudio, mime)
            }
          }
        }
        null
      }
    }.getOrNull()
  }

  private fun synthesizeMp3(
    cleanText: String,
    apiKey: String,
    preferences: VoicePreferences,
  ): ByteArray? {
    val baseTag = preferences.preferredLanguage.effectiveLocaleTag()
    val detectedTag =
      if (preferences.autoLanguageDetection || preferences.preferredLanguage == ResponseLanguage.AUTO) {
        SpeechTextSanitizer.detectDominantLanguageTag(cleanText, baseTag)
      } else {
        baseTag
      }
    val (cloudLangCode, cloudVoiceName, ssmlGender) =
      selectCloudVoice(detectedTag, preferences)
    val pitchSemitones = ((preferences.pitch - 1.0f) * 8.0).coerceIn(-6.0, 6.0)
    val speakingRate = preferences.speechRate.coerceIn(0.65f, 1.65f).toDouble()

    val bodyJson =
      JSONObject().apply {
        put("input", JSONObject().put("text", cleanText))
        put(
          "voice",
          JSONObject().apply {
            put("languageCode", cloudLangCode)
            put("name", cloudVoiceName)
            put("ssmlGender", ssmlGender)
          },
        )
        put(
          "audioConfig",
          JSONObject().apply {
            put("audioEncoding", "MP3")
            put("speakingRate", speakingRate)
            put("pitch", pitchSemitones)
            put("effectsProfileId", org.json.JSONArray().put("handset-class-device"))
          },
        )
      }

    val request =
      Request.Builder()
        .url(CLOUD_TTS_ENDPOINT)
        .addHeader("X-Goog-Api-Key", apiKey)
        .addHeader("Content-Type", "application/json; charset=utf-8")
        .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()

    okHttpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) return null
      val raw = response.body?.string().orEmpty()
      if (raw.isBlank()) return null
      val audioContent = JSONObject(raw).optString("audioContent", "")
      if (audioContent.isBlank()) return null
      return Base64.decode(audioContent, Base64.DEFAULT)
    }
  }

  private fun playAudioFile(
    token: Long,
    file: File,
    messageId: String,
    preferences: VoicePreferences,
    onStart: (String) -> Unit,
    onDone: () -> Unit,
    onError: (String) -> Unit,
  ) {
    requestAudioFocus()
    val player = MediaPlayer()
    mediaPlayer = player
    val volume = preferences.volume.coerceIn(0.1f, 1.0f)
    runCatching {
      player.setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ASSISTANT)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build()
      )
      player.setDataSource(file.absolutePath)
      player.setVolume(volume, volume)
      player.setOnPreparedListener { mp ->
        if (token != playbackToken.get()) {
          runCatching { mp.release() }
          return@setOnPreparedListener
        }
        onStart(messageId)
        mp.start()
        startAmplitudePulse(token)
      }
      player.setOnCompletionListener {
        if (token != playbackToken.get()) return@setOnCompletionListener
        stopInternal(resetToken = false)
        onDone()
      }
      player.setOnErrorListener { _, what, extra ->
        if (token == playbackToken.get()) {
          stopInternal(resetToken = false)
          onError("MediaPlayer error ($what/$extra)")
        }
        true
      }
      player.prepareAsync()
    }.onFailure { err ->
      stopInternal(resetToken = false)
      onError(err.localizedMessage ?: "Failed to start Cloud TTS playback.")
    }
  }

  private fun startAmplitudePulse(token: Long) {
    pulseJob?.cancel()
    pulseJob =
      scope.launch {
        var step = 0
        while (isActive && token == playbackToken.get()) {
          val mp = mediaPlayer ?: break
          val playing = runCatching { mp.isPlaying }.getOrDefault(false)
          if (!playing) break
          val wave = 0.36f + (kotlin.math.sin(step * 0.72) * 0.22 + 0.22).toFloat()
          progressListener?.invoke(wave.coerceIn(0.20f, 0.90f))
          step++
          delay(90L)
        }
      }
  }

  fun stop() {
    playbackToken.incrementAndGet()
    stopInternal(resetToken = true)
  }

  private fun stopInternal(resetToken: Boolean) {
    if (resetToken) {
      activeJob?.cancel()
      activeJob = null
    }
    pulseJob?.cancel()
    pulseJob = null
    progressListener?.invoke(0f)
    mediaPlayer?.let { mp ->
      runCatching {
        if (mp.isPlaying) mp.stop()
      }
      runCatching { mp.release() }
    }
    mediaPlayer = null
    tempAudioFile?.let { file ->
      runCatching { file.delete() }
    }
    tempAudioFile = null
    abandonAudioFocus()
  }

  private fun requestAudioFocus() {
    val am = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val req =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ASSISTANT)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          .setOnAudioFocusChangeListener(focusListener, mainHandler)
          .build()
      focusRequest = req
      runCatching { am.requestAudioFocus(req) }
    } else {
      @Suppress("DEPRECATION")
      runCatching {
        am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
      }
    }
  }

  private fun abandonAudioFocus() {
    val am = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      focusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
      focusRequest = null
    } else {
      @Suppress("DEPRECATION")
      runCatching { am.abandonAudioFocus(focusListener) }
    }
  }

  companion object {
    private const val CLOUD_TTS_ENDPOINT = "https://texttospeech.googleapis.com/v1/text:synthesize"
    private const val MAX_CLOUD_TTS_CHARS = 2400

    fun selectCloudVoice(
      languageTag: String,
      preferences: VoicePreferences,
    ): Triple<String, String, String> {
      val persona = VoicePersonaCatalog.resolvePersona(preferences.ttsPersonaId, preferences.voiceGender)
      val lowerTag = languageTag.lowercase(Locale.ROOT)
      val isMale = persona.gender == VoiceGender.MALE
      val secondaryVariant = persona.id == "kore" || persona.id == "charon"
      val ssmlGender = if (isMale) "MALE" else "FEMALE"

      return when {
        lowerTag.startsWith("bn") -> {
          val voice =
            when {
              isMale && secondaryVariant -> "bn-IN-Wavenet-D"
              isMale -> "bn-IN-Wavenet-B"
              secondaryVariant -> "bn-IN-Wavenet-C"
              else -> "bn-IN-Wavenet-A"
            }
          Triple("bn-IN", voice, ssmlGender)
        }
        lowerTag.startsWith("hi") -> {
          val voice =
            when {
              isMale && secondaryVariant -> "hi-IN-Wavenet-C"
              isMale -> "hi-IN-Neural2-B"
              secondaryVariant -> "hi-IN-Wavenet-D"
              else -> "hi-IN-Neural2-A"
            }
          Triple("hi-IN", voice, ssmlGender)
        }
        lowerTag.startsWith("en-in") -> {
          val voice =
            when {
              isMale && secondaryVariant -> "en-IN-Wavenet-C"
              isMale -> "en-IN-Neural2-B"
              secondaryVariant -> "en-IN-Wavenet-D"
              else -> "en-IN-Neural2-A"
            }
          Triple("en-IN", voice, ssmlGender)
        }
        else -> {
          val voice =
            when {
              isMale && secondaryVariant -> "en-US-Neural2-J"
              isMale -> "en-US-Neural2-D"
              secondaryVariant -> "en-US-Neural2-F"
              else -> "en-US-Neural2-C"
            }
          Triple("en-US", voice, ssmlGender)
        }
      }
    }

    fun wrapPcmAsWavIfNeeded(
      audioBytes: ByteArray,
      mimeType: String,
      sampleRateHz: Int = 24000,
    ): Pair<ByteArray, String> {
      val lower = mimeType.lowercase(Locale.ROOT)
      if (lower.contains("mp3") || lower.contains("mpeg")) return audioBytes to "mp3"
      if (lower.contains("ogg")) return audioBytes to "ogg"
      val alreadyRiff =
        audioBytes.size >= 12 &&
          audioBytes[0] == 'R'.code.toByte() &&
          audioBytes[1] == 'I'.code.toByte() &&
          audioBytes[2] == 'F'.code.toByte() &&
          audioBytes[3] == 'F'.code.toByte()
      if (alreadyRiff || (lower.contains("wav") && !lower.contains("pcm") && !lower.contains("l16"))) {
        return audioBytes to "wav"
      }
      val rate =
        Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)
          .find(mimeType)
          ?.groupValues
          ?.getOrNull(1)
          ?.toIntOrNull()
          ?.coerceIn(8000, 48000)
          ?: sampleRateHz
      val dataLen = audioBytes.size
      val byteRate = rate * 2
      val totalDataLen = dataLen + 36
      val out = ByteArrayOutputStream(44 + dataLen)
      out.write("RIFF".toByteArray(Charsets.US_ASCII))
      out.write(intToLittleEndian(totalDataLen))
      out.write("WAVE".toByteArray(Charsets.US_ASCII))
      out.write("fmt ".toByteArray(Charsets.US_ASCII))
      out.write(intToLittleEndian(16)) // PCM chunk size
      out.write(shortToLittleEndian(1)) // PCM format = 1
      out.write(shortToLittleEndian(1)) // Mono
      out.write(intToLittleEndian(rate))
      out.write(intToLittleEndian(byteRate))
      out.write(shortToLittleEndian(2)) // Block align
      out.write(shortToLittleEndian(16)) // Bits per sample
      out.write("data".toByteArray(Charsets.US_ASCII))
      out.write(intToLittleEndian(dataLen))
      out.write(audioBytes)
      return out.toByteArray() to "wav"
    }

    private fun intToLittleEndian(value: Int): ByteArray =
      byteArrayOf(
        (value and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 24) and 0xFF).toByte(),
      )

    private fun shortToLittleEndian(value: Int): ByteArray =
      byteArrayOf(
        (value and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
      )
  }
}
