package com.example.core.voice

import com.example.domain.model.ResponseLanguage
import com.example.domain.model.VoicePreferences
import com.example.domain.repository.SettingsRepository
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Unified Google Natural Voice Text-to-Speech Gateway:
 * 1) Strips raw Markdown symbols and emojis via [SpeechTextSanitizer].
 * 2) Prefers Google Cloud TTS WaveNet / Neural2 natural Female & Male voices when enabled and keyed.
 * 3) Automatically falls back to Android's native Google TTS engine ([AndroidTextToSpeechEngine])
 *    whenever offline, unconfigured, or if Cloud TTS returns an API error.
 */
@Singleton
class HybridTextToSpeechEngine @Inject constructor(
  private val cloudTts: CloudTextToSpeechEngine,
  private val nativeTts: AndroidTextToSpeechEngine,
  private val settingsRepository: SettingsRepository,
) : TextToSpeechGateway {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val requestCounter = AtomicLong(0L)
  private var progressListener: ((Float) -> Unit)? = null

  override fun setSpeechProgressListener(listener: (Float) -> Unit) {
    progressListener = listener
    cloudTts.setSpeechProgressListener(listener)
    nativeTts.setSpeechProgressListener(listener)
  }

  override fun speak(
    messageId: String,
    text: String,
    preferences: VoicePreferences,
    onStart: (String) -> Unit,
    onDone: () -> Unit,
    onError: (String) -> Unit,
  ) {
    val cleanText = SpeechTextSanitizer.sanitizeForSpeech(text)
    if (cleanText.isBlank()) {
      progressListener?.invoke(0f)
      onDone()
      return
    }

    val token = requestCounter.incrementAndGet()
    cloudTts.stop()
    nativeTts.stop()

    scope.launch {
      val settings = runCatching { settingsRepository.getSettingsSnapshot() }.getOrNull()
      if (token != requestCounter.get()) return@launch

      val geminiKey = settings?.geminiApiKey?.trim().orEmpty()
      val cloudKey = settings?.googleCloudTtsApiKey?.trim().orEmpty()

      if (preferences.cloudTtsEnabled && (geminiKey.isNotBlank() || cloudKey.isNotBlank())) {
        cloudTts.speakIfAvailable(
          messageId = messageId,
          cleanText = cleanText,
          geminiApiKey = geminiKey,
          cloudTtsApiKey = cloudKey.ifBlank { geminiKey },
          preferences = preferences,
          onStart = onStart,
          onDone = onDone,
          onFallbackRequired = {
            if (token == requestCounter.get()) {
              nativeTts.speak(
                messageId = messageId,
                text = cleanText,
                preferences = preferences,
                onStart = onStart,
                onDone = onDone,
                onError = onError,
              )
            }
          },
        )
      } else {
        nativeTts.speak(
          messageId = messageId,
          text = cleanText,
          preferences = preferences,
          onStart = onStart,
          onDone = onDone,
          onError = onError,
        )
      }
    }
  }

  override fun getAvailableVoices(preferredLanguage: ResponseLanguage?): List<VoiceOptionInfo> =
    nativeTts.getAvailableVoices(preferredLanguage)

  override fun stop() {
    requestCounter.incrementAndGet()
    cloudTts.stop()
    nativeTts.stop()
    progressListener?.invoke(0f)
  }

  override fun release() {
    requestCounter.incrementAndGet()
    cloudTts.stop()
    nativeTts.release()
  }
}
